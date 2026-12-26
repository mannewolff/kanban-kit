package org.mwolff.manban.comment.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.comment.application.CommentRepository;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.comment.domain.Comment;
import org.mwolff.manban.comment.domain.LaufKommentar;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Adapter-Test für die Kommentar-Persistenz — insbesondere die zugesicherte chronologische
 * Reihenfolge von {@link CommentRepository#findByCardId} inklusive Tie-Break auf der ID (#472).
 */
// PMD.TooManyMethods: je Abfrage und je Spalte ein Rundweg über denselben Aufbau der Datenbank; mit
// dem Änderungszeitpunkt beim Bearbeiten (Issue #2262) liegt die Suite über der Schwelle.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CommentRepositoryIT extends AbstractIntegrationTest {

  private static final Instant T1 = Instant.parse("2026-01-01T10:00:00Z");
  private static final Instant T2 = Instant.parse("2026-01-01T11:00:00Z");
  private static final List<String> KIT_ANFAENGE =
      List.of("## Kartenprüfung", "## Plan-Review, Runde");

  @Autowired private CommentRepository comments;
  @Autowired private CommentService service;
  @Autowired private JdbcTemplate jdbc;

  private long cardId;
  private long userId;
  private long projectId;
  private int naechsteKartennummer = 1;

  @BeforeEach
  void seed() {
    userId =
        insert(
            "INSERT INTO app_user (email, display_name) "
                + "VALUES ('a@example.com', 'A') RETURNING id");
    projectId = neuesProjekt("P");
    cardId = neueKarte(projectId);
  }

  private long neuesProjekt(String name) {
    return insert(
        "INSERT INTO project (name, owner_user_id) VALUES ('"
            + name
            + "', "
            + userId
            + ") RETURNING id");
  }

  private long neueKarte(long projekt) {
    int nummer = naechsteKartennummer;
    naechsteKartennummer = nummer + 1;
    long boardId =
        insert("INSERT INTO board (project_id, name) VALUES (" + projekt + ", 'B') RETURNING id");
    long columnId =
        insert(
            "INSERT INTO board_column (board_id, name, position) VALUES ("
                + boardId
                + ", 'Ready', 0) RETURNING id");
    return insert(
        "INSERT INTO card (board_id, column_id, number, title, position_in_column) "
            + "VALUES ("
            + boardId
            + ", "
            + columnId
            + ", "
            + nummer
            + ", 'A', 0) RETURNING id");
  }

  private long insert(String sql) {
    Long id = jdbc.queryForObject(sql, Long.class);
    return id == null ? 0L : id;
  }

  private Comment save(String body, Instant createdAt) {
    return comments.save(
        new Comment(null, cardId, userId, "A", body, createdAt, createdAt, null, null, null, null));
  }

  @Test
  void findByCardIdReturnsChronologicalOrder() {
    save("zuerst", T1);
    save("danach", T2);

    assertThat(comments.findByCardId(cardId))
        .extracting(Comment::body)
        .containsExactly("zuerst", "danach");
  }

  @Test
  void findByCardIdBreaksTiesById_whenTimestampsAreIdentical() {
    // Given: zwei Kommentare mit identischem Zeitstempel (Batch-Import in einer Transaktion,
    // gemockte Clock). Die Zeile mit der kleineren ID liegt physisch hinter der größeren — genau
    // die Lage, die in der Praxis nach UPDATE/VACUUM oder unter einem anderen Ausführungsplan
    // entsteht. Ohne Tie-Break sortiert Postgres bei gleichem Schlüssel nur die Scan-Reihenfolge
    // durch und liefert dann die größere ID zuerst.
    insertComment(9002L, "zweiter", T1);
    insertComment(9001L, "erster", T1);

    // Then: die ID entscheidet, nicht die physische Zeilenlage.
    assertThat(comments.findByCardId(cardId))
        .extracting(Comment::body)
        .containsExactly("erster", "zweiter");
  }

  @Test
  void laufKommentareFiltertNachLaufkennungNichtNachErstellzeitpunkt() {
    // Issue #1755, Plan #1752 E5: Der Laufstand wird je Run ersetzt und behält sein altes
    // created_at; er zählt über die Laufkennung des letzten Schreibers.
    Instant von = T2;
    Instant alterLauf = T1.minusSeconds(60);
    Instant neuerLauf = T2.plusSeconds(60);
    Comment laufstand =
        comments.save(
            new Comment(
                null, cardId, userId, "A", "## Laufstand", T1, T1, alterLauf, null, null, null));
    comments.save(laufstand.withBody("## Laufstand neu", neuerLauf, null, neuerLauf, false));
    comments.save(
        new Comment(
            null, cardId, userId, "A", "spaet, alter Lauf", T2, T2, alterLauf, null, null, null));
    comments.save(
        new Comment(null, cardId, userId, "A", "ohne Kennung", T2, T2, null, null, null, null));
    comments.save(new Comment(null, cardId, userId, "A", "auf von", T1, T1, von, null, null, null));

    assertThat(comments.findLaufKommentare(List.of(cardId), von))
        .containsExactly(new LaufKommentar(cardId, von), new LaufKommentar(cardId, neuerLauf));
  }

  @Test
  void laufKommentareNurDerGefragtenKarten() {
    comments.save(new Comment(null, cardId, userId, "A", "Lauf", T2, T2, T2, null, null, null));

    assertThat(comments.findLaufKommentare(List.of(cardId + 1), T1)).isEmpty();
    assertThat(comments.findLaufKommentare(List.of(), T1)).isEmpty();
  }

  /** Legt einen Kommentar mit fest vorgegebener ID an — die Sequenz vergibt nur aufsteigend. */
  private void insertComment(long id, String body, Instant createdAt) {
    jdbc.update(
        "INSERT INTO comment (id, card_id, author_user_id, author_name, body, created_at, "
            + "updated_at) VALUES (?, ?, ?, 'A', ?, ?, ?)",
        id,
        cardId,
        userId,
        body,
        Timestamp.from(createdAt),
        Timestamp.from(createdAt));
  }

  @Test
  void laufkennungUebersteht_denRundwegDerSpalteRunStartedAt() {
    // Issue #1428: die Laufkennung des letzten Schreibers liegt in comment.run_started_at.
    Instant lauf = Instant.parse("2026-10-05T08:58:22.123Z");
    Comment gespeichert =
        comments.save(
            new Comment(null, cardId, userId, "A", "## Laufstand", T1, T1, lauf, null, null, null));

    assertThat(gespeichert.laufStart()).isEqualTo(lauf);
    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::laufStart)
        .isEqualTo(lauf);
    assertThat(
            jdbc.queryForObject(
                "SELECT run_started_at FROM comment WHERE id = ?",
                Timestamp.class,
                gespeichert.requireId()))
        .isEqualTo(Timestamp.from(lauf));
  }

  @Test
  void ohneLaufkennungBleibtDieSpalteRunStartedAtLeer() {
    Comment gespeichert = save("ohne Kennung", T1);

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::laufStart)
        .isNull();
  }

  @Test
  void herkunftUebersteht_denRundwegDerSpaltenOriginTokenNameAgent() {
    // Issue #1620: die Herkunft liegt in comment.origin, token_name und agent (V52).
    Comment gespeichert =
        comments.save(
            new Comment(
                null, cardId, userId, "A", "per Token", T1, T1, null, "TOKEN", "kit", "opus"));

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::origin, Comment::tokenName, Comment::agent)
        .containsExactly("TOKEN", "kit", "opus");
    assertThat(
            jdbc.queryForObject(
                "SELECT origin || '/' || token_name || '/' || agent FROM comment WHERE id = ?",
                String.class,
                gespeichert.requireId()))
        .isEqualTo("TOKEN/kit/opus");
  }

  @Test
  void ohneHerkunftBleibenDieSpaltenLeer() {
    // A6: ein Kommentar ohne Stempel trägt keine Herkunft — unbekannt, nicht geraten.
    Comment gespeichert = save("ohne Herkunft", T1);

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::origin, Comment::tokenName, Comment::agent)
        .containsOnlyNulls();
  }

  @Test
  void pruefregelWeistUnbekannteHerkunftAb() {
    // chk_comment_origin: nur SESSION, TOKEN oder NULL.
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO comment (card_id, author_user_id, author_name, body, created_at, "
                        + "updated_at, origin) VALUES (?, ?, 'A', 'x', ?, ?, 'UPLOAD')",
                    cardId,
                    userId,
                    Timestamp.from(T1),
                    Timestamp.from(T1)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("chk_comment_origin");
  }

  @Test
  void zugangsartUndKiUeberstehen_denRundwegDerSpaltenZugangArtUndVonKi() {
    // Issue #2208, Plan #2206 E6: V78 legt beide Spalten an.
    Comment gespeichert =
        comments.save(
            new Comment(
                null,
                cardId,
                userId,
                "RZ",
                "## Gespräch",
                T1,
                T1,
                null,
                "TOKEN",
                "anbieter",
                null,
                null,
                null,
                null,
                "STANDARD",
                true));

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::zugangArt, Comment::vonKi)
        .containsExactly("STANDARD", true);
    assertThat(
            jdbc.queryForObject(
                "SELECT zugang_art || '/' || von_ki FROM comment WHERE id = ?",
                String.class,
                gespeichert.requireId()))
        .isEqualTo("STANDARD/true");
  }

  @Test
  void ohneZugangBleibtDieZugangsartLeerUndVonKiFalsch() {
    // Altzeilen und Kommentare der Sitzung: leer bzw. false (Default der Spalte).
    jdbc.update(
        "INSERT INTO comment (card_id, author_user_id, author_name, body, created_at, updated_at)"
            + " VALUES (?, ?, 'A', 'alt', ?, ?)",
        cardId,
        userId,
        Timestamp.from(T1),
        Timestamp.from(T1));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM comment WHERE body = 'alt' AND zugang_art IS NULL"
                    + " AND von_ki = false",
                Integer.class))
        .isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void verfasserBerechtigtUebersteht_denRundwegDerSpalte(boolean berechtigt) {
    // Issue #2487: V90 legt die Spalte an.
    Comment gespeichert =
        comments.save(
            save("## Antwort", T1).withBody("## Antwort", null, "SESSION", T2, berechtigt));

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::verfasserBerechtigt)
        .isEqualTo(berechtigt);
    assertThat(
            jdbc.queryForObject(
                "SELECT verfasser_berechtigt FROM comment WHERE id = ?",
                Boolean.class,
                gespeichert.requireId()))
        .isEqualTo(berechtigt);
  }

  @Test
  void ohneAngabeIstDerVerfasserNichtBerechtigt() {
    // Issue #2487: Altzeilen tragen den Default der Spalte.
    long id =
        insert(
            "INSERT INTO comment (card_id, author_name, body) VALUES ("
                + cardId
                + ", 'A', 'alt') RETURNING id");

    assertThat(comments.findById(id))
        .get()
        .extracting(Comment::verfasserBerechtigt)
        .isEqualTo(false);
  }

  @Test
  void pruefregelWeistUnbekannteZugangsartAb() {
    // chk_comment_zugang_art: nur STANDARD, APP oder NULL.
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO comment (card_id, author_user_id, author_name, body, created_at, "
                        + "updated_at, zugang_art) VALUES (?, ?, 'A', 'x', ?, ?, 'KI')",
                    cardId,
                    userId,
                    Timestamp.from(T1),
                    Timestamp.from(T1)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("chk_comment_zugang_art");
  }

  @Test
  void handMarkeUebersteht_denRundwegDerNeuenSpalten() {
    // Issue #2109, Plan #2108 E4: V71 legt beide Spalten an.
    Comment gespeichert =
        comments.save(
            kitKommentar(cardId, "## Veröffentlichung\nText", T1)
                .withBody("x", null, "SESSION", T2, false));

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::vonHandGeaendertAm, Comment::vonHandKopfzeile)
        .containsExactly(T2, "## Veröffentlichung");
    assertThat(
            jdbc.queryForObject(
                "SELECT von_hand_geaendert_am FROM comment WHERE id = ?",
                Timestamp.class,
                gespeichert.requireId()))
        .isEqualTo(Timestamp.from(T2));
  }

  @Test
  void bearbeitenSetztDenAenderungszeitpunkt_aufDenAugenblickDerAenderung() {
    // Issue #2262: Die Auswertung der Rückfragen bindet eine Antwort an die Fassung zu ihrer Zeit
    // und liest dafür updated_at — der Trigger aus V1 setzt ihn bei jeder Änderung neu, auch wenn
    // das Domänenobjekt den alten Zeitpunkt weiterreicht.
    Comment angelegt = comments.save(kitKommentar(cardId, "## Rückfrage\nalt", T1));

    comments.save(angelegt.withBody("## Rückfrage\nneu", null, "TOKEN", T2, false));

    assertThat(comments.findById(angelegt.requireId()))
        .get()
        .satisfies(
            c -> {
              assertThat(c.createdAt()).isEqualTo(T1);
              assertThat(c.updatedAt()).isAfter(T2);
            });
  }

  @Test
  void ohneMarkeBleibenDieNeuenSpaltenLeer() {
    Comment gespeichert = comments.save(kitKommentar(cardId, "## Kopf", T1));

    assertThat(comments.findById(gespeichert.requireId()))
        .get()
        .extracting(Comment::vonHandGeaendertAm, Comment::vonHandKopfzeile)
        .containsOnlyNulls();
  }

  @Test
  void kettenKommentareLiefertMehrereKartenMitHerkunftUndMarkeChronologisch() {
    long zweiteKarte = neueKarte(projectId);
    long fremdeKarte = neueKarte(neuesProjekt("Q"));
    comments.save(kitKommentar(zweiteKarte, "## Spaet", T2));
    comments.save(
        kitKommentar(cardId, "## Frueh", T1).withBody("Hand", null, "SESSION", T2, false));
    comments.save(kitKommentar(fremdeKarte, "## Andere Karte", T1));

    assertThat(service.kettenKommentare(userId, projectId, List.of(cardId, zweiteKarte)))
        .extracting(
            CommentService.KettenKommentarView::cardId,
            CommentService.KettenKommentarView::body,
            CommentService.KettenKommentarView::origin,
            CommentService.KettenKommentarView::vonHandGeaendertAm,
            CommentService.KettenKommentarView::vonHandKopfzeile)
        .containsExactly(
            tuple(cardId, "Hand", "TOKEN", T2, "## Frueh"),
            tuple(zweiteKarte, "## Spaet", "TOKEN", null, null));
  }

  @Test
  void kettenKommentareOhneKartenIstLeer() {
    assertThat(service.kettenKommentare(userId, projectId, List.of())).isEmpty();
  }

  @Test
  void kitKommentarAbfrageBleibtAufDasProjektBeschraenkt() {
    long fremdesProjekt = neuesProjekt("Q");
    comments.save(kitKommentar(neueKarte(fremdesProjekt), "## Kartenprüfung\nrot", T1));

    assertThat(service.projektTraegtKitKommentar(fremdesProjekt, KIT_ANFAENGE)).isTrue();
    assertThat(service.projektTraegtKitKommentar(projectId, KIT_ANFAENGE)).isFalse();
  }

  @Test
  void kitKommentarAbfrageVerlangtHerkunftToken() {
    comments.save(
        new Comment(
            null, cardId, userId, "A", "## Kartenprüfung", T1, T1, null, "SESSION", null, null));
    comments.save(
        new Comment(null, cardId, userId, "A", "## Kartenprüfung", T1, T1, null, null, null, null));

    assertThat(service.projektTraegtKitKommentar(projectId, KIT_ANFAENGE)).isFalse();
  }

  @Test
  void kitKommentarAbfrageErkenntJedenFestenAnfangAufDerErstenNichtleerenZeile() {
    comments.save(kitKommentar(cardId, "\n  \n## Plan-Review, Runde 2\nText", T1));

    assertThat(service.projektTraegtKitKommentar(projectId, KIT_ANFAENGE)).isTrue();
  }

  @Test
  void kitKommentarAbfrageIgnoriertDenAnfangInSpaeterenZeilen() {
    comments.save(kitKommentar(cardId, "Vorwort\n## Kartenprüfung", T1));

    assertThat(service.projektTraegtKitKommentar(projectId, KIT_ANFAENGE)).isFalse();
  }

  @Test
  void kitKommentarAbfrageNimmtDieAnfaengeWoertlich() {
    comments.save(kitKommentar(cardId, "## Kartenprüfung", T1));

    assertThat(service.projektTraegtKitKommentar(projectId, List.of("## Karten%"))).isFalse();
  }

  @Test
  void kitKommentarAbfrageOhneAnfaengeIstFalsch() {
    comments.save(kitKommentar(cardId, "## Kartenprüfung", T1));

    assertThat(service.projektTraegtKitKommentar(projectId, List.of())).isFalse();
  }

  private Comment kitKommentar(long karte, String body, Instant zeit) {
    return new Comment(null, karte, userId, "A", body, zeit, zeit, null, "TOKEN", "kit", "opus");
  }

  @Test
  void findByCardIdReturnsEmptyForUnknownCard() {
    assertThat(comments.findByCardId(cardId + 999)).isEmpty();
  }
}
