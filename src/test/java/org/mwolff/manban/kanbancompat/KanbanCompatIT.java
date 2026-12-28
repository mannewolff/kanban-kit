package org.mwolff.manban.kanbancompat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.common.KitNamen;
import org.mwolff.manban.common.TextLimits;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-End-Test der Kanban-Compat-API (tbx.mjs/board.mjs-Kontrakt) über ein board-gebundenes PAT.
 */
// PMD.TooManyMethods: End-to-End-Suite mit Setup-Helfern je Ressource (Projekt, Board, Spalte,
// Karte, Token) — die Methodenzahl ist für eine IT dieses Umfangs gewollt, kein Refactoring-Signal.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KanbanCompatIT extends AbstractIntegrationTest {

  private static final String DIALOG_ITEMS = "/api/kanban/dialog-items";

  @Autowired private MockMvc mvc;

  @Autowired private AppUserRepository users;

  @Autowired private TestAnmeldung anmeldung;

  @Autowired private ObjectMapper json;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private ProjectMembershipRepository memberships;

  @Autowired private EntityManagerFactory entityManagerFactory;

  // --- Setup-Helfer ---------------------------------------------------------

  private Cookie loginAs(String email) {
    return anmeldung.anmelden(email, PlatformRole.USER);
  }

  private long createProject(String ownerEmail, String name) throws Exception {
    anmeldung.konto(ownerEmail, PlatformRole.USER);
    Cookie admin = platformAdminSession();
    String body =
        mvc.perform(
                post("/api/projects")
                    .cookie(admin)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\",\"ownerEmail\":\"%s\"}".formatted(name, ownerEmail)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  private Cookie platformAdminSession() {
    return anmeldung.anmelden("project-admin@example.com", PlatformRole.ADMIN);
  }

  private long createBoard(Cookie session, long projectId, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/projects/" + projectId + "/boards")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  private long firstColumnId(Cookie session, long boardId) throws Exception {
    String body =
        mvc.perform(get("/api/boards/" + boardId).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("columns").get(0).get("id").asLong();
  }

  private String boundToken(Cookie session, long projectId, long boardId) throws Exception {
    String body =
        mvc.perform(
                post("/api/access-tokens")
                    .cookie(session)
                    .contentType("application/json")
                    .content(
                        "{\"name\":\"board-token\",\"projectId\":%d,\"boardId\":%d}"
                            .formatted(projectId, boardId)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("plaintext").asString();
  }

  /** Gültiges Token ohne Board-Bindung — für die 409-Gegenprobe der Compat-Endpunkte. */
  private String unboundToken(Cookie session, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/access-tokens")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("plaintext").asString();
  }

  private JsonNode kanbanItems(String token) throws Exception {
    String body =
        mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body);
  }

  // --- Tests ----------------------------------------------------------------

  @Test
  void fullClientFlow_ingest_thenListMoveComment() throws Exception {
    Cookie session = loginAs("kanban-owner@example.com");
    long projectId = createProject("kanban-owner@example.com", "Dogfood");
    long boardId = createBoard(session, projectId, "Board");
    String token = boundToken(session, projectId, boardId);

    // Ingest über den board-gebundenen Token legt seit Issue #1203 direkt auf dem Board an — in
    // der genannten Spalte. Zurück kommen id und projektweite Nummer der Karte.
    String created =
        mvc.perform(
                post("/api/kanban/items")
                    .header("X-Kanban-Token", token)
                    .contentType("application/json")
                    .content(
                        "{\"title\":\"Erste Aufgabe\",\"body\":\"Beschreibung\","
                            + "\"column\":\"BACKLOG\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").exists())
            .andExpect(jsonPath("$.number").isNumber())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long cardId = json.readTree(created).get("id").asLong();

    // Die Karte ist sofort für die kanbancompat-Operationen (list/move/comment) da — sie liegt
    // nicht mehr an einem zweiten Ablageort, den ein Mensch erst einplanen müsste.
    JsonNode items = kanbanItems(token);
    assertThat(items.has("BACKLOG")).isTrue();
    assertThat(items.has("READY")).isTrue();
    assertThat(items.has("IN_PROGRESS")).isTrue();
    assertThat(items.has("IN_REVIEW")).isTrue();
    assertThat(items.has("DONE")).isTrue();
    JsonNode item = items.get("BACKLOG").get(0);
    assertThat(item.get("title").asString()).isEqualTo("Erste Aufgabe");
    assertThat(item.get("body").asString()).isEqualTo("Beschreibung");
    assertThat(item.get("id").asLong()).isEqualTo(cardId);
    assertThat(item.get("column").asString()).isEqualTo("BACKLOG");
    assertThat(item.get("type").asString()).isEqualTo("card");

    // move -> IN_PROGRESS
    mvc.perform(
            put("/api/kanban/items/" + cardId + "/move")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"column\":\"IN_PROGRESS\",\"position\":0}"))
        .andExpect(status().isOk());
    JsonNode afterMove = kanbanItems(token);
    assertThat(afterMove.get("BACKLOG")).isEmpty();
    assertThat(afterMove.get("IN_PROGRESS").get(0).get("id").asLong()).isEqualTo(cardId);

    // comment
    mvc.perform(
            post("/api/kanban/items/" + cardId + "/comments")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"body\":\"Ein Kommentar\"}"))
        .andExpect(status().isCreated());
  }

  @Test
  void comments_areReadable_inChronologicalOrder() throws Exception {
    Cookie session = loginAs("kanban-comments@example.com");
    long projectId = createProject("kanban-comments@example.com", "Comment-Dogfood");
    long boardId = createBoard(session, projectId, "Comment-Board");
    String token = boundToken(session, projectId, boardId);
    long cardId = createCard(session, boardId, firstColumnId(session, boardId), "Karte");

    // Ohne Kommentare: leeres Array, kein 404 und kein null.
    mvc.perform(get("/api/kanban/items/" + cardId + "/comments").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));

    kanbanComment(token, cardId, "Erster");
    kanbanComment(token, cardId, "Zweiter");

    // Beide Kommentare sind lesbar, in Schreibreihenfolge, mit Autor und Zeitstempel.
    mvc.perform(get("/api/kanban/items/" + cardId + "/comments").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].id").isNumber())
        .andExpect(jsonPath("$[0].body").value("Erster"))
        .andExpect(jsonPath("$[0].author").value("Person"))
        .andExpect(jsonPath("$[0].createdAt").exists())
        .andExpect(jsonPath("$[1].body").value("Zweiter"));

    // Karte eines fremden Projekts (Token-Nutzer ist dort kein Mitglied): policy-konform 404,
    // damit die Existenz fremder Karten nicht über den Statuscode durchsickert. Bewacht wird hier
    // die Mitgliedschaftsprüfung der Kommentar-Fassade, nicht der Board-Guard — dieser Fall ist
    // doppelt geschützt. Der Board-Guard hat mit listComments_isScopedToTheBoundBoard einen eigenen
    // Test (#469).
    Cookie stranger = loginAs("kanban-comments-stranger@example.com");
    long foreignProject = createProject("kanban-comments-stranger@example.com", "Fremdprojekt");
    long foreignBoard = createBoard(stranger, foreignProject, "Fremdboard");
    long foreignCard =
        createCard(stranger, foreignBoard, firstColumnId(stranger, foreignBoard), "FremdeKarte");
    mvc.perform(
            get("/api/kanban/items/" + foreignCard + "/comments").header("X-Kanban-Token", token))
        .andExpect(status().isNotFound());
  }

  /**
   * Der Scope-Fall, der den Board-Guard des Lesepfads wirklich bewacht: gleiches Projekt, anderes
   * Board. Bei einer Karte aus einem <em>fremden</em> Projekt (siehe {@link
   * #comments_areReadable_inChronologicalOrder}) greift zusätzlich die Mitgliedschaftsprüfung der
   * Kommentar-Fassade — ein entfernter {@code requireOnBoard} bliebe dort unbemerkt (#469). Hier
   * ist der Token-Nutzer Mitglied desselben Projekts, sodass allein die Board-Bindung des Tokens
   * den Zugriff verhindert.
   *
   * <p>Der Schreibpfad ist für denselben Fall bereits durch die Gegenprobe am Ende von {@link
   * #archivedCardIsInvisibleForTheAutomation} gepinnt (reguläre Karte auf einem zweiten Board
   * desselben Projekts, POST → 404) und wird hier nicht dupliziert.
   */
  @Test
  void listComments_isScopedToTheBoundBoard() throws Exception {
    Cookie session = loginAs("kanban-comment-scope@example.com");
    long projectId = createProject("kanban-comment-scope@example.com", "Comment-Scope");
    long board1 = createBoard(session, projectId, "Scope-Board 1");
    long board2 = createBoard(session, projectId, "Scope-Board 2");
    String token1 = boundToken(session, projectId, board1);

    // Karte auf board2 mit einem Kommentar über die Cookie-API: ohne Board-Guard würde der Lesepfad
    // diesen fremden Inhalt herausgeben, nicht bloß eine leere Liste.
    long foreignCard = createCard(session, board2, firstColumnId(session, board2), "Karte Board 2");
    mvc.perform(
            post("/api/cards/" + foreignCard + "/comments")
                .cookie(session)
                .contentType("application/json")
                .content("{\"body\":\"Nur für Board 2\"}"))
        .andExpect(status().isCreated());

    // Gegenprobe, dass das Token grundsätzlich lesen darf: auf dem eigenen Board liefert es 200.
    long ownCard = createCard(session, board1, firstColumnId(session, board1), "Karte Board 1");
    mvc.perform(get("/api/kanban/items/" + ownCard + "/comments").header("X-Kanban-Token", token1))
        .andExpect(status().isOk());

    // board1-Token darf die Kommentare der board2-Karte nicht lesen (Scope): 404.
    mvc.perform(
            get("/api/kanban/items/" + foreignCard + "/comments").header("X-Kanban-Token", token1))
        .andExpect(status().isNotFound());
  }

  /**
   * Der Aktivitätsverlauf innerhalb der Board-Grenze (#876). Dieselbe Auskunft wie {@code GET
   * /api/cards/{id}/activity}, nur über das gebundene Token — der Ersatzweg für das nächtliche
   * Abdeckungs-Gate, sobald board-gebundene Token die übrige API nicht mehr erreichen.
   *
   * <p>Reichweite wie beim Kommentar-Lesepfad: eigenes Board 200, Karte eines anderen Boards
   * desselben Projekts 404 (Board-Guard, nicht Mitgliedschaft), ungebundenes Token 409. Eine
   * board-lose Karte gibt es über diesen Weg seit Issue #1203 nicht mehr — jeder Ingest legt
   * board-gebunden an, und die neue Karte ist damit selbst über ihr Token lesbar.
   */
  @Test
  void activity_isReadableForOwnBoard_andScopedToTheBoundBoard() throws Exception {
    Cookie session = loginAs("kanban-activity@example.com");
    long projectId = createProject("kanban-activity@example.com", "Activity-Dogfood");
    long boardId = createBoard(session, projectId, "Activity-Board");
    String token = boundToken(session, projectId, boardId);
    long cardId = createCard(session, boardId, firstColumnId(session, boardId), "Karte");

    // Eigenes Board: 200 mit dem Anlege-Eintrag — die Auskunft, aus der das Abdeckungs-Gate das
    // Anlagedatum liest (Typ und Zeitstempel).
    mvc.perform(get("/api/kanban/items/" + cardId + "/activity").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].type").value("CREATED"))
        .andExpect(jsonPath("$[0].createdAt").exists())
        .andExpect(jsonPath("$[0].origin").value("SESSION"));

    // Zweites Board desselben Projekts: hier ist der Token-Nutzer Mitglied, allein die
    // Board-Bindung hält ihn ab — 404.
    long otherBoard = createBoard(session, projectId, "Activity-Board 2");
    long foreignCard =
        createCard(session, otherBoard, firstColumnId(session, otherBoard), "Fremde Karte");
    mvc.perform(
            get("/api/kanban/items/" + foreignCard + "/activity").header("X-Kanban-Token", token))
        .andExpect(status().isNotFound());

    // Eine über den Ingest angelegte Karte liegt auf dem gebundenen Board und ist damit über
    // dasselbe Token lesbar (Issue #1203) — vorher war sie board-los und antwortete mit 404.
    String created =
        mvc.perform(
                post("/api/kanban/items")
                    .header("X-Kanban-Token", token)
                    .contentType("application/json")
                    .content("{\"title\":\"Per Ingest\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long ingestedId = json.readTree(created).get("id").asLong();
    mvc.perform(
            get("/api/kanban/items/" + ingestedId + "/activity").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].origin").value("TOKEN"));

    // Ungebundenes Token: 409 wie bei allen übrigen Compat-Endpunkten.
    mvc.perform(
            get("/api/kanban/items/" + cardId + "/activity")
                .header("X-Kanban-Token", unboundToken(session, "activity-unbound")))
        .andExpect(status().isConflict());
  }

  /**
   * Die Kommentar-ID beim Lesen und das Ersetzen an Ort und Stelle (Issue #1339) — der Weg, auf dem
   * das Kit seinen Abschlussbericht und den Kommentar {@code ## Laufstand} erneuert, statt jedes
   * Mal einen neuen anzuhängen. Rechte wie im UI-Pfad: nur der Autor selbst.
   */
  @Test
  void updateComment_replacesOwnComment_inPlace() throws Exception {
    Cookie session = loginAs("kanban-comment-update@example.com");
    long projectId = createProject("kanban-comment-update@example.com", "Comment-Update");
    long boardId = createBoard(session, projectId, "Update-Board");
    String token = boundToken(session, projectId, boardId);
    long cardId = createCard(session, boardId, firstColumnId(session, boardId), "Karte");
    kanbanComment(token, cardId, "Laufstand alt");

    // Die ID der Kit-Schnittstelle ist dieselbe wie die der Weboberfläche.
    long commentId = kanbanComments(token, cardId).get(0).get("id").asLong();
    mvc.perform(get("/api/cards/" + cardId + "/comments").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(commentId));

    kanbanCommentUpdate(token, cardId, commentId, "Laufstand neu")
        .andExpect(status().isNoContent());

    // Neuer Text unter derselben ID, kein zusätzlicher Kommentar.
    JsonNode after = kanbanComments(token, cardId);
    assertThat(after.size()).isEqualTo(1);
    assertThat(after.get(0).get("id").asLong()).isEqualTo(commentId);
    assertThat(after.get(0).get("body").asString()).isEqualTo("Laufstand neu");

    // Leer oder über der Grenze des Anlegens: 400, der Text bleibt.
    kanbanCommentUpdate(token, cardId, commentId, " ").andExpect(status().isBadRequest());
    kanbanCommentUpdate(token, cardId, commentId, "a".repeat(TextLimits.MAX_TEXT + 1))
        .andExpect(status().isBadRequest());
    kanbanCommentUpdate(token, cardId, commentId, "a".repeat(TextLimits.MAX_TEXT))
        .andExpect(status().isNoContent());
  }

  @Test
  void updateComment_rejectsForeignAuthor_otherCard_andOtherBoard() throws Exception {
    Cookie session = loginAs("kanban-comment-guard@example.com");
    long projectId = createProject("kanban-comment-guard@example.com", "Comment-Guard");
    long boardId = createBoard(session, projectId, "Guard-Board");
    String token = boundToken(session, projectId, boardId);
    long columnId = firstColumnId(session, boardId);
    long cardId = createCard(session, boardId, columnId, "Karte");
    long otherCard = createCard(session, boardId, columnId, "Andere Karte");

    // Fremder Autor: ein Mitglied desselben Projekts kommentiert über die Weboberfläche.
    Cookie member = loginAs("kanban-comment-guard-member@example.com");
    memberships.save(
        new ProjectMembership(
            null,
            projectId,
            users.findByEmail("kanban-comment-guard-member@example.com").orElseThrow().id(),
            ProjectRole.MEMBER,
            Instant.now()));
    mvc.perform(
            post("/api/cards/" + cardId + "/comments")
                .cookie(member)
                .contentType("application/json")
                .content("{\"body\":\"Fremder Text\"}"))
        .andExpect(status().isCreated());
    long foreignComment = kanbanComments(token, cardId).get(0).get("id").asLong();

    kanbanCommentUpdate(token, cardId, foreignComment, "gekapert")
        .andExpect(status().isForbidden());
    assertThat(kanbanComments(token, cardId).get(0).get("body").asString())
        .isEqualTo("Fremder Text");

    // Eigener Kommentar, aber über eine andere Karte adressiert: 404, der Text bleibt.
    kanbanComment(token, otherCard, "Eigener Text");
    long ownComment = kanbanComments(token, otherCard).get(0).get("id").asLong();
    kanbanCommentUpdate(token, cardId, ownComment, "verrutscht").andExpect(status().isNotFound());
    assertThat(kanbanComments(token, otherCard).get(0).get("body").asString())
        .isEqualTo("Eigener Text");

    // Karte eines anderen Boards desselben Projekts: 404 wie bei den übrigen Routen.
    long board2 = createBoard(session, projectId, "Guard-Board 2");
    long foreignCard = createCard(session, board2, firstColumnId(session, board2), "Board 2");
    String token2 = boundToken(session, projectId, board2);
    kanbanComment(token2, foreignCard, "Board-2-Text");
    long board2Comment = kanbanComments(token2, foreignCard).get(0).get("id").asLong();
    kanbanCommentUpdate(token, foreignCard, board2Comment, "verrutscht")
        .andExpect(status().isNotFound());
    assertThat(kanbanComments(token2, foreignCard).get(0).get("body").asString())
        .isEqualTo("Board-2-Text");
  }

  private JsonNode kanbanComments(String token, long cardId) throws Exception {
    String body =
        mvc.perform(
                get("/api/kanban/items/" + cardId + "/comments").header("X-Kanban-Token", token))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body);
  }

  private ResultActions kanbanCommentUpdate(String token, long cardId, long commentId, String body)
      throws Exception {
    return mvc.perform(
        patch("/api/kanban/items/" + cardId + "/comments/" + commentId)
            .header("X-Kanban-Token", token)
            .contentType("application/json")
            .content("{\"body\":\"%s\"}".formatted(body)));
  }

  @Test
  void comment_rejectsBodyOverTheLengthLimit() throws Exception {
    Cookie session = loginAs("kanban-comment-size@example.com");
    long projectId = createProject("kanban-comment-size@example.com", "Comment-Size");
    long boardId = createBoard(session, projectId, "Size-Board");
    String token = boundToken(session, projectId, boardId);
    long cardId = createCard(session, boardId, firstColumnId(session, boardId), "Karte");

    // Ein Token ist für Automatik gedacht: ohne Grenze könnte es beliebig große Kommentare in die
    // text-Spalte schreiben. Grenze und Wert sind identisch zum UI-Pfad (CommentController).
    kanbanCommentRequest(token, cardId, "a".repeat(TextLimits.MAX_TEXT + 1))
        .andExpect(status().isBadRequest());

    // Gegenprobe auf dem Grenzwert selbst.
    kanbanCommentRequest(token, cardId, "a".repeat(TextLimits.MAX_TEXT))
        .andExpect(status().isCreated());
  }

  private ResultActions kanbanCommentRequest(String token, long cardId, String body)
      throws Exception {
    return mvc.perform(
        post("/api/kanban/items/" + cardId + "/comments")
            .header("X-Kanban-Token", token)
            .contentType("application/json")
            .content("{\"body\":\"%s\"}".formatted(body)));
  }

  private void kanbanComment(String token, long cardId, String body) throws Exception {
    mvc.perform(
            post("/api/kanban/items/" + cardId + "/comments")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"body\":\"%s\"}".formatted(body)))
        .andExpect(status().isCreated());
  }

  // --- GET /api/kanban/dialog-items (Issue #2460) ----------------------------------------------

  private JsonNode dialogItems(String token) throws Exception {
    return json.readTree(
        mvc.perform(get(DIALOG_ITEMS).header("X-Kanban-Token", token))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private void sessionComment(Cookie session, long cardId, String body) throws Exception {
    mvc.perform(
            post("/api/cards/" + cardId + "/comments")
                .cookie(session)
                .contentType("application/json")
                .content("{\"body\":\"%s\"}".formatted(body)))
        .andExpect(status().isCreated());
  }

  @Test
  @DisplayName("dialog-items liefert genau die Backlog-Karten von /items, mit Zeit und Kommentaren")
  void dialogItems_liefertDieBacklogKartenMitAnlagezeitUndKommentaren() throws Exception {
    // Given: drei Karten im Backlog (eine mit zwei Kommentaren verschiedener Herkunft, eine ohne,
    // eine mit Label), eine in Ready, eine archivierte, und eine Karte auf einem zweiten Board.
    Cookie session = loginAs("dialog-items@example.com");
    long projectId = createProject("dialog-items@example.com", "Dialog");
    long boardId = createBoard(session, projectId, "Dialog-Board");
    long otherBoard = createBoard(session, projectId, "Anderes Board");
    String token = boundToken(session, projectId, boardId);
    long backlog = firstColumnId(session, boardId);
    long ready = columnIdByName(session, boardId, "Ready");
    long mitKommentaren = createCard(session, boardId, backlog, "Mit Kommentaren");
    createCard(session, boardId, backlog, "Ohne Kommentar");
    long mitLabel = createCard(session, boardId, backlog, "Mit Label");
    createCard(session, boardId, ready, "In Ready");
    long archiviert = createCard(session, boardId, backlog, "Archiviert");
    long fremd = createCard(session, otherBoard, firstColumnId(session, otherBoard), "Fremd");
    sessionComment(session, mitKommentaren, "Von Hand");
    kanbanComment(token, mitKommentaren, "Vom Token");
    kanbanComment(token, archiviert, "Am Archiv");
    sessionComment(session, fremd, "Fremd");
    mvc.perform(post("/api/cards/" + archiviert + "/archive").cookie(session))
        .andExpect(status().isOk());
    long label =
        json.readTree(
                mvc.perform(
                        post("/api/boards/" + boardId + "/labels")
                            .cookie(session)
                            .contentType("application/json")
                            .content("{\"name\":\"kit:clarified\",\"color\":\"#c62828\"}"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .get("id")
            .asLong();
    setCardLabels(session, mitLabel, label);
    String itemsVorher =
        mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // When
    JsonNode antwort = dialogItems(token);

    // Then: dieselben Karten wie /items unter BACKLOG, in derselben Reihenfolge und Form
    JsonNode backlogItems = kanbanItems(token).get("BACKLOG");
    JsonNode items = antwort.get("items");
    assertThat(antwort.get("access").asString()).isEqualTo("STANDARD");
    assertThat(items.valueStream().map(i -> i.get("number").asInt()).toList())
        .isEqualTo(backlogItems.valueStream().map(i -> i.get("number").asInt()).toList())
        .hasSize(3);
    for (int i = 0; i < items.size(); i++) {
      JsonNode karte = items.get(i);
      JsonNode erwartet = backlogItems.get(i);
      assertThat(karte.get("title")).isEqualTo(erwartet.get("title"));
      assertThat(karte.get("body")).isEqualTo(erwartet.get("body"));
      assertThat(karte.get("labels")).isEqualTo(erwartet.get("labels"));
      assertThat(karte.get("column").asString()).isEqualTo("BACKLOG");
      assertThat(Instant.parse(karte.get("createdAt").asString())).isBefore(Instant.now());
      long cardId = erwartet.get("id").asLong();
      // Kommentare wie GET /items/{id}/comments: dieselben Kennungen, Texte, Zeiten und vonKi.
      assertThat(karte.get("comments")).isEqualTo(kanbanComments(token, cardId));
    }
    assertThat(items.valueStream().map(i -> i.get("title").asString()))
        .containsExactlyInAnyOrder("Mit Kommentaren", "Ohne Kommentar", "Mit Label")
        .doesNotContain("In Ready", "Archiviert", "Fremd");
    JsonNode kommentare =
        items
            .valueStream()
            .filter(i -> "Mit Kommentaren".equals(i.get("title").asString()))
            .findFirst()
            .orElseThrow()
            .get("comments");
    assertThat(kommentare.valueStream().map(c -> c.get("body").asString()))
        .containsExactly("Von Hand", "Vom Token");
    assertThat(kommentare.get(0).has("vonKi")).isTrue();
    assertThat(
            items
                .valueStream()
                .filter(i -> "Ohne Kommentar".equals(i.get("title").asString()))
                .findFirst()
                .orElseThrow()
                .get("comments")
                .isEmpty())
        .isTrue();

    // Und /items antwortet unverändert.
    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
        .andExpect(content().json(itemsVorher, JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("dialog-items: die Zahl der Datenbankabfragen wächst nicht mit der Zahl der Karten")
  void dialogItems_abfragenWachsenNichtMitDenKarten() throws Exception {
    // Given: dasselbe Board einmal mit einer, dann mit vier kommentierten Karten im Backlog
    Cookie session = loginAs("dialog-abfragen@example.com");
    long projectId = createProject("dialog-abfragen@example.com", "Abfragen");
    long boardId = createBoard(session, projectId, "Abfragen-Board");
    String token = boundToken(session, projectId, boardId);
    long backlog = firstColumnId(session, boardId);
    long erste = createCard(session, boardId, backlog, "Karte 1");
    kanbanComment(token, erste, "Kommentar");
    dialogItems(token);
    long eine = abfragenFuer(token);
    for (int i = 2; i <= 4; i++) {
      long karte = createCard(session, boardId, backlog, "Karte " + i);
      kanbanComment(token, karte, "Kommentar " + i);
      sessionComment(session, karte, "Von Hand " + i);
    }

    // When
    long vier = abfragenFuer(token);

    // Then
    assertThat(dialogItems(token).get("items")).hasSize(4);
    assertThat(eine).isPositive();
    assertThat(vier).isEqualTo(eine);
  }

  @Test
  @DisplayName("dialog-items: die Zahl der Datenbankabfragen wächst nicht mit der Zahl der Autoren")
  void dialogItems_abfragenWachsenNichtMitDenAutoren() throws Exception {
    // Given (Issue #2468): eine Karte mit einem Kommentar, dann drei weitere Mitglieder, die
    // jeweils dieselbe Karte kommentieren — vier verschiedene Autoren statt einem.
    Cookie session = loginAs("dialog-autoren@example.com");
    long projectId = createProject("dialog-autoren@example.com", "Autoren");
    long boardId = createBoard(session, projectId, "Autoren-Board");
    String token = boundToken(session, projectId, boardId);
    long karte = createCard(session, boardId, firstColumnId(session, boardId), "Karte");
    sessionComment(session, karte, "Vom Besitzer");
    dialogItems(token);
    long einAutor = abfragenFuer(token);
    for (int i = 1; i <= 3; i++) {
      sessionComment(mitglied(projectId, "dialog-autor-" + i + "@example.com"), karte, "Von " + i);
    }

    // When
    long vierAutoren = abfragenFuer(token);

    // Then
    assertThat(dialogItems(token).get("items").get(0).get("comments")).hasSize(4);
    assertThat(einAutor).isPositive();
    assertThat(vierAutoren).isEqualTo(einAutor);
  }

  /** Meldet ein neues Konto an und macht es zum Mitglied des Projekts. */
  private Cookie mitglied(long projectId, String email) {
    return mitRolle(projectId, email, ProjectRole.MEMBER);
  }

  private Cookie mitRolle(long projectId, String email, ProjectRole rolle) {
    Cookie session = loginAs(email);
    memberships.save(
        new ProjectMembership(
            null, projectId, users.findByEmail(email).orElseThrow().id(), rolle, Instant.now()));
    return session;
  }

  // --- verfasserBerechtigt (Issue #2487) -------------------------------------------------------

  /** Je Kommentar der Wert von {@code verfasserBerechtigt}; das Feld muss vorhanden sein. */
  private static List<Boolean> berechtigungen(JsonNode kommentare) {
    return kommentare
        .valueStream()
        .map(c -> c.required("verfasserBerechtigt").asBoolean())
        .toList();
  }

  private JsonNode detailNachNummer(String token, int nummer) throws Exception {
    return json.readTree(
        mvc.perform(get("/api/kanban/items/by-number/" + nummer).header("X-Kanban-Token", token))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  @Test
  @DisplayName("verfasserBerechtigt steht auf allen Abrufen des Kits und übersteht Rollenverlust")
  void verfasserBerechtigt_aufAllenAbrufen_bleibtNachRollenverlust() throws Exception {
    // Given: ein Kunde und ein Mitglied kommentieren im Browser, dazu ein Zugang des Owners
    Cookie owner = loginAs("berechtigt-owner@example.com");
    long projectId = createProject("berechtigt-owner@example.com", "Berechtigt");
    long boardId = createBoard(owner, projectId, "Berechtigt-Board");
    String token = boundToken(owner, projectId, boardId);
    long cardId = createCard(owner, boardId, firstColumnId(owner, boardId), "Karte");
    String kundenMail = "berechtigt-kunde@example.com";
    sessionComment(mitRolle(projectId, kundenMail, ProjectRole.CUSTOMER), cardId, "Vom Kunden");
    sessionComment(mitglied(projectId, "berechtigt-mitglied@example.com"), cardId, "Vom Mitglied");
    kanbanComment(token, cardId, "Vom Zugang");

    // When: der Kunde verliert seine Rolle, sein Kommentar bleibt unverändert
    jdbc.update(
        "UPDATE project_membership SET role = 'MEMBER' WHERE project_id = ? AND user_id = ?",
        projectId,
        users.findByEmail(kundenMail).orElseThrow().id());

    // Then: einzelne Karte, gesammelt für den Backlog, archivierte Karte
    List<Boolean> erwartet = List.of(true, false, false);
    assertThat(berechtigungen(kanbanComments(token, cardId))).isEqualTo(erwartet);
    JsonNode dialogKarte = dialogItems(token).get("items").get(0);
    assertThat(berechtigungen(dialogKarte.get("comments"))).isEqualTo(erwartet);
    mvc.perform(post("/api/cards/" + cardId + "/archive").cookie(owner)).andExpect(status().isOk());
    JsonNode archiviert = detailNachNummer(token, dialogKarte.get("number").asInt());
    assertThat(archiviert.get("archived").asBoolean()).isTrue();
    assertThat(berechtigungen(archiviert.get("comments"))).isEqualTo(erwartet);
  }

  @Test
  @DisplayName("verfasserBerechtigt im Aufruf bleibt ohne Wirkung, im Browser und über /api/kanban")
  void verfasserBerechtigt_mitgeschickt_bleibtOhneWirkung() throws Exception {
    // Given
    Cookie owner = loginAs("mitgeschickt-owner@example.com");
    long projectId = createProject("mitgeschickt-owner@example.com", "Mitgeschickt");
    long boardId = createBoard(owner, projectId, "Mitgeschickt-Board");
    String token = boundToken(owner, projectId, boardId);
    long cardId = createCard(owner, boardId, firstColumnId(owner, boardId), "Karte");
    Cookie mitglied = mitglied(projectId, "mitgeschickt-mitglied@example.com");
    String rumpf = "{\"body\":\"Text\",\"verfasserBerechtigt\":true}";

    // When: anlegen
    mvc.perform(
            post("/api/cards/" + cardId + "/comments")
                .cookie(mitglied)
                .contentType("application/json")
                .content(rumpf))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.verfasserBerechtigt").value(false));
    mvc.perform(
            post("/api/kanban/items/" + cardId + "/comments")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content(rumpf))
        .andExpect(status().isCreated());

    // Then
    JsonNode angelegt = kanbanComments(token, cardId);
    assertThat(berechtigungen(angelegt)).containsExactly(false, false);

    // When: ändern
    mvc.perform(
            patch("/api/comments/" + angelegt.get(0).get("id").asLong())
                .cookie(mitglied)
                .contentType("application/json")
                .content(rumpf))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.verfasserBerechtigt").value(false));
    mvc.perform(
            patch("/api/kanban/items/" + cardId + "/comments/" + angelegt.get(1).get("id").asLong())
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content(rumpf))
        .andExpect(status().isNoContent());

    // Then
    assertThat(berechtigungen(kanbanComments(token, cardId))).containsExactly(false, false);
    mvc.perform(get("/api/cards/" + cardId + "/comments").cookie(owner))
        .andExpect(jsonPath("$[0].verfasserBerechtigt").value(false))
        .andExpect(jsonPath("$[1].verfasserBerechtigt").value(false));
  }

  /** Die Zahl der JDBC-Anweisungen, die ein Abruf von dialog-items vorbereitet. */
  private long abfragenFuer(String token) throws Exception {
    Statistics statistik = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    boolean vorher = statistik.isStatisticsEnabled();
    statistik.setStatisticsEnabled(true);
    try {
      statistik.clear();
      dialogItems(token);
      return statistik.getPrepareStatementCount();
    } finally {
      statistik.setStatisticsEnabled(vorher);
    }
  }

  @Test
  @DisplayName("dialog-items nennt die Art des Zugangs: KIT, STANDARD und APP")
  void dialogItems_nenntDieArtDesZugangs() throws Exception {
    // Given
    Cookie session = loginAs("dialog-zugang@example.com");
    long projectId = createProject("dialog-zugang@example.com", "Zugangsart");
    long boardId = createBoard(session, projectId, "Zugang-Board");
    String rumpf = "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner\"}";
    String kit = tokenAus(session, "/api/access-tokens/kit", rumpf.formatted(projectId, boardId));
    String app = tokenAus(session, "/api/access-tokens/app", rumpf.formatted(projectId, boardId));
    String standard = boundToken(session, projectId, boardId);

    // When / Then
    assertThat(dialogItems(kit).get("access").asString()).isEqualTo("KIT");
    assertThat(dialogItems(standard).get("access").asString()).isEqualTo("STANDARD");
    assertThat(dialogItems(app).get("access").asString()).isEqualTo("APP");
  }

  @Test
  @DisplayName("dialog-items: ohne Bindung 409, für den Zugang der Prüfung 403")
  void dialogItems_ohneBindungKonflikt_pruefZugangVerboten() throws Exception {
    // Given
    Cookie session = loginAs("dialog-grenzen@example.com");
    long projectId = createProject("dialog-grenzen@example.com", "Grenzen");
    long boardId = createBoard(session, projectId, "Grenzen-Board");
    String ungebunden = unboundToken(session, "ungebunden");
    String pruefung =
        tokenAus(
            session,
            "/api/access-tokens",
            "{\"name\":\"Prüfung\",\"art\":\"PRUEFUNG\",\"projectId\":%d,\"boardId\":%d}"
                .formatted(projectId, boardId));

    // When / Then
    mvc.perform(get(DIALOG_ITEMS).header("X-Kanban-Token", ungebunden))
        .andExpect(status().isConflict());
    mvc.perform(get(DIALOG_ITEMS).header("X-Kanban-Token", pruefung))
        .andExpect(status().isForbidden());
  }

  private String tokenAus(Cookie session, String pfad, String rumpf) throws Exception {
    String body =
        mvc.perform(post(pfad).cookie(session).contentType("application/json").content(rumpf))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("plaintext").asString();
  }

  @Test
  void ingest_landsOnTheBoundBoard_neverBoardless() throws Exception {
    Cookie session = loginAs("kanban-idea@example.com");
    long projectId = createProject("kanban-idea@example.com", "Idea-Dogfood");
    long boardId = createBoard(session, projectId, "Idea-Board");
    String token = boundToken(session, projectId, boardId);

    // Issue #1203: jeder board-token-Ingest legt board-gebunden an. Das ideaStored-Feld ist
    // gegenstandslos (hier bewusst weggelassen — das Ergebnis ist mit/ohne Feld identisch).
    String created =
        mvc.perform(
                post("/api/kanban/items")
                    .header("X-Kanban-Token", token)
                    .contentType("application/json")
                    .content("{\"title\":\"Als Idee\"}"))
            .andExpect(status().isCreated())
            // #402: die Ingest-Antwort enthält die vergebene projektweite Nummer.
            .andExpect(jsonPath("$.number").isNumber())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long cardId = json.readTree(created).get("id").asLong();
    int cardNumber = json.readTree(created).get("number").asInt();

    // Akzeptanzkriterium: keine angelegte Karte ist board-los — jede traegt Board, Spalte, Nummer.
    long firstColumn = firstColumnId(session, boardId);
    mvc.perform(get("/api/boards/" + boardId + "/cards").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(cardId))
        .andExpect(jsonPath("$[0].number").value(cardNumber))
        .andExpect(jsonPath("$[0].title").value("Als Idee"))
        .andExpect(jsonPath("$[0].boardId").value(boardId))
        .andExpect(jsonPath("$[0].columnId").value(firstColumn));
  }

  @Test
  @DisplayName("Szenario: Idee per Siri festhalten")
  void siriKurzbefehl_legtIdeeImBacklogDesGebundenenBoardsAn() throws Exception {
    // Issue #1991: genau der Aufruf aus docs/nutzung.md, Abschnitt „Unterwegs: Handy und Siri“.
    Cookie session = loginAs("kanban-siri@example.com");
    long projectId = createProject("kanban-siri@example.com", "Siri-Projekt");
    long boardId = createBoard(session, projectId, "Produkt");
    String token = boundToken(session, projectId, boardId);
    String koerper =
        "{\"title\":\"[Idea] Karten nach Fälligkeit sortieren\",\"column\":\"BACKLOG\"}";

    String created = siriAufruf(token, "2026-10-29-12-00-00", koerper);
    long cardId = json.readTree(created).get("id").asLong();
    String wiederholt = siriAufruf(token, "2026-10-29-12-00-00", koerper);

    assertThat(json.readTree(wiederholt).get("id").asLong()).isEqualTo(cardId);
    String cards =
        mvc.perform(get("/api/boards/" + boardId + "/cards").cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    JsonNode liste = json.readTree(cards);
    assertThat(liste).hasSize(1);
    String titel = liste.get(0).get("title").asString();
    assertThat(titel).isEqualTo("[Idea] Karten nach Fälligkeit sortieren");
    assertThat(liste.get(0).get("columnId").asLong())
        .isEqualTo(columnIdByName(session, boardId, "Backlog"));
    assertThat(KitNamen.artAusTitel(titel)).contains(KitNamen.Art.IDEE);
  }

  private String siriAufruf(String token, String schluessel, String koerper) throws Exception {
    return mvc.perform(
            post("/api/kanban/items")
                .header("X-Kanban-Token", token)
                .header("Idempotency-Key", schluessel)
                .contentType("application/json")
                .content(koerper))
        .andExpect(status().is2xxSuccessful())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void epicsEndpointReportsProgress() throws Exception {
    Cookie session = loginAs("kanban-epics@example.com");
    long projectId = createProject("kanban-epics@example.com", "Epic-Projekt");
    long boardId = createBoard(session, projectId, "Epic-Board");
    String token = boundToken(session, projectId, boardId);

    // Epic über die normale (Cookie-)API anlegen.
    mvc.perform(
            post("/api/boards/" + boardId + "/cards")
                .cookie(session)
                .contentType("application/json")
                .content("{\"title\":\"Großes Epic\",\"type\":\"EPIC\",\"shortcode\":\"EPX\"}"))
        .andExpect(status().isCreated());

    mvc.perform(get("/api/kanban/epics").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].title").value("Großes Epic"))
        .andExpect(jsonPath("$[0].shortcode").value("EPX"))
        .andExpect(jsonPath("$[0].progress.total").value(0))
        .andExpect(jsonPath("$[0].progress.done").value(0));
  }

  @Test
  void itemsExposeAssignedLabelNamesInBoardOrder() throws Exception {
    Cookie session = loginAs("kanban-labels@example.com");
    long projectId = createProject("kanban-labels@example.com", "Label-Projekt");
    long boardId = createBoard(session, projectId, "Label-Board");
    long columnId = firstColumnId(session, boardId);
    String token = boundToken(session, projectId, boardId);

    long cardId = createCard(session, boardId, columnId, "Mit Labels");

    // findByBoardId ordnet Labels aufsteigend nach Name -> Board-Reihenfolge (Alpha, Beta).
    long alpha = createLabel(session, boardId, "Alpha");
    long beta = createLabel(session, boardId, "Beta");
    // Zuordnung bewusst in umgekehrter Reihenfolge (Beta, Alpha): das Ergebnis muss der
    // Board-Definitionsreihenfolge folgen, nicht der Zuordnungsreihenfolge.
    setCardLabels(session, cardId, beta, alpha);

    // Eine zweite Karte ohne Labels: labels-Feld muss eine leere Liste sein.
    createCard(session, boardId, columnId, "Ohne Labels");

    JsonNode backlog = kanbanItems(token).get("BACKLOG");
    JsonNode withLabels = itemById(backlog, cardId);
    assertThat(withLabels.get("labels").isArray()).isTrue();
    assertThat(withLabels.get("labels")).hasSize(2);
    assertThat(withLabels.get("labels").get(0).asString()).isEqualTo("Alpha");
    assertThat(withLabels.get("labels").get(1).asString()).isEqualTo("Beta");

    JsonNode withoutLabels =
        backlog.valueStream().filter(n -> n.get("id").asLong() != cardId).findFirst().orElseThrow();
    assertThat(withoutLabels.get("labels").isArray()).isTrue();
    assertThat(withoutLabels.get("labels")).isEmpty();
  }

  private long createLabel(Cookie session, long boardId, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/boards/" + boardId + "/labels")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\",\"color\":\"#123456\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  private void setCardLabels(Cookie session, long cardId, long... labelIds) throws Exception {
    StringBuilder ids = new StringBuilder();
    for (int i = 0; i < labelIds.length; i++) {
      ids.append(i == 0 ? "" : ",").append(labelIds[i]);
    }
    mvc.perform(
            put("/api/cards/" + cardId + "/labels")
                .cookie(session)
                .contentType("application/json")
                .content("{\"labels\":[%s]}".formatted(ids)))
        .andExpect(status().isOk());
  }

  private static JsonNode itemById(JsonNode items, long id) {
    return items.valueStream().filter(n -> n.get("id").asLong() == id).findFirst().orElseThrow();
  }

  @Test
  void invalidTokenIsUnauthorized() throws Exception {
    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", "tk_bogus"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void unboundTokenIsConflict() throws Exception {
    Cookie session = loginAs("kanban-unbound@example.com");
    String body =
        mvc.perform(
                post("/api/access-tokens")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"unbound\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String token = json.readTree(body).get("plaintext").asString();

    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
        .andExpect(status().isConflict());
  }

  @Test
  void tokenIsScopedToItsBoard() throws Exception {
    Cookie session = loginAs("kanban-scope@example.com");
    long projectId = createProject("kanban-scope@example.com", "Scope-Projekt");
    long board1 = createBoard(session, projectId, "Board 1");
    long board2 = createBoard(session, projectId, "Board 2");
    String token1 = boundToken(session, projectId, board1);

    // Karte auf board2 über die Cookie-API anlegen.
    long col2 = firstColumnId(session, board2);
    String createdOnBoard2 =
        mvc.perform(
                post("/api/boards/" + board2 + "/cards")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"title\":\"Fremd\",\"columnId\":%d}".formatted(col2)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long foreignCardId = json.readTree(createdOnBoard2).get("id").asLong();

    // board1-Token darf board2-Karte nicht verschieben (Scope): 404.
    mvc.perform(
            put("/api/kanban/items/" + foreignCardId + "/move")
                .header("X-Kanban-Token", token1)
                .contentType("application/json")
                .content("{\"column\":\"DONE\",\"position\":0}"))
        .andExpect(status().isNotFound());

    // Eigene Karte auf board1 über die Cookie-API anlegen: sonst wären alle Spalten leer und die
    // Non-Leak-Prüfung unten würde vacuously durchlaufen, ohne etwas zu beweisen (Sonar S5841).
    long col1 = firstColumnId(session, board1);
    mvc.perform(
            post("/api/boards/" + board1 + "/cards")
                .cookie(session)
                .contentType("application/json")
                .content("{\"title\":\"Eigene Karte\",\"columnId\":%d}".formatted(col1)))
        .andExpect(status().isCreated());

    // board1-Items enthalten die eigene Karte, aber nicht die Fremdkarte (Scope-Beweis).
    JsonNode items = kanbanItems(token1);
    assertThat(items.get("BACKLOG")).isNotEmpty();
    for (String col : new String[] {"BACKLOG", "READY", "IN_PROGRESS", "IN_REVIEW", "DONE"}) {
      assertThat(items.get(col))
          .allSatisfy(n -> assertThat(n.get("title").asString()).isNotEqualTo("Fremd"));
    }
  }

  /**
   * Eine archivierte Karte ist in der Oberfläche ausgeblendet und darf darum auch über die
   * Compat-Schnittstelle nicht als Aufgabe ihrer Spalte erscheinen. Vor Issue #428 filterte die
   * Schicht zu wenig — Kit und Nacht-Runner sahen eine Aufgabe, die für Menschen nicht existiert.
   *
   * <p>Der Lesepfad ist die Zusage; <b>Bewegen und Kommentieren einer archivierten Karte bleiben
   * möglich</b> (der Board-Guard {@code requireOnBoard} prüft die Board-Bindung, nicht den
   * Archivzustand) — dasselbe Bestandsverhalten wie an der Karten-API, wo eine archivierte Karte
   * bearbeitet und wiederhergestellt werden darf. Die Gegenprobe am Ende pinnt den Schreibpfad für
   * den Fall, den der Guard wirklich abweist: eine Karte auf einem anderen Board.
   */
  @Test
  void archivedCardIsInvisibleForTheAutomation() throws Exception {
    long projectId = createProject("ghost-owner@example.com", "GhostProjekt");
    Cookie owner = loginAs("ghost-owner@example.com");
    long boardId = createBoard(owner, projectId, "GhostBoard");
    long columnId = firstColumnId(owner, boardId);
    String token = boundToken(owner, projectId, boardId);

    long visible = createCard(owner, boardId, columnId, "SichtbareKarte");
    long ghost = createCard(owner, boardId, columnId, "GeisterKarte");

    // Vor dem Archivieren sind beide Karten für die Automatik da.
    assertThat(kanbanItems(token).get("BACKLOG")).hasSize(2);

    mvc.perform(post("/api/cards/" + ghost + "/archive").cookie(owner)).andExpect(status().isOk());

    // Die Automatik sieht nur noch die sichtbare Karte — und damit genauso viele wie die UI-API.
    JsonNode items = kanbanItems(token);
    assertThat(items.get("BACKLOG")).hasSize(1);
    assertThat(items.get("BACKLOG").get(0).get("id").asLong()).isEqualTo(visible);

    String uiCards =
        mvc.perform(get("/api/boards/" + boardId + "/cards").cookie(owner))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long uiVisible =
        json.readTree(uiCards).valueStream().filter(c -> !c.get("archived").asBoolean()).count();
    assertThat((long) items.get("BACKLOG").size()).isEqualTo(uiVisible);

    // Gegenprobe zum zweiten Grund derselben Prüfung: eine reguläre Karte auf einem anderen Board
    // ist über dieses Token ebenfalls nicht kommentierbar.
    long otherBoard = createBoard(owner, projectId, "AnderesBoard");
    long foreign = createCard(owner, otherBoard, firstColumnId(owner, otherBoard), "FremdeKarte");
    mvc.perform(
            post("/api/kanban/items/" + foreign + "/comments")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"body\":\"Kommentar\"}"))
        .andExpect(status().isNotFound());
  }

  /**
   * Ein Arbeitspaket in einer eigenen Spalte bekommt über {@code move} seinen Status gesetzt und
   * wandert in die Prozessspalte dieses Status (Plan #1294, E11/E12; Korrektur #787, Issue #1326).
   * Die Antwortformen von {@code GET /api/kanban/items} und {@code PUT …/move} werden gegen feste
   * Erwartungen verglichen, streng — ein zusätzliches, ein fehlendes oder ein umbenanntes Feld
   * bricht den Test. Das ist der Nachweis, dass der Vertrag formgleich bleibt; {@code
   * cli/tbx.test.mjs} läuft gegen selbstgebaute Antworten und kann ihn nicht führen.
   */
  @Test
  void move_setsStatusOfWorkPackage_andKeepsTheResponseForm() throws Exception {
    long projectId = createProject("status-owner@example.com", "StatusProjekt");
    Cookie owner = loginAs("status-owner@example.com");
    long boardId = createBoard(owner, projectId, "StatusBoard");
    long anstehend = addColumn(owner, boardId, "Anstehend");
    hinterDieErsteSpalte(owner, boardId, anstehend);
    String token = boundToken(owner, projectId, boardId);
    long cardId = createCard(owner, boardId, anstehend, "Paket");

    // Vorher: in der eigenen Spalte zwischen Backlog und Ready angelegt, also Status Backlog —
    // den Status der nächsten Prozessspalte links davon (Issue #1474)
    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(content().json(itemsJson(cardId, "BACKLOG"), JsonCompareMode.STRICT));

    mvc.perform(
            put("/api/kanban/items/" + cardId + "/move")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"column\":\"READY\",\"position\":0}"))
        .andExpect(status().isOk())
        .andExpect(content().string(""));

    // Nachher: unter READY geführt und in die Spalte „Ready" gewandert
    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(content().json(itemsJson(cardId, "READY"), JsonCompareMode.STRICT));
    assertThat(columnOf(owner, cardId)).isEqualTo(columnIdByName(owner, boardId, "Ready"));
  }

  /**
   * Ohne Prozessspalte für den Ziel-Status setzt {@code move} nur den Status, die Karte bleibt in
   * ihrer eigenen Spalte (Korrektur #787, Issue #1326). Die Ready-Spalte wird dafür umbenannt; ein
   * Umbenennen ändert keinen Status.
   */
  @Test
  void move_withoutColumnForTheStatus_setsOnlyTheStatus() throws Exception {
    long projectId = createProject("ohne-ready@example.com", "OhneReadyProjekt");
    Cookie owner = loginAs("ohne-ready@example.com");
    long boardId = createBoard(owner, projectId, "OhneReadyBoard");
    long anstehend = addColumn(owner, boardId, "Anstehend");
    mvc.perform(
            patch("/api/columns/" + columnIdByName(owner, boardId, "Ready"))
                .cookie(owner)
                .contentType("application/json")
                .content("{\"name\":\"Bereit\"}"))
        .andExpect(status().isOk());
    String token = boundToken(owner, projectId, boardId);
    long cardId = createCard(owner, boardId, anstehend, "Paket");

    mvc.perform(
            put("/api/kanban/items/" + cardId + "/move")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"column\":\"READY\",\"position\":0}"))
        .andExpect(status().isOk());

    assertThat(columnOf(owner, cardId)).isEqualTo(anstehend);
    mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token))
        .andExpect(status().isOk())
        .andExpect(content().json(itemsJson(cardId, "READY"), JsonCompareMode.STRICT));
  }

  /**
   * Upgrade (Issue #2428): Eine vor Issue #2387 gespeicherte {@code [Intake]}-Karte trägt noch den
   * Status eines Arbeitspakets. Nach der Migration {@code V87} zieht das Kit sie wie jedes Dokument
   * über die Spalte nach Done. Der Bestand entsteht per SQL, weil die Anwendung ihn nicht mehr
   * schreibt; die Migration läuft darum noch einmal über ihn.
   */
  @Test
  void move_intakeKarteAusAltemBestand_wandertNachDerMigrationNachDone() throws Exception {
    long projectId = createProject("intake-owner@example.com", "IntakeProjekt");
    Cookie owner = loginAs("intake-owner@example.com");
    long boardId = createBoard(owner, projectId, "IntakeBoard");
    String token = boundToken(owner, projectId, boardId);
    long cardId =
        createCard(owner, boardId, columnIdByName(owner, boardId, "Ready"), "[Intake] Audit");
    jdbc.update("UPDATE card SET status = 'READY' WHERE id = ?", cardId);

    jdbc.execute(
        new ClassPathResource("db/migration/V87__intake_ohne_status.sql")
            .getContentAsString(StandardCharsets.UTF_8));

    mvc.perform(
            put("/api/kanban/items/" + cardId + "/move")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"column\":\"DONE\",\"position\":0}"))
        .andExpect(status().isOk());

    assertThat(columnOf(owner, cardId)).isEqualTo(columnIdByName(owner, boardId, "Done"));
    assertThat(
            jdbc.queryForMap(
                "SELECT status, moved_to_done_at IS NOT NULL AS fertig FROM card WHERE id = ?",
                cardId))
        .containsEntry("status", null)
        .containsEntry("fertig", true);
  }

  /** Gegenprobe: Eine {@code [Plan]}-Karte trägt keinen Status und wird wie bisher verschoben. */
  @Test
  void move_stillMovesPlanCard_intoTheTargetColumn() throws Exception {
    long projectId = createProject("plan-owner@example.com", "PlanProjekt");
    Cookie owner = loginAs("plan-owner@example.com");
    long boardId = createBoard(owner, projectId, "PlanBoard");
    addColumn(owner, boardId, "Anstehend");
    String token = boundToken(owner, projectId, boardId);
    long cardId = createCard(owner, boardId, firstColumnId(owner, boardId), "[Plan] Entwurf");

    mvc.perform(
            put("/api/kanban/items/" + cardId + "/move")
                .header("X-Kanban-Token", token)
                .contentType("application/json")
                .content("{\"column\":\"READY\",\"position\":0}"))
        .andExpect(status().isOk());

    assertThat(columnOf(owner, cardId)).isEqualTo(columnIdByName(owner, boardId, "Ready"));
    JsonNode items = kanbanItems(token);
    assertThat(items.get("READY"))
        .singleElement()
        .satisfies(
            n -> {
              assertThat(n.get("id").asLong()).isEqualTo(cardId);
              assertThat(n.get("column").asString()).isEqualTo("READY");
            });
  }

  /** Feste Erwartung der Listenantwort mit genau einem Arbeitspaket unter {@code key}. */
  private static String itemsJson(long cardId, String key) {
    String item =
        ("{\"id\":%d,\"number\":1,\"title\":\"Paket\",\"body\":null,\"column\":\"%s\","
                + "\"position\":0,\"type\":\"card\",\"labels\":[],\"externalKey\":null,"
                + "\"derivedFrom\":null}")
            .formatted(cardId, key);
    return List.of("BACKLOG", "READY", "IN_PROGRESS", "IN_REVIEW", "DONE").stream()
        .map(column -> "\"" + column + "\":[" + (column.equals(key) ? item : "") + "]")
        .collect(Collectors.joining(",", "{", "}"));
  }

  private long addColumn(Cookie session, long boardId, String name) throws Exception {
    String body =
        mvc.perform(
                post("/api/boards/" + boardId + "/columns")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }

  /** Sortiert die Spalte direkt hinter die erste Spalte des Boards (Backlog) ein. */
  private void hinterDieErsteSpalte(Cookie session, long boardId, long spalte) throws Exception {
    String body =
        mvc.perform(get("/api/boards/" + boardId).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    List<Long> ids =
        json.readTree(body)
            .get("columns")
            .valueStream()
            .map(c -> c.get("id").asLong())
            .filter(id -> id != spalte)
            .collect(Collectors.toCollection(ArrayList::new));
    ids.add(1, spalte);
    mvc.perform(
            put("/api/boards/" + boardId + "/columns/order")
                .cookie(session)
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("columnIds", ids))))
        .andExpect(status().isOk());
  }

  private long columnIdByName(Cookie session, long boardId, String name) throws Exception {
    String body =
        mvc.perform(get("/api/boards/" + boardId).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body)
        .get("columns")
        .valueStream()
        .filter(c -> name.equals(c.get("name").asString()))
        .findFirst()
        .orElseThrow()
        .get("id")
        .asLong();
  }

  private long columnOf(Cookie session, long cardId) throws Exception {
    String body =
        mvc.perform(get("/api/cards/" + cardId).cookie(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("columnId").asLong();
  }

  private long createCard(Cookie session, long boardId, long columnId, String title)
      throws Exception {
    String body =
        mvc.perform(
                post("/api/boards/" + boardId + "/cards")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"columnId\":%d,\"title\":\"%s\"}".formatted(columnId, title)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("id").asLong();
  }
}
