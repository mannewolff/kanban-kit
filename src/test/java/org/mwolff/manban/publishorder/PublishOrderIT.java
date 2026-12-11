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
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * E19; Verträge V2 und V3; fachlich #2306 Kriterien 7, 9 und 12).
 */
// PMD.TooManyMethods: Je Akzeptanzfall des Vertrags eine @Test-Methode und dazu die kleinen
// Aufruf-Helfer. Die Breite misst den Umfang der Verträge V2 und V3.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class PublishOrderIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String PFAD = "/api/kanban/publish-orders";
  private static final String PLAINTEXT = "plaintext";
  private static final String REQUESTED_ON = "requestedOn";
  private static final String MERGE_PRODUCTION = "mergeProduction";
  private static final String EXPIRES_AT = "expiresAt";
  private static final String REQUESTED_AT = "requestedAt";
  private static final String RUN_ID = "runId";
  private static final String COMMIT = "commit";
  private static final String CONFIRMATION = "confirmation";
  private static final String ELIGIBLE = "eligible";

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
    person(kennung, "viewer", projekt, ProjectRole.VIEWER);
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
