package org.mwolff.manban.kanbancompat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.attachment.application.ObjectStorageProperties;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Anhänge einer Karte über das board-gebundene Projekt-Token lesen und mit dem Zugang der
 * Desktop-App hochladen, Ende zu Ende gegen Postgres und den echten Objektspeicher (Issue #1700,
 * Plan #1694, fachliche Quelle #1665; Issue #2517, Plan #2513, fachliche Quelle #2512).
 *
 * <p>In den Leseszenarien legt der angemeldete Mensch die Anhänge über {@code POST
 * /api/cards/{id}/attachments} an; gelesen wird mit {@code X-Kanban-Token}. Jede unerreichbare
 * Antwort vergleicht der Test in Status und Rumpf mit der einer nie vergebenen Anhang-ID — das
 * Token soll nicht erfahren, ob es den Anhang gibt. Papierkorb und Archiv werden per SQL gesetzt:
 * Der Test prüft die Lesesicht, nicht die Wege dorthin.
 */
// PMD.TooManyMethods: je Szenario der beiden fachlichen Quellen ein Test durch die echte Strecke
// samt den Request-Helfern; ein Zerschneiden verdoppelte den Aufbau aus Projekt und Zugängen.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KanbanCompatAttachmentIT extends AbstractIntegrationTest {

  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String ENTWURF = "entwurf.png";
  private static final String SKIZZE = "skizze.png";
  private static final byte[] PNG = {
    (byte) 137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 1, 2, 3, 4
  };
  private static final long NIE_VERGEBEN = 999_999_999L;

  @Autowired private MockMvc mvc;
  @Autowired private AppUserRepository users;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectStorageProperties storage;

  @Value("${manban.storage.max-per-card}")
  private int hoechstzahl;

  // --- Szenarien der fachlichen Quelle ---------------------------------------

  @Test
  @DisplayName("Szenario: Agent holt einen Entwurf von der Karte")
  void agentHoltEinenEntwurfVonDerKarte() throws Exception {
    Fixture f = fixture("an-entwurf");
    long cardId = card(f.owner, f.boardId, "Karte mit Entwurf");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);

    JsonNode liste = json.readTree(list(f.token, cardId, 200).getContentAsString());
    JsonNode sessionListe =
        json.readTree(
            mvc.perform(get("/api/cards/" + cardId + "/attachments").cookie(f.owner))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());

    assertThat(liste).hasSize(1);
    JsonNode eintrag = liste.get(0);
    assertThat(eintrag.get("id").asLong()).isEqualTo(anhang);
    assertThat(eintrag.get("filename").asString()).isEqualTo(ENTWURF);
    assertThat(eintrag.get("contentType").asString()).isEqualTo("image/png");
    assertThat(eintrag.get("size").asLong()).isEqualTo(PNG.length);
    assertThat(eintrag.get("createdAt").isNull()).isFalse();
    assertThat(liste).isEqualTo(sessionListe);

    MockHttpServletResponse download = download(f.token, cardId, anhang, 200);
    assertThat(download.getContentAsByteArray()).isEqualTo(PNG);
    assertThat(download.getContentType()).isEqualTo("image/png");
    assertThat(download.getHeader("Content-Disposition"))
        .startsWith("attachment")
        .contains(ENTWURF);
  }

  @Test
  @DisplayName("Szenario: Anhang von fremdem Board")
  void anhangVonFremdemBoard() throws Exception {
    Fixture f = fixture("an-fremd");
    long karteA = card(f.owner, f.boardId, "Karte A");
    long boardB = createBoard(f.owner, f.projectId, "Board B");
    long karteB = card(f.owner, boardB, "Karte B");
    long anhangB = upload(f.owner, karteB, ENTWURF, PNG);
    MockHttpServletResponse unbekannt = download(f.token, karteA, NIE_VERGEBEN, 404);

    assertGleicheAntwort(download(f.token, karteB, anhangB, 404), unbekannt);
    assertGleicheAntwort(download(f.token, karteA, anhangB, 404), unbekannt);
    assertGleicheAntwort(list(f.token, karteB, 404), unbekannt);
  }

  @Test
  @DisplayName("Szenario: Hochladen über das Token")
  void hochladenUeberDasToken() throws Exception {
    Fixture f = fixture("an-hochladen");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    String vorher = list(f.token, cardId, 200).getContentAsString();
    MockMultipartFile datei = new MockMultipartFile("file", "neu.png", "image/png", PNG);

    mvc.perform(
            multipart("/api/cards/" + cardId + "/attachments")
                .file(datei)
                .header(TOKEN_HEADER, f.token))
        .andExpect(status().isForbidden());
    mvc.perform(
            multipart("/api/kanban/items/" + cardId + "/attachments")
                .file(datei)
                .header(TOKEN_HEADER, f.token))
        .andExpect(status().isForbidden());
    mvc.perform(delete("/api/attachments/" + anhang).header(TOKEN_HEADER, f.token))
        .andExpect(status().isForbidden());
    mvc.perform(
            delete("/api/kanban/items/" + cardId + "/attachments/" + anhang)
                .header(TOKEN_HEADER, f.token))
        .andExpect(status().isMethodNotAllowed());

    assertThat(json.readTree(list(f.token, cardId, 200).getContentAsString()))
        .isEqualTo(json.readTree(vorher));
    assertThat(download(f.token, cardId, anhang, 200).getContentAsByteArray()).isEqualTo(PNG);
  }

  @Test
  @DisplayName("Szenario: Widerrufenes Token")
  void widerrufenesToken() throws Exception {
    Fixture f = fixture("an-widerruf");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    download(f.token, cardId, anhang, 200);

    mvc.perform(delete("/api/access-tokens/" + tokenId(f.owner)).cookie(f.owner))
        .andExpect(status().isNoContent());

    download(f.token, cardId, anhang, 401);
    list(f.token, cardId, 401);
  }

  @Test
  @DisplayName("Szenario: Gelöschter Anhang")
  void geloeschterAnhang() throws Exception {
    Fixture f = fixture("an-geloescht");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    long bleibt = upload(f.owner, cardId, "notiz.png", PNG);

    mvc.perform(delete("/api/attachments/" + anhang).cookie(f.owner))
        .andExpect(status().isNoContent());

    assertGleicheAntwort(
        download(f.token, cardId, anhang, 404), download(f.token, cardId, NIE_VERGEBEN, 404));
    JsonNode liste = json.readTree(list(f.token, cardId, 200).getContentAsString());
    assertThat(filenames(liste)).containsExactly("notiz.png");
    assertThat(liste.get(0).get("id").asLong()).isEqualTo(bleibt);
  }

  // --- Hochladen mit dem Zugang der Desktop-App (fachliche Quelle #2512) -----

  @Test
  @DisplayName("Szenario: Bildschirmfoto aus der App anhängen")
  void bildschirmfotoAusDerAppAnhaengen() throws Exception {
    Fixture f = fixture("ap-foto");
    long cardId = card(f.owner, f.boardId, "Karte");

    JsonNode antwort =
        json.readTree(hochladen(appToken(f.owner, f), cardId, SKIZZE, 201).getContentAsString());

    assertThat(antwort.get("filename").asString()).isEqualTo(SKIZZE);
    assertThat(antwort.get("contentType").asString()).isEqualTo("image/png");
    assertThat(antwort.get("size").asLong()).isEqualTo(PNG.length);
    assertThat(antwort.get("createdAt").isNull()).isFalse();
    JsonNode imLeitstand = anhaenge(f.owner, cardId);
    assertThat(imLeitstand).hasSize(1);
    assertThat(imLeitstand.get(0).get("id")).isEqualTo(antwort.get("id"));
    assertThat(filenames(imLeitstand)).containsExactly(SKIZZE);
    assertThat(
            perform(get("/api/attachments/" + antwort.get("id").asLong()).cookie(f.owner), 200)
                .getContentAsByteArray())
        .isEqualTo(PNG);
  }

  @Test
  @DisplayName("Szenario: Ein anderer Zugang versucht hochzuladen")
  void einAndererZugangVersuchtHochzuladen() throws Exception {
    Fixture f = fixture("ap-anderer");
    long cardId = card(f.owner, f.boardId, "Karte");
    upload(f.owner, cardId, ENTWURF, PNG);
    JsonNode vorher = anhaenge(f.owner, cardId);
    String bindung = "\"projectId\":%d,\"boardId\":%d}".formatted(f.projectId, f.boardId);
    String kit = token(f.owner, "/api/access-tokens/kit", "{\"name\":\"Kit\"," + bindung);
    String pruefung = token(f.owner, "{\"name\":\"Prüfung\",\"art\":\"PRUEFUNG\"," + bindung);
    String ungebunden = token(f.owner, "{\"name\":\"ungebunden\"}");

    for (String zugang : List.of(f.token, kit, pruefung)) {
      hochladen(zugang, cardId, SKIZZE, 403);
      // Ohne Erlaubnis erfährt der Zugang nichts über Karten: auch die unbekannte ergibt 403.
      hochladen(zugang, NIE_VERGEBEN, SKIZZE, 403);
    }
    hochladen(ungebunden, cardId, SKIZZE, 409);

    assertThat(anhaenge(f.owner, cardId)).isEqualTo(vorher);
  }

  // --- Grenzen vorab abfragen (Issue #2518, fachliche Quelle #2512 V4) -------

  @Test
  @DisplayName("Szenario: Grenzen vorab abfragen")
  void grenzenVorabAbfragen() throws Exception {
    Fixture f = fixture("gr-abfrage");
    String bindung = "\"projectId\":%d,\"boardId\":%d}".formatted(f.projectId, f.boardId);
    String kit = token(f.owner, "/api/access-tokens/kit", "{\"name\":\"Kit\"," + bindung);
    String ungebunden = token(f.owner, "{\"name\":\"ungebunden\"}");

    JsonNode antwort = json.readTree(grenzen(appToken(f.owner, f), 200).getContentAsString());

    assertThat(antwort.get("maxBytes").asLong()).isEqualTo(10_485_760L);
    assertThat(antwort.get("maxPerCard").asInt()).isEqualTo(storage.maxPerCard());
    assertThat(antwort.properties()).hasSize(2);
    for (String zugang : List.of(f.token, kit)) {
      assertThat(json.readTree(grenzen(zugang, 200).getContentAsString())).isEqualTo(antwort);
    }
    grenzen(ungebunden, 409);
  }

  @Test
  void grenzenFuerEinenInhaberOhneMitgliedschaft_ergeben404() throws Exception {
    Fixture f = fixture("gr-mitglied");
    String email = "gr-mitglied-member@example.com";
    Cookie member = session(email, PlatformRole.USER);
    long memberId = users.findByEmail(email).orElseThrow().id();
    memberships.save(
        new ProjectMembership(null, f.projectId, memberId, ProjectRole.MEMBER, Instant.now()));
    String memberToken = boundToken(member, f.projectId, f.boardId);
    grenzen(memberToken, 200);

    jdbc.update(
        "DELETE FROM project_membership WHERE project_id = ? AND user_id = ?",
        f.projectId,
        memberId);

    grenzen(memberToken, 404);
  }

  @Test
  @DisplayName("Szenario: Höchstzahl erreicht")
  void hoechstzahlErreicht() throws Exception {
    Fixture f = fixture("ap-hoechstzahl");
    long cardId = card(f.owner, f.boardId, "Karte");
    String app = appToken(f.owner, f);
    for (int i = 0; i < hoechstzahl; i++) {
      hochladen(app, cardId, SKIZZE, 201);
    }

    MockHttpServletResponse abgewiesen = hochladen(app, cardId, SKIZZE, 409);

    assertThat(json.readTree(abgewiesen.getContentAsString()).get("detail").asString())
        .isEqualTo("Maximal " + hoechstzahl + " Anhänge pro Karte erlaubt");
    assertThat(anhaenge(f.owner, cardId)).hasSize(hoechstzahl);
  }

  @Test
  @DisplayName("Szenario: Archivierte Karte")
  void hochladenAnArchivierteKarte() throws Exception {
    Fixture f = fixture("ap-archiv");
    long cardId = card(f.owner, f.boardId, "Karte");
    jdbc.update("UPDATE card SET archived = true WHERE id = ?", cardId);

    hochladen(appToken(f.owner, f), cardId, SKIZZE, 201);

    assertThat(filenames(anhaenge(f.owner, cardId))).containsExactly(SKIZZE);
  }

  @Test
  @DisplayName("Szenario: Karte einer anderen Tafel")
  void hochladenAnKarteEinerAnderenTafel() throws Exception {
    Fixture f = fixture("ap-tafel");
    String app = appToken(f.owner, f);
    long karteB = card(f.owner, createBoard(f.owner, f.projectId, "Tafel B"), "Karte B");
    long imPapierkorb = card(f.owner, f.boardId, "Gelöscht");
    jdbc.update("UPDATE card SET deleted_at = now() WHERE id = ?", imPapierkorb);
    MockHttpServletResponse unbekannt = hochladen(app, NIE_VERGEBEN, SKIZZE, 404);

    assertThat(json.readTree(unbekannt.getContentAsString()).get("detail").asString())
        .isEqualTo("Karte nicht gefunden");
    assertGleicheAntwort(hochladen(app, karteB, SKIZZE, 404), unbekannt);
    assertGleicheAntwort(hochladen(app, imPapierkorb, SKIZZE, 404), unbekannt);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM attachment_meta", Long.class)).isZero();
  }

  @Test
  void hochladenOhneDasRechtDerRolle_wirdAbgewiesen() throws Exception {
    Fixture f = fixture("ap-recht");
    long cardId = card(f.owner, f.boardId, "Karte");
    upload(f.owner, cardId, ENTWURF, PNG);
    JsonNode vorher = anhaenge(f.owner, cardId);
    String app = appToken(f.owner, f);

    // role_permission setzt AbstractIntegrationTest nicht zurück, darum das finally.
    int entzogen =
        jdbc.update(
            "DELETE FROM role_permission WHERE role = 'OWNER' AND permission_id ="
                + " (SELECT id FROM permission WHERE key = 'ATTACHMENT_CREATE')");
    try {
      assertThat(entzogen).isEqualTo(1);
      hochladen(app, cardId, SKIZZE, 403);
    } finally {
      jdbc.update(
          "INSERT INTO role_permission (role, permission_id)"
              + " SELECT 'OWNER', id FROM permission WHERE key = 'ATTACHMENT_CREATE'"
              + " ON CONFLICT DO NOTHING");
    }

    assertThat(anhaenge(f.owner, cardId)).isEqualTo(vorher);
  }

  @Test
  void dieselbeDateiZweimal_ergibtZweiAnhaengeOhneVerlaufseintrag() throws Exception {
    Fixture f = fixture("ap-doppelt");
    long cardId = card(f.owner, f.boardId, "Karte");
    String app = appToken(f.owner, f);
    long vorher = verlaufseintraege(cardId);

    hochladen(app, cardId, SKIZZE, 201);
    hochladen(app, cardId, SKIZZE, 201);

    assertThat(filenames(anhaenge(f.owner, cardId))).containsExactly(SKIZZE, SKIZZE);
    assertThat(verlaufseintraege(cardId)).isEqualTo(vorher);
  }

  @Test
  void loeschenMitDemZugangDerApp_gibtEsNicht() throws Exception {
    Fixture f = fixture("ap-loeschen");
    long cardId = card(f.owner, f.boardId, "Karte");
    String app = appToken(f.owner, f);
    long anhang =
        json.readTree(hochladen(app, cardId, SKIZZE, 201).getContentAsString()).get("id").asLong();

    perform(
        delete("/api/kanban/items/" + cardId + "/attachments/" + anhang).header(TOKEN_HEADER, app),
        405);

    assertThat(anhaenge(f.owner, cardId)).hasSize(1);
  }

  // --- Weitere Fälle --------------------------------------------------------

  @Test
  void karteImPapierkorb_antwortetWieEinUnbekannterAnhang() throws Exception {
    Fixture f = fixture("an-papierkorb");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    long andere = card(f.owner, f.boardId, "Andere");
    jdbc.update("UPDATE card SET deleted_at = now() WHERE id = ?", cardId);
    MockHttpServletResponse unbekannt = download(f.token, andere, NIE_VERGEBEN, 404);

    assertGleicheAntwort(download(f.token, cardId, anhang, 404), unbekannt);
    assertGleicheAntwort(list(f.token, cardId, 404), unbekannt);
  }

  @Test
  void archivierteKarte_bleibtLesbar() throws Exception {
    Fixture f = fixture("an-archiv");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    jdbc.update("UPDATE card SET archived = true WHERE id = ?", cardId);

    assertThat(filenames(json.readTree(list(f.token, cardId, 200).getContentAsString())))
        .containsExactly(ENTWURF);
    assertThat(download(f.token, cardId, anhang, 200).getContentAsByteArray()).isEqualTo(PNG);
  }

  @Test
  void ungebundenesToken_wirdMit409Abgewiesen() throws Exception {
    Fixture f = fixture("an-ungebunden");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    String ungebunden = token(f.owner, "{\"name\":\"anhang-ungebunden\"}");

    list(ungebunden, cardId, 409);
    download(ungebunden, cardId, anhang, 409);
  }

  @Test
  void tokenBesitzerOhneMitgliedschaft_antwortetWieEinUnbekannterAnhang() throws Exception {
    Fixture f = fixture("an-mitglied");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    String email = "an-mitglied-member@example.com";
    Cookie member = session(email, PlatformRole.USER);
    long memberId = users.findByEmail(email).orElseThrow().id();
    memberships.save(
        new ProjectMembership(null, f.projectId, memberId, ProjectRole.MEMBER, Instant.now()));
    String memberToken = boundToken(member, f.projectId, f.boardId);
    MockHttpServletResponse unbekannt = download(memberToken, cardId, NIE_VERGEBEN, 404);
    download(memberToken, cardId, anhang, 200);

    jdbc.update(
        "DELETE FROM project_membership WHERE project_id = ? AND user_id = ?",
        f.projectId,
        memberId);

    assertGleicheAntwort(download(memberToken, cardId, anhang, 404), unbekannt);
    assertGleicheAntwort(list(memberToken, cardId, 404), unbekannt);
  }

  @Test
  void listeUndDownload_schreibenKeinenVerlaufseintrag() throws Exception {
    Fixture f = fixture("an-verlauf");
    long cardId = card(f.owner, f.boardId, "Karte");
    long anhang = upload(f.owner, cardId, ENTWURF, PNG);
    long vorher = verlaufseintraege(cardId);

    list(f.token, cardId, 200);
    download(f.token, cardId, anhang, 200);

    assertThat(verlaufseintraege(cardId)).isEqualTo(vorher);
  }

  // --- Hilfen ---------------------------------------------------------------

  private record Fixture(long projectId, long boardId, Cookie owner, String token) {}

  private Fixture fixture(String prefix) throws Exception {
    Cookie owner = session(prefix + "-owner@example.com", PlatformRole.USER);
    Cookie admin = session(prefix + "-admin@example.com", PlatformRole.ADMIN);
    long projectId = createProject(admin, "P-" + prefix, prefix + "-owner@example.com");
    long boardId = createBoard(owner, projectId, "A");
    return new Fixture(projectId, boardId, owner, boundToken(owner, projectId, boardId));
  }

  private void assertGleicheAntwort(
      MockHttpServletResponse antwort, MockHttpServletResponse unbekannt) throws Exception {
    assertThat(antwort.getStatus()).isEqualTo(unbekannt.getStatus());
    assertThat(ohneInstance(antwort)).isEqualTo(ohneInstance(unbekannt));
  }

  /** Der Rumpf ohne {@code instance}: Der Pfad der Anfrage unterscheidet sich naturgemäß. */
  private JsonNode ohneInstance(MockHttpServletResponse response) throws Exception {
    JsonNode rumpf = json.readTree(response.getContentAsString());
    if (rumpf.isObject()) {
      ((ObjectNode) rumpf).remove("instance");
    }
    return rumpf;
  }

  private MockHttpServletResponse list(String token, long cardId, int expected) throws Exception {
    return perform(
        get("/api/kanban/items/" + cardId + "/attachments").header(TOKEN_HEADER, token), expected);
  }

  private MockHttpServletResponse download(
      String token, long cardId, long attachmentId, int expected) throws Exception {
    return perform(
        get("/api/kanban/items/" + cardId + "/attachments/" + attachmentId)
            .header(TOKEN_HEADER, token),
        expected);
  }

  private MockHttpServletResponse perform(MockHttpServletRequestBuilder request, int expected)
      throws Exception {
    return mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
  }

  /** Lädt {@link #PNG} über die Kanban-Strecke hoch. */
  private MockHttpServletResponse hochladen(
      String token, long cardId, String filename, int expected) throws Exception {
    return mvc.perform(
            multipart("/api/kanban/items/" + cardId + "/attachments")
                .file(new MockMultipartFile("file", filename, "image/png", PNG))
                .header(TOKEN_HEADER, token))
        .andExpect(status().is(expected))
        .andReturn()
        .getResponse();
  }

  private MockHttpServletResponse grenzen(String token, int expected) throws Exception {
    return perform(get("/api/kanban/attachments/limits").header(TOKEN_HEADER, token), expected);
  }

  /** Die Anhänge der Karte, wie die Sitzung im Browser sie sieht. */
  private JsonNode anhaenge(Cookie session, long cardId) throws Exception {
    return json.readTree(
        perform(get("/api/cards/" + cardId + "/attachments").cookie(session), 200)
            .getContentAsString());
  }

  private static List<String> filenames(JsonNode liste) {
    List<String> namen = new ArrayList<>();
    liste.forEach(a -> namen.add(a.get("filename").asString()));
    return namen;
  }

  private long verlaufseintraege(long cardId) {
    Long anzahl =
        jdbc.queryForObject(
            "SELECT count(*) FROM card_activity WHERE card_id = ?", Long.class, cardId);
    return anzahl == null ? 0 : anzahl;
  }

  private long upload(Cookie session, long cardId, String filename, byte[] content)
      throws Exception {
    return json.readTree(
            mvc.perform(
                    multipart("/api/cards/" + cardId + "/attachments")
                        .file(new MockMultipartFile("file", filename, "image/png", content))
                        .cookie(session))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private long card(Cookie session, long boardId, String title) throws Exception {
    long columnId =
        json.readTree(
                mvc.perform(get("/api/boards/" + boardId).cookie(session))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .get("columns")
            .get(0)
            .get("id")
            .asLong();
    return json.readTree(
            mvc.perform(
                    post("/api/boards/" + boardId + "/cards")
                        .cookie(session)
                        .contentType("application/json")
                        .content("{\"columnId\":%d,\"title\":\"%s\"}".formatted(columnId, title)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private long tokenId(Cookie session) throws Exception {
    JsonNode tokens =
        json.readTree(
            mvc.perform(get("/api/access-tokens").cookie(session))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    return tokens.get(0).get("id").asLong();
  }

  private String boundToken(Cookie session, long projectId, long boardId) throws Exception {
    return token(
        session,
        "{\"name\":\"anhang-token\",\"projectId\":%d,\"boardId\":%d}"
            .formatted(projectId, boardId));
  }

  /** Der Zugang der Desktop-App an der Tafel der Fixture. */
  private String appToken(Cookie session, Fixture f) throws Exception {
    return token(
        session,
        "/api/access-tokens/app",
        "{\"projectId\":%d,\"boardId\":%d}".formatted(f.projectId, f.boardId));
  }

  private String token(Cookie session, String request) throws Exception {
    return token(session, "/api/access-tokens", request);
  }

  private String token(Cookie session, String pfad, String request) throws Exception {
    return json.readTree(
            mvc.perform(post(pfad).cookie(session).contentType("application/json").content(request))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("plaintext")
        .asString();
  }

  private long createProject(Cookie admin, String name, String ownerEmail) throws Exception {
    return json.readTree(
            mvc.perform(
                    post("/api/projects")
                        .cookie(admin)
                        .contentType("application/json")
                        .content(
                            "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}".formatted(name, ownerEmail)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private long createBoard(Cookie session, long projectId, String name) throws Exception {
    return json.readTree(
            mvc.perform(
                    post("/api/projects/" + projectId + "/boards")
                        .cookie(session)
                        .contentType("application/json")
                        .content("{\"name\":\"%s\"}".formatted(name)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private Cookie session(String email, PlatformRole role) {
    return anmeldung.anmelden(email, role);
  }
}
