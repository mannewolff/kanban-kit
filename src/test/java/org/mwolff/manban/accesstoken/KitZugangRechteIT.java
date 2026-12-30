package org.mwolff.manban.accesstoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.application.KitKontoService;
import org.mwolff.manban.auth.application.SessionTokens;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.auth.web.security.SessionCookieManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Rechte eines Zugangs des Kits an seinem Board (Issue #2314, Plan #2310 E2, E18, fachlich #2306
 * Kriterium 1 und 3): Er kann, was der gewöhnliche gebundene Zugang des Projektinhabers kann — nur
 * im gebundenen Projekt und nur während einer Anfrage mit diesem Zugang.
 *
 * <p>Der Rechtevergleich ruft jeden Aufruf unter {@code /api/kanban/**} einmal mit einem Zugang des
 * Kits und einmal mit dem gewöhnlichen Zugang des Owners auf, jeden in einer eigenen, gleich
 * aufgebauten Welt, und vergleicht die Statuscodes. Welche Aufrufe es gibt, sagt die
 * API-Beschreibung: Ein neuer Aufruf ohne Eintrag in {@link #aufrufe} macht den Test rot.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KitZugangRechteIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String PLAINTEXT = "plaintext";
  private static final String KANBAN = "/api/kanban";
  private static final String ITEMS = KANBAN + "/items/";
  private static final String PUBLISH_ORDERS = KANBAN + "/publish-orders";
  private static final String STANDING_CONSENT = KANBAN + "/publish-standing-consent";
  private static final String LAUF_WELT = "lauf-welt";
  private static final String LABELS = "/labels";
  private static final String COLUMNS = "columns";
  private static final String NAME = "name";
  private static final String KLAEREN = "kit:clarify";
  private static final String NIGHT = "kit:night";

  /**
   * Aufrufe, deren Statuscode für den Zugang des Kits vom gewöhnlichen Zugang des Owners abweicht,
   * je mit Begründung. Jeder Eintrag muss abweichen, jeder andere Aufruf muss gleich antworten.
   */
  private static final Map<String, String> BEGRUENDETE_ABWEICHUNGEN =
      Map.of(
          "PATCH /api/kanban/items/{id}/comments/{commentId}",
          // Ersetzen darf nur der Autor, auch kein Owner einen fremden Kommentar
          // (CommentService). Der Kommentar der Welt stammt von der Person des Owners, die auch
          // den gewöhnlichen Zugang hält; für das Kit ist er fremd. Seinen eigenen Kommentar
          // ersetzt der Zugang des Kits: kitZugangErsetztSeinenEigenenKommentar.
          "Ersetzen darf nur der Autor; der Kommentar gehört der Person des Owners");

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private KitKontoService kitKonto;
  @Autowired private SessionTokens sessionTokens;
  @Autowired private JdbcTemplate jdbc;

  /**
   * Eine Welt: ein Projekt mit Board, zwei Karten, einem Kommentar und einem Anhang der
   * Owner-Sitzung und den Labels, dazu ein Zugang des Kits und ein gewöhnlicher gebundener Zugang
   * des Owners, der den Veröffentlichungsauftrag {@code lauf-welt} angelegt hat.
   */
  private record Welt(
      long projekt,
      long board,
      long karte,
      int nummer,
      int zweiteNummer,
      long kommentar,
      long anhang,
      long auftrag,
      Cookie owner,
      String kit,
      String gewoehnlich) {}

  /** Ein Aufruf unter {@code /api/kanban/**}: Name wie in der API-Beschreibung und die Anfrage. */
  private record Aufruf(
      String name, Function<Welt, AbstractMockHttpServletRequestBuilder<?>> anfrage) {}

  // --- Rechtevergleich -------------------------------------------------------

  @Test
  @DisplayName("Jeder Kanban-Aufruf antwortet dem Kit-Zugang wie dem Zugang des Owners")
  void kitZugangAntwortetWieDerZugangDesOwners() throws Exception {
    // Given: zwei gleich gebaute Welten, damit jede Seite dieselbe Folge von Zuständen sieht.
    Welt mitKit = welt("vergleich-kit");
    Welt mitOwner = welt("vergleich-owner");

    // When
    Map<String, Integer> kit = new LinkedHashMap<>();
    Map<String, Integer> owner = new LinkedHashMap<>();
    for (Aufruf aufruf : aufrufe()) {
      kit.put(aufruf.name(), antwortcode(aufruf.anfrage().apply(mitKit), mitKit.kit()));
      owner.put(
          aufruf.name(), antwortcode(aufruf.anfrage().apply(mitOwner), mitOwner.gewoehnlich()));
    }

    // Then
    List<String> abweichend = new ArrayList<>();
    kit.forEach(
        (name, code) -> {
          if (!code.equals(owner.get(name))) {
            abweichend.add("%s: Kit %d, Owner %d".formatted(name, code, owner.get(name)));
          }
        });
    assertThat(abweichend)
        .as("Abweichungen; erwartet nur %s", BEGRUENDETE_ABWEICHUNGEN.keySet())
        .extracting(zeile -> zeile.substring(0, zeile.indexOf(':')))
        .containsExactlyInAnyOrderElementsOf(BEGRUENDETE_ABWEICHUNGEN.keySet());
    assertThat(owner)
        .as("Der Vergleich trägt nur, wenn der Zugang des Owners durchkommt: %s", owner)
        .allSatisfy((name, code) -> assertThat(code).as(name).isBetween(200, 499))
        .containsEntry("GET /api/kanban/items", 200)
        .containsEntry("GET /api/kanban/attachments/limits", 200)
        .containsEntry("GET /api/kanban/dialog-items", 200)
        .containsEntry("POST /api/kanban/items", 201)
        .containsEntry("POST /api/kanban/items/{id}/attachments", 403)
        .containsEntry("PUT /api/kanban/items/{id}/move", 200)
        .containsEntry("POST /api/kanban/items/{id}/comments", 201)
        .containsEntry("POST /api/kanban/night-runs", 200)
        .containsEntry("POST /api/kanban/publish-orders", 201)
        .containsEntry("GET /api/kanban/publish-orders/{runId}", 200)
        .containsEntry("POST /api/kanban/publish-orders/{id}/state", 204)
        .containsEntry("POST /api/kanban/publish-orders/{id}/confirmation", 403)
        .containsEntry("POST /api/kanban/publish-orders/{id}/phrase-confirmation", 403)
        .containsEntry("GET /api/kanban/publish-standing-consent", 200)
        .containsEntry("POST /api/kanban/publish-standing-consent", 403)
        .containsEntry("DELETE /api/kanban/publish-standing-consent", 403);
  }

  @Test
  @DisplayName("Der Vergleich deckt jeden Aufruf unter /api/kanban der API-Beschreibung ab")
  void vergleichDecktJedenKanbanAufrufAb() throws Exception {
    // Given
    Cookie admin = plattformAdmin();
    JsonNode beschreibung = lesen(mvc.perform(get("/api/openapi").cookie(admin)));

    // When
    Set<String> beschrieben = new TreeSet<>();
    beschreibung
        .get("paths")
        .properties()
        .forEach(
            pfad -> {
              if (pfad.getKey().startsWith(KANBAN + "/")) {
                pfad.getValue()
                    .properties()
                    .forEach(
                        methode ->
                            beschrieben.add(
                                methode.getKey().toUpperCase(Locale.ROOT) + " " + pfad.getKey()));
              }
            });

    // Then
    assertThat(aufrufe()).extracting(Aufruf::name).containsExactlyInAnyOrderElementsOf(beschrieben);
  }

  @Test
  @DisplayName("Seinen eigenen Kommentar ersetzt der Kit-Zugang wie der Owner den seinen")
  void kitZugangErsetztSeinenEigenenKommentar() throws Exception {
    // Given
    Welt welt = welt("eigener-kommentar");
    String kommentare = ITEMS + welt.karte() + "/comments";
    mvc.perform(
            post(kommentare)
                .header(TOKEN_HEADER, welt.kit())
                .contentType(JSON)
                .content("{\"body\":\"vom Kit\"}"))
        .andExpect(status().isCreated());
    long eigener =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT max(id) FROM comment WHERE card_id = ?", Long.class, welt.karte()));

    // When / Then
    mvc.perform(
            patch(kommentare + "/" + eigener)
                .header(TOKEN_HEADER, welt.kit())
                .contentType(JSON)
                .content("{\"body\":\"ersetzt\"}"))
        .andExpect(status().isNoContent());
  }

  // --- Grenzen ---------------------------------------------------------------

  @Test
  @DisplayName("Ein Kit-Zugang eines anderen Boards oder Projekts erreicht die Karte nicht")
  void kitZugangEinesAnderenBoardsOderProjektsHatKeinenZugriff() throws Exception {
    // Given
    Welt welt = welt("grenze");
    long zweitesBoard = board(welt.owner(), welt.projekt(), "Zweites Board").get("id").asLong();
    String anderesBoard = kitZugang(welt.owner(), welt.projekt(), zweitesBoard);
    String anderesProjekt = welt("grenze-fremd").kit();

    // When / Then
    for (String fremd : List.of(anderesBoard, anderesProjekt)) {
      mvc.perform(get(ITEMS + welt.karte() + "/comments").header(TOKEN_HEADER, fremd))
          .andExpect(status().isNotFound());
      mvc.perform(
              put(ITEMS + welt.karte() + "/move")
                  .header(TOKEN_HEADER, fremd)
                  .contentType(JSON)
                  .content("{\"column\":\"READY\",\"position\":0}"))
          .andExpect(status().isNotFound());
      mvc.perform(
              post(ITEMS + welt.karte() + "/comments")
                  .header(TOKEN_HEADER, fremd)
                  .contentType(JSON)
                  .content("{\"body\":\"fremd\"}"))
          .andExpect(status().isNotFound());
    }
    assertThat(kommentare(welt.karte())).isEqualTo(1);
  }

  @Test
  @DisplayName("Nach der Anfrage mit dem Kit-Zugang hat das Kit-Konto keine Rechte")
  void nachDerAnfrageGeltenKeineRechte() throws Exception {
    // Given: eine Anfrage mit dem Zugang des Kits geht durch.
    Welt welt = welt("danach");
    mvc.perform(
            post(ITEMS + welt.karte() + "/comments")
                .header(TOKEN_HEADER, welt.kit())
                .contentType(JSON)
                .content("{\"body\":\"mit Zugang\"}"))
        .andExpect(status().isCreated());
    Cookie kitSitzung =
        new Cookie(SessionCookieManager.COOKIE_NAME, sessionTokens.issue(kitKonto.kitKontoId()));

    // When: die nächste Anfrage meldet sich mit derselben Kennung an, ohne Zugang.
    int lesen =
        mvc.perform(get("/api/cards/" + welt.karte() + "/comments").cookie(kitSitzung))
            .andReturn()
            .getResponse()
            .getStatus();
    int schreiben =
        mvc.perform(
                post("/api/cards/" + welt.karte() + "/comments")
                    .cookie(kitSitzung)
                    .contentType(JSON)
                    .content("{\"body\":\"ohne Zugang\"}"))
            .andReturn()
            .getResponse()
            .getStatus();

    // Then
    assertThat(List.of(lesen, schreiben)).allSatisfy(code -> assertThat(code).isIn(401, 403, 404));
    assertThat(kommentare(welt.karte())).isEqualTo(2);
  }

  @Test
  @DisplayName("Freigabe-Labels nimmt der Kit-Zugang so wenig ab wie ein gewöhnlicher Zugang")
  void freigabeLabelsBleibenFuerDenKitZugangGesperrt() throws Exception {
    // Given
    Welt welt = welt("freigabe");

    for (String zugang : List.of(welt.kit(), welt.gewoehnlich())) {
      // When / Then: Die Maschine setzt kit:clarify, abnehmen darf nur der Mensch.
      mvc.perform(labelSetzen(welt.karte(), zugang, KLAEREN)).andExpect(status().isNoContent());
      mvc.perform(labelAbnehmen(welt.karte(), zugang, KLAEREN)).andExpect(status().isForbidden());
      // kit:night setzt nur der Mensch.
      mvc.perform(labelSetzen(welt.karte(), zugang, NIGHT)).andExpect(status().isForbidden());
    }
    assertThat(labelsDerKarte(welt.karte())).containsExactly(KLAEREN);
  }

  // --- Aufrufe ---------------------------------------------------------------

  /** Jeder Aufruf unter {@code /api/kanban/**}, in der Reihenfolge des Vergleichs. */
  private static List<Aufruf> aufrufe() {
    return List.of(
        new Aufruf("GET /api/kanban/access", w -> get(KANBAN + "/access")),
        // Die Grenzen darf jeder gebundene Zugang abfragen (Issue #2518).
        new Aufruf("GET /api/kanban/attachments/limits", w -> get(KANBAN + "/attachments/limits")),
        new Aufruf("GET /api/kanban/items", w -> get(KANBAN + "/items")),
        new Aufruf("GET /api/kanban/dialog-items", w -> get(KANBAN + "/dialog-items")),
        new Aufruf(
            "GET /api/kanban/items/by-number/{number}",
            w -> get(ITEMS + "by-number/" + w.nummer())),
        new Aufruf(
            "GET /api/kanban/items/by-number/{number}/lineage",
            w -> get(ITEMS + "by-number/" + w.nummer() + "/lineage")),
        new Aufruf("GET /api/kanban/search", w -> get(KANBAN + "/search").param("q", "Karte")),
        new Aufruf("GET /api/kanban/labels", w -> get(KANBAN + LABELS)),
        new Aufruf("GET /api/kanban/epics", w -> get(KANBAN + "/epics")),
        new Aufruf(
            "GET /api/kanban/items/{id}/comments", w -> get(ITEMS + w.karte() + "/comments")),
        new Aufruf(
            "GET /api/kanban/items/{id}/activity", w -> get(ITEMS + w.karte() + "/activity")),
        new Aufruf(
            "GET /api/kanban/items/{id}/attachments", w -> get(ITEMS + w.karte() + "/attachments")),
        new Aufruf(
            "GET /api/kanban/items/{id}/attachments/{attachmentId}",
            w -> get(ITEMS + w.karte() + "/attachments/" + w.anhang())),
        // Hochladen darf allein der Zugang der Desktop-App (Issue #2517): Beide Zugänge sehen
        // dieselbe Absage. Die Datei ist dabei, sonst verglichen sie nur das fehlende Feld (400).
        new Aufruf(
            "POST /api/kanban/items/{id}/attachments",
            w -> multipart(ITEMS + w.karte() + "/attachments").file(notiz())),
        new Aufruf(
            "POST /api/kanban/items",
            w -> mitRumpf(post(KANBAN + "/items"), "{\"title\":\"Neu\",\"direct\":true}")),
        new Aufruf(
            "PUT /api/kanban/items/{id}",
            w ->
                mitRumpf(
                    put(ITEMS + w.karte()), "{\"title\":\"Geändert\",\"body\":\"Neuer Text\"}")),
        new Aufruf(
            "PUT /api/kanban/items/{id}/move",
            w ->
                mitRumpf(
                    put(ITEMS + w.karte() + "/move"), "{\"column\":\"READY\",\"position\":0}")),
        new Aufruf(
            "PUT /api/kanban/items/{id}/dependencies",
            w ->
                mitRumpf(
                    put(ITEMS + w.karte() + "/dependencies"),
                    "{\"dependsOn\":[%d]}".formatted(w.zweiteNummer()))),
        new Aufruf(
            "POST /api/kanban/items/{id}/labels",
            w -> mitRumpf(post(ITEMS + w.karte() + LABELS), "{\"name\":\"Bug\"}")),
        new Aufruf(
            "DELETE /api/kanban/items/{id}/labels",
            w -> delete(ITEMS + w.karte() + LABELS).param(NAME, "Bug")),
        new Aufruf(
            "POST /api/kanban/items/{id}/comments",
            w -> mitRumpf(post(ITEMS + w.karte() + "/comments"), "{\"body\":\"Laufstand\"}")),
        new Aufruf(
            "PATCH /api/kanban/items/{id}/comments/{commentId}",
            w ->
                mitRumpf(
                    patch(ITEMS + w.karte() + "/comments/" + w.kommentar()),
                    "{\"body\":\"Ersetzt\"}")),
        new Aufruf(
            "POST /api/kanban/night-runs",
            w ->
                mitRumpf(
                    post(KANBAN + "/night-runs"),
                    """
                    {"startedAt":"2026-11-15T01:00:00Z","mode":"CHAIN","durationMs":60000,
                     "processedCount":0,"skippedCount":0,"unparsedCount":0,"complete":true,
                     "items":[]}""")),
        new Aufruf(
            "POST /api/kanban/night-runs/ready-assessment",
            w ->
                mitRumpf(
                    post(KANBAN + "/night-runs/ready-assessment"),
                    """
                    {"assessedAt":"2026-11-15T01:00:00Z","runStartedAt":"2026-11-15T00:59:00Z",
                     "label":"kit:nightrun","entries":[]}""")),
        new Aufruf(
            "POST /api/kanban/deployments",
            w ->
                mitRumpf(
                    post(KANBAN + "/deployments"),
                    """
                    {"attemptId":"versuch-1","outcome":"SUCCESS",
                     "finishedAt":"2026-11-26T11:00:00Z","revision":"rev-1","commits":[]}""")),
        new Aufruf("GET /api/kanban/deployments/latest", w -> get(KANBAN + "/deployments/latest")),
        new Aufruf(
            "POST /api/kanban/code-analysis-measurements",
            w ->
                mitRumpf(
                    post(KANBAN + "/code-analysis-measurements"),
                    """
                    {"publishedAt":"2026-11-26T11:00:00Z","publishedCommit":"3f2c1a9e",
                     "baseCommit":"1b9c9a24","kitVersion":"3.21.1","counts":false,
                     "reason":"cards-removed","cards":0}""")),
        new Aufruf(
            "POST /api/kanban/fremdboard/anstoss",
            w -> mitRumpf(post(KANBAN + "/fremdboard/anstoss"), "{\"nummer\":42}")),
        new Aufruf(
            "POST /api/kanban/publish-orders",
            w -> mitRumpf(post(PUBLISH_ORDERS), auftragsRumpf("lauf-vergleich"))),
        new Aufruf(
            "GET /api/kanban/publish-orders/{runId}", w -> get(PUBLISH_ORDERS + "/" + LAUF_WELT)),
        new Aufruf(
            "POST /api/kanban/publish-orders/{id}/state",
            w ->
                mitRumpf(
                    post(PUBLISH_ORDERS + "/" + w.auftrag() + "/state"),
                    "{\"state\":\"open\",\"text\":\"wartet\"}")),
        // Bestätigen darf allein der Zugang der Desktop-App: Beide Zugänge sehen dieselbe Absage.
        new Aufruf(
            "POST /api/kanban/publish-orders/{id}/confirmation",
            w -> post(PUBLISH_ORDERS + "/" + w.auftrag() + "/confirmation")),
        // Ebenso das Tippen der Phrase (Issue #2350): nur der Zugang der Desktop-App.
        new Aufruf(
            "POST /api/kanban/publish-orders/{id}/phrase-confirmation",
            w ->
                mitRumpf(
                    post(PUBLISH_ORDERS + "/" + w.auftrag() + "/phrase-confirmation"),
                    "{\"mergeProduction\":false}")),
        // Die dauerhafte Zustimmung (Issue #2483): Lesen dürfen beide, zustimmen und widerrufen
        // allein der Zugang der Desktop-App — beide Zugänge sehen dieselbe Absage.
        new Aufruf("GET /api/kanban/publish-standing-consent", w -> get(STANDING_CONSENT)),
        new Aufruf("POST /api/kanban/publish-standing-consent", w -> post(STANDING_CONSENT)),
        new Aufruf("DELETE /api/kanban/publish-standing-consent", w -> delete(STANDING_CONSENT)));
  }

  private static String auftragsRumpf(String runId) {
    return """
        {"runId":"%s","commit":"3f2c1a9e","mergeProduction":false,"requestedOn":"rechner",
         "requestedAt":"2026-12-11T20:30:00Z","expiresAt":"2099-12-11T21:30:00Z"}"""
        .formatted(runId);
  }

  private static MockHttpServletRequestBuilder mitRumpf(
      MockHttpServletRequestBuilder anfrage, String rumpf) {
    return anfrage.contentType(JSON).content(rumpf);
  }

  private int antwortcode(AbstractMockHttpServletRequestBuilder<?> anfrage, String zugang)
      throws Exception {
    return mvc.perform(anfrage.header(TOKEN_HEADER, zugang)).andReturn().getResponse().getStatus();
  }

  private static MockHttpServletRequestBuilder labelSetzen(long karte, String zugang, String name) {
    return post(ITEMS + karte + LABELS)
        .header(TOKEN_HEADER, zugang)
        .contentType(JSON)
        .content("{\"name\":\"%s\"}".formatted(name));
  }

  private static MockHttpServletRequestBuilder labelAbnehmen(
      long karte, String zugang, String name) {
    return delete(ITEMS + karte + LABELS).header(TOKEN_HEADER, zugang).param(NAME, name);
  }

  private static MockMultipartFile notiz() {
    return new MockMultipartFile(
        "file", "notiz.txt", "text/plain", "Inhalt".getBytes(StandardCharsets.UTF_8));
  }

  // --- Aufbau ----------------------------------------------------------------

  private Cookie plattformAdmin() {
    return anmeldung.anmelden("kit-rechte-plattform-admin@example.com", PlatformRole.ADMIN);
  }

  private Welt welt(String kennung) throws Exception {
    String ownerEmail = "kit-rechte-" + kennung + "@example.com";
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    long projekt =
        lesen(
                mvc.perform(
                        post("/api/projects")
                            .cookie(plattformAdmin())
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}"
                                    .formatted("Rechte " + kennung, ownerEmail)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    JsonNode board = board(owner, projekt, "Board");
    long boardId = board.get("id").asLong();
    long spalte = board.get(COLUMNS).get(0).get("id").asLong();
    long karte = karte(owner, boardId, spalte, "Karte");
    long zweite = karte(owner, boardId, spalte, "Zweite Karte");
    long kommentar =
        id(sitzung(owner, post("/api/cards/" + karte + "/comments"), "{\"body\":\"Kommentar\"}"));
    long anhang =
        id(
            mvc.perform(
                    multipart("/api/cards/" + karte + "/attachments").file(notiz()).cookie(owner))
                .andExpect(status().isCreated()));
    for (String label : List.of("Bug", KLAEREN, NIGHT)) {
      sitzung(
          owner,
          post("/api/boards/" + boardId + LABELS),
          "{\"name\":\"%s\",\"color\":\"#c62828\"}".formatted(label));
    }
    String gewoehnlich =
        lesen(
                sitzung(
                    owner,
                    post("/api/access-tokens"),
                    "{\"name\":\"CI\",\"projectId\":%d,\"boardId\":%d}"
                        .formatted(projekt, boardId)))
            .get(PLAINTEXT)
            .asString();
    long auftrag =
        id(
            mvc.perform(
                    mitRumpf(post(PUBLISH_ORDERS), auftragsRumpf(LAUF_WELT))
                        .header(TOKEN_HEADER, gewoehnlich))
                .andExpect(status().isCreated()));
    return new Welt(
        projekt,
        boardId,
        karte,
        nummer(karte),
        nummer(zweite),
        kommentar,
        anhang,
        auftrag,
        owner,
        kitZugang(owner, projekt, boardId),
        gewoehnlich);
  }

  private JsonNode board(Cookie owner, long projekt, String name) throws Exception {
    return lesen(
        sitzung(
            owner,
            post("/api/projects/" + projekt + "/boards"),
            "{\"name\":\"%s\"}".formatted(name)));
  }

  private long karte(Cookie owner, long board, long spalte, String titel) throws Exception {
    return id(
        sitzung(
            owner,
            post("/api/boards/" + board + "/cards"),
            "{\"columnId\":%d,\"title\":\"%s\"}".formatted(spalte, titel)));
  }

  private String kitZugang(Cookie owner, long projekt, long board) throws Exception {
    return lesen(
            sitzung(
                owner,
                post("/api/access-tokens/kit"),
                "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner im Keller\"}"
                    .formatted(projekt, board)))
        .get(PLAINTEXT)
        .asString();
  }

  private ResultActions sitzung(Cookie session, MockHttpServletRequestBuilder anfrage, String rumpf)
      throws Exception {
    return mvc.perform(anfrage.cookie(session).contentType(JSON).content(rumpf))
        .andExpect(status().is2xxSuccessful());
  }

  private JsonNode lesen(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }

  private long id(ResultActions antwort) throws Exception {
    return lesen(antwort).get("id").asLong();
  }

  private int nummer(long karte) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT number FROM card WHERE id = ?", Integer.class, karte));
  }

  private int kommentare(long karte) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM comment WHERE card_id = ?", Integer.class, karte));
  }

  private List<String> labelsDerKarte(long karte) {
    return jdbc.queryForList(
        "SELECT l.name FROM card_label cl JOIN label l ON l.id = cl.label_id WHERE cl.card_id = ?",
        String.class,
        karte);
  }
}
