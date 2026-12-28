package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.TransactionRace;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.FremdesBoardException;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.mwolff.manban.publishorder.application.PublishOrderNotFoundException;
import org.mwolff.manban.publishorder.application.PublishOrderService;
import org.mwolff.manban.publishorder.application.PublishOrderTypistNotEligibleException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Den Veröffentlichungsauftrag anlegen und lesen (Issue #2319, Plan #2310 E8, E9, E10, E12, E14,
 * E19; Verträge V2 und V3; fachlich #2306 Kriterien 7, 9 und 12), seinen Stand melden (Issue #2320,
 * E10, E11; Vertrag V5; Kriterien 10 bis 12), die Einträge je Board und mobil lesen (E12, E13, E14)
 * und den Auftrag nach Anmeldung im Browser bestätigen (Issue #2321, E8, E10, E11, E13; Vertrag V4;
 * Kriterien 8, 9 und 11) und über den Zugang der Desktop-App, den einzigen Zugang, der bestätigt
 * (Issue #2322, E10; Vertrag V4; Kriterien 3 und 8). Dazu, ob die Bestätigung getippt oder geklickt
 * wurde (Issue #2348, Plan #2347 E5, E6), und das Bestätigen durch Tippen der Phrase (Issue #2350,
 * Plan #2347 E2 bis E4), sowie Aufträge unter der dauerhaften Zustimmung (Issue #2483, Plan #2477;
 * fachlich #2476 Kriterien 2 und 10).
 */
// PMD.TooManyMethods, PMD.GodClass, PMD.CyclomaticComplexity, PMD.CouplingBetweenObjects,
// PMD.ExcessiveImports: Je
// Akzeptanzfall des Vertrags eine @Test-Methode und dazu die kleinen Aufruf-Helfer; die höchste
// Komplexität einer Methode ist 4, erst die Summe liegt über der Schwelle. Die Breite misst den
// Umfang der Verträge V2 bis V5 und der beiden Listen;
// die Akzeptanzkriterien von #2320, #2321, #2322 und #2350 verlangen die Fälle in dieser Klasse.
@SuppressWarnings({
  "PMD.TooManyMethods",
  "PMD.GodClass",
  "PMD.CyclomaticComplexity",
  "PMD.CouplingBetweenObjects",
  "PMD.ExcessiveImports"
})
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
  private static final String USER_ID = "userId";
  private static final String CONFIRMED = "confirmed";
  private static final String EXPIRED = "expired";
  private static final String LAUF_GETIPPT = "lauf-getippt";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PublishOrderService auftraege;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private DataSource dataSource;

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
    assertThat(eintrag.get("state").asString()).isEqualTo("open");
  }

  @Test
  @DisplayName("Szenario: Das Kit legt einen Auftrag an, eine berechtigte Person bestätigt ihn")
  void eineBerechtigtePersonBestaetigt() throws Exception {
    // Angenommen Manne steht auf der Liste der Freigabeberechtigten des Projekts
    Welt welt = welt("klick");
    aufListe(welt.projekt(), welt.ownerId());
    // Und das Kit hat einen Veröffentlichungsauftrag angelegt
    String id = anlegenGueltig(welt.kit(), "lauf-klick");
    Instant vorher = Instant.now().truncatedTo(ChronoUnit.MICROS);

    // Wenn Manne den Eintrag im Board öffnet und bestätigt
    leer(klick(welt.owner(), id));

    // Dann zeigt der Eintrag Manne als bestätigende Person mit Zeit und Weg
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-klick");
    assertThat(amBoard.get(STATE).asString()).isEqualTo(CONFIRMED);
    JsonNode bestaetigung = amBoard.get(CONFIRMATION);
    assertThat(bestaetigung.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(bestaetigung.get("name").asString()).isNotBlank();
    assertThat(Instant.parse(bestaetigung.get("at").asString())).isBetween(vorher, Instant.now());
    assertThat(bestaetigung.get("access").asString()).isEqualTo("SESSION");
    // Und das Kit liest, dass die Bestätigung von einer berechtigten Person kommt
    JsonNode furKit = lesen(welt.kit(), "lauf-klick");
    assertThat(furKit.get(STATE).asString()).isEqualTo(CONFIRMED);
    assertThat(furKit.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(furKit.get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Eine Person ohne Freigaberecht bestätigt")
  void einePersonOhneFreigaberechtBestaetigt() throws Exception {
    // Angenommen eine Person ist Mitglied des Projekts und steht nicht auf der Liste
    Welt welt = welt("klick-ohne-recht");
    aufListe(welt.projekt(), welt.ownerId());
    // Und das Kit hat einen Veröffentlichungsauftrag angelegt
    String id = anlegenGueltig(welt.kit(), "lauf-ohne");

    // Wenn sie den Eintrag bestätigt
    leer(klick(welt.kunde(), id));

    // Dann hält das Board ihre Bestätigung fest
    JsonNode amBoard = eintragAmBoard(welt.kunde(), welt.board(), "lauf-ohne");
    assertThat(amBoard.get(STATE).asString()).isEqualTo(CONFIRMED);
    assertThat(amBoard.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.kundeId());
    // Und der Eintrag zeigt sofort, dass diese Bestätigung nicht zählt
    assertThat(amBoard.get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isFalse();
    // Und das Kit liest, dass sie nicht berechtigt ist
    assertThat(bestaetigungFurKit(welt, "lauf-ohne").get(ELIGIBLE).asBoolean()).isFalse();
    // Und nach der Meldung des Kits steht am Eintrag, dass die Bestätigung von einer Person ohne
    // Freigaberecht kommt
    leer(melden(welt.kit(), id, meldung("open", "confirmer-not-eligible", "Nicht berechtigt")));
    assertThat(eintragAmBoard(welt.kunde(), welt.board(), "lauf-ohne").get(REASON).asString())
        .isEqualTo("confirmer-not-eligible");
  }

  @Test
  @DisplayName("Szenario: Wer bestätigt hat, steht später nicht mehr auf der Liste")
  void werBestaetigtHatStehtSpaeterNichtMehrAufDerListe() throws Exception {
    // Angenommen eine berechtigte Person hat einen Auftrag bestätigt
    Welt welt = welt("klick-von-liste");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    String id = anlegenGueltig(welt.kit(), "lauf-liste");
    leer(klick(welt.owner(), id));
    // Und danach wird sie von der Liste genommen
    jdbc.update(
        "DELETE FROM project_publish_approver WHERE project_id = ? AND user_id = ?",
        welt.projekt(),
        welt.ownerId());

    // Wenn das Kit den Eintrag liest
    JsonNode gelesen = bestaetigungFurKit(welt, "lauf-liste");

    // Dann erfährt es, dass die Person nicht mehr berechtigt ist
    assertThat(gelesen.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(gelesen.get(ELIGIBLE).asBoolean()).isFalse();
    // Und eine andere berechtigte Person kann den bestätigten Eintrag erneut bestätigen
    leer(klick(welt.kunde(), id));
    JsonNode danach = bestaetigungFurKit(welt, "lauf-liste");
    assertThat(danach.get(USER_ID).asLong()).isEqualTo(welt.kundeId());
    assertThat(danach.get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Ein verfallener Auftrag steht am Board")
  void einVerfallenerAuftragStehtAmBoard() throws Exception {
    // Angenommen ein Auftrag wurde bis zu seinem Verfallszeitpunkt nicht gestartet
    Welt welt = welt("klick-verfallen");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), "lauf-verfallen");

    // Wenn das Kit den Verfall meldet
    leer(melden(welt.kit(), id, meldung(EXPIRED, EXPIRED, "Der Auftrag ist verfallen.")));

    // Dann zeigt der Eintrag, dass der Auftrag verfallen ist
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-verfallen");
    assertThat(amBoard.get(STATE).asString()).isEqualTo(EXPIRED);
    assertThat(amBoard.get(REASON).asString()).isEqualTo(EXPIRED);
    // Und er lässt sich nicht mehr bestätigen
    klick(welt.owner(), id).andExpect(status().isConflict());
    assertThat(eintragAmBoard(welt.owner(), welt.board(), "lauf-verfallen")).isEqualTo(amBoard);
  }

  @Test
  @DisplayName("Szenario: Der Verfallszeitpunkt ist vorbei, das Kit hat nichts gemeldet")
  void derVerfallszeitpunktIstVorbei() throws Exception {
    // Angenommen der Verfallszeitpunkt eines offenen Auftrags ist vorbei
    // Und das Kit hat den Verfall noch nicht gemeldet
    Welt welt = welt("klick-vorbei");
    aufListe(welt.projekt(), welt.ownerId());
    String id =
        anlegenId(welt.kit(), auftrag("lauf-vorbei").put(EXPIRES_AT, "2020-01-01T00:00:00Z"));

    // Wenn eine berechtigte Person den Eintrag bestätigt
    ResultActions antwort = klick(welt.owner(), id);

    // Dann weist das Board die Bestätigung ab
    antwort.andExpect(status().isConflict());
    // Und der Eintrag bleibt ohne Bestätigung
    JsonNode furKit = lesen(welt.kit(), "lauf-vorbei");
    assertThat(furKit.get(STATE).asString()).isEqualTo("open");
    assertThat(furKit.get(CONFIRMATION).isNull()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Die Desktop-App bestätigt für ihren Inhaber")
  void dieDesktopAppBestaetigtFurIhrenInhaber() throws Exception {
    // Angenommen Manne hält den Zugang der Desktop-App und steht auf der Liste
    Welt welt = welt("app-klick");
    aufListe(welt.projekt(), welt.ownerId());
    // Und das Kit hat einen Veröffentlichungsauftrag angelegt
    String id = anlegenGueltig(welt.kit(), "lauf-app-klick");
    Instant vorher = Instant.now().truncatedTo(ChronoUnit.MICROS);

    // Wenn er den Auftrag in der Desktop-App bestätigt
    leer(klickMitZugang(welt.app(), id));

    // Dann zeigt der Eintrag Manne als bestätigende Person und die Desktop-App als Weg
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-app-klick");
    assertThat(amBoard.get(STATE).asString()).isEqualTo(CONFIRMED);
    JsonNode bestaetigung = amBoard.get(CONFIRMATION);
    assertThat(bestaetigung.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(bestaetigung.get("access").asString()).isEqualTo("APP");
    assertThat(Instant.parse(bestaetigung.get("at").asString())).isBetween(vorher, Instant.now());
    assertThat(bestaetigungFurKit(welt, "lauf-app-klick").get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Ein Zugang des Kits kann nicht bestätigen")
  void einZugangDesKitsKannNichtBestaetigen() throws Exception {
    // Angenommen das Kit hat einen Veröffentlichungsauftrag angelegt
    Welt welt = welt("kit-klick");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), "lauf-kit-klick");

    // Wenn eine KI-Sitzung versucht, ihn mit dem Zugang des Kits zu bestätigen
    ResultActions antwort = klickMitZugang(welt.kit(), id);

    // Dann weist das Board den Versuch ab
    antwort.andExpect(status().isForbidden());
    // Und der Eintrag bleibt ohne Bestätigung
    ohneBestaetigung(welt, "lauf-kit-klick");
  }

  @Test
  @DisplayName("Szenario: Ein Zugang ohne Bindung an ein Board versucht zu bestätigen")
  void einUngebundenerZugangVersuchtZuBestaetigen() throws Exception {
    // Angenommen das Kit hat einen Veröffentlichungsauftrag angelegt
    Welt welt = welt("ungebunden-klick");
    String id = anlegenGueltig(welt.kit(), "lauf-ungebunden");
    // Und eine berechtigte Person hält einen gewöhnlichen Zugang ohne Bindung an ein Board
    aufListe(welt.projekt(), welt.ownerId());
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");

    // Wenn eine KI-Sitzung versucht, den Eintrag mit diesem Zugang zu bestätigen
    ResultActions ueberKanban = klickMitZugang(ungebunden, id);
    ResultActions wieAngemeldet = mvc.perform(post(klickPfad(id)).header(TOKEN_HEADER, ungebunden));

    // Dann weist das Board den Versuch ab
    ueberKanban.andExpect(status().isForbidden());
    wieAngemeldet.andExpect(status().isForbidden());
    // Und der Eintrag bleibt ohne Bestätigung
    ohneBestaetigung(welt, "lauf-ungebunden");
  }

  @Test
  @DisplayName("Szenario: Auftrag am Abend, Ergebnis am Morgen")
  void auftragAmAbendErgebnisAmMorgen() throws Exception {
    // Angenommen der Mensch ist freigabeberechtigt
    Welt welt = welt("tippen-abend");
    aufListe(welt.projekt(), welt.ownerId());

    // Wenn er die Phrase tippt: Das Kit legt den Auftrag an, die App meldet das Tippen
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    leer(tippen(welt.app(), id, false));

    // Dann liest das Kit eine Bestätigung, die zählt, mit der Person und dem Anlass
    JsonNode furKit = lesen(welt.kit(), LAUF_GETIPPT);
    assertThat(furKit.get(STATE).asString()).isEqualTo(CONFIRMED);
    assertThat(furKit.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(furKit.get(CONFIRMATION).get(ELIGIBLE).asBoolean()).isTrue();
    getipptFurAlle(welt, "APP", true);
    // Und es startet; den Lauf und die Kommentare an den Karten prüft die Abnahme (E12)
    leer(melden(welt.kit(), id, meldung("started", null, "Der Lauf ist gestartet.")));
    JsonNode danach = eintragAmBoard(welt.owner(), welt.board(), LAUF_GETIPPT);
    assertThat(danach.get(STATE).asString()).isEqualTo("started");
    assertThat(danach.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
  }

  @Test
  @DisplayName("Szenario: Ohne Bestätigung kein Start")
  void ohneBestaetigungKeinStart() throws Exception {
    // Angenommen die Phrase kam nicht von einer freigabeberechtigten Person
    Welt welt = welt("tippen-kein-start");
    aufListe(welt.projekt(), welt.kundeId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    tippen(welt.app(), id, false).andExpect(status().isForbidden());
    // Und der Auftrag liegt offen am Board
    ohneBestaetigung(welt, LAUF_GETIPPT);

    // Wenn niemand von der Liste ihn bestätigt, bis er verfällt
    leer(melden(welt.kit(), id, meldung(EXPIRED, EXPIRED, "Der Auftrag ist verfallen.")));

    // Dann zeigt der Auftrag am Board, dass er verfallen ist
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), LAUF_GETIPPT);
    assertThat(amBoard.get(STATE).asString()).isEqualTo(EXPIRED);
    assertThat(amBoard.get(CONFIRMATION).isNull()).isTrue();
    // Und auch eine berechtigte Person bestätigt ihn nicht mehr durch Tippen
    aufListe(welt.projekt(), welt.ownerId());
    tippenAbgewiesen(welt, id, false, 409);
  }

  @Test
  @DisplayName("Szenario: Die Produktion bleibt ausgenommen")
  void dieProduktionBleibtAusgenommen() throws Exception {
    // Angenommen für eine Tafel besteht eine Zustimmung, die zählt
    Welt welt = welt("zustimmung-produktion");
    dauerhaftZugestimmt(welt);

    // Wenn das Kit einen Auftrag mit dem Zusatz für die Produktion anlegt
    anlegenId(
        welt.kit(),
        auftrag("lauf-produktion")
            .put(MERGE_PRODUCTION, true)
            .put(EXPIRES_AT, Instant.now().plus(1, ChronoUnit.HOURS).toString()));

    // Dann steht dieser Auftrag offen auf der Tafel und wartet als Ganzes auf seine Bestätigung
    ohneBestaetigung(welt, "lauf-produktion");
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-produktion");
    assertThat(amBoard.get(STATE).asString()).isEqualTo("open");
    assertThat(amBoard.get(CONFIRMATION).isNull()).isTrue();
    assertThat(lesen(welt.kit(), "lauf-produktion").get(MERGE_PRODUCTION).asBoolean()).isTrue();
    // Und das Kit meldet ihn ohne diese Bestätigung nicht als gestartet — im Kit abzunehmen.
  }

  @Test
  @DisplayName("Szenario: Ein Auftrag ohne Produktion unter der Zustimmung")
  void einAuftragOhneProduktionUnterDerZustimmung() throws Exception {
    // Angenommen für eine Tafel besteht eine Zustimmung, die zählt
    Welt welt = welt("zustimmung-ohne-produktion");
    dauerhaftZugestimmt(welt);
    // Und das Kit hat einen Auftrag ohne den Zusatz für die Produktion angelegt
    String id = anlegenGueltig(welt.kit(), "lauf-zustimmung");
    ohneBestaetigung(welt, "lauf-zustimmung");

    // Wenn das Kit meldet, dass es ihn gestartet hat
    leer(melden(welt.kit(), id, meldung("started", null, "Unter der Zustimmung gestartet.")));

    // Dann steht der Auftrag auf „gestartet“, ohne dass ihn jemand bestätigt hat
    JsonNode furKit = lesen(welt.kit(), "lauf-zustimmung");
    assertThat(furKit.get(STATE).asString()).isEqualTo("started");
    assertThat(furKit.get(CONFIRMATION).isNull()).isTrue();
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-zustimmung");
    assertThat(amBoard.get(STATE).asString()).isEqualTo("started");
    assertThat(amBoard.get(CONFIRMATION).isNull()).isTrue();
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

    assertThat(erstes.get("id").isString()).isTrue();
    assertThat(erstes.get("id").asString()).matches("[0-9]+");
    assertThat(zweites.get("id").asString()).isEqualTo(erstes.get("id").asString());
    assertThat(lesen(welt.kit(), "lauf-2").get("id").isString()).isTrue();
    assertThat(lesen(welt.kit(), "lauf-2").get("id").asString())
        .isEqualTo(erstes.get("id").asString());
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
    assertThat(lesen(welt.kit(), "lauf-3").get(COMMIT).asString()).isEqualTo("3f2c1a9e");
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

    assertThat(eintrag.get(RUN_ID).asString()).isEqualTo("2026-12-11T20-30-00Z-rechner");
    assertThat(eintrag.get(COMMIT).asString()).isEqualTo("AbC123def");
    assertThat(eintrag.get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(eintrag.get(REQUESTED_ON).asString()).isEqualTo("Rechner von Müller ");
    assertThat(eintrag.get(REQUESTED_AT).asString()).isEqualTo("2026-12-11T21:30:00+01:00");
    assertThat(eintrag.get(EXPIRES_AT).asString()).isEqualTo("2026-12-11T20:45:00.500Z");
    assertThat(eintrag.get("state").asString()).isEqualTo("open");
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

    assertThat(lesen(welt.kit(), "lauf-alt").get(EXPIRES_AT).asString())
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
            .asString();
    String zweite =
        antwort(
                anlegen(zweiterKit, auftrag("lauf-x").put(MERGE_PRODUCTION, true))
                    .andExpect(status().isCreated()))
            .get("id")
            .asString();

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
    assertThat(lesen(welt.gewoehnlich(), "lauf-kit").get(RUN_ID).asString()).isEqualTo("lauf-kit");
  }

  @Test
  @DisplayName("Der Zugang der Desktop-App liest, legt aber nicht an (403)")
  void dieDesktopAppLiestUndLegtNichtAn() throws Exception {
    Welt welt = welt("app");
    anlegen(welt.kit(), auftrag("lauf-app")).andExpect(status().isCreated());

    assertThat(antwortcode(anlage(welt.app(), auftrag("lauf-neu")))).isEqualTo(403);
    assertThat(lesen(welt.app(), "lauf-app").get(REQUESTED_ON).asString()).isEqualTo("rechner-1");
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
                .asString();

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
      assertThat(eintrag.get(REQUESTED_ON).isString()).isTrue();
      assertThat(eintrag.get(REQUESTED_ON).asString()).isEmpty();
      assertThat(eintrag.get(COMMIT).asString()).isEqualTo("3f2c1a9e");
    }
    assertThat(lesen(welt.gewoehnlich(), "lauf-k").get(REQUESTED_ON).asString())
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
    assertThat(eintrag.get("state").asString()).isEqualTo("confirmed");
    JsonNode bestaetigung = eintrag.get(CONFIRMATION);
    assertThat(bestaetigung.get(USER_ID).isNumber()).isTrue();
    assertThat(bestaetigung.get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(bestaetigung.get("name").asString()).isNotBlank();
    assertThat(bestaetigung.get("at").asString()).isEqualTo("2026-12-11T19:30:00Z");
    assertThat(bestaetigung.get("access").asString()).isEqualTo("SESSION");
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
    assertThat(lesen(welt.kit(), "lauf-e").get(CONFIRMATION).get("access").asString())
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

  @Test
  @DisplayName("Fehlt Person, Zeit oder Weg, nennt der Eintrag keine Bestätigung")
  void eineUnvollstaendigeBestaetigungWirdNichtGenannt() throws Exception {
    // Given: ein Auftrag, dessen Bestätigung zunächst vollständig ist.
    Welt welt = welt("unvollstaendig");
    anlegen(welt.kit(), auftrag("lauf-u")).andExpect(status().isCreated());
    bestaetigen(welt.board(), "lauf-u", welt.ownerId(), "SESSION");
    assertThat(bestaetigungFurKit(welt, "lauf-u").get(USER_ID).asLong()).isEqualTo(welt.ownerId());

    for (String ohneAngabe :
        List.of(
            "UPDATE publish_order SET confirmed_by = NULL WHERE board_id = ?",
            "UPDATE publish_order SET confirmed_at = NULL WHERE board_id = ?",
            "UPDATE publish_order SET confirmed_via = NULL WHERE board_id = ?")) {
      // When: genau eine der drei Angaben fehlt.
      bestaetigen(welt.board(), "lauf-u", welt.ownerId(), "SESSION");
      jdbc.update(ohneAngabe, welt.board());

      // Then
      assertThat(bestaetigungFurKit(welt, "lauf-u").isNull()).as(ohneAngabe).isTrue();
    }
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
    assertThat(eintrag.get(STATE).asString()).isEqualTo("open");
    assertThat(eintrag.get(CONFIRMATION).isNull()).isTrue();
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-m1");
    assertThat(amBoard.get(REASON).asString()).isEqualTo("confirmation-mismatch");
    assertThat(amBoard.get(TEXT).asString()).isEqualTo("Neu bestätigen");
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
    assertThat(eintrag.get(STATE).asString()).isEqualTo(CONFIRMED);
    assertThat(eintrag.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    JsonNode amBoard = eintragAmBoard(welt.owner(), welt.board(), "lauf-m2");
    assertThat(amBoard.get(REASON).isNull()).isTrue();
    assertThat(amBoard.get(TEXT).asString()).isEqualTo("Wartet auf den Start");
  }

  @Test
  @DisplayName("open ohne Grund an einem offenen Eintrag lässt ihn offen")
  void offenOhneGrundLaesstOffen() throws Exception {
    Welt welt = welt("melden-offen-offen");
    String id = anlegenId(welt.kit(), "lauf-m3");

    leer(melden(welt.kit(), id, meldung("open", null, "Wartet")));

    assertThat(lesen(welt.kit(), "lauf-m3").get(STATE).asString()).isEqualTo("open");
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
      assertThat(eintrag.get(STATE).asString()).isEqualTo(zustand);
      assertThat(eintrag.get(CONFIRMATION).get("access").asString()).isEqualTo("APP");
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

    assertThat(lesen(welt.kit(), "lauf-w").get(STATE).asString()).isEqualTo(EXPIRED);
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
    assertThat(amBoard.get(STATE).asString()).isEqualTo("started");
    assertThat(amBoard.get(TEXT).asString()).isEqualTo("Gestartet");
  }

  @Test
  @DisplayName("Ein Satz mit 500 Zeichen wird angenommen, einer mit 501 abgewiesen (400)")
  void derSatzHatHoechstens500Zeichen() throws Exception {
    Welt welt = welt("melden-satz");
    String id = anlegenId(welt.kit(), "lauf-s");

    leer(melden(welt.kit(), id, meldung("open", null, "a".repeat(500))));
    melden(welt.kit(), id, meldung("open", null, "b".repeat(501)))
        .andExpect(status().isBadRequest());

    assertThat(eintragAmBoard(welt.owner(), welt.board(), "lauf-s").get(TEXT).asString())
        .isEqualTo("a".repeat(500));
  }

  @Test
  @DisplayName("Der Satz kommt unverändert zurück, ohne Umbau von HTML")
  void derSatzKommtUnveraendertZurueck() throws Exception {
    Welt welt = welt("melden-html");
    String id = anlegenId(welt.kit(), "lauf-h");
    String satz = "<script>alert('x')</script> & <b>fett</b> \"zitiert\"\nzweite Zeile";

    leer(melden(welt.kit(), id, meldung("open", "no-approvers", satz)));

    assertThat(eintragAmBoard(welt.kunde(), welt.board(), "lauf-h").get(TEXT).asString())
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
    assertThat(amBoard.get(STATE).asString()).isEqualTo("open");
    assertThat(amBoard.get(TEXT).isNull()).isTrue();
  }

  @Test
  @DisplayName("Der Zugang der Desktop-App meldet nicht (403)")
  void dieDesktopAppMeldetNicht() throws Exception {
    Welt welt = welt("melden-app");
    String id = anlegenId(welt.kit(), "lauf-a");

    melden(welt.app(), id, meldung("started", null, "x")).andExpect(status().isForbidden());

    assertThat(lesen(welt.kit(), "lauf-a").get(STATE).asString()).isEqualTo("open");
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

    assertThat(eintragAmBoard(welt.owner(), welt.board(), "lauf-g").get(REASON).asString())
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
    assertThat(lesen(fremd.kit(), "lauf-f").get(STATE).asString()).isEqualTo("open");
  }

  // --- Schreibsperre bei fremdverwaltetem Board --------------------------------

  @Test
  @DisplayName(
      "Angriff: Bei fremdverwaltetem Board legt kein Zugang an und ändert keinen Zustand (409)")
  void beiFremdverwaltetemBoardBleibtJederAuftragWieErWar() throws Exception {
    // Given: Kit-Zugang und gewöhnlicher Zugang dürfen schreiben, bis das Projekt sein Board an
    // ein fremdes System abgibt (Issue #2337).
    Welt welt = welt("fremdverwaltet");
    String id = anlegenId(welt.kit(), "lauf-vorher");
    anlegenId(welt.gewoehnlich(), "lauf-vorher-gewoehnlich");
    verbindeMitFremdemBoard(welt);
    List<Map<String, Object>> vorher = zeilen(welt.board());

    for (String zugang : List.of(welt.kit(), welt.gewoehnlich())) {
      // When: Der Inhaber legt einen neuen Auftrag an und meldet am bestehenden einen Endzustand.
      ResultActions anlage = anlegen(zugang, auftrag("lauf-angriff"));
      ResultActions meldung = melden(zugang, id, meldung("started", null, "Angriff"));

      // Then: Beides scheitert an der Schreibsperre, nicht an einem anderen Konflikt.
      gesperrt(anlage);
      gesperrt(meldung);
    }
    assertThat(vorher).hasSize(2);
    assertThat(zeilen(welt.board())).isEqualTo(vorher);
  }

  // --- V4: Bestätigen nach Anmeldung ------------------------------------------

  @Test
  @DisplayName(
      "Neben einer zählenden Bestätigung antwortet jeder Klick 204 und ändert nichts (E10)")
  void eineZaehlendeBestaetigungBleibtStehen() throws Exception {
    Welt welt = welt("v4-steht");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    String id = anlegenGueltig(welt.kit(), "lauf-steht");
    leer(klick(welt.owner(), id));
    JsonNode erste = lesen(welt.kit(), "lauf-steht");

    leer(klick(welt.owner(), id));
    leer(klick(welt.kunde(), id));

    assertThat(lesen(welt.kit(), "lauf-steht")).isEqualTo(erste);
  }

  @Test
  @DisplayName("Ein gestarteter und ein abgelehnter Auftrag nehmen keinen Klick an (409)")
  void beendeteAuftraegeNehmenKeinenKlickAn() throws Exception {
    Welt welt = welt("v4-beendet");
    aufListe(welt.projekt(), welt.ownerId());
    for (String zustand : List.of("started", "rejected")) {
      String runId = "lauf-" + zustand;
      String id = anlegenGueltig(welt.kit(), runId);
      leer(klick(welt.kunde(), id));
      leer(melden(welt.kit(), id, meldung(zustand, null, "Ende")));
      JsonNode vorher = lesen(welt.kit(), runId);

      klick(welt.owner(), id).andExpect(status().isConflict());

      assertThat(lesen(welt.kit(), runId)).isEqualTo(vorher);
    }
  }

  @Test
  @DisplayName("Nach open mit Grund ist der Eintrag wieder offen und neu bestätigbar (E11)")
  void nachOffenMitGrundNeuBestaetigbar() throws Exception {
    Welt welt = welt("v4-neu");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    String id = anlegenGueltig(welt.kit(), "lauf-neu");
    leer(klick(welt.owner(), id));
    leer(melden(welt.kit(), id, meldung("open", "confirmation-mismatch", "Bitte neu")));
    assertThat(lesen(welt.kit(), "lauf-neu").get(STATE).asString()).isEqualTo("open");

    leer(klick(welt.kunde(), id));

    JsonNode danach = lesen(welt.kit(), "lauf-neu");
    assertThat(danach.get(STATE).asString()).isEqualTo(CONFIRMED);
    assertThat(danach.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.kundeId());
  }

  @Test
  @DisplayName("Die Bestätigung eines inzwischen gesperrten Kontos zählt nicht und wird ersetzt")
  void dieBestaetigungEinesGesperrtenKontosWirdErsetzt() throws Exception {
    Welt welt = welt("v4-gesperrt");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    String id = anlegenGueltig(welt.kit(), "lauf-gesperrt");
    leer(klick(welt.owner(), id));
    sperreKonto(welt.ownerId());
    assertThat(bestaetigungFurKit(welt, "lauf-gesperrt").get(ELIGIBLE).asBoolean()).isFalse();

    leer(klick(welt.kunde(), id));

    JsonNode danach = bestaetigungFurKit(welt, "lauf-gesperrt");
    assertThat(danach.get(USER_ID).asLong()).isEqualTo(welt.kundeId());
    assertThat(danach.get(ELIGIBLE).asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Nichtmitglied und Plattform-Admin ohne Rolle bestätigen nicht (404)")
  void ohneMitgliedschaftKeineBestaetigung() throws Exception {
    Welt welt = welt("v4-fremd");
    String id = anlegenGueltig(welt.kit(), "lauf-fremd");
    Cookie fremder = anmeldung.anmelden("auftrag-v4-fremder@example.com", PlatformRole.USER);

    klick(fremder, id).andExpect(status().isNotFound());
    klick(plattformAdmin(), id).andExpect(status().isNotFound());
    klick(welt.owner(), "999999999").andExpect(status().isNotFound());

    assertThat(lesen(welt.kit(), "lauf-fremd").get(STATE).asString()).isEqualTo("open");
  }

  @Test
  @DisplayName("Ein Viewer bestätigt, seine Bestätigung zählt nicht")
  void dieBestaetigungEinesViewersZaehltNicht() throws Exception {
    Welt welt = welt("v4-viewer");
    String id = anlegenGueltig(welt.kit(), "lauf-viewer");

    leer(klick(welt.viewer(), id));

    JsonNode bestaetigung = bestaetigungFurKit(welt, "lauf-viewer");
    assertThat(bestaetigung.get(USER_ID).asLong()).isEqualTo(welt.viewerId());
    assertThat(bestaetigung.get(ELIGIBLE).asBoolean()).isFalse();
  }

  @Test
  @DisplayName("Mit keinem Zugang lässt sich am Weg mit Anmeldung bestätigen (403)")
  void mitZugangIstDerWegMitAnmeldungGesperrt() throws Exception {
    Welt welt = welt("v4-zugang");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), "lauf-zugang");
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");

    for (String zugang : List.of(ungebunden, welt.gewoehnlich(), welt.kit(), welt.app())) {
      mvc.perform(post(klickPfad(id)).header(TOKEN_HEADER, zugang))
          .andExpect(status().isForbidden());
    }

    assertThat(lesen(welt.kit(), "lauf-zugang").get(STATE).asString()).isEqualTo("open");
  }

  @Test
  @DisplayName("Zwei gleichzeitige Klicks berechtigter Personen ergeben genau eine Bestätigung")
  void zweiGleichzeitigeKlicks() throws Exception {
    Welt welt = welt("v4-rennen");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    long id = Long.parseLong(anlegenGueltig(welt.kit(), "lauf-rennen"));

    // Der erste Klick hält seine Transaktion offen; der zweite wartet nachweislich an der Zeile.
    TransactionRace.Result rennen =
        new TransactionRace(transactionManager, dataSource)
            .run(
                () -> auftraege.bestaetigen(welt.ownerId(), id),
                () -> auftraege.bestaetigen(welt.kundeId(), id));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    assertThat(bestaetigungFurKit(welt, "lauf-rennen").get(USER_ID).asLong())
        .isEqualTo(welt.ownerId());
  }

  @Test
  @DisplayName("Wer an der Zeile wartet, beurteilt die Bestätigung, die er danach vorfindet")
  void derWartendeKlickBeurteiltDenNeuenStand() throws Exception {
    // Given: Der erste Klick kommt von einem gesperrten Konto, das noch auf der Liste steht.
    Welt welt = welt("v4-rennen-gesperrt");
    aufListe(welt.projekt(), welt.ownerId());
    aufListe(welt.projekt(), welt.kundeId());
    long id = Long.parseLong(anlegenGueltig(welt.kit(), "lauf-wartet"));
    sperreKonto(welt.ownerId());

    // When
    TransactionRace.Result rennen =
        new TransactionRace(transactionManager, dataSource)
            .run(
                () -> auftraege.bestaetigen(welt.ownerId(), id),
                () -> auftraege.bestaetigen(welt.kundeId(), id));

    // Then: Die erste Bestätigung zählt nicht, der wartende Klick ersetzt sie.
    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    JsonNode bestaetigung = bestaetigungFurKit(welt, "lauf-wartet");
    assertThat(bestaetigung.get(USER_ID).asLong()).isEqualTo(welt.kundeId());
    assertThat(bestaetigung.get(ELIGIBLE).asBoolean()).isTrue();
  }

  // --- V4: Bestätigen über den Zugang der Desktop-App --------------------------

  @Test
  @DisplayName("Ein gebundener gewöhnlicher Zugang bestätigt nicht (403)")
  void einGebundenerGewoehnlicherZugangBestaetigtNicht() throws Exception {
    Welt welt = welt("v4-gewoehnlich");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), "lauf-gewoehnlich");

    klickMitZugang(welt.gewoehnlich(), id).andExpect(status().isForbidden());

    ohneBestaetigung(welt, "lauf-gewoehnlich");
  }

  @Test
  @DisplayName("An einem fremden Board bestätigt die Desktop-App nicht (404)")
  void dieDesktopAppBestaetigtNichtAnEinemFremdenBoard() throws Exception {
    Welt welt = welt("v4-app-fremd");
    Welt fremd = welt("v4-app-fremd-anderes");
    String imFremdenProjekt = anlegenGueltig(fremd.kit(), "lauf-fremdes-projekt");
    // Auch am zweiten Board des eigenen Projekts, in dem der Inhaber Mitglied ist.
    String zweiterKit = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());
    String amZweitenBoard = anlegenGueltig(zweiterKit, "lauf-zweites-board");

    klickMitZugang(welt.app(), imFremdenProjekt).andExpect(status().isNotFound());
    klickMitZugang(welt.app(), amZweitenBoard).andExpect(status().isNotFound());
    klickMitZugang(welt.app(), "999999999").andExpect(status().isNotFound());

    ohneBestaetigung(fremd, "lauf-fremdes-projekt");
    assertThat(lesen(zweiterKit, "lauf-zweites-board").get(CONFIRMATION).isNull()).isTrue();
  }

  @Test
  @DisplayName("Nach dem Verfallszeitpunkt bestätigt auch die Desktop-App nicht (409)")
  void nachDemVerfallszeitpunktBestaetigtDieDesktopAppNicht() throws Exception {
    Welt welt = welt("v4-app-vorbei");
    aufListe(welt.projekt(), welt.ownerId());
    String id =
        anlegenId(welt.kit(), auftrag("lauf-app-vorbei").put(EXPIRES_AT, "2020-01-01T00:00:00Z"));

    klickMitZugang(welt.app(), id).andExpect(status().isConflict());

    ohneBestaetigung(welt, "lauf-app-vorbei");
  }

  @Test
  @DisplayName("Einen beendeten Auftrag bestätigt auch die Desktop-App nicht (409)")
  void einenBeendetenAuftragBestaetigtDieDesktopAppNicht() throws Exception {
    Welt welt = welt("v4-app-beendet");
    aufListe(welt.projekt(), welt.ownerId());
    for (String zustand : List.of("started", "rejected", EXPIRED)) {
      String runId = "lauf-app-" + zustand;
      String id = anlegenGueltig(welt.kit(), runId);
      leer(melden(welt.kit(), id, meldung(zustand, null, "Ende")));
      JsonNode vorher = lesen(welt.kit(), runId);

      klickMitZugang(welt.app(), id).andExpect(status().isConflict());

      assertThat(lesen(welt.kit(), runId)).isEqualTo(vorher);
    }
  }

  @Test
  @DisplayName("Eine zählende Bestätigung bleibt beim Klick der Desktop-App stehen, sonst ersetzt")
  void dieDesktopAppErsetztNurEineNichtZaehlendeBestaetigung() throws Exception {
    Welt welt = welt("v4-app-steht");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), "lauf-app-steht");

    // Die Bestätigung des Kunden zählt nicht und wird ersetzt.
    leer(klick(welt.kunde(), id));
    leer(klickMitZugang(welt.app(), id));
    JsonNode ersetzt = lesen(welt.kit(), "lauf-app-steht");
    assertThat(ersetzt.get(CONFIRMATION).get(USER_ID).asLong()).isEqualTo(welt.ownerId());
    assertThat(ersetzt.get(CONFIRMATION).get("access").asString()).isEqualTo("APP");

    // Jetzt zählt sie: Weder die App noch die Anmeldung ändern sie.
    leer(klickMitZugang(welt.app(), id));
    leer(klick(welt.owner(), id));
    assertThat(lesen(welt.kit(), "lauf-app-steht")).isEqualTo(ersetzt);
  }

  // --- Getippt oder geklickt (Issue #2348, Plan #2347 E5, E6) --------------------

  @Test
  @DisplayName("Ein Klick im Browser gilt nicht als getippt")
  void einKlickImBrowserGiltNichtAlsGetippt() throws Exception {
    Welt welt = welt("getippt-browser");
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    leer(klick(welt.owner(), id));

    getipptFurAlle(welt, "SESSION", false);
  }

  @Test
  @DisplayName("Ein Klick in der Desktop-App gilt nicht als getippt")
  void einKlickInDerDesktopAppGiltNichtAlsGetippt() throws Exception {
    Welt welt = welt("getippt-app");
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    leer(klickMitZugang(welt.app(), id));

    getipptFurAlle(welt, "APP", false);
  }

  @Test
  @DisplayName("Eine getippte Bestätigung über die Desktop-App lesen das Kit und das Board")
  void eineGetippteBestaetigungLesenKitUndBoard() throws Exception {
    Welt welt = welt("getippt-ja");
    anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    bestaetigen(welt.board(), LAUF_GETIPPT, welt.ownerId(), "APP");
    setzeGetippt(welt.board());

    getipptFurAlle(welt, "APP", true);
  }

  @Test
  @DisplayName("Neben dem Weg des Browsers zählt die gesetzte Spalte nicht (ältere Version)")
  void nebenDemWegDesBrowsersZaehltDieSpalteNicht() throws Exception {
    Welt welt = welt("getippt-aeltere");
    anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    bestaetigen(welt.board(), LAUF_GETIPPT, welt.ownerId(), "SESSION");
    setzeGetippt(welt.board());

    getipptFurAlle(welt, "SESSION", false);
  }

  @Test
  @DisplayName("Ersetzt ein Klick eine nicht zählende getippte Bestätigung, fällt die Spalte")
  void einKlickErsetztEineGetippteBestaetigung() throws Exception {
    Welt welt = welt("getippt-ersetzt");
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    bestaetigen(welt.board(), LAUF_GETIPPT, welt.kundeId(), "APP");

    // Niemand steht auf der Liste: Keine Bestätigung zählt, jeder Klick ersetzt die stehende.
    setzeGetippt(welt.board());
    leer(klickMitZugang(welt.app(), id));
    assertThat(spalteGetippt(welt.board())).isFalse();
    getipptFurAlle(welt, "APP", false);

    setzeGetippt(welt.board());
    leer(klick(welt.owner(), id));
    assertThat(spalteGetippt(welt.board())).isFalse();
    getipptFurAlle(welt, "SESSION", false);
  }

  @Test
  @DisplayName("open mit Grund setzt die Spalte zurück, open ohne Grund lässt sie stehen")
  void offenMitGrundSetztDieSpalteZurueck() throws Exception {
    Welt welt = welt("getippt-offen");
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    bestaetigen(welt.board(), LAUF_GETIPPT, welt.ownerId(), "APP");
    setzeGetippt(welt.board());

    leer(melden(welt.kit(), id, meldung("open", null, "Das Kit wartet.")));
    getipptFurAlle(welt, "APP", true);

    leer(melden(welt.kit(), id, meldung("open", "confirmer-not-eligible", "Nicht berechtigt")));
    ohneBestaetigung(welt, LAUF_GETIPPT);
    assertThat(spalteGetippt(welt.board())).isFalse();
  }

  // --- Bestätigen durch Tippen der Phrase (Issue #2350, Plan #2347 E2 bis E4) ----

  @Test
  @DisplayName("Wer nicht auf der Liste steht, bestätigt nicht durch Tippen, auch bei leerer Liste")
  void ohneListenplatzWirdDasTippenAbgewiesen() throws Exception {
    Welt welt = welt("tippen-liste");
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    tippenAbgewiesen(welt, id, false, 403);

    aufListe(welt.projekt(), welt.kundeId());
    tippenAbgewiesen(welt, id, false, 403);
  }

  @Test
  @DisplayName("Wer Viewer wurde oder wessen Konto gesperrt ist, bestätigt nicht durch Tippen")
  void alsViewerOderGesperrtWirdDasTippenAbgewiesen() throws Exception {
    Welt viewer = welt("tippen-viewer");
    Welt gesperrt = welt("tippen-gesperrt");
    for (Welt welt : List.of(viewer, gesperrt)) {
      aufListe(welt.projekt(), welt.ownerId());
      anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    }
    jdbc.update(
        "UPDATE project_membership SET role = 'VIEWER' WHERE project_id = ? AND user_id = ?",
        viewer.projekt(),
        viewer.ownerId());
    sperreKonto(gesperrt.ownerId());

    for (Welt welt : List.of(viewer, gesperrt)) {
      String id = lesen(welt.kit(), LAUF_GETIPPT).get("id").asString();
      // Der Zugang dieser Person gilt schon nicht mehr; die Regel am Auftrag hält auch ohne ihn.
      tippenAbgewiesen(welt, id, false, 401);
      assertThatThrownBy(() -> tippenImDienst(welt, welt.ownerId(), id))
          .isInstanceOf(PublishOrderTypistNotEligibleException.class);
      ohneBestaetigung(welt, LAUF_GETIPPT);
    }
  }

  @Test
  @DisplayName("Weicht der Zusatz ab, wird das Tippen in beiden Richtungen abgewiesen (409)")
  void weichtDerZusatzAbWirdDasTippenAbgewiesen() throws Exception {
    Welt welt = welt("tippen-zusatz");
    aufListe(welt.projekt(), welt.ownerId());
    String ohneZusatz = anlegenGueltig(welt.kit(), "lauf-ohne-zusatz");
    String mitZusatz =
        anlegenId(
            welt.kit(),
            auftrag("lauf-mit-zusatz")
                .put(MERGE_PRODUCTION, true)
                .put(EXPIRES_AT, Instant.now().plus(1, ChronoUnit.HOURS).toString()));

    tippenAbgewiesen(welt, ohneZusatz, true, 409);
    tippenAbgewiesen(welt, mitZusatz, false, 409);

    leer(tippen(welt.app(), mitZusatz, true));
    assertThat(bestaetigungFurKit(welt, "lauf-mit-zusatz").get("typed").asBoolean()).isTrue();
  }

  @Test
  @DisplayName("Ein beendeter und ein verfallener Auftrag nehmen kein Tippen an (409)")
  void beendeteAuftraegeNehmenKeinTippenAn() throws Exception {
    Welt welt = welt("tippen-beendet");
    aufListe(welt.projekt(), welt.ownerId());
    for (String zustand : List.of("started", "rejected", EXPIRED)) {
      String id = anlegenGueltig(welt.kit(), "lauf-tippen-" + zustand);
      leer(melden(welt.kit(), id, meldung(zustand, null, "Ende")));

      tippenAbgewiesen(welt, id, false, 409);
    }
    String vorbei =
        anlegenId(welt.kit(), auftrag("lauf-vorbei").put(EXPIRES_AT, "2020-01-01T00:00:00Z"));
    tippenAbgewiesen(welt, vorbei, false, 409);
  }

  @Test
  @DisplayName("Fehlt mergeProduction, wird das Tippen abgewiesen (400)")
  void ohneMergeProductionWirdDasTippenAbgewiesen() throws Exception {
    Welt welt = welt("tippen-pflichtfeld");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    for (String rumpf : List.of("{}", "{\"mergeProduction\":null}")) {
      mvc.perform(
              post(phrasePfad(id))
                  .header(TOKEN_HEADER, welt.app())
                  .contentType(JSON)
                  .content(rumpf))
          .andExpect(status().isBadRequest());
    }

    ohneBestaetigung(welt, LAUF_GETIPPT);
  }

  @Test
  @DisplayName("An einem anderen Board und ohne Mitgliedschaft wird das Tippen abgewiesen (404)")
  void anAnderemBoardOderOhneMitgliedschaftWirdDasTippenAbgewiesen() throws Exception {
    Welt welt = welt("tippen-fremd");
    aufListe(welt.projekt(), welt.ownerId());
    Welt fremd = welt("tippen-fremd-anderes");
    String imFremdenProjekt = anlegenGueltig(fremd.kit(), LAUF_GETIPPT);
    String zweiterKit = kitZugang(welt.owner(), welt.projekt(), welt.zweitesBoard());
    String amZweitenBoard = anlegenGueltig(zweiterKit, LAUF_GETIPPT);

    for (String id : List.of(imFremdenProjekt, amZweitenBoard, "999999999")) {
      tippen(welt.app(), id, false).andExpect(status().isNotFound());
    }
    ohneBestaetigung(fremd, LAUF_GETIPPT);
    assertThat(lesen(zweiterKit, LAUF_GETIPPT).get(CONFIRMATION).isNull()).isTrue();

    // Eine Person ohne Mitgliedschaft, auch am richtigen Board.
    String eigener = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    assertThatThrownBy(() -> tippenImDienst(welt, fremd.ownerId(), eigener))
        .isInstanceOf(PublishOrderNotFoundException.class);
    ohneBestaetigung(welt, LAUF_GETIPPT);
  }

  @Test
  @DisplayName("Liegt das Board in einem fremden System, wird das Tippen abgewiesen (409)")
  void beiFremdverwaltetemBoardWirdDasTippenAbgewiesen() throws Exception {
    Welt welt = welt("tippen-fremdverwaltet");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    verbindeMitFremdemBoard(welt);

    gesperrt(tippen(welt.app(), id, false));

    ohneBestaetigung(welt, LAUF_GETIPPT);
  }

  @Test
  @DisplayName("Eine zählende Bestätigung bleibt beim Tippen stehen, eine andere wird ersetzt")
  void dasTippenErsetztNurEineNichtZaehlendeBestaetigung() throws Exception {
    Welt welt = welt("tippen-steht");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    String appDesKunden = appZugang(welt.kunde(), welt.projekt(), welt.board());

    // Die Bestätigung des Kunden zählt nicht und wird ersetzt.
    leer(klick(welt.kunde(), id));
    leer(tippen(welt.app(), id, false));
    assertThat(bestaetigungFurKit(welt, LAUF_GETIPPT).get(USER_ID).asLong())
        .isEqualTo(welt.ownerId());
    getipptFurAlle(welt, "APP", true);

    // Jetzt zählt sie: Wer nicht berechtigt ist oder einen anderen Zusatz tippt, wird abgewiesen.
    List<Map<String, Object>> vorher = zeilen(welt.board());
    tippen(appDesKunden, id, false).andExpect(status().isForbidden());
    tippen(welt.app(), id, true).andExpect(status().isConflict());
    // Und eine zweite berechtigte Person ändert nichts.
    aufListe(welt.projekt(), welt.kundeId());
    leer(tippen(appDesKunden, id, false));
    assertThat(zeilen(welt.board())).isEqualTo(vorher);
  }

  @Test
  @DisplayName("Nur der Zugang der Desktop-App meldet das Tippen, auch keine Anmeldung (403)")
  void nurDieDesktopAppMeldetDasTippen() throws Exception {
    Welt welt = welt("tippen-zugang");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");

    for (String zugang : List.of(welt.kit(), welt.gewoehnlich(), ungebunden)) {
      tippen(zugang, id, false).andExpect(status().isForbidden());
    }
    mvc.perform(
            post(phrasePfad(id)).cookie(welt.owner()).contentType(JSON).content(phraseRumpf(false)))
        .andExpect(status().isForbidden());

    ohneBestaetigung(welt, LAUF_GETIPPT);
  }

  @Test
  @DisplayName("Wer beim Warten an der Zeile von der Liste fällt, bestätigt nicht durch Tippen")
  void werBeimWartenVonDerListeFaelltBestaetigtNicht() throws Exception {
    // Given
    Welt welt = welt("tippen-rennen");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);

    // When: Der Entzug hält die Zeile, bis das Tippen nachweislich an ihr wartet.
    TransactionRace.Result rennen =
        new TransactionRace(transactionManager, dataSource)
            .run(
                () -> {
                  jdbc.queryForList(
                      "SELECT id FROM publish_order WHERE id = ? FOR UPDATE", Long.parseLong(id));
                  jdbc.update(
                      "DELETE FROM project_publish_approver WHERE project_id = ? AND user_id = ?",
                      welt.projekt(),
                      welt.ownerId());
                },
                () -> tippenImDienst(welt, welt.ownerId(), id));

    // Then
    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isInstanceOf(PublishOrderTypistNotEligibleException.class);
    ohneBestaetigung(welt, LAUF_GETIPPT);
  }

  @Test
  @DisplayName("Ein Klick nach einem nicht mehr zählenden Tippen gilt nicht als getippt")
  void einKlickNachEinemNichtMehrZaehlendenTippen() throws Exception {
    Welt welt = welt("tippen-dann-klick");
    aufListe(welt.projekt(), welt.ownerId());
    String id = anlegenGueltig(welt.kit(), LAUF_GETIPPT);
    leer(tippen(welt.app(), id, false));
    getipptFurAlle(welt, "APP", true);
    jdbc.update("DELETE FROM project_publish_approver WHERE project_id = ?", welt.projekt());

    leer(klickMitZugang(welt.app(), id));

    getipptFurAlle(welt, "APP", false);
  }

  // --- Einträge je Board und mobil -------------------------------------------

  @Test
  @DisplayName("Die Liste je Board sehen Viewer und Kunde, der Kunde ohne Rechner")
  void dieListeJeBoardSehenViewerUndKunde() throws Exception {
    Welt welt = welt("liste-rollen");
    anlegenId(welt.kit(), "lauf-l");

    JsonNode furViewer = eintragAmBoard(welt.viewer(), welt.board(), "lauf-l");
    JsonNode furKunde = eintragAmBoard(welt.kunde(), welt.board(), "lauf-l");

    assertThat(furViewer.get(REQUESTED_ON).asString()).isEqualTo("rechner-1");
    assertThat(furViewer.get("creatorAccess").asString()).isEqualTo("KIT");
    assertThat(furKunde.has(REQUESTED_ON)).isFalse();
    assertThat(furKunde.get(COMMIT).asString()).isEqualTo("3f2c1a9e");
    assertThat(furKunde.get(RUN_ID).asString()).isEqualTo("lauf-l");
    assertThat(furKunde.get(MERGE_PRODUCTION).asBoolean()).isFalse();
    assertThat(furKunde.get(STATE).asString()).isEqualTo("open");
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
    assertThat(liste.get(0).get(RUN_ID).asString()).isEqualTo("lauf-11");
    assertThat(liste.get(9).get(RUN_ID).asString()).isEqualTo("lauf-2");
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
    assertThat(furOwner.get(0).get("projectName").asString()).isEqualTo("Auftrag mobil-eigen");
    assertThat(furOwner.get(0).get(REQUESTED_ON).asString()).isEqualTo("rechner-1");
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
        .asString();
  }

  private void aufListe(long projekt, long userId) {
    jdbc.update(
        "INSERT INTO project_publish_approver (project_id, user_id) VALUES (?, ?)"
            + " ON CONFLICT DO NOTHING",
        projekt,
        userId);
  }

  /** Der Owner steht auf der Liste und stimmt im Browser auf Dauer zu (Issue #2483). */
  private void dauerhaftZugestimmt(Welt welt) throws Exception {
    aufListe(welt.projekt(), welt.ownerId());
    mvc.perform(
            post("/api/boards/" + welt.board() + "/publish-standing-consent").cookie(welt.owner()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent.eligible").value(true));
  }

  private void sperreKonto(long userId) {
    jdbc.update("UPDATE app_user SET disabled_at = now() WHERE id = ?", userId);
  }

  /** Setzt eine Bestätigung von Hand, mit fester Zeit und wählbarem Weg. */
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

  /** Setzt die Spalte von Hand, wie es das Tippen der Phrase tut. */
  private void setzeGetippt(long board) {
    jdbc.update("UPDATE publish_order SET confirmed_typed = true WHERE board_id = ?", board);
  }

  private boolean spalteGetippt(long board) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT confirmed_typed FROM publish_order WHERE board_id = ?", Boolean.class, board));
  }

  /** Gibt das Board des Projekts an ein fremdes System ab; ab da spiegelt kanban-kit nur noch. */
  private void verbindeMitFremdemBoard(Welt welt) {
    jdbc.update(
        "INSERT INTO fremdboard_verbindung (project_id, art, basis_url, projekt_pfad,"
            + " zugang_verschluesselt, statuslabels, board_id, angebunden_am)"
            + " VALUES (?, 'GITLAB', 'https://gitlab.com', 'gruppe/projekt', 'geheim',"
            + " '{\"ready\":\"Ready\"}'::jsonb, ?, now())",
        welt.projekt(),
        welt.board());
  }

  /** Alle Aufträge des Boards mit jeder Spalte, so wie sie gespeichert sind. */
  private List<Map<String, Object>> zeilen(long board) {
    return jdbc.queryForList("SELECT * FROM publish_order WHERE board_id = ? ORDER BY id", board);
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
    return anlegenId(zugang, auftrag(runId));
  }

  private String anlegenId(String zugang, ObjectNode angaben) throws Exception {
    return antwort(anlegen(zugang, angaben).andExpect(status().isCreated())).get("id").asString();
  }

  /** Ein Auftrag, der erst in einer Stunde verfällt und sich deshalb bestätigen lässt. */
  private String anlegenGueltig(String zugang, String runId) throws Exception {
    return anlegenId(
        zugang, auftrag(runId).put(EXPIRES_AT, Instant.now().plus(1, ChronoUnit.HOURS).toString()));
  }

  private static String klickPfad(String id) {
    return "/api/publish-orders/" + id + "/confirmation";
  }

  /** Der Klick nach Anmeldung im Browser (V4), ohne Rumpf. */
  private ResultActions klick(Cookie wer, String id) throws Exception {
    return mvc.perform(post(klickPfad(id)).cookie(wer));
  }

  /** Die Bestätigung über einen Zugang (V4), ohne Rumpf. */
  private ResultActions klickMitZugang(String zugang, String id) throws Exception {
    return mvc.perform(post(PFAD + "/" + id + "/confirmation").header(TOKEN_HEADER, zugang));
  }

  private static String phrasePfad(String id) {
    return PFAD + "/" + id + "/phrase-confirmation";
  }

  private static String phraseRumpf(boolean mergeProduction) {
    return "{\"mergeProduction\":" + mergeProduction + "}";
  }

  /** Die App meldet das Tippen der Phrase, mit oder ohne den Zusatz (Issue #2350). */
  private ResultActions tippen(String zugang, String id, boolean mergeProduction) throws Exception {
    return mvc.perform(
        post(phrasePfad(id))
            .header(TOKEN_HEADER, zugang)
            .contentType(JSON)
            .content(phraseRumpf(mergeProduction)));
  }

  /**
   * Das Tippen des Owners wird mit {@code code} abgewiesen, kein Eintrag des Boards ändert sich.
   */
  private void tippenAbgewiesen(Welt welt, String id, boolean mergeProduction, int code)
      throws Exception {
    List<Map<String, Object>> vorher = zeilen(welt.board());
    tippen(welt.app(), id, mergeProduction).andExpect(status().is(code));
    assertThat(zeilen(welt.board())).isEqualTo(vorher);
  }

  private void tippenImDienst(Welt welt, long userId, String id) {
    auftraege.bestaetigenDurchTippen(
        userId, welt.projekt(), welt.board(), Long.parseLong(id), false);
  }

  private void ohneBestaetigung(Welt welt, String runId) throws Exception {
    JsonNode eintrag = lesen(welt.kit(), runId);
    assertThat(eintrag.get(STATE).asString()).isEqualTo("open");
    assertThat(eintrag.get(CONFIRMATION).isNull()).isTrue();
  }

  private JsonNode bestaetigungFurKit(Welt welt, String runId) throws Exception {
    return lesen(welt.kit(), runId).get(CONFIRMATION);
  }

  /** Weg und {@code typed}, gleich für das Kit, die Liste des Boards und die mobile Liste. */
  private void getipptFurAlle(Welt welt, String weg, boolean getippt) throws Exception {
    for (JsonNode bestaetigung :
        List.of(
            bestaetigungFurKit(welt, LAUF_GETIPPT),
            eintragAmBoard(welt.owner(), welt.board(), LAUF_GETIPPT).get(CONFIRMATION),
            mobilListe(welt.owner()).get(0).get(CONFIRMATION))) {
      assertThat(bestaetigung.get("access").asString()).isEqualTo(weg);
      assertThat(bestaetigung.get("typed").isBoolean()).isTrue();
      assertThat(bestaetigung.get("typed").asBoolean()).isEqualTo(getippt);
    }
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

  private static void gesperrt(ResultActions antwort) throws Exception {
    antwort
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value(FremdesBoardException.PROBLEM_TYP));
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
      if (eintrag.get(RUN_ID).asString().equals(runId)) {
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
    liste.forEach(eintrag -> ids.add(eintrag.get(RUN_ID).asString()));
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
