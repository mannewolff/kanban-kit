package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Den Veröffentlichungsauftrag anlegen und lesen (Issue #2319, Plan #2310 E8, E9, E10, E12, E14,
 * E19; Verträge V2 und V3; fachlich #2306 Kriterien 7, 9 und 12), seinen Stand melden (Issue #2320,
 * E10, E11; Vertrag V5; Kriterien 10 bis 12) und die Einträge je Board und mobil lesen (E12, E13,
 * E14).
 */
// PMD.TooManyMethods, PMD.GodClass: Je Akzeptanzfall des Vertrags eine @Test-Methode und dazu die
// kleinen Aufruf-Helfer. Die Breite misst den Umfang der Verträge V2, V3 und V5 und der beiden
// Listen; das Akzeptanzkriterium von #2320 verlangt die Fälle in dieser Klasse.
@SuppressWarnings({"PMD.TooManyMethods", "PMD.GodClass"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class PublishOrderIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String PFAD = "/api/kanban/publish-orders";
  private static final String MOBIL_PFAD = "/api/mobil/publish-orders";
  private static final String PLAINTEXT = "plaintext";
  private static final String REQUESTED_ON = "requestedOn";
  private static final String MERGE_PRODUCTION = "mergeProduction";
  private static final String EXPIRES_AT = "expiresAt";
  private static final String REQUESTED_AT = "requestedAt";
  private static final String RUN_ID = "runId";
  private static final String COMMIT = "commit";
  private static final String CONFIRMATION = "confirmation";
  private static final String ELIGIBLE = "eligible";
  private static final String STATE = "state";
  private static final String REASON = "reason";
  private static final String TEXT = "text";
  private static final String CONFIRMED = "confirmed";
  private static final String EXPIRED = "expired";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private JdbcTemplate jdbc;

  /** Ein Projekt mit zwei Boards, Owner, Viewer und Kunde und den Zugängen des Owners. */
  private record Welt(
      long projekt,
      long board,
      long zweitesBoard,
      Cookie owner,
      long ownerId,
      Cookie kunde,
      long kundeId,
      Cookie viewer,
      long viewerId,
      String kit,
      String gewoehnlich,
      String app) {}

  // --- Akzeptanzkriterium ----------------------------------------------------

  @Test
  @DisplayName("Szenario: Ein angelegter Auftrag lässt sich nicht ändern")
  void einAngelegterAuftragLaesstSichNichtAendern() throws Exception {
    // Angenommen das Kit hat einen Auftrag ohne den Zusatz für den Produktionszweig angelegt
    Welt welt = welt("unveraenderlich");
    anlegen(welt.kit(), auftrag("lauf-1")).andExpect(status().isCreated());

    // Wenn das Kit denselben Lauf noch einmal mit dem Zusatz anlegt
    ObjectNode mitZusatz = auftrag("lauf-1").put(MERGE_PRODUCTION, true);
    int code = antwortcode(anlage(welt.kit(), mitZusatz));

    // Dann lehnt das Board das Anlegen ab
    assertThat(code).isEqualTo(409);
    // Und der Eintrag bleibt, wie er angelegt wurde
    JsonNode eintrag = lesen(welt.kit(), "lauf-1");
    assertThat(eintrag.get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(eintrag.get("state").asText()).isEqualTo("open");
  }

  // --- V2: Anlegen -----------------------------------------------------------

  @Test
  @DisplayName("Gleiches zweites Anlegen liefert 201 mit derselben id als Zeichenkette")
  void gleichesZweitesAnlegenLiefertDieselbeId() throws Exception {
    Welt welt = welt("zweimal");

    JsonNode erstes =
        antwort(anlegen(welt.kit(), auftrag("lauf-2")).andExpect(status().isCreated()));
    JsonNode zweites =
        antwort(anlegen(welt.kit(), auftrag("lauf-2")).andExpect(status().isCreated()));

    assertThat(erstes.get("id").isTextual()).isTrue();
    assertThat(erstes.get("id").asText()).matches("[0-9]+");
    assertThat(zweites.get("id").asText()).isEqualTo(erstes.get("id").asText());
    assertThat(lesen(welt.kit(), "lauf-2").get("id").isTextual()).isTrue();
    assertThat(lesen(welt.kit(), "lauf-2").get("id").asText()).isEqualTo(erstes.get("id").asText());
  }

  @Test
  @DisplayName("Jede abweichende Angabe beim zweiten Anlegen wird mit 409 abgelehnt")
  void jedeAbweichendeAngabeWirdAbgelehnt() throws Exception {
    Welt welt = welt("abweichend");
    anlegen(welt.kit(), auftrag("lauf-3")).andExpect(status().isCreated());

    for (ObjectNode abweichend :
        List.of(
            auftrag("lauf-3").put(COMMIT, "anderer"),
            auftrag("lauf-3").put(REQUESTED_ON, "anderer-rechner"),
            auftrag("lauf-3").put(REQUESTED_AT, "2026-12-11T10:00:00.000Z"),
            auftrag("lauf-3").put(EXPIRES_AT, "2026-12-11T11:00:00+00:00"))) {
      assertThat(antwortcode(anlage(welt.kit(), abweichend))).isEqualTo(409);
    }
    assertThat(lesen(welt.kit(), "lauf-3").get(COMMIT).asText()).isEqualTo("3f2c1a9e");
  }

  @Test
  @DisplayName("Die Angaben kommen wörtlich zurück, Zeiten ohne Umrechnung")
  void dieAngabenKommenWoertlichZurueck() throws Exception {
    Welt welt = welt("woertlich");
    ObjectNode angaben =
        auftrag("2026-12-11T20-30-00Z-rechner")
            .put(COMMIT, "AbC123def")
            .put(REQUESTED_ON, "Rechner von Müller ")
            .put(REQUESTED_AT, "2026-12-11T21:30:00+01:00")
            .put(EXPIRES_AT, "2026-12-11T20:45:00.500Z");
    anlegen(welt.kit(), angaben).andExpect(status().isCreated());

    JsonNode eintrag = lesen(welt.kit(), "2026-12-11T20-30-00Z-rechner");

    assertThat(eintrag.get(RUN_ID).asText()).isEqualTo("2026-12-11T20-30-00Z-rechner");
    assertThat(eintrag.get(COMMIT).asText()).isEqualTo("AbC123def");
    assertThat(eintrag.get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(eintrag.get(REQUESTED_ON).asText()).isEqualTo("Rechner von Müller ");
    assertThat(eintrag.get(REQUESTED_AT).asText()).isEqualTo("2026-12-11T21:30:00+01:00");
    assertThat(eintrag.get(EXPIRES_AT).asText()).isEqualTo("2026-12-11T20:45:00.500Z");
    assertThat(eintrag.get("state").asText()).isEqualTo("open");
    assertThat(eintrag.get(CONFIRMATION).isNull()).isTrue();
  }

  @Test
  @DisplayName("Jede Grenze aus E9 wird mit 400 abgewiesen, nichts wird gespeichert")
  void jedeGrenzeWirdAbgewiesen() throws Exception {
    Welt welt = welt("grenzen");
    String lang = "a".repeat(101);

    List<ObjectNode> ungueltig =
        List.of(
            auftrag(lang),
            auftrag("lauf/1"),
            auftrag("lauf\\1"),
            auftrag("lauf;1"),
            auftrag("lauf 1"),
            auftrag("lauf\t1"),
            auftrag(""),
            auftrag("lauf-g").put(COMMIT, lang),
            auftrag("lauf-g").put(REQUESTED_ON, "r".repeat(201)),
            auftrag("lauf-g").put(EXPIRES_AT, "2026-12-11T11:00:00"),
            auftrag("lauf-g").put(EXPIRES_AT, "morgen"),
            auftrag("lauf-g").put(REQUESTED_AT, "2026-12-11T10:00:00"),
            auftrag("lauf-g").put(REQUESTED_AT, "2026-12-11"),
            auftrag("lauf-g").putNull(MERGE_PRODUCTION),
            auftrag("lauf-g").putNull(COMMIT));
    for (ObjectNode angaben : ungueltig) {
      assertThat(antwortcode(anlage(welt.kit(), angaben))).as(angaben.toString()).isEqualTo(400);
    }
    assertThat(anzahlAuftraege(welt.board())).isZero();
  }

  @Test
  @DisplayName("Die Grenzen selbst werden angenommen")
  void dieGrenzenSelbstWerdenAngenommen() throws Exception {
    Welt welt = welt("grenzwerte");

    anlegen(
            welt.kit(),
            auftrag("l".repeat(100))
                .put(COMMIT, "c".repeat(100))
                .put(REQUESTED_ON, "r".repeat(200)))
        .andExpect(status().isCreated());
  }

  @Test
  @DisplayName("Ein expiresAt in der Vergangenheit wird angenommen")
  void einVerfallInDerVergangenheitWirdAngenommen() throws Exception {
    Welt welt = welt("vergangen");

    anlegen(welt.kit(), auftrag("lauf-alt").put(EXPIRES_AT, "2020-01-01T00:00:00Z"))
        .andExpect(status().isCreated());

    assertThat(lesen(welt.kit(), "lauf-alt").get(EXPIRES_AT).asText())
        .isEqualTo("2020-01-01T00:00:00Z");
  }

  @Test
  @DisplayName("Dieselbe runId ist an zwei Boards möglich")
  void dieselbeRunIdAnZweiBoards() throws Exception {
    Welt welt = welt("zwei-boards");
    String zweiterKit = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());

    String erste =
        antwort(anlegen(welt.kit(), auftrag("lauf-x")).andExpect(status().isCreated()))
            .get("id")
            .asText();
    String zweite =
        antwort(
                anlegen(zweiterKit, auftrag("lauf-x").put(MERGE_PRODUCTION, true))
                    .andExpect(status().isCreated()))
            .get("id")
            .asText();

    assertThat(zweite).isNotEqualTo(erste);
    assertThat(lesen(welt.kit(), "lauf-x").get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(lesen(zweiterKit, "lauf-x").get(MERGE_PRODUCTION).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Kit-Zugang und gewöhnlicher Zugang legen an; Art und Name werden festgehalten")
  void kitUndGewoehnlicherZugangLegenAn() throws Exception {
    Welt welt = welt("anleger");

    anlegen(welt.kit(), auftrag("lauf-kit")).andExpect(status().isCreated());
    anlegen(welt.gewoehnlich(), auftrag("lauf-std")).andExpect(status().isCreated());

    assertThat(anleger(welt.board(), "lauf-kit")).containsExactly("KIT", "Rechner");
    assertThat(anleger(welt.board(), "lauf-std")).containsExactly("STANDARD", "CI");
    assertThat(lesen(welt.gewoehnlich(), "lauf-kit").get(RUN_ID).asText()).isEqualTo("lauf-kit");
  }

  @Test
  @DisplayName("Der Zugang der Desktop-App liest, legt aber nicht an (403)")
  void dieDesktopAppLiestUndLegtNichtAn() throws Exception {
    Welt welt = welt("app");
    anlegen(welt.kit(), auftrag("lauf-app")).andExpect(status().isCreated());

    assertThat(antwortcode(anlage(welt.app(), auftrag("lauf-neu")))).isEqualTo(403);
    assertThat(lesen(welt.app(), "lauf-app").get(REQUESTED_ON).asText()).isEqualTo("rechner-1");
    assertThat(anzahlAuftraege(welt.board())).isEqualTo(1);
  }

  @Test
  @DisplayName("Ein Eintrag an einem fremden Board ist nicht zu sehen (404)")
  void einFremdesBoardLiefert404() throws Exception {
    Welt welt = welt("fremd");
    Welt fremd = welt("fremd-anderes");
    anlegen(fremd.kit(), auftrag("lauf-fremd")).andExpect(status().isCreated());

    for (String zugang : List.of(welt.kit(), welt.gewoehnlich(), welt.app())) {
      mvc.perform(get(PFAD + "/lauf-fremd").header(TOKEN_HEADER, zugang))
          .andExpect(status().isNotFound());
    }
    mvc.perform(get(PFAD + "/gibt-es-nicht").header(TOKEN_HEADER, welt.kit()))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("Ein Zugang ohne Bindung an ein Board legt nicht an und liest nicht (409)")
  void einUngebundenerZugangWirdAbgewiesen() throws Exception {
    Welt welt = welt("ungebunden");
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");

    assertThat(antwortcode(anlage(ungebunden, auftrag("lauf-u")))).isEqualTo(409);
    mvc.perform(get(PFAD + "/lauf-u").header(TOKEN_HEADER, ungebunden))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName("Mit einer Anmeldung im Browser sind beide Aufrufe gesperrt (403)")
  void mitAnmeldungGesperrt() throws Exception {
    Welt welt = welt("sitzung");

    mvc.perform(post(PFAD).cookie(welt.owner()).contentType(JSON).content(auftrag("s").toString()))
        .andExpect(status().isForbidden());
    mvc.perform(get(PFAD + "/s").cookie(welt.owner())).andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Gleichzeitiges gleiches Anlegen liefert beiden dieselbe id")
  void gleichzeitigesAnlegen() throws Exception {
    Welt welt = welt("gleichzeitig");
    String rumpf = auftrag("lauf-g").toString();
    Callable<String> anlegen =
        () ->
            json.readTree(
                    mvc.perform(
                            post(PFAD)
                                .header(TOKEN_HEADER, welt.kit())
                                .contentType(JSON)
                                .content(rumpf))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("id")
                .asText();

    List<String> ids;
    try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
      List<Future<String>> laeufe = pool.invokeAll(List.of(anlegen, anlegen, anlegen, anlegen));
      // invokeAll wartet alle ab; resultNow wirft, wenn ein Anlegen gescheitert ist.
      ids = laeufe.stream().map(Future::resultNow).toList();
    }

    assertThat(ids).hasSize(4).containsOnly(ids.getFirst());
    assertThat(anzahlAuftraege(welt.board())).isEqualTo(1);
  }

  // --- V3: Lesen -------------------------------------------------------------

  @Test
  @DisplayName("Ein Kunde liest requestedOn leer, mit gewöhnlichem Zugang und mit der Desktop-App")
  void einKundeLiestDenRechnerNicht() throws Exception {
    Welt welt = welt("kunde");
    anlegen(welt.kit(), auftrag("lauf-k")).andExpect(status().isCreated());
    String gewoehnlich =
        token(
            welt.kunde(),
            "/api/access-tokens",
            "{\"name\":\"Kunde\",\"projectId\":%d,\"boardId\":%d}"
                .formatted(welt.projekt(), welt.board()));
    String app = appZugang(welt.kunde(), welt.projekt(), welt.board());

    for (String zugang : List.of(gewoehnlich, app)) {
      JsonNode eintrag = lesen(zugang, "lauf-k");
      assertThat(eintrag.get(REQUESTED_ON).isTextual()).isTrue();
      assertThat(eintrag.get(REQUESTED_ON).asText()).isEmpty();
      assertThat(eintrag.get(COMMIT).asText()).isEqualTo("3f2c1a9e");
    }
    assertThat(lesen(welt.gewoehnlich(), "lauf-k").get(REQUESTED_ON).asText())
        .isEqualTo("rechner-1");
  }

  @Test
  @DisplayName("Die Bestätigung nennt Person, Zeit in UTC, Weg und ob sie jetzt zählt")
  void dieBestaetigungNenntPersonZeitWegUndBerechtigung() throws Exception {
    // Given: ein bestätigter Auftrag; die bestätigende Person steht auf der Liste.
    Welt welt = welt("bestaetigt");
    anlegen(welt.kit(), auftrag("lauf-b")).andExpect(status().isCreated());
    aufListe(welt.projekt(), welt.ownerId());
    bestaetigen(welt.board(), "lauf-b", welt.ownerId(), "SESSION");

    // When
    JsonNode eintrag = lesen(welt.kit(), "lauf-b");

    // Then
    assertThat(eintrag.get("state").asText()).isEqualTo("confirmed");
    JsonNode bestaetigung = eintrag.get(CONFIRMATION);
    assertThat(bestaetigung.get("userId").isNumber()).isTrue();
    assertThat(bestaetigung.get("userId").asLong()).isEqualTo(welt.ownerId());
    assertThat(bestaetigung.get("name").asText()).isNotBlank();
    assertThat(bestaetigung.get("at").asText()).isEqualTo("2026-12-11T19:30:00Z");
    assertThat(bestaetigung.get("access").asText()).isEqualTo("SESSION");
    assertThat(bestaetigung.get(ELIGIBLE).asBoolean()).isTrue();
    assertThat(eintrag.get("approversDefined").asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Wer nicht auf der Liste steht, gesperrt ist oder Viewer wurde, zählt nicht")
  void eligibleWirdBeimLesenBerechnet() throws Exception {
    Welt welt = welt("berechnet");
    anlegen(welt.kit(), auftrag("lauf-e")).andExpect(status().isCreated());
    aufListe(welt.projekt(), welt.kundeId());
    bestaetigen(welt.board(), "lauf-e", welt.ownerId(), "APP");

    // Nicht auf der Liste
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isFalse();
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get("access").asText())
        .isEqualTo("APP");

    // Auf der Liste: zählt
    aufListe(welt.projekt(), welt.ownerId());
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isTrue();

    // Gesperrt: zählt nicht
    jdbc.update("UPDATE app_user SET disabled_at = now() WHERE id = ?", welt.ownerId());
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isFalse();
    jdbc.update("UPDATE app_user SET disabled_at = NULL WHERE id = ?", welt.ownerId());

    // Rolle Viewer (an der Liste vorbei gesetzt): zählt nicht
    bestaetigen(welt.board(), "lauf-e", welt.kundeId(), "SESSION");
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isTrue();
    jdbc.update(
        "UPDATE project_membership SET role = 'VIEWER' WHERE project_id = ? AND user_id = ?",
        welt.projekt(),
        welt.kundeId());
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isFalse();
  }

  // --- V5: Melden ------------------------------------------------------------

  @Test
  @DisplayName("open mit Grund nimmt die Bestätigung und setzt den Eintrag auf offen (E11)")
  void offenMitGrundNimmtDieBestaetigung() throws Exception {
    Welt welt = welt("melden-offen-grund");
    String id = anlegenId(welt.kit(), "lauf-m1");
    bestaetigen(welt.board(), "lauf-m1", welt.ownerId(), "SESSION");

    leer(melden(welt.kit(), id, meldung("open", "confirmation-mismatch", "Neu bestätigen")));

    JsonNode eintrag = lesen(welt.kit(), "lauf-m1");
    assertThat(eintrag.get(STATE).asText()).isEqualTo("open");
    assertThat(eintrag.get(CONFIRMATION).isNull()).isTrue();
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-m1");
    assertThat(amBoard.get(REASON).asText()).isEqualTo("confirmation-mismatch");
    assertThat(amBoard.get(TEXT).asText()).isEqualTo("Neu bestätigen");
    assertThat(amBoard.get(CONFIRMATION).isNull()).isTrue();
  }

  @Test
  @DisplayName("open ohne Grund ändert nur Grund und Satz, ein bestätigter Eintrag bleibt es (E11)")
  void offenOhneGrundAendertNurGrundUndSatz() throws Exception {
    Welt welt = welt("melden-offen-ohne");
    String id = anlegenId(welt.kit(), "lauf-m2");
    leer(melden(welt.kit(), id, meldung("open", "confirmation-missing", "Bitte bestätigen")));
    bestaetigen(welt.board(), "lauf-m2", welt.ownerId(), "SESSION");

    leer(melden(welt.kit(), id, meldung("open", null, "Wartet auf den Start")));

    JsonNode eintrag = lesen(welt.kit(), "lauf-m2");
    assertThat(eintrag.get(STATE).asText()).isEqualTo(CONFIRMED);
    assertThat(eintrag.get(CONFIRMATION).get("userId").asLong()).isEqualTo(welt.ownerId());
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-m2");
    assertThat(amBoard.get(REASON).isNull()).isTrue();
    assertThat(amBoard.get(TEXT).asText()).isEqualTo("Wartet auf den Start");
  }

  @Test
  @DisplayName("open ohne Grund an einem offenen Eintrag lässt ihn offen")
  void offenOhneGrundLaesstOffen() throws Exception {
    Welt welt = welt("melden-offen-offen");
    String id = anlegenId(welt.kit(), "lauf-m3");

    leer(melden(welt.kit(), id, meldung("open", null, "Wartet")));

    assertThat(lesen(welt.kit(), "lauf-m3").get(STATE).asText()).isEqualTo("open");
  }

  @Test
  @DisplayName("started, rejected und expired setzen ihren Zustand und behalten die Bestätigung")
  void endmeldungenBehaltenDieBestaetigung() throws Exception {
    Welt welt = welt("melden-ende");
    for (String zustand : List.of("started", "rejected", EXPIRED)) {
      String runId = "lauf-" + zustand;
      String id = anlegenId(welt.kit(), runId);
      bestaetigen(welt.board(), runId, welt.ownerId(), "APP");

      leer(melden(welt.kit(), id, meldung(zustand, null, "Ende " + zustand)));

      JsonNode eintrag = lesen(welt.kit(), runId);
      assertThat(eintrag.get(STATE).asText()).isEqualTo(zustand);
      assertThat(eintrag.get(CONFIRMATION).get("access").asText()).isEqualTo("APP");
    }
  }

  @Test
  @DisplayName("Die wortgleich wiederholte Endmeldung antwortet 204 ohne Rumpf")
  void dieWiederholteEndmeldungAntwortet204() throws Exception {
    Welt welt = welt("melden-wiederholt");
    String id = anlegenId(welt.kit(), "lauf-w");
    ObjectNode verfallen = meldung(EXPIRED, EXPIRED, "Der Auftrag ist verfallen.");

    leer(melden(welt.kit(), id, verfallen));
    leer(melden(welt.kit(), id, verfallen));

    assertThat(lesen(welt.kit(), "lauf-w").get(STATE).asText()).isEqualTo(EXPIRED);
  }

  @Test
  @DisplayName("Nach einem Endzustand weist das Board open und jede abweichende Meldung ab (409)")
  void nachEndzustandWirdAbgewiesen() throws Exception {
    Welt welt = welt("melden-beendet");
    String id = anlegenId(welt.kit(), "lauf-b");
    leer(melden(welt.kit(), id, meldung("started", null, "Gestartet")));

    for (ObjectNode abweichend :
        List.of(
            meldung("open", "confirmation-missing", "Gestartet"),
            meldung("open", null, "Gestartet"),
            meldung("rejected", null, "Gestartet"),
            meldung("started", "shared-login", "Gestartet"),
            meldung("started", null, "Anders"))) {
      melden(welt.kit(), id, abweichend).andExpect(status().isConflict());
    }
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-b");
    assertThat(amBoard.get(STATE).asText()).isEqualTo("started");
    assertThat(amBoard.get(TEXT).asText()).isEqualTo("Gestartet");
  }

  @Test
  @DisplayName("Ein Satz mit 500 Zeichen wird angenommen, einer mit 501 abgewiesen (400)")
  void derSatzHatHoechstens500Zeichen() throws Exception {
    Welt welt = welt("melden-satz");
    String id = anlegenId(welt.kit(), "lauf-s");

    leer(melden(welt.kit(), id, meldung("open", null, "a".repeat(500))));
    melden(welt.kit(), id, meldung("open", null, "b".repeat(501)))
        .andExpect(status().isBadRequest());

    assertThat(eintragAmBoard(welt.owner(), welt.board(), "lauf-s").get(TEXT).asText())
        .isEqualTo("a".repeat(500));
  }

  @Test
  @DisplayName("Der Satz kommt unverändert zurück, ohne Umbau von HTML")
  void derSatzKommtUnveraendertZurueck() throws Exception {
    Welt welt = welt("melden-html");
    String id = anlegenId(welt.kit(), "lauf-h");
    String satz = "<script>alert('x')</script> & <b>fett</b> \"zitiert\"\nzweite Zeile";

    leer(melden(welt.kit(), id, meldung("open", "no-approvers", satz)));

    assertThat(eintragAmBoard(welt.kunde(), welt.board(), "lauf-h").get(TEXT).asText())
        .isEqualTo(satz);
  }

  @Test
  @DisplayName("Unbekannter Zustand, unbekannter Grund und confirmed werden abgewiesen (400)")
  void ungueltigeMeldungenWerdenAbgewiesen() throws Exception {
    Welt welt = welt("melden-ungueltig");
    String id = anlegenId(welt.kit(), "lauf-u");

    for (ObjectNode ungueltig :
        List.of(
            meldung(CONFIRMED, null, "x"),
            meldung("paused", null, "x"),
            meldung("OPEN", null, "x"),
            meldung("open", "unbekannt", "x"),
            meldung("open", "EXPIRED", "x"))) {
      melden(welt.kit(), id, ungueltig).andExpect(status().isBadRequest());
    }
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-u");
    assertThat(amBoard.get(STATE).asText()).isEqualTo("open");
    assertThat(amBoard.get(TEXT).isNull()).isTrue();
  }

  @Test
  @DisplayName("Der Zugang der Desktop-App meldet nicht (403)")
  void dieDesktopAppMeldetNicht() throws Exception {
    Welt welt = welt("melden-app");
    String id = anlegenId(welt.kit(), "lauf-a");

    melden(welt.app(), id, meldung("started", null, "x")).andExpect(status().isForbidden());

    assertThat(lesen(welt.kit(), "lauf-a").get(STATE).asText()).isEqualTo("open");
  }

  @Test
  @DisplayName("Ein gewöhnlicher Zugang meldet shared-login")
  void einGewoehnlicherZugangMeldetSharedLogin() throws Exception {
    Welt welt = welt("melden-gewoehnlich");
    String id = anlegenId(welt.gewoehnlich(), "lauf-g");

    leer(
        melden(
            welt.gewoehnlich(),
            id,
            meldung("open", "shared-login", "Kit und Mensch unter derselben Anmeldung")));

    assertThat(eintragAmBoard(welt.owner(), welt.board(), "lauf-g").get(REASON).asText())
        .isEqualTo("shared-login");
  }

  @Test
  @DisplayName("Ein Eintrag an einem fremden Board nimmt keine Meldung an (404)")
  void einFremdesBoardNimmtKeineMeldungAn() throws Exception {
    Welt welt = welt("melden-fremd");
    Welt fremd = welt("melden-fremd-anderes");
    String id = anlegenId(fremd.kit(), "lauf-f");
    String zweitesBoard = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());
    String eigenesId = anlegenId(welt.kit(), "lauf-e");

    melden(welt.kit(), id, meldung("started", null, "x")).andExpect(status().isNotFound());
    melden(zweitesBoard, eigenesId, meldung("started", null, "x")).andExpect(status().isNotFound());
    melden(welt.kit(), "999999999", meldung("started", null, "x")).andExpect(status().isNotFound());
    assertThat(lesen(fremd.kit(), "lauf-f").get(STATE).asText()).isEqualTo("open");
  }

  // --- Einträge je Board und mobil -------------------------------------------

  @Test
  @DisplayName("Die Liste je Board sehen Viewer und Kunde, der Kunde ohne Rechner")
  void dieListeJeBoardSehenViewerUndKunde() throws Exception {
    Welt welt = welt("liste-rollen");
    anlegenId(welt.kit(), "lauf-l");

    JsonNode furViewer = eintragAmBoard(welt.viewer(), welt.board(), "lauf-l");
    JsonNode furKunde = eintragAmBoard(welt.kunde(), welt.board(), "lauf-l");

    assertThat(furViewer.get(REQUESTED_ON).asText()).isEqualTo("rechner-1");
    assertThat(furViewer.get("creatorAccess").asText()).isEqualTo("KIT");
    assertThat(furKunde.has(REQUESTED_ON)).isFalse();
    assertThat(furKunde.get(COMMIT).asText()).isEqualTo("3f2c1a9e");
    assertThat(furKunde.get(RUN_ID).asText()).isEqualTo("lauf-l");
    assertThat(furKunde.get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(furKunde.get(STATE).asText()).isEqualTo("open");
  }

  @Test
  @DisplayName("Die Liste je Board nennt die 10 jüngsten Einträge, nur dieses Boards")
  void dieListeJeBoardNenntDieZehnJuengsten() throws Exception {
    Welt welt = welt("liste-zehn");
    for (int i = 1; i <= 11; i++) {
      anlegenId(welt.kit(), "lauf-" + i);
    }
    String zweitesBoard = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());
    anlegenId(zweitesBoard, "lauf-anderes-board");

    JsonNode liste = boardListe(welt.owner(), welt.board());

    assertThat(liste).hasSize(10);
    assertThat(liste.get(0).get(RUN_ID).asText()).isEqualTo("lauf-11");
    assertThat(liste.get(9).get(RUN_ID).asText()).isEqualTo("lauf-2");
  }

  @Test
  @DisplayName("Ein Nichtmitglied sieht die Liste je Board nicht (404)")
  void einNichtmitgliedSiehtDieListeNicht() throws Exception {
    Welt welt = welt("liste-fremd");
    Cookie fremder = anmeldung.anmelden("auftrag-liste-fremder@example.com", PlatformRole.USER);

    mvc.perform(get(boardPfad(welt.board())).cookie(fremder)).andExpect(status().isNotFound());
    mvc.perform(get(boardPfad(999_999_999L)).cookie(welt.owner())).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("Mit einem Zugang ist die Liste je Board gesperrt (403), auch ungebunden")
  void mitZugangIstDieListeGesperrt() throws Exception {
    Welt welt = welt("liste-zugang");
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");

    for (String zugang : List.of(ungebunden, welt.gewoehnlich(), welt.kit(), welt.app())) {
      mvc.perform(get(boardPfad(welt.board())).header(TOKEN_HEADER, zugang))
          .andExpect(status().isForbidden());
      mvc.perform(get(MOBIL_PFAD).header(TOKEN_HEADER, zugang)).andExpect(status().isForbidden());
    }
  }

  @Test
  @DisplayName("Die mobile Liste nennt nur Einträge der eigenen Projekte")
  void dieMobileListeNenntNurEigeneProjekte() throws Exception {
    Welt welt = welt("mobil-eigen");
    Welt fremd = welt("mobil-fremd");
    anlegenId(welt.kit(), "lauf-eigen");
    String zweitesBoard = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());
    anlegenId(zweitesBoard, "lauf-zweites");
    anlegenId(fremd.kit(), "lauf-fremd");

    JsonNode furOwner = mobilListe(welt.owner());
    JsonNode furKunde = mobilListe(welt.kunde());

    assertThat(runIds(furOwner)).containsExactlyInAnyOrder("lauf-eigen", "lauf-zweites");
    assertThat(furOwner.get(0).get("projectName").asText()).isEqualTo("Auftrag mobil-eigen");
    assertThat(furOwner.get(0).get(REQUESTED_ON).asText()).isEqualTo("rechner-1");
    assertThat(runIds(furKunde)).containsExactlyInAnyOrder("lauf-eigen", "lauf-zweites");
    assertThat(furKunde.get(0).has(REQUESTED_ON)).isFalse();
    assertThat(runIds(mobilListe(fremd.viewer()))).containsExactly("lauf-fremd");
  }

  // --- Aufbau ----------------------------------------------------------------

  private Welt welt(String kennung) throws Exception {
    String ownerEmail = "auftrag-" + kennung + "-owner@example.com";
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    long projekt =
        antwort(
                mvc.perform(
                        post("/api/projects")
                            .cookie(plattformAdmin())
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}"
                                    .formatted("Auftrag " + kennung, ownerEmail)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    long board = board(owner, projekt, "Board");
    long zweitesBoard = board(owner, projekt, "Zweites Board");
    Cookie kunde = person(kennung, "kunde", projekt, ProjectRole.CUSTOMER);
    Cookie viewer = person(kennung, "viewer", projekt, ProjectRole.VIEWER);
    String gewoehnlich =
        token(
            owner,
            "/api/access-tokens",
            "{\"name\":\"CI\",\"projectId\":%d,\"boardId\":%d}".formatted(projekt, board));
    return new Welt(
        projekt,
        board,
        zweitesBoard,
        owner,
        id(ownerEmail),
        kunde,
        id(email(kennung, "kunde")),
        viewer,
        id(email(kennung, "viewer")),
        kitZugang(owner, projekt, board),
        gewoehnlich,
        appZugang(owner, projekt, board));
  }

  private long board(Cookie owner, long projekt, String name) throws Exception {
    return antwort(
            erfolgreich(
                post("/api/projects/" + projekt + "/boards")
                    .cookie(owner)
                    .contentType(JSON)
                    .content("{\"name\":\"%s\"}".formatted(name))))
        .get("id")
        .asLong();
  }

  private Cookie person(String kennung, String rolle, long projekt, ProjectRole projektRolle) {
    String email = email(kennung, rolle);
    Cookie cookie = anmeldung.anmelden(email, PlatformRole.USER);
    memberships.save(new ProjectMembership(null, projekt, id(email), projektRolle, Instant.now()));
    return cookie;
  }

  private static String email(String kennung, String rolle) {
    return "auftrag-" + kennung + "-" + rolle + "@example.com";
  }

  private long id(String email) {
    return anmeldung.konto(email, PlatformRole.USER).requireId();
  }

  private Cookie plattformAdmin() {
    return anmeldung.anmelden("auftrag-plattform-admin@example.com", PlatformRole.ADMIN);
  }

  private String kitZugang(Cookie owner, long projekt, long board) throws Exception {
    return token(
        owner,
        "/api/access-tokens/kit",
        "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner\"}".formatted(projekt, board));
  }

  private String appZugang(Cookie inhaber, long projekt, long board) throws Exception {
    return token(
        inhaber,
        "/api/access-tokens/app",
        "{\"projectId\":%d,\"boardId\":%d}".formatted(projekt, board));
  }

  private String token(Cookie owner, String pfad, String rumpf) throws Exception {
    return antwort(erfolgreich(post(pfad).cookie(owner).contentType(JSON).content(rumpf)))
        .get(PLAINTEXT)
        .asText();
  }

  private void aufListe(long projekt, long userId) {
    jdbc.update(
        "INSERT INTO project_publish_approver (project_id, user_id) VALUES (?, ?)"
            + " ON CONFLICT DO NOTHING",
        projekt,
        userId);
  }

  /** Setzt eine Bestätigung von Hand; den Klick bauen erst die Pakete zu V4. */
  private void bestaetigen(long board, String runId, long userId, String weg) {
    jdbc.update(
        "UPDATE publish_order SET state = 'confirmed', confirmed_by = ?,"
            + " confirmed_at = TIMESTAMPTZ '2026-12-11 20:30:00+01', confirmed_via = ?"
            + " WHERE board_id = ? AND run_id = ?",
        userId,
        weg,
        board,
        runId);
  }

  private int anzahlAuftraege(long board) {
    Integer anzahl =
        jdbc.queryForObject(
            "SELECT count(*) FROM publish_order WHERE board_id = ?", Integer.class, board);
    return anzahl == null ? 0 : anzahl;
  }

  private List<String> anleger(long board, String runId) {
    return jdbc.queryForObject(
        "SELECT creator_access_art, creator_access_name FROM publish_order"
            + " WHERE board_id = ? AND run_id = ?",
        (rs, n) -> List.of(rs.getString(1), rs.getString(2)),
        board,
        runId);
  }

  // --- Aufrufe ---------------------------------------------------------------

  private ObjectNode auftrag(String runId) {
    return json.createObjectNode()
        .put(RUN_ID, runId)
        .put(COMMIT, "3f2c1a9e")
        .put(MERGE_PRODUCTION, false)
        .put(REQUESTED_ON, "rechner-1")
        .put(REQUESTED_AT, "2026-12-11T10:00:00Z")
        .put(EXPIRES_AT, "2026-12-11T11:00:00Z");
  }

  private static MockHttpServletRequestBuilder anlage(String zugang, ObjectNode angaben) {
    return post(PFAD).header(TOKEN_HEADER, zugang).contentType(JSON).content(angaben.toString());
  }

  private ResultActions anlegen(String zugang, ObjectNode angaben) throws Exception {
    return mvc.perform(anlage(zugang, angaben));
  }

  private JsonNode lesen(String zugang, String runId) throws Exception {
    return antwort(
        mvc.perform(get(PFAD + "/" + runId).header(TOKEN_HEADER, zugang))
            .andExpect(status().isOk()));
  }

  private String anlegenId(String zugang, String runId) throws Exception {
    return antwort(anlegen(zugang, auftrag(runId)).andExpect(status().isCreated()))
        .get("id")
        .asText();
  }

  private ObjectNode meldung(String zustand, @Nullable String grund, String satz) {
    ObjectNode meldung = json.createObjectNode().put(STATE, zustand).put(TEXT, satz);
    return grund == null ? meldung.putNull(REASON) : meldung.put(REASON, grund);
  }

  private ResultActions melden(String zugang, String id, ObjectNode meldung) throws Exception {
    return mvc.perform(
        post(PFAD + "/" + id + "/state")
            .header(TOKEN_HEADER, zugang)
            .contentType(JSON)
            .content(meldung.toString()));
  }

  private static void leer(ResultActions antwort) throws Exception {
    antwort.andExpect(status().isNoContent());
    assertThat(antwort.andReturn().getResponse().getContentAsString()).isEmpty();
  }

  private static String boardPfad(long board) {
    return "/api/boards/" + board + "/publish-orders";
  }

  private JsonNode boardListe(Cookie wer, long board) throws Exception {
    return antwort(mvc.perform(get(boardPfad(board)).cookie(wer)).andExpect(status().isOk()));
  }

  private JsonNode eintragAmBoard(Cookie wer, long board, String runId) throws Exception {
    for (JsonNode eintrag : boardListe(wer, board)) {
      if (eintrag.get(RUN_ID).asText().equals(runId)) {
        return eintrag;
      }
    }
    throw new AssertionError("Kein Eintrag " + runId + " am Board " + board);
  }

  private JsonNode mobilListe(Cookie wer) throws Exception {
    return antwort(mvc.perform(get(MOBIL_PFAD).cookie(wer)).andExpect(status().isOk()));
  }

  private static List<String> runIds(JsonNode liste) {
    List<String> ids = new ArrayList<>();
    liste.forEach(eintrag -> ids.add(eintrag.get(RUN_ID).asText()));
    return ids;
  }

  private int antwortcode(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andReturn().getResponse().getStatus();
  }

  private ResultActions erfolgreich(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andExpect(status().is2xxSuccessful());
  }

  private JsonNode antwort(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }
}
