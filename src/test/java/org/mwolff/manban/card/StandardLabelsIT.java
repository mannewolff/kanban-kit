package org.mwolff.manban.card;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Standard-Labels auf allen Boards aller Projekte (Issue #1485), Ende zu Ende: aktive Boards
 * bekommen den Satz, archivierte nicht, vorhandene Labels bleiben, und jeder weitere Aufruf legt
 * nichts mehr an. Mit „Defaultfarben" bekommen vorhandene Labels des Satzes ihre Standardfarbe
 * (Issue #2381).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class StandardLabelsIT extends AbstractIntegrationTest {

  private static final int SATZ = 30;
  private static final String DEFAULTFARBEN = "{\"defaultfarben\":true}";
  private static final String ADMIN = "standardlabels-admin@example.com";
  private static final String OWNER = "standardlabels-owner@example.com";

  @Autowired private MockMvc mvc;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void derSatzNenntJedenNamenMitBedeutungUndFarbe() throws Exception {
    mvc.perform(
            get("/api/admin/standard-labels").cookie(anmeldung.anmelden(ADMIN, PlatformRole.ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(SATZ))
        .andExpect(jsonPath("$[0].name").value("run:running"))
        .andExpect(jsonPath("$[0].gruppe").value("HINWEIS"))
        .andExpect(jsonPath("$[0].farbe").value("#1f75cb"))
        .andExpect(jsonPath("$[7].gruppe").value("FEHLER"))
        .andExpect(jsonPath("$[9].gruppe").value("ERLEDIGT"))
        .andExpect(jsonPath("$[11].name").value("kit:clarify"))
        .andExpect(jsonPath("$[11].gruppe").value("WARTET"))
        .andExpect(jsonPath("$[15].name").value("kit:night"))
        .andExpect(jsonPath("$[15].gruppe").value("FREIGABE"))
        .andExpect(jsonPath("$[22].gruppe").value("EINSTELLUNG"))
        .andExpect(jsonPath("$[29].name").value("kit:manual"))
        .andExpect(jsonPath("$[29].gruppe").value("SPERRE"))
        .andExpect(jsonPath("$[29].farbe").value("#737278"));
  }

  @Test
  void legtDenSatzAufAllenAktivenBoardsAllerProjekteAn_undIstIdempotent() throws Exception {
    Cookie admin = anmeldung.anmelden(ADMIN, PlatformRole.ADMIN);
    Cookie owner = anmeldung.anmelden(OWNER, PlatformRole.USER);
    long projektA = createProject(admin, "Projekt A");
    long projektB = createProject(admin, "Projekt B");
    long aktivA = createBoard(owner, projektA, "Aktiv A");
    long aktivB = createBoard(owner, projektB, "Aktiv B");
    long archiviertA = createBoard(owner, projektA, "Alt A");
    long archiviertB = createBoard(owner, projektB, "Alt B");
    mvc.perform(delete("/api/boards/" + archiviertA).cookie(owner))
        .andExpect(status().isNoContent());
    mvc.perform(delete("/api/boards/" + archiviertB).cookie(owner))
        .andExpect(status().isNoContent());
    // Vorhandene Labels mit eigener Farbe bleiben, wie sie sind — auch ein Gegenstück.
    long vorhanden = createLabel(owner, aktivA, "kit:night", "#ff0000");
    long gegenstueck = createLabel(owner, aktivA, "kit:clarify", "#00ff00");
    long befund = createLabel(owner, aktivA, "kit:fidelity-finding", "#0000ff");

    // Jedes Projekt bringt sein Standard-Board mit (DefaultBoardCreator): vier aktive Boards.
    int aktive = 4;
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM board WHERE archived_at IS NULL", Integer.class))
        .isEqualTo(aktive);

    JsonNode erstes = anlegen(admin);

    assertThat(erstes.get("boards").asInt()).isEqualTo(aktive);
    assertThat(erstes.get("angelegt").asInt()).isEqualTo(aktive * SATZ - 3);
    assertThat(erstes.get("umgefaerbt").asInt()).isZero();
    assertThat(erstes.get("uebersprungen").asInt()).isEqualTo(3);
    assertThat(labelZahl(aktivA)).isEqualTo(SATZ);
    assertThat(labelZahl(aktivB)).isEqualTo(SATZ);
    assertThat(labelZahl(archiviertA)).isZero();
    assertThat(labelZahl(archiviertB)).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT color FROM label WHERE id = ? AND name = 'kit:night'",
                String.class,
                vorhanden))
        .isEqualTo("#ff0000");
    assertThat(
            jdbc.queryForObject(
                "SELECT color FROM label WHERE id = ? AND name = 'kit:clarify'",
                String.class,
                gegenstueck))
        .isEqualTo("#00ff00");
    assertThat(namenszahl(aktivB, "kit:klaeren")).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM label WHERE name IN ('kit:klaeren', 'kit:geschuetzt',"
                    + " 'kit:durchziehen', 'kit:pruefen', 'kit:geklaert', 'kit:wartet',"
                    + " 'lauf:laeuft', 'lauf:abgebrochen', 'lauf:wartet', 'review:fertig',"
                    + " 'ziel:plan', 'ziel:pakete', 'ziel:umsetzung', 'ziel:push-vorbereitet')",
                Integer.class))
        .isZero();
    assertThat(namenszahl(aktivB, "kit:clarify")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:nightplan")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:on-hold")).isEqualTo(1);
    assertThat(namenszahl(aktivA, "kit:repair")).isEqualTo(1);
    assertThat(namenszahl(aktivA, "kit:hotfix")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:repair")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:hotfix")).isEqualTo(1);
    assertThat(namenszahl(aktivA, "kit:review-finding")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:review-finding")).isEqualTo(1);
    // Issue #2408: kit:fidelity-finding lag auf A schon mit eigener Farbe, der Rest fehlte.
    assertThat(namenszahl(aktivA, "kit:security-finding")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:security-finding")).isEqualTo(1);
    assertThat(namenszahl(aktivA, "kit:fidelity-finding")).isEqualTo(1);
    assertThat(namenszahl(aktivB, "kit:fidelity-finding")).isEqualTo(1);
    assertThat(farbe(befund)).isEqualTo("#0000ff");

    for (int aufruf = 2; aufruf <= 10; aufruf++) {
      JsonNode weiteres = anlegen(admin);
      assertThat(weiteres.get("angelegt").asInt()).isZero();
      assertThat(weiteres.get("uebersprungen").asInt()).isEqualTo(aktive * SATZ);
    }
    assertThat(labelZahl(aktivA)).isEqualTo(SATZ);
    assertThat(labelZahl(aktivB)).isEqualTo(SATZ);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM label", Integer.class))
        .isEqualTo(aktive * SATZ);
    // Jedes englische Label gibt es auch nach dem zweiten Auslösen genau einmal je Board.
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM label WHERE name = 'goal:push-prepared'", Integer.class))
        .isEqualTo(aktive);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM (SELECT board_id, name FROM label"
                    + " GROUP BY board_id, name HAVING count(*) > 1) d",
                Integer.class))
        .isZero();
  }

  @Test
  void ohneGesetztesFeldBehaeltEinVorhandenesLabelSeineFarbe() throws Exception {
    Cookie admin = anmeldung.anmelden(ADMIN, PlatformRole.ADMIN);
    Cookie owner = anmeldung.anmelden(OWNER, PlatformRole.USER);
    long board = createBoard(owner, createProject(admin, "Projekt"), "Aktiv");
    long vorhanden = createLabel(owner, board, "kit:night", "#ff0000");

    for (String rumpf : List.of("{}", "{\"defaultfarben\":false}")) {
      assertThat(anlegen(admin, rumpf).get("umgefaerbt").asInt()).isZero();
      assertThat(farbe(vorhanden)).isEqualTo("#ff0000");
    }
  }

  @Test
  void mitDefaultfarbenTraegtJedesLabelDesSatzesDieStandardfarbe() throws Exception {
    // Given: zwei umgefärbte Standard-Labels, eines mit Standardfarbe, ein eigenes Label
    Cookie admin = anmeldung.anmelden(ADMIN, PlatformRole.ADMIN);
    Cookie owner = anmeldung.anmelden(OWNER, PlatformRole.USER);
    long projekt = createProject(admin, "Projekt");
    long board = createBoard(owner, projekt, "Aktiv");
    long night = createLabel(owner, board, "kit:night", "#ff0000");
    createLabel(owner, board, "kit:clarify", "#00ff00");
    createLabel(owner, board, "review:done", "#108548");
    long eigenes = createLabel(owner, board, "Eigenes", "#123456");
    jdbc.update("UPDATE label SET count_on_epic_tile = true WHERE id = ?", night);
    long karte = karteMitLabel(board, night);

    // Given: ein Projekt mit fremdem Board, dessen Label dieselben Namen trägt
    long fremdesProjekt = createProject(admin, "Gespiegelt");
    long fremdesBoard = createBoard(owner, fremdesProjekt, "Spiegel");
    long fremdesLabel = createLabel(owner, fremdesBoard, "kit:night", "#ff0000");
    verbindeMitFremdemBoard(fremdesProjekt, fremdesBoard);
    // Das Standard-Board und „Aktiv" des eigenen Projekts; die des gespiegelten zählen nicht.
    int aktive = 2;

    // When
    JsonNode erstes = anlegen(admin, DEFAULTFARBEN);

    // Then
    assertThat(erstes.get("boards").asInt()).isEqualTo(aktive);
    assertThat(erstes.get("angelegt").asInt()).isEqualTo(aktive * SATZ - 3);
    assertThat(erstes.get("umgefaerbt").asInt()).isEqualTo(2);
    assertThat(erstes.get("uebersprungen").asInt()).isEqualTo(1);
    JsonNode satz =
        json.readTree(
            mvc.perform(get("/api/admin/standard-labels").cookie(admin))
                .andReturn()
                .getResponse()
                .getContentAsString());
    for (JsonNode label : satz) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT color FROM label WHERE board_id = ? AND name = ?",
                  String.class,
                  board,
                  label.get("name").asText()))
          .isEqualTo(label.get("farbe").asText());
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count_on_epic_tile FROM label WHERE id = ?", Boolean.class, night))
        .isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT label_id FROM card_label WHERE card_id = ?", Long.class, karte))
        .containsExactly(night);
    assertThat(farbe(eigenes)).isEqualTo("#123456");
    assertThat(farbe(fremdesLabel)).isEqualTo("#ff0000");
    assertThat(labelZahl(fremdesBoard)).isEqualTo(1);

    // Ein zweiter Aufruf färbt nichts mehr um.
    JsonNode zweites = anlegen(admin, DEFAULTFARBEN);
    assertThat(zweites.get("umgefaerbt").asInt()).isZero();
    assertThat(zweites.get("uebersprungen").asInt()).isEqualTo(aktive * SATZ);
  }

  @Test
  void einNichtAdminErhaelt403UndEsWirdNichtsAngelegt() throws Exception {
    Cookie admin = anmeldung.anmelden(ADMIN, PlatformRole.ADMIN);
    Cookie owner = anmeldung.anmelden(OWNER, PlatformRole.USER);
    long board = createBoard(owner, createProject(admin, "Projekt"), "Aktiv");

    mvc.perform(post("/api/admin/standard-labels/anlegen").cookie(owner))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/admin/standard-labels/anlegen")
                .cookie(owner)
                .contentType("application/json")
                .content(DEFAULTFARBEN))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/admin/standard-labels").cookie(owner)).andExpect(status().isForbidden());

    assertThat(labelZahl(board)).isZero();
  }

  private JsonNode anlegen(Cookie admin) throws Exception {
    String body =
        mvc.perform(post("/api/admin/standard-labels/anlegen").cookie(admin))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body);
  }

  private JsonNode anlegen(Cookie admin, String rumpf) throws Exception {
    return json.readTree(
        mvc.perform(
                post("/api/admin/standard-labels/anlegen")
                    .cookie(admin)
                    .contentType("application/json")
                    .content(rumpf))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private String farbe(long label) {
    return jdbc.queryForObject("SELECT color FROM label WHERE id = ?", String.class, label);
  }

  /** Eine Karte in der ersten Spalte des Boards, die genau dieses Label trägt. */
  private long karteMitLabel(long board, long label) {
    Long karte =
        jdbc.queryForObject(
            "INSERT INTO card (board_id, column_id, number, title, position_in_column)"
                + " SELECT ?, min(id), 1, 'Karte', 0 FROM board_column WHERE board_id = ?"
                + " RETURNING id",
            Long.class,
            board,
            board);
    jdbc.update("INSERT INTO card_label (card_id, label_id) VALUES (?, ?)", karte, label);
    return karte == null ? 0L : karte;
  }

  private void verbindeMitFremdemBoard(long projekt, long board) {
    jdbc.update(
        "INSERT INTO fremdboard_verbindung (project_id, art, basis_url, projekt_pfad,"
            + " zugang_verschluesselt, statuslabels, board_id, angebunden_am)"
            + " VALUES (?, 'GITLAB', 'https://gitlab.com', 'gruppe/projekt', 'geheim',"
            + " '{\"ready\":\"Ready\"}'::jsonb, ?, now())",
        projekt,
        board);
  }

  private int namenszahl(long board, String name) {
    Integer zahl =
        jdbc.queryForObject(
            "SELECT count(*) FROM label WHERE board_id = ? AND name = ?",
            Integer.class,
            board,
            name);
    return zahl == null ? 0 : zahl;
  }

  private int labelZahl(long board) {
    Integer zahl =
        jdbc.queryForObject("SELECT count(*) FROM label WHERE board_id = ?", Integer.class, board);
    return zahl == null ? 0 : zahl;
  }

  private long createProject(Cookie admin, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/projects")
                    .cookie(admin)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\",\"ownerEmail\":\"%s\"}".formatted(name, OWNER)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  private long createBoard(Cookie session, long projekt, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/projects/" + projekt + "/boards")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  private long createLabel(Cookie session, long board, String name, String farbe) throws Exception {
    String body =
        mvc.perform(
                post("/api/boards/" + board + "/labels")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\",\"color\":\"%s\"}".formatted(name, farbe)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }
}
