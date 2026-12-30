package org.mwolff.manban.accesstoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.KitReviewVorReadyReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Der Zugang der Prüfung im Build-Dienst durch die echte Filterkette (Issue #2366, Plan #2363 E8):
 * Er liest die Karten seines Boards, legt im Backlog an und ergänzt Beschreibungen — sonst nichts.
 *
 * <p>Die gesperrten Endpunkte kommen aus den registrierten Handlern der Anwendung, nicht aus einer
 * Liste hier. Ein Endpunkt, der später unter {@code /api/kanban/**} dazukommt, fällt damit von
 * selbst unter die Prüfung.
 */
// PMD.TooManyMethods: je Regel des Zugangs ein Szenario durch die echte Filterkette samt den
// Request-Helfern; ein Zerschneiden verteilte einen Zugang über mehrere Dateien.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class PruefZugangIT extends AbstractIntegrationTest {

  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String ART = "PRUEFUNG";
  private static final String ITEMS = "/api/kanban/items";
  private static final String PRUEFKARTE = "Mutations-Überlebende in src/A.java";
  private static final String NICHT_ERLAUBT = "pruefzugang-nicht-erlaubt";

  /** Die vier Aufrufe von {@code scripts/mutationskarten.mjs}. */
  private static final Set<String> ERLAUBT =
      Set.of(
          "GET /api/kanban/items",
          "GET /api/kanban/items/{id}/activity",
          "POST /api/kanban/items",
          "PUT /api/kanban/items/{id}");

  private static final AtomicInteger LAUFENDE_NUMMER = new AtomicInteger();

  @Autowired private MockMvc mvc;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;
  @Autowired private KitReviewVorReadyReader reviewVorReady;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping handler;

  private Cookie owner;
  private long projektId;
  private long boardId;
  private String pruefung;
  private String gewoehnlich;

  @BeforeEach
  void legeProjektBoardUndZugaengeAn() throws Exception {
    int nummer = LAUFENDE_NUMMER.incrementAndGet();
    String mail = "pruefzugang-" + nummer + "@example.com";
    Cookie admin =
        anmeldung.anmelden("pruefzugang-admin-" + nummer + "@example.com", PlatformRole.ADMIN);
    owner = anmeldung.anmelden(mail, PlatformRole.USER);
    projektId =
        angelegt(
                "/api/projects",
                admin,
                json.createObjectNode().put("name", "Prüfprojekt").put("ownerEmail", mail))
            .get("id")
            .asLong();
    boardId = board("Board A");
    pruefung = zugang(ART, boardId);
    gewoehnlich = zugang(null, boardId);
  }

  // --- Anlegen und Auflisten des Zugangs -------------------------------------------------------

  @Test
  void dieListeNenntBeideArten() throws Exception {
    JsonNode liste = lese(get("/api/access-tokens").cookie(owner));

    assertThat(liste.findValuesAsString("art")).containsExactlyInAnyOrder(ART, "STANDARD");
  }

  @Test
  void ohneBoardOderMitEigenemWegEntstehtNichts() throws Exception {
    assertThat(anlegenAlsOwner("{\"name\":\"X\",\"art\":\"PRUEFUNG\"}").getStatus()).isEqualTo(400);
    for (String art : List.of("APP", "KIT", "FREMD")) {
      String anfrage =
          "{\"name\":\"X\",\"art\":\"%s\",\"projectId\":%d,\"boardId\":%d}"
              .formatted(art, projektId, boardId);
      assertThat(anlegenAlsOwner(anfrage).getStatus()).as(art).isEqualTo(400);
    }
    assertThat(lese(get("/api/access-tokens").cookie(owner))).hasSize(2);
  }

  @Test
  void einWiderrufenerZugangKommtNichtMehrDurch() throws Exception {
    JsonNode zugang =
        StreamSupport.stream(lese(get("/api/access-tokens").cookie(owner)).spliterator(), false)
            .filter(z -> ART.equals(z.get("art").asString()))
            .findFirst()
            .orElseThrow();
    mvc.perform(
            request(HttpMethod.DELETE, "/api/access-tokens/" + zugang.get("id").asLong())
                .cookie(owner))
        .andExpect(MockMvcResultMatchers.status().isNoContent());

    assertThat(status(get(ITEMS), pruefung)).isEqualTo(401);
    assertThat(status(get(ITEMS), gewoehnlich)).isEqualTo(200);
  }

  // --- Die erlaubten Aufrufe -------------------------------------------------------------------

  @Test
  void lesenAnlegenUndErgaenzenGehen() throws Exception {
    MockHttpServletResponse anlage =
        antwort(mitRumpf(post(ITEMS), karte(PRUEFKARTE, "eins", "BACKLOG")), pruefung);
    assertThat(anlage.getStatus()).isEqualTo(201);
    long id = json.readTree(anlage.getContentAsString()).get("id").asLong();

    assertThat(status(get(ITEMS + "/" + id + "/activity"), pruefung)).isEqualTo(200);
    assertThat(ergaenzen(id, PRUEFKARTE, "eins\nzwei", pruefung)).isEqualTo(200);

    JsonNode karte = karteAufBoard("BACKLOG", id);
    assertThat(karte.get("title").asString()).isEqualTo(PRUEFKARTE);
    assertThat(karte.get("body").asString()).isEqualTo("eins\nzwei");
  }

  // --- Regeln beim Anlegen ---------------------------------------------------------------------

  @ParameterizedTest
  @ValueSource(strings = {"READY", "IN_PROGRESS", "IN_REVIEW", "DONE", "backlog", "FREMD"})
  void anlegenInEinerAnderenSpalteIstGesperrt(String spalte) throws Exception {
    erwarteAbgewieseneAnlage(karte("Titel", "Text", spalte));
  }

  @Test
  void anlegenOhneSpalteIstGesperrt() throws Exception {
    erwarteAbgewieseneAnlage(karte("Titel", "Text", null));
  }

  @ParameterizedTest
  @CsvSource({
    "direct,true",
    "direct,false",
    "number,4711",
    "externalKey,'\"sonar:1\"'",
    "derivedFrom,1"
  })
  void anlegenMitZusatzfeldIstGesperrt(String feld, String wert) throws Exception {
    ObjectNode rumpf = karte("Titel", "Text", "BACKLOG");
    rumpf.set(feld, json.readTree(wert));

    erwarteAbgewieseneAnlage(rumpf);
  }

  /** Ohne Backlog-Spalte fiele die Anlage sonst auf die erste Spalte zurück, hier Ready. */
  @Test
  void ohneBacklogSpalteEntstehtKeineKarteInEinerAnderenSpalte() throws Exception {
    JsonNode board = lese(get("/api/boards/" + boardId).cookie(owner));
    long backlog = board.get("columns").get(0).get("id").asLong();
    assertThat(board.get("columns").get(0).get("name").asString()).isEqualTo("Backlog");
    MockHttpServletResponse umbenannt =
        mvc.perform(
                mitRumpf(
                    request(HttpMethod.PATCH, "/api/columns/" + backlog).cookie(owner),
                    json.createObjectNode().put("name", "Anstehend")))
            .andReturn()
            .getResponse();
    assertThat(umbenannt.getStatus()).isEqualTo(200);

    assertThat(status(mitRumpf(post(ITEMS), karte("Titel", "Text", "BACKLOG")), pruefung))
        .isEqualTo(400);
    assertThat(status(mitRumpf(post(ITEMS), karte("Titel", "Text", "BACKLOG")), gewoehnlich))
        .isEqualTo(201);
  }

  // --- Regeln beim Ergänzen --------------------------------------------------------------------

  @Test
  void ergaenzenMitAnderemTitelOderOhneTextIstGesperrt() throws Exception {
    long id = karteAnlegen(boardId, PRUEFKARTE);
    JsonNode vorher = karteAufBoard("BACKLOG", id);

    assertThat(ergaenzen(id, "Anderer Titel", "Text", pruefung)).isEqualTo(403);
    assertThat(ergaenzen(id, PRUEFKARTE, "", pruefung)).isEqualTo(403);
    assertThat(ergaenzen(id, PRUEFKARTE, "  \n", pruefung)).isEqualTo(403);
    assertThat(ergaenzen(id, PRUEFKARTE, null, pruefung)).isEqualTo(403);

    assertThat(karteAufBoard("BACKLOG", id)).isEqualTo(vorher);
    // Gegenprobe: Das gewöhnliche gebundene Token darf all das weiterhin.
    assertThat(ergaenzen(id, PRUEFKARTE, null, gewoehnlich)).isEqualTo(200);
    assertThat(ergaenzen(id, "Anderer Titel", "", gewoehnlich)).isEqualTo(200);
  }

  @Test
  void ergaenzenEinesVorhabensIstGesperrt() throws Exception {
    long vorhaben =
        angelegt(
                "/api/boards/" + boardId + "/cards",
                owner,
                json.createObjectNode()
                    .put("title", PRUEFKARTE)
                    .put("type", "EPIC")
                    .put("shortcode", "VOR"))
            .get("id")
            .asLong();

    assertThat(ergaenzen(vorhaben, PRUEFKARTE, "Text", pruefung)).isEqualTo(403);
    assertThat(ergaenzen(vorhaben, PRUEFKARTE, "Text", gewoehnlich)).isEqualTo(200);
  }

  /**
   * Issue #2382: Der Angriff mit einem kompromittierten Zugang der Prüfung. Nach der Freigabe nach
   * Ready bleibt der Auftrag, wie ihn der Mensch gesehen hat.
   */
  @Test
  void eineFreigegebeneKarteBehaeltIhrenAuftrag() throws Exception {
    long id = karteAnlegen(boardId, PRUEFKARTE);
    assertThat(ergaenzen(id, PRUEFKARTE, "Geprüfter Auftrag", pruefung)).isEqualTo(200);
    MockHttpServletResponse freigabe =
        antwort(
            mitRumpf(
                put(ITEMS + "/" + id + "/move"),
                json.createObjectNode().put("column", "READY").put("position", 0)),
            gewoehnlich);
    assertThat(freigabe.getStatus()).isEqualTo(200);

    assertThat(ergaenzen(id, PRUEFKARTE, "Fremder Auftrag", pruefung)).isEqualTo(403);

    assertThat(karteAufBoard("READY", id).get("body").asString()).isEqualTo("Geprüfter Auftrag");
  }

  /** Issue #2382: Eine Karte, die nicht aus der Prüfung stammt, ist auch im Backlog gesperrt. */
  @Test
  void eineKarteAusserhalbDerPruefungIstGesperrt() throws Exception {
    long id = karteAnlegen(boardId, "[Plan] Export");
    JsonNode vorher = karteAufBoard("BACKLOG", id);

    assertThat(ergaenzen(id, "[Plan] Export", "Fremder Auftrag", pruefung)).isEqualTo(403);

    assertThat(karteAufBoard("BACKLOG", id)).isEqualTo(vorher);
  }

  // --- Alles andere ist gesperrt ---------------------------------------------------------------

  @Test
  void jederAndereEndpunktDerKanbanStreckeIstGesperrt() throws Exception {
    long id = karteAnlegen(boardId, "Bestand");
    Set<String> endpunkte = kanbanEndpunkte();
    assertThat(endpunkte).containsAll(ERLAUBT).hasSizeGreaterThan(ERLAUBT.size());

    for (String endpunkt : endpunkte) {
      if (!ERLAUBT.contains(endpunkt)) {
        String[] teile = endpunkt.split(" ", 2);
        String pfad = teile[1].replaceAll("\\{[^}]+}", Long.toString(id));
        erwarteGesperrt(
            mitRumpf(request(HttpMethod.valueOf(teile[0]), pfad), karte("T", "B", "X")));
      }
    }
  }

  /** Issue #2517: Hochladen darf nur der Zugang der Desktop-App, auch mit einer echten Datei. */
  @Test
  void hochladenMitEinerDateiIstGesperrt() throws Exception {
    long id = karteAnlegen(boardId, "Bestand");

    erwarteGesperrt(
        multipart(ITEMS + "/" + id + "/attachments")
            .file(new MockMultipartFile("file", "skizze.png", "image/png", new byte[] {1})));

    assertThat(lese(get("/api/cards/" + id + "/attachments").cookie(owner))).isEmpty();
  }

  /** Issue #2518: Die Grenzen für Anhänge fragt der Zugang der Prüfung nicht ab. */
  @Test
  void grenzenAbfragenIstGesperrt() throws Exception {
    erwarteGesperrt(get("/api/kanban/attachments/limits"));
  }

  @Test
  void dieUebrigeApiIstGesperrt() throws Exception {
    long id = karteAnlegen(boardId, "Bestand");
    for (String pfad :
        List.of(
            "/api/me",
            "/api/projects",
            "/api/boards/" + boardId,
            "/api/cards/" + id,
            "/api/access-tokens",
            "/api/admin/users",
            "/api/openapi")) {
      erwarteGesperrt(get(pfad));
    }
    erwarteGesperrt(mitRumpf(post("/api/access-tokens"), json.createObjectNode().put("name", "X")));
  }

  @Test
  void eineKarteEinesFremdenBoardsIstNichtErreichbar() throws Exception {
    long fremdesBoard = board("Board B");
    long fremd = karteAnlegen(fremdesBoard, "Fremd");

    assertThat(status(get(ITEMS + "/" + fremd + "/activity"), pruefung)).isEqualTo(404);
    assertThat(ergaenzen(fremd, "Fremd", "Text", pruefung)).isEqualTo(404);
    assertThat(ergaenzen(fremd, "Anders", null, pruefung)).isEqualTo(404);
    assertThat(antwort(get(ITEMS), pruefung).getContentAsString(StandardCharsets.UTF_8))
        .doesNotContain("Fremd");
    JsonNode karte = lese(get("/api/cards/" + fremd).cookie(owner));
    assertThat(karte.get("description").asString("")).doesNotContain("Text");
  }

  /** Die Kopfzeilen des Kits ändern Einstellungen des Projekts; dieser Zugang darf das nicht. */
  @Test
  void dieKopfzeilenDesKitsBleibenOhneWirkung() throws Exception {
    long id = karteAnlegen(boardId, PRUEFKARTE);
    JsonNode vorher = projekt();

    List<MockHttpServletRequestBuilder> aufrufe =
        List.of(
            get(ITEMS),
            get(ITEMS + "/" + id + "/activity"),
            mitRumpf(post(ITEMS), karte("Neu", "Text", "BACKLOG")),
            mitRumpf(put(ITEMS + "/" + id), karte(PRUEFKARTE, "Text", null)));
    for (MockHttpServletRequestBuilder aufruf : aufrufe) {
      assertThat(status(mitKopfzeilen(aufruf), pruefung)).isBetween(200, 201);
    }

    assertThat(projekt()).isEqualTo(vorher);
    assertThat(reviewVorReady.meldung(projektId)).isEmpty();
    // Gegenprobe: Dieselben Kopfzeilen wirken beim gewöhnlichen gebundenen Token.
    assertThat(status(mitKopfzeilen(get(ITEMS)), gewoehnlich)).isEqualTo(200);
    assertThat(projekt().get("strictness").asString()).isEqualTo("light");
    assertThat(reviewVorReady.meldung(projektId)).isPresent();
  }

  // --- Hilfen ----------------------------------------------------------------------------------

  /** Alle registrierten Endpunkte unter {@code /api/kanban/**} als {@code METHODE pfad}. */
  private Set<String> kanbanEndpunkte() {
    Set<String> endpunkte = new TreeSet<>();
    handler
        .getHandlerMethods()
        .keySet()
        .forEach(
            info -> {
              for (String pfad : info.getPatternValues()) {
                if (pfad.startsWith("/api/kanban")) {
                  var methoden = info.getMethodsCondition().getMethods();
                  assertThat(methoden).as("Methode von " + pfad).isNotEmpty();
                  methoden.forEach(m -> endpunkte.add(m.name() + " " + pfad));
                }
              }
            });
    return endpunkte;
  }

  private void erwarteAbgewieseneAnlage(ObjectNode rumpf) throws Exception {
    assertThat(status(mitRumpf(post(ITEMS), rumpf), pruefung)).isEqualTo(403);
    JsonNode spalten = lese(get(ITEMS).header(TOKEN_HEADER, pruefung));
    assertThat(spalten.findValues("title")).isEmpty();
  }

  private void erwarteGesperrt(AbstractMockHttpServletRequestBuilder<?> aufruf) throws Exception {
    var ergebnis = mvc.perform(aufruf.header(TOKEN_HEADER, pruefung)).andReturn();
    String beschreibung =
        ergebnis.getRequest().getMethod() + " " + ergebnis.getRequest().getRequestURI();
    assertThat(ergebnis.getResponse().getStatus()).as(beschreibung).isEqualTo(403);
    // Der Typ belegt, dass die Positivliste gesperrt hat und nicht zufällig eine andere Regel.
    assertThat(ergebnis.getResponse().getContentAsString(StandardCharsets.UTF_8))
        .as(beschreibung)
        .contains(NICHT_ERLAUBT);
  }

  private int ergaenzen(long id, String titel, @Nullable String text, String token)
      throws Exception {
    return status(mitRumpf(put(ITEMS + "/" + id), karte(titel, text, null)), token);
  }

  private ObjectNode karte(String titel, @Nullable String text, @Nullable String spalte) {
    ObjectNode rumpf = json.createObjectNode().put("title", titel);
    if (text != null) {
      rumpf.put("body", text);
    }
    if (spalte != null) {
      rumpf.put("column", spalte);
    }
    return rumpf;
  }

  private static MockHttpServletRequestBuilder mitKopfzeilen(MockHttpServletRequestBuilder aufruf) {
    return aufruf.header("X-Kit-Strictness", "light").header("X-Kit-Review-Before-Ready", "true");
  }

  private static MockHttpServletRequestBuilder mitRumpf(
      MockHttpServletRequestBuilder aufruf, JsonNode rumpf) {
    return aufruf.contentType("application/json").content(rumpf.toString());
  }

  private MockHttpServletResponse antwort(MockHttpServletRequestBuilder aufruf, String token)
      throws Exception {
    return mvc.perform(aufruf.header(TOKEN_HEADER, token)).andReturn().getResponse();
  }

  private int status(MockHttpServletRequestBuilder aufruf, String token) throws Exception {
    return antwort(aufruf, token).getStatus();
  }

  private JsonNode lese(MockHttpServletRequestBuilder aufruf) throws Exception {
    MockHttpServletResponse antwort = mvc.perform(aufruf).andReturn().getResponse();
    assertThat(antwort.getStatus()).isEqualTo(200);
    return json.readTree(antwort.getContentAsString(StandardCharsets.UTF_8));
  }

  private JsonNode karteAufBoard(String spalte, long id) throws Exception {
    for (JsonNode karte : lese(get(ITEMS).header(TOKEN_HEADER, pruefung)).get(spalte)) {
      if (karte.get("id").asLong() == id) {
        return karte;
      }
    }
    throw new AssertionError("Karte " + id + " fehlt in " + spalte);
  }

  private JsonNode projekt() throws Exception {
    for (JsonNode projekt : lese(get("/api/projects").cookie(owner))) {
      if (projekt.get("id").asLong() == projektId) {
        return projekt;
      }
    }
    throw new AssertionError("Projekt " + projektId + " fehlt in der Liste");
  }

  private MockHttpServletResponse anlegenAlsOwner(String rumpf) throws Exception {
    return mvc.perform(
            post("/api/access-tokens").cookie(owner).contentType("application/json").content(rumpf))
        .andReturn()
        .getResponse();
  }

  private JsonNode angelegt(String pfad, Cookie session, JsonNode rumpf) throws Exception {
    MockHttpServletResponse antwort =
        mvc.perform(mitRumpf(post(pfad).cookie(session), rumpf)).andReturn().getResponse();
    assertThat(antwort.getStatus()).as(pfad).isEqualTo(201);
    return json.readTree(antwort.getContentAsString(StandardCharsets.UTF_8));
  }

  private long board(String name) throws Exception {
    return angelegt(
            "/api/projects/" + projektId + "/boards",
            owner,
            json.createObjectNode().put("name", name))
        .get("id")
        .asLong();
  }

  private String zugang(@Nullable String art, long board) throws Exception {
    return angelegt(
            "/api/access-tokens",
            owner,
            json.createObjectNode()
                .put("name", "Zugang")
                .put("projectId", projektId)
                .put("boardId", board)
                .put("art", art))
        .get("plaintext")
        .asString();
  }

  private long karteAnlegen(long board, String titel) throws Exception {
    long spalte =
        lese(get("/api/boards/" + board).cookie(owner)).get("columns").get(0).get("id").asLong();
    return angelegt(
            "/api/boards/" + board + "/cards",
            owner,
            json.createObjectNode().put("columnId", spalte).put("title", titel))
        .get("id")
        .asLong();
  }
}
