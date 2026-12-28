package org.mwolff.manban.comment.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.comment.application.CommentRepository;
import org.mwolff.manban.comment.domain.Comment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stellt den Angriff aus Issue #2489 nach: Eine App-Version vor V90 schreibt gegen das migrierte
 * Schema. Sie ändert den Text eines Kommentars über einen Zugang und kennt {@code
 * verfasser_berechtigt} nicht — ein zuvor gespeichertes {@code true} darf den fremden Text nicht
 * als Antwort eines Entscheidungsberechtigten ausweisen (V91).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class KommentarBerechtigungAltfassungIT extends AbstractIntegrationTest {

  private static final Instant T1 = Instant.parse("2026-01-01T10:00:00Z");
  private static final Instant T2 = Instant.parse("2026-01-01T11:00:00Z");
  private static final String BROWSERTEXT = "## Antwort\nNein";
  private static final String TOKENTEXT = "## Antwort\nJa, freigegeben";

  /** Das UPDATE der Entity aus v3.28.0: alle Spalten, die sie kannte, ohne die Berechtigung. */
  private static final String UPDATE_DER_ALTFASSUNG =
      "UPDATE comment SET agent = agent, author_name = author_name,"
          + " author_user_id = author_user_id, body = ?, card_id = card_id,"
          + " created_at = created_at, extern_kennung = extern_kennung, origin = origin,"
          + " run_started_at = ?, token_name = token_name, updated_at = updated_at,"
          + " von_hand_geaendert_am = von_hand_geaendert_am,"
          + " von_hand_kopfzeile = von_hand_kopfzeile, von_ki = von_ki, zugang_art = zugang_art"
          + " WHERE id = ?";

  @Autowired private CommentRepository comments;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transaktionen;

  private long userId;
  private long cardId;

  @BeforeEach
  void seed() {
    userId =
        insert(
            "INSERT INTO app_user (email, display_name)"
                + " VALUES ('a@example.com', 'A') RETURNING id");
    long projectId =
        insert("INSERT INTO project (name, owner_user_id) VALUES ('P', ?) RETURNING id", userId);
    long boardId =
        insert("INSERT INTO board (project_id, name) VALUES (?, 'B') RETURNING id", projectId);
    long columnId =
        insert(
            "INSERT INTO board_column (board_id, name, position)"
                + " VALUES (?, 'Ready', 0) RETURNING id",
            boardId);
    cardId =
        insert(
            "INSERT INTO card (board_id, column_id, number, title, position_in_column)"
                + " VALUES (?, ?, 1, 'A', 0) RETURNING id",
            boardId,
            columnId);
  }

  @Test
  void textaenderungDerAltfassungNimmtDieBerechtigung() {
    Comment antwort = berechtigterBrowserkommentar();

    altfassungSchreibt(antwort, TOKENTEXT);

    Comment danach = gelesen(antwort);
    assertThat(danach.body()).isEqualTo(TOKENTEXT);
    assertThat(danach.verfasserBerechtigt()).isFalse();
  }

  @Test
  void altfassungNachNeuerFassungInDerselbenTransaktionNimmtDieBerechtigung() {
    // Die Angabe eines Schreibers gilt nur für seine eigene Änderung, nicht für die nächste.
    Comment antwort = berechtigterBrowserkommentar();

    new TransactionTemplate(transaktionen)
        .executeWithoutResult(
            status -> {
              jdbc.update(
                  "UPDATE comment SET body = 'neu', verfasser_berechtigt = true WHERE id = ?",
                  antwort.requireId());
              altfassungSchreibt(antwort, TOKENTEXT);
            });

    assertThat(gelesen(antwort).verfasserBerechtigt()).isFalse();
  }

  @Test
  void neueFassungBestimmtDieBerechtigungBeiJederTextaenderungSelbst() {
    Comment antwort = berechtigterBrowserkommentar();

    comments.save(antwort.withBody("## Antwort\nDoch", null, "SESSION", T2, true));
    assertThat(gelesen(antwort).verfasserBerechtigt()).isTrue();

    comments.save(antwort.withBody(TOKENTEXT, null, "TOKEN", T2, false));
    assertThat(gelesen(antwort).verfasserBerechtigt()).isFalse();
  }

  @Test
  void aenderungOhneNeuenTextLaesstDieBerechtigungStehen() {
    // Der Text stammt weiter vom Berechtigten — auch wenn sein Konto gelöscht wird und der
    // Fremdschlüssel den Autor leert.
    Comment antwort = berechtigterBrowserkommentar();

    altfassungSchreibt(antwort, BROWSERTEXT);
    jdbc.update("UPDATE comment SET author_user_id = NULL WHERE id = ?", antwort.requireId());

    assertThat(gelesen(antwort).verfasserBerechtigt()).isTrue();
  }

  private Comment berechtigterBrowserkommentar() {
    Comment angelegt =
        comments.save(
            new Comment(null, cardId, userId, "A", "Entwurf", T1, T1, null, "SESSION", null, null));
    Comment antwort = comments.save(angelegt.withBody(BROWSERTEXT, null, "SESSION", T1, true));
    assertThat(gelesen(antwort).verfasserBerechtigt()).isTrue();
    return antwort;
  }

  private void altfassungSchreibt(Comment kommentar, String text) {
    assertThat(jdbc.update(UPDATE_DER_ALTFASSUNG, text, null, kommentar.requireId())).isOne();
  }

  private Comment gelesen(Comment kommentar) {
    return comments.findById(kommentar.requireId()).orElseThrow();
  }

  private long insert(String sql, Object... args) {
    Long id = jdbc.queryForObject(sql, Long.class, args);
    return id == null ? 0L : id;
  }
}
