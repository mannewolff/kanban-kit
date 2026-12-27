package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.FremdesBoardException;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Die dauerhafte Zustimmung über den Browser (Issue #2481, Plan #2477 E5 bis E7, E10, E13, E16;
 * fachlich #2476 Kriterien 1, 3 bis 8): zustimmen, widerrufen und lesen mit Anmeldung; dazu über
 * die Zugänge (Issue #2483, Plan #2477 E8, E9, E16; Kriterien 3, 6 und 9): Das Kit liest den Stand,
 * die Desktop-App stimmt für ihren Inhaber zu und widerruft.
 */
// PMD.TooManyMethods, PMD.GodClass: Browser- und Zugangsweg derselben Zustimmung gehören in eine
// Klasse, damit jedes Szenario beide Seiten am selben Stand prüft; die Breite misst die Szenarien
// aus #2481 und #2483, nicht eine Klasse mit zu vielen Aufgaben.
@SuppressWarnings({"PMD.TooManyMethods", "PMD.GodClass"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class StandingConsentIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String HISTORY = "history";
  private static final String CONSENT = "consent";
  private static final String USER_ID = "userId";
  private static final String ELIGIBLE = "eligible";
  private static final String ACCESS = "access";
  private static final String KANBAN_PFAD = "/api/kanban/publish-standing-consent";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private JdbcTemplate jdbc;

  /** Ein Projekt mit Board und je einer Person jeder Rolle. */
  private record Welt(
      long projekt,
      long board,
      Cookie owner,
      long ownerId,
      Cookie admin,
      long adminId,
      Cookie member,
      long memberId,
      Cookie viewer,
      Cookie kunde,
      long kundeId) {}

  // --- Szenarien -------------------------------------------------------------

  @Test
  @DisplayName("Szenario: Eine Person ohne Freigaberecht will zustimmen")
  void einePersonOhneFreigaberechtWillZustimmen() throws Exception {
    // Angenommen für eine Tafel besteht keine Zustimmung
    Welt welt = welt("ohne-recht-zustimmen");
    // Und eine Person ist Mitglied des Projekts und steht nicht auf der Liste
    aufDieListe(welt, welt.kundeId());

    // Wenn sie versucht, auf Dauer zuzustimmen
    int code = antwortcode(zustimmen(welt.board()).cookie(welt.member()));

    // Dann weist die Tafel den Versuch ab
    assertThat(code).isEqualTo(403);
    // Und es besteht weiter keine Zustimmung
    JsonNode stand = lesen(welt.board(), welt.owner());
    assertThat(stand.get(CONSENT).isNull()).isTrue();
    assertThat(stand.get(HISTORY)).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Eine Person ohne Freigaberecht will widerrufen")
  void einePersonOhneFreigaberechtWillWiderrufen() throws Exception {
    // Angenommen für eine Tafel besteht eine Zustimmung von Manne
    Welt welt = welt("ohne-recht-widerrufen");
    aufDieListe(welt, welt.kundeId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.kunde()));
    // Und ein Mitglied steht nicht auf der Liste und ist weder Owner noch Admin

    // Wenn es die Zustimmung widerrufen will, ebenso der Plattform-Admin ohne eigene Rolle
    int mitglied = antwortcode(widerrufen(welt.board()).cookie(welt.member()));
    int plattformAdmin = antwortcode(widerrufen(welt.board()).cookie(plattformAdmin()));

    // Dann weist die Tafel den Versuch ab
    assertThat(mitglied).isEqualTo(403);
    assertThat(plattformAdmin).isEqualTo(403);
    // Und die Zustimmung besteht weiter
    JsonNode stand = lesen(welt.board(), welt.owner());
    assertThat(stand.get(CONSENT).get(USER_ID).asLong()).isEqualTo(welt.kundeId());
    assertThat(stand.get(CONSENT).get("eligible").asBoolean()).isTrue();
    assertThat(stand.get(HISTORY))
        .singleElement()
        .satisfies(e -> assertThat(e.get("end").isNull()).isTrue());
  }

  // --- Zustimmen, widerrufen, lesen ------------------------------------------

  @Test
  @DisplayName("Eine Person auf der Liste stimmt zu und widerruft; der Viewer liest den Verlauf")
  void einePersonAufDerListeStimmtZuUndWiderruft() throws Exception {
    // Given
    Welt welt = welt("zustimmen");
    aufDieListe(welt, welt.memberId());

    // When: zustimmen
    JsonNode nachZustimmen =
        inhalt(
            mvc.perform(zustimmen(welt.board()).cookie(welt.member()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consent.userId").value(welt.memberId()))
                .andExpect(jsonPath("$.consent.access").value("SESSION"))
                .andExpect(jsonPath("$.consent.eligible").value(true)));

    // Then: Der Viewer sieht Name, Zeitpunkt und Weg.
    assertThat(nachZustimmen.get(HISTORY)).hasSize(1);
    JsonNode imViewer = lesen(welt.board(), welt.viewer());
    JsonNode consent = imViewer.get(CONSENT);
    assertThat(consent.get("name").asString()).isNotBlank();
    assertThat(Instant.parse(consent.get("at").asString())).isBeforeOrEqualTo(Instant.now());
    assertThat(consent.get("access").asString()).isEqualTo("SESSION");
    assertThat(imViewer.get("mayConsent").asBoolean()).isFalse();
    assertThat(imViewer.get("mayRevoke").asBoolean()).isFalse();
    assertThat(imViewer.get("approversDefined").asBoolean()).isTrue();
    assertThat(imViewer.get("available").asBoolean()).isTrue();

    // When: widerrufen
    mvc.perform(widerrufen(welt.board()).cookie(welt.member())).andExpect(status().isNoContent());

    // Then
    JsonNode nachWiderruf = lesen(welt.board(), welt.viewer());
    assertThat(nachWiderruf.get(CONSENT).isNull()).isTrue();
    JsonNode ende = nachWiderruf.get(HISTORY).get(0).get("end");
    assertThat(ende.get(USER_ID).asLong()).isEqualTo(welt.memberId());
    assertThat(ende.get("access").asString()).isEqualTo("SESSION");
    assertThat(ende.get("reason").asString()).isEqualTo("revoked");
    assertThat(ende.get("at").isNull()).isFalse();
  }

  @Test
  @DisplayName("Ein Owner ohne Listeneintrag widerruft; der Verlauf nennt beide Personen")
  void einOwnerOhneListeneintragWiderruft() throws Exception {
    // Given
    Welt welt = welt("owner-widerruft");
    aufDieListe(welt, welt.memberId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));
    assertThat(lesen(welt.board(), welt.owner()).get("mayRevoke").asBoolean()).isTrue();

    // When
    mvc.perform(widerrufen(welt.board()).cookie(welt.owner())).andExpect(status().isNoContent());

    // Then
    JsonNode eintrag = lesen(welt.board(), welt.kunde()).get(HISTORY).get(0);
    assertThat(eintrag.get(USER_ID).asLong()).isEqualTo(welt.memberId());
    assertThat(eintrag.get("at").isNull()).isFalse();
    assertThat(eintrag.get("end").get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(eintrag.get("end").get("at").isNull()).isFalse();
  }

  @Test
  @DisplayName("Owner, Mitglied, Viewer, Kunde und Plattform-Admin lesen die Zustimmung")
  void alleImProjektLesenDieZustimmung() throws Exception {
    // Given
    Welt welt = welt("lesen");
    aufDieListe(welt, welt.adminId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.admin()));

    // When / Then
    for (Cookie wer :
        List.of(welt.owner(), welt.member(), welt.viewer(), welt.kunde(), plattformAdmin())) {
      assertThat(lesen(welt.board(), wer).get(CONSENT).get(USER_ID).asLong())
          .isEqualTo(welt.adminId());
    }
    assertThat(lesen(welt.board(), welt.admin()).get("mayConsent").asBoolean()).isTrue();
    assertThat(lesen(welt.board(), welt.member()).get("mayConsent").asBoolean()).isFalse();
  }

  @Test
  @DisplayName("Zweites Zustimmen und Widerruf ohne offene Zustimmung ändern den Verlauf nicht")
  void zweitesZustimmenUndLeererWiderrufAendernNichts() throws Exception {
    // Given
    Welt welt = welt("zweimal");
    aufDieListe(welt, welt.memberId());
    aufDieListe(welt, welt.adminId());
    // Ein Widerruf ohne offene Zustimmung: 204, nichts im Verlauf.
    mvc.perform(widerrufen(welt.board()).cookie(welt.owner())).andExpect(status().isNoContent());
    assertThat(lesen(welt.board(), welt.owner()).get(HISTORY)).isEmpty();
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));

    // When: Eine zweite Person auf der Liste stimmt zu.
    JsonNode antwort =
        inhalt(
            mvc.perform(zustimmen(welt.board()).cookie(welt.admin())).andExpect(status().isOk()));

    // Then: Die bestehende Zustimmung bleibt und wird genannt.
    assertThat(antwort.get(CONSENT).get(USER_ID).asLong()).isEqualTo(welt.memberId());
    assertThat(antwort.get(HISTORY)).hasSize(1);

    // When: widerrufen und noch einmal widerrufen
    mvc.perform(widerrufen(welt.board()).cookie(welt.admin())).andExpect(status().isNoContent());
    mvc.perform(widerrufen(welt.board()).cookie(welt.admin())).andExpect(status().isNoContent());

    // Then: Der zweite Widerruf schreibt nichts.
    JsonNode verlauf = lesen(welt.board(), welt.owner()).get(HISTORY);
    assertThat(verlauf).hasSize(1);
    assertThat(verlauf.get(0).get("end").get(USER_ID).asLong()).isEqualTo(welt.adminId());
  }

  @Test
  @DisplayName("Wer nicht Mitglied ist, bekommt an allen drei Aufrufen 404")
  void nichtmitgliedBekommt404() throws Exception {
    Welt welt = welt("fremd");
    aufDieListe(welt, welt.memberId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));
    Cookie fremd = anmeldung.anmelden("zustimmung-fremd-x@example.com", PlatformRole.USER);

    for (MockHttpServletRequestBuilder anfrage :
        List.of(get(pfad(welt.board())), zustimmen(welt.board()), widerrufen(welt.board()))) {
      assertThat(antwortcode(anfrage.cookie(fremd))).isEqualTo(404);
    }
    assertThat(lesen(welt.board(), welt.owner()).get(CONSENT).isNull()).isFalse();
  }

  @Test
  @DisplayName("Fremdes Board: nicht verfügbar, Zustimmen und Widerrufen 409")
  void fremdesBoard() throws Exception {
    // Given
    Welt welt = welt("fremdboard");
    aufDieListe(welt, welt.memberId());
    verbindeMitFremdemBoard(welt.projekt(), welt.board());

    // When / Then
    JsonNode stand = lesen(welt.board(), welt.member());
    assertThat(stand.get("available").asBoolean()).isFalse();
    assertThat(stand.get("mayConsent").asBoolean()).isFalse();
    assertThat(stand.get("mayRevoke").asBoolean()).isFalse();
    for (MockHttpServletRequestBuilder anfrage :
        List.of(zustimmen(welt.board()), widerrufen(welt.board()))) {
      mvc.perform(anfrage.cookie(welt.member()))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.type").value(FremdesBoardException.PROBLEM_TYP));
    }
    assertThat(lesen(welt.board(), welt.owner()).get(HISTORY)).isEmpty();
  }

  @Test
  @DisplayName("Archivierte Tafel: 404 beim Schreiben, nach dem Wiederherstellen neu zustimmen")
  void archivierteTafel() throws Exception {
    // Given
    Welt welt = welt("archiv");
    aufDieListe(welt, welt.memberId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));
    erfolgreich(delete("/api/boards/" + welt.board()).cookie(welt.owner()));

    // When / Then: Zustimmen und Widerrufen finden die Tafel nicht.
    for (MockHttpServletRequestBuilder anfrage :
        List.of(zustimmen(welt.board()), widerrufen(welt.board()))) {
      assertThat(antwortcode(anfrage.cookie(welt.member()))).isEqualTo(404);
    }

    // When: wiederherstellen und neu zustimmen
    erfolgreich(post("/api/boards/" + welt.board() + "/restore").cookie(welt.owner()));
    // Die beendete Zustimmung steht weiter als Stand (E9), zählt aber nicht mehr (E16).
    assertThat(lesen(welt.board(), welt.member()).get(CONSENT).get("eligible").asBoolean())
        .isFalse();
    JsonNode antwort =
        inhalt(
            mvc.perform(zustimmen(welt.board()).cookie(welt.member())).andExpect(status().isOk()));

    // Then: Die alte Zustimmung endete mit dem Archivieren, die neue zählt.
    assertThat(antwort.get(CONSENT).get("eligible").asBoolean()).isTrue();
    JsonNode verlauf = antwort.get(HISTORY);
    assertThat(verlauf).hasSize(2);
    assertThat(verlauf.get(0).get("end").isNull()).isTrue();
    assertThat(verlauf.get(1).get("end").get("reason").asString()).isEqualTo("board-archived");
  }

  @Test
  @DisplayName("Ohne Anmeldung im Browser werden alle drei Aufrufe abgewiesen")
  void ohneAnmeldungImBrowserAbgewiesen() throws Exception {
    // Given: eine Zustimmung und vier Zugänge des Owners — ungebunden, gebunden, Kit und App.
    Welt welt = welt("zugaenge");
    aufDieListe(welt, welt.ownerId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.owner()));
    String board = "\"projectId\":%d,\"boardId\":%d".formatted(welt.projekt(), welt.board());
    List<String> zugaenge =
        List.of(
            token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}"),
            token(welt.owner(), "/api/access-tokens", "{\"name\":\"CI\"," + board + "}"),
            token(welt.owner(), "/api/access-tokens/kit", "{\"name\":\"Rechner\"," + board + "}"),
            token(welt.owner(), "/api/access-tokens/app", "{" + board + "}"));

    // When / Then
    for (MockHttpServletRequestBuilder anfrage : aufrufe(welt.board())) {
      assertThat(antwortcode(anfrage)).isEqualTo(401);
    }
    for (String zugang : zugaenge) {
      for (MockHttpServletRequestBuilder anfrage : aufrufe(welt.board())) {
        assertThat(antwortcode(anfrage.header(TOKEN_HEADER, zugang))).isEqualTo(403);
      }
    }
    JsonNode stand = lesen(welt.board(), welt.owner());
    assertThat(stand.get(CONSENT).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(stand.get(HISTORY)).hasSize(1);
  }

  // --- Über die Zugänge von Kit und Desktop-App (Issue #2483) -----------------

  @Test
  @DisplayName("Szenario: Eine berechtigte Person stimmt auf Dauer zu")
  void eineBerechtigtePersonStimmtAufDauerZu() throws Exception {
    // Angenommen Manne steht auf der Liste der Freigabeberechtigten
    Welt welt = welt("kit-zustimmen");
    aufDieListe(welt, welt.ownerId());
    String app = appZugang(welt, welt.owner());
    String kit = kitZugang(welt);

    // Wenn er im Leitstand der Tafel dem Veröffentlichen auf Dauer zustimmt — in der Desktop-App
    Instant vorher = Instant.now();
    mvc.perform(post(KANBAN_PFAD).header(TOKEN_HEADER, app))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approversDefined").value(true))
        .andExpect(jsonPath("$.consent.userId").value(welt.ownerId()))
        .andExpect(jsonPath("$.consent.access").value("APP"))
        .andExpect(jsonPath("$.consent.eligible").value(true));

    // Dann zeigt die Tafel jedem im Projekt seinen Namen, den Zeitpunkt und den Weg
    JsonNode imViewer = lesen(welt.board(), welt.viewer()).get(CONSENT);
    assertThat(imViewer.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(imViewer.get("name").asString()).isNotBlank();
    assertThat(Instant.parse(imViewer.get("at").asString())).isBetween(vorher, Instant.now());
    assertThat(imViewer.get(ACCESS).asString()).isEqualTo("APP");
    // Und das Kit erfährt bei der nächsten Abfrage, dass eine Zustimmung besteht und zählt
    JsonNode furKit = furKit(kit);
    assertThat(furKit.get("approversDefined").asBoolean()).isTrue();
    assertThat(furKit.get(CONSENT).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(furKit.get(CONSENT).get(ACCESS).asString()).isEqualTo("APP");
    assertThat(furKit.get(CONSENT).get(ELIGIBLE).asBoolean()).isTrue();

    // Dasselbe im Browser: Die Desktop-App widerruft, Manne stimmt nach Anmeldung neu zu.
    leer(mvc.perform(delete(KANBAN_PFAD).header(TOKEN_HEADER, app)));
    assertThat(furKit(kit).get(CONSENT).isNull()).isTrue();
    erfolgreich(zustimmen(welt.board()).cookie(welt.owner()));
    JsonNode imBrowser = furKit(kit).get(CONSENT);
    assertThat(imBrowser.get(ACCESS).asString()).isEqualTo("SESSION");
    assertThat(imBrowser.get(ELIGIBLE).asBoolean()).isTrue();
    assertThat(lesen(welt.board(), welt.viewer()).get(CONSENT).get(ACCESS).asString())
        .isEqualTo("SESSION");
    // Auch die Desktop-App liest den Stand.
    assertThat(furKit(app).get(CONSENT).get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Eine andere berechtigte Person widerruft")
  void eineAndereBerechtigtePersonWiderruft() throws Exception {
    // Angenommen für eine Tafel besteht eine Zustimmung von Manne
    Welt welt = welt("kit-widerruf");
    aufDieListe(welt, welt.ownerId());
    mvc.perform(post(KANBAN_PFAD).header(TOKEN_HEADER, appZugang(welt, welt.owner())))
        .andExpect(status().isOk());
    // Und eine zweite Person steht auf der Liste der Freigabeberechtigten
    aufDieListe(welt, welt.adminId());
    String kit = kitZugang(welt);
    assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).isTrue();

    // Wenn die zweite Person die Zustimmung widerruft
    leer(mvc.perform(widerrufen(welt.board()).cookie(welt.admin())));

    // Dann erfährt das Kit bei der nächsten Abfrage, dass keine Zustimmung besteht
    assertThat(furKit(kit).get(CONSENT).isNull()).isTrue();
    // Und die Tafel zeigt weiter, wer wann zugestimmt und wer wann widerrufen hat
    JsonNode eintrag = lesen(welt.board(), welt.viewer()).get(HISTORY).get(0);
    assertThat(eintrag.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(eintrag.get(ACCESS).asString()).isEqualTo("APP");
    assertThat(eintrag.get("at").isNull()).isFalse();
    JsonNode ende = eintrag.get("end");
    assertThat(ende.get(USER_ID).asLong()).isEqualTo(welt.adminId());
    assertThat(ende.get("name").asString()).isNotBlank();
    assertThat(ende.get("at").isNull()).isFalse();
    assertThat(ende.get("reason").asString()).isEqualTo("revoked");
  }

  @Test
  @DisplayName("Szenario: Das Kit versucht, sich selbst zuzustimmen")
  void dasKitVersuchtSichSelbstZuzustimmen() throws Exception {
    // Angenommen für eine Tafel besteht keine Zustimmung
    Welt welt = welt("kit-selbst");
    aufDieListe(welt, welt.ownerId());
    List<String> zugaenge = List.of(kitZugang(welt), gewoehnlich(welt), ungebunden(welt));

    // Wenn eine KI-Sitzung mit dem Zugang des Kits oder einem gewöhnlichen Zugang zustimmen will
    // Dann weist die Tafel den Versuch ab, auf beiden Pfaden
    for (String zugang : zugaenge) {
      for (MockHttpServletRequestBuilder anfrage :
          List.of(
              post(KANBAN_PFAD),
              zustimmen(welt.board()),
              delete(KANBAN_PFAD),
              widerrufen(welt.board()))) {
        assertThat(antwortcode(anfrage.header(TOKEN_HEADER, zugang))).isEqualTo(403);
      }
    }
    // Und es besteht weiter keine Zustimmung
    JsonNode stand = lesen(welt.board(), welt.owner());
    assertThat(stand.get(CONSENT).isNull()).isTrue();
    assertThat(stand.get(HISTORY)).isEmpty();

    // Auch eine bestehende Zustimmung widerruft keiner dieser Zugänge.
    erfolgreich(zustimmen(welt.board()).cookie(welt.owner()));
    for (String zugang : zugaenge) {
      for (MockHttpServletRequestBuilder anfrage :
          List.of(delete(KANBAN_PFAD), widerrufen(welt.board()))) {
        assertThat(antwortcode(anfrage.header(TOKEN_HEADER, zugang))).isEqualTo(403);
      }
    }
    assertThat(lesen(welt.board(), welt.owner()).get(HISTORY))
        .singleElement()
        .satisfies(e -> assertThat(e.get("end").isNull()).isTrue());
  }

  @Test
  @DisplayName("Szenario: Die Person verliert ihre Berechtigung und kehrt zurück")
  void diePersonVerliertIhreBerechtigungUndKehrtZurueck() throws Exception {
    // Angenommen Manne hat zugestimmt und wird danach von der Liste genommen — auf drei Wegen:
    // Entfernen von der Liste, Wechsel zu Viewer und Austritt aus dem Projekt.
    Welt welt = welt("kit-verlust");
    String kit = kitZugang(welt);
    List<Verlust> wege =
        List.of(
            new Verlust(
                "Entfernen von der Liste",
                () ->
                    erfolgreich(
                        delete(
                                "/api/projects/"
                                    + welt.projekt()
                                    + "/publish-approvers/"
                                    + welt.adminId())
                            .cookie(welt.owner())),
                () -> {}),
            new Verlust(
                "Wechsel zu Viewer",
                () -> rolle(welt, ProjectRole.VIEWER),
                () -> rolle(welt, ProjectRole.ADMIN)),
            new Verlust(
                "Austritt",
                () ->
                    erfolgreich(
                        delete("/api/projects/" + welt.projekt() + "/members/" + welt.adminId())
                            .cookie(welt.owner())),
                () ->
                    memberships.save(
                        new ProjectMembership(
                            null,
                            welt.projekt(),
                            welt.adminId(),
                            ProjectRole.ADMIN,
                            Instant.now()))));
    aufDieListe(welt, welt.adminId());
    for (Verlust weg : wege) {
      erfolgreich(zustimmen(welt.board()).cookie(welt.admin()));
      assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).as(weg.name()).isTrue();
      weg.verlieren().run();
      assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).as(weg.name()).isFalse();

      // Wenn er später wieder auf die Liste kommt
      weg.zurueck().run();
      aufDieListe(welt, welt.adminId());

      // Dann zählt seine frühere Zustimmung weiterhin nicht
      JsonNode frueher = furKit(kit).get(CONSENT);
      // Und das Kit erfährt bei der nächsten Abfrage, dass sie nicht zählt
      assertThat(frueher.get(USER_ID).asLong()).as(weg.name()).isEqualTo(welt.adminId());
      assertThat(frueher.get(ELIGIBLE).asBoolean()).as(weg.name()).isFalse();
      // Und er kann neu zustimmen
      JsonNode neu =
          inhalt(
              mvc.perform(zustimmen(welt.board()).cookie(welt.admin())).andExpect(status().isOk()));
      assertThat(neu.get(CONSENT).get(ELIGIBLE).asBoolean()).as(weg.name()).isTrue();
      assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).as(weg.name()).isTrue();
      assertThat(neu.get(HISTORY).get(1).get("end").get("reason").asString())
          .as(weg.name())
          .isEqualTo("eligibility-lost");
      leer(mvc.perform(widerrufen(welt.board()).cookie(welt.owner())));
    }
  }

  @Test
  @DisplayName("Szenario: Das Konto der Person wird gesperrt und entsperrt")
  void dasKontoDerPersonWirdGesperrtUndEntsperrt() throws Exception {
    // Angenommen für eine Tafel besteht eine Zustimmung von Manne
    Welt welt = welt("kit-sperre");
    aufDieListe(welt, welt.adminId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.admin()));
    String kit = kitZugang(welt);
    // Und sein Konto wird gesperrt
    jdbc.update("UPDATE app_user SET disabled_at = now() WHERE id = ?", welt.adminId());
    assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).isFalse();

    // Wenn es später entsperrt wird
    jdbc.update("UPDATE app_user SET disabled_at = NULL WHERE id = ?", welt.adminId());

    // Dann zählt seine frühere Zustimmung weiterhin nicht
    // Und das Kit erfährt bei der nächsten Abfrage, dass sie nicht zählt
    JsonNode frueher = furKit(kit).get(CONSENT);
    assertThat(frueher.get(USER_ID).asLong()).isEqualTo(welt.adminId());
    assertThat(frueher.get(ELIGIBLE).asBoolean()).isFalse();
    // Und er kann neu zustimmen
    mvc.perform(zustimmen(welt.board()).cookie(welt.admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent.eligible").value(true));
    assertThat(furKit(kit).get(CONSENT).get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Das Kit liest nach dem Archivieren keine, nach dem Wiederherstellen eine beendete")
  void dasKitLiestNachDemArchivierenKeineZustimmung() throws Exception {
    // Given
    Welt welt = welt("kit-archiv");
    aufDieListe(welt, welt.memberId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));
    String kit = kitZugang(welt);

    // When: archivieren
    erfolgreich(delete("/api/boards/" + welt.board()).cookie(welt.owner()));

    // Then
    assertThat(furKit(kit).get(CONSENT).isNull()).isTrue();

    // When: wiederherstellen
    erfolgreich(post("/api/boards/" + welt.board() + "/restore").cookie(welt.owner()));

    // Then: Die beendete Zustimmung steht, zählt aber nicht (E9, E16).
    JsonNode consent = furKit(kit).get(CONSENT);
    assertThat(consent.get(USER_ID).asLong()).isEqualTo(welt.memberId());
    assertThat(consent.get(ELIGIBLE).asBoolean()).isFalse();
  }

  @Test
  @DisplayName("Ist das Konto der zustimmenden Person gelöscht, liest das Kit keine Zustimmung")
  void nachDemLoeschenDesKontosLiestDasKitKeineZustimmung() throws Exception {
    // Given
    Welt welt = welt("kit-geloescht");
    aufDieListe(welt, welt.memberId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.member()));
    String kit = kitZugang(welt);
    assertThat(furKit(kit).get(CONSENT).isNull()).isFalse();

    // When
    jdbc.update("DELETE FROM app_user WHERE id = ?", welt.memberId());

    // Then
    JsonNode stand = furKit(kit);
    assertThat(stand.get(CONSENT).isNull()).isTrue();
    assertThat(stand.get("approversDefined").asBoolean()).isFalse();
  }

  @Test
  @DisplayName("Der Zugang der Prüfung bekommt 403, ein ungebundener Zugang liest nicht (409)")
  void pruefZugangUndUngebundenerZugang() throws Exception {
    // Given
    Welt welt = welt("kit-pruefung");
    aufDieListe(welt, welt.ownerId());
    erfolgreich(zustimmen(welt.board()).cookie(welt.owner()));
    String pruefung = pruefZugang(welt);
    String ungebunden = ungebunden(welt);

    // When / Then
    for (MockHttpServletRequestBuilder anfrage :
        List.of(get(KANBAN_PFAD), post(KANBAN_PFAD), delete(KANBAN_PFAD))) {
      assertThat(antwortcode(anfrage.header(TOKEN_HEADER, pruefung))).isEqualTo(403);
    }
    assertThat(antwortcode(get(KANBAN_PFAD).header(TOKEN_HEADER, ungebunden))).isEqualTo(409);
    assertThat(lesen(welt.board(), welt.owner()).get(HISTORY))
        .singleElement()
        .satisfies(e -> assertThat(e.get("end").isNull()).isTrue());
  }

  // --- Aufbau ----------------------------------------------------------------

  private Welt welt(String kennung) throws Exception {
    String ownerEmail = email(kennung, "owner");
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    long projekt =
        inhalt(
                mvc.perform(
                        post("/api/projects")
                            .cookie(plattformAdmin())
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}"
                                    .formatted("Zustimmung " + kennung, ownerEmail)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    long board =
        inhalt(
                erfolgreich(
                    post("/api/projects/" + projekt + "/boards")
                        .cookie(owner)
                        .contentType(JSON)
                        .content("{\"name\":\"Board\"}")))
            .get("id")
            .asLong();
    Cookie admin = person(kennung, "admin", projekt, ProjectRole.ADMIN);
    Cookie member = person(kennung, "member", projekt, ProjectRole.MEMBER);
    Cookie viewer = person(kennung, "viewer", projekt, ProjectRole.VIEWER);
    Cookie kunde = person(kennung, "kunde", projekt, ProjectRole.CUSTOMER);
    return new Welt(
        projekt,
        board,
        owner,
        id(ownerEmail),
        admin,
        id(email(kennung, "admin")),
        member,
        id(email(kennung, "member")),
        viewer,
        kunde,
        id(email(kennung, "kunde")));
  }

  private Cookie person(String kennung, String rolle, long projekt, ProjectRole projektRolle) {
    String email = email(kennung, rolle);
    Cookie cookie = anmeldung.anmelden(email, PlatformRole.USER);
    memberships.save(new ProjectMembership(null, projekt, id(email), projektRolle, Instant.now()));
    return cookie;
  }

  private static String email(String kennung, String rolle) {
    return "zustimmung-" + kennung + "-" + rolle + "@example.com";
  }

  private long id(String email) {
    return anmeldung.konto(email, PlatformRole.USER).requireId();
  }

  private Cookie plattformAdmin() {
    return anmeldung.anmelden("zustimmung-plattform-admin@example.com", PlatformRole.ADMIN);
  }

  private void aufDieListe(Welt welt, long userId) throws Exception {
    erfolgreich(
        post("/api/projects/" + welt.projekt() + "/publish-approvers")
            .cookie(welt.owner())
            .contentType(JSON)
            .content("{\"userId\":%d}".formatted(userId)));
  }

  private String token(Cookie owner, String pfad, String rumpf) throws Exception {
    return inhalt(erfolgreich(post(pfad).cookie(owner).contentType(JSON).content(rumpf)))
        .get("plaintext")
        .asString();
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

  // --- Zugänge ---------------------------------------------------------------

  /** Ein Weg, die Berechtigung zu verlieren, und der Weg zurück ins Projekt. */
  private record Verlust(String name, Schritt verlieren, Schritt zurueck) {}

  @FunctionalInterface
  private interface Schritt {
    void run() throws Exception;
  }

  private String board(Welt welt) {
    return "\"projectId\":%d,\"boardId\":%d".formatted(welt.projekt(), welt.board());
  }

  private String appZugang(Welt welt, Cookie inhaber) throws Exception {
    return token(inhaber, "/api/access-tokens/app", "{" + board(welt) + "}");
  }

  private String kitZugang(Welt welt) throws Exception {
    return token(
        welt.owner(), "/api/access-tokens/kit", "{\"name\":\"Rechner\"," + board(welt) + "}");
  }

  private String gewoehnlich(Welt welt) throws Exception {
    return token(welt.owner(), "/api/access-tokens", "{\"name\":\"CI\"," + board(welt) + "}");
  }

  private String ungebunden(Welt welt) throws Exception {
    return token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");
  }

  private String pruefZugang(Welt welt) throws Exception {
    return token(
        welt.owner(),
        "/api/access-tokens",
        "{\"name\":\"Pruefung\",\"art\":\"PRUEFUNG\"," + board(welt) + "}");
  }

  private void rolle(Welt welt, ProjectRole rolle) throws Exception {
    erfolgreich(
        patch("/api/projects/" + welt.projekt() + "/members/" + welt.adminId())
            .cookie(welt.owner())
            .contentType(JSON)
            .content("{\"role\":\"%s\"}".formatted(rolle.name())));
  }

  /** Der Stand, wie das Kit ihn über seinen Zugang liest. */
  private JsonNode furKit(String zugang) throws Exception {
    return inhalt(
        mvc.perform(get(KANBAN_PFAD).header(TOKEN_HEADER, zugang)).andExpect(status().isOk()));
  }

  private static void leer(ResultActions antwort) throws Exception {
    antwort.andExpect(status().isNoContent());
    assertThat(antwort.andReturn().getResponse().getContentAsString()).isEmpty();
  }

  // --- Aufrufe ---------------------------------------------------------------

  private static String pfad(long board) {
    return "/api/boards/" + board + "/publish-standing-consent";
  }

  private static MockHttpServletRequestBuilder zustimmen(long board) {
    return post(pfad(board));
  }

  private static MockHttpServletRequestBuilder widerrufen(long board) {
    return delete(pfad(board));
  }

  private static List<MockHttpServletRequestBuilder> aufrufe(long board) {
    return List.of(get(pfad(board)), zustimmen(board), widerrufen(board));
  }

  private JsonNode lesen(long board, Cookie wer) throws Exception {
    return inhalt(mvc.perform(get(pfad(board)).cookie(wer)).andExpect(status().isOk()));
  }

  private int antwortcode(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andReturn().getResponse().getStatus();
  }

  private ResultActions erfolgreich(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andExpect(status().is2xxSuccessful());
  }

  private JsonNode inhalt(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }
}
