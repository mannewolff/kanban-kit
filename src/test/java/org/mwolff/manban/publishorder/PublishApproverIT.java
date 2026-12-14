package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.TransactionRace;
import org.mwolff.manban.auth.application.AuthProperties;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.MembershipService;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.application.ProjectRepository;
import org.mwolff.manban.project.domain.Project;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.mwolff.manban.publishorder.application.ApproverIsViewerException;
import org.mwolff.manban.publishorder.application.PublishApproverService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Die Liste der Freigabeberechtigten je Projekt (Issue #2317, Plan #2310 E13, E15, E20; fachlich
 * #2306 Kriterien 4 bis 6): zu Beginn leer, für jedes Mitglied lesbar, geändert nur von echtem
 * Owner oder Admin mit Sitzung, und nur mit einem echten Mitglied ohne Rolle Viewer. Wer Viewer
 * wird oder das Projekt verlässt, fällt von der Liste (Issue #2318, E7).
 */
// PMD.TooManyMethods, PMD.GodClass: Je Akzeptanzfall der Liste eine @Test-Methode (Issues #2317 und
// #2318) und dazu die kleinen Aufruf-Helfer, die die Fälle lesbar halten. Die Breite misst den
// Umfang des Vertrags, nicht ein Design-Problem des Tests.
@SuppressWarnings({"PMD.TooManyMethods", "PMD.GodClass"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class PublishApproverIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String PLAINTEXT = "plaintext";
  private static final String USER_ID = "userId";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ProjectRepository projects;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private MembershipService membershipService;
  @Autowired private PublishApproverService approvers;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private DataSource dataSource;
  @Autowired private AuthProperties authProperties;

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
      long viewerId,
      Cookie kunde,
      long kundeId) {}

  // --- Akzeptanzkriterium ----------------------------------------------------

  @Test
  @DisplayName("Szenario: Wer nur schreiben darf, kann sich nicht selbst berechtigen")
  void werNurSchreibenDarfKannSichNichtSelbstBerechtigen() throws Exception {
    // Angenommen eine Person darf im Projekt Karten bearbeiten, verwaltet es aber nicht
    Welt welt = welt("selbst");

    // Wenn sie versucht, sich auf die Liste der Freigabeberechtigten zu setzen
    int code = antwortcode(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.member()));

    // Dann weist das Board den Versuch ab
    assertThat(code).isEqualTo(403);
    // Und die Liste bleibt unverändert
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Niemand steht auf der Liste")
  void niemandStehtAufDerListe() throws Exception {
    // Angenommen die Liste der Freigabeberechtigten des Projekts ist leer
    Welt welt = welt("niemand");
    String kit =
        token(
            welt.owner(),
            "/api/access-tokens/kit",
            "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner\"}"
                .formatted(welt.projekt(), welt.board()));
    erfolgreich(
        post("/api/kanban/publish-orders")
            .header(TOKEN_HEADER, kit)
            .contentType(JSON)
            .content(
                """
                {"runId":"lauf-niemand","commit":"3f2c1a9e","mergeProduction":false,\
                "requestedOn":"rechner-1","requestedAt":"2026-12-11T10:00:00Z",\
                "expiresAt":"2026-12-11T11:00:00Z"}"""));

    // Wenn das Kit den Eintrag eines Auftrags liest
    JsonNode eintrag =
        lesen(
            mvc.perform(get("/api/kanban/publish-orders/lauf-niemand").header(TOKEN_HEADER, kit))
                .andExpect(status().isOk()));

    // Dann erfährt es, dass niemand festgelegt ist, und wo die Liste steht
    assertThat(eintrag.get("approversDefined").asBoolean()).isFalse();
    assertThat(eintrag.get("approversUrl").asText())
        .isEqualTo(
            authProperties.baseUrl().replaceAll("/+$", "")
                + "/projects/"
                + welt.projekt()
                + "/publish-approvers");
    // Und auf der Seite der Liste steht, wie man Berechtigte festlegt — belegt das Frontend-Paket
    // der Seite (Issue #2325).
  }

  @Test
  @DisplayName("Die Liste eines neuen Projekts ist leer")
  void dieListeEinesNeuenProjektsIstLeer() throws Exception {
    Welt welt = welt("neu");

    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Die Liste eines bestehenden Projekts mit Mitgliedern ist leer")
  void dieListeEinesBestehendenProjektsIstLeer() throws Exception {
    // Given: ein Projekt, das ohne den Anlege-Ablauf entstand, mit Mitgliedern jeder Rolle.
    Cookie owner = anmeldung.anmelden("bestand-owner@example.com", PlatformRole.USER);
    long ownerId = id("bestand-owner@example.com");
    long projekt =
        projects
            .save(new Project(null, "Bestand", ownerId, Instant.now(), null, false, null))
            .requireId();
    mitglied(projekt, ownerId, ProjectRole.OWNER);
    for (ProjectRole rolle : List.of(ProjectRole.ADMIN, ProjectRole.MEMBER, ProjectRole.CUSTOMER)) {
      String email = "bestand-" + rolle.name().toLowerCase(Locale.ROOT) + "@example.com";
      anmeldung.konto(email, PlatformRole.USER);
      mitglied(projekt, id(email), rolle);
    }

    // When / Then
    assertThat(liste(projekt, owner)).isEmpty();
  }

  @Test
  @DisplayName("Viewer und Kunde sehen die Liste")
  void viewerUndKundeSehenDieListe() throws Exception {
    // Given
    Welt welt = welt("sehen");
    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));

    // When / Then
    for (Cookie wer : List.of(welt.viewer(), welt.kunde())) {
      assertThat(liste(welt.projekt(), wer))
          .singleElement()
          .satisfies(
              eintrag -> assertThat(eintrag.get(USER_ID).asLong()).isEqualTo(welt.memberId()));
    }
  }

  @Test
  @DisplayName("Wer nicht Mitglied ist, sieht die Liste nicht")
  void nichtmitgliedSiehtDieListeNicht() throws Exception {
    Welt welt = welt("fremd-lesen");
    Cookie fremd = anmeldung.anmelden("fremd-lesen-x@example.com", PlatformRole.USER);

    mvc.perform(get(pfad(welt.projekt())).cookie(fremd)).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("Owner und Admin fügen hinzu und entfernen")
  void ownerUndAdminFuegenHinzuUndEntfernen() throws Exception {
    // Given
    Welt welt = welt("verwalten");

    // When: der Owner setzt das Mitglied auf die Liste, der Admin den Owner.
    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));
    erfolgreich(hinzufuegen(welt.projekt(), welt.ownerId()).cookie(welt.admin()));

    // Then
    assertThat(userIds(welt.projekt(), welt.owner()))
        .containsExactlyInAnyOrder(welt.memberId(), welt.ownerId());
    JsonNode eintrag = liste(welt.projekt(), welt.owner()).get(0);
    assertThat(eintrag.get("displayName").asText()).isNotBlank();
    assertThat(eintrag.get("addedAt").asText()).isNotBlank();

    // When: der Admin nimmt das Mitglied wieder herunter, der Owner sich selbst.
    erfolgreich(entfernen(welt.projekt(), welt.memberId()).cookie(welt.admin()));
    erfolgreich(entfernen(welt.projekt(), welt.ownerId()).cookie(welt.owner()));

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Zweimal hinzufügen lässt die Person einmal auf der Liste")
  void zweimalHinzufuegenIstEinEintrag() throws Exception {
    Welt welt = welt("zweimal");

    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));
    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));

    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.memberId());
  }

  @Test
  @DisplayName("Ein Kunde kann auf der Liste stehen")
  void einKundeKannAufDerListeStehen() throws Exception {
    Welt welt = welt("kunde");

    erfolgreich(hinzufuegen(welt.projekt(), welt.kundeId()).cookie(welt.owner()));

    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.kundeId());
  }

  @Test
  @DisplayName("Der Plattform-Admin ohne eigene Rolle ändert die Liste nicht")
  void plattformAdminOhneRolleAendertNicht() throws Exception {
    // Given
    Welt welt = welt("plattform");
    erfolgreich(hinzufuegen(welt.projekt(), welt.kundeId()).cookie(welt.owner()));
    Cookie plattformAdmin = plattformAdmin();

    // When
    int hinzu = antwortcode(hinzufuegen(welt.projekt(), welt.memberId()).cookie(plattformAdmin));
    int weg = antwortcode(entfernen(welt.projekt(), welt.kundeId()).cookie(plattformAdmin));

    // Then
    // Ohne eigene Rolle ist er hier ein Nichtmitglied wie jedes andere
    // (requireEchterOwnerOderAdmin).
    assertThat(List.of(hinzu, weg)).containsExactly(404, 404);
    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.kundeId());
  }

  @Test
  @DisplayName("Mitglied, Viewer und Kunde entfernen niemanden von der Liste")
  void ohneVerwaltungsrolleWirdNichtEntfernt() throws Exception {
    // Given
    Welt welt = welt("nicht-entfernen");
    erfolgreich(hinzufuegen(welt.projekt(), welt.kundeId()).cookie(welt.owner()));

    // When / Then
    for (Cookie wer : List.of(welt.member(), welt.viewer(), welt.kunde())) {
      mvc.perform(entfernen(welt.projekt(), welt.kundeId()).cookie(wer))
          .andExpect(status().isForbidden());
    }
    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.kundeId());
  }

  @Test
  @DisplayName("Ein Viewer kommt nicht auf die Liste (400)")
  void viewerHinzufuegenIst400() throws Exception {
    Welt welt = welt("viewer");

    mvc.perform(hinzufuegen(welt.projekt(), welt.viewerId()).cookie(welt.owner()))
        .andExpect(status().isBadRequest());

    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Wer nicht Mitglied ist, kommt nicht auf die Liste (404)")
  void nichtmitgliedHinzufuegenIst404() throws Exception {
    // Given: ein Konto, das es gibt, und eine Nummer, zu der es keins gibt.
    Welt welt = welt("nichtmitglied");
    anmeldung.konto("nichtmitglied-x@example.com", PlatformRole.USER);
    long fremd = id("nichtmitglied-x@example.com");

    // When / Then
    for (long wer : List.of(fremd, 999_999L)) {
      mvc.perform(hinzufuegen(welt.projekt(), wer).cookie(welt.owner()))
          .andExpect(status().isNotFound());
    }
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Ohne Person im Rumpf wird nichts hinzugefügt (400)")
  void ohnePersonIst400() throws Exception {
    Welt welt = welt("leer");

    mvc.perform(post(pfad(welt.projekt())).cookie(welt.owner()).contentType(JSON).content("{}"))
        .andExpect(status().isBadRequest());

    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Kein Zugang ändert oder liest die Liste, auch nicht der der Desktop-App (403)")
  void keinZugangAendertDieListe() throws Exception {
    // Given: vier Zugänge des Owners — ungebunden, gebunden, Kit und Desktop-App.
    Welt welt = welt("zugaenge");
    erfolgreich(hinzufuegen(welt.projekt(), welt.kundeId()).cookie(welt.owner()));
    String ungebunden = token(welt.owner(), "/api/access-tokens", "{\"name\":\"Laptop\"}");
    String gebunden =
        token(
            welt.owner(),
            "/api/access-tokens",
            "{\"name\":\"CI\",\"projectId\":%d,\"boardId\":%d}"
                .formatted(welt.projekt(), welt.board()));
    String kit =
        token(
            welt.owner(),
            "/api/access-tokens/kit",
            "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner\"}"
                .formatted(welt.projekt(), welt.board()));
    String app =
        token(
            welt.owner(),
            "/api/access-tokens/app",
            "{\"projectId\":%d,\"boardId\":%d}".formatted(welt.projekt(), welt.board()));

    // When / Then
    for (String zugang : List.of(ungebunden, gebunden, kit, app)) {
      mvc.perform(hinzufuegen(welt.projekt(), welt.memberId()).header(TOKEN_HEADER, zugang))
          .andExpect(status().isForbidden());
      mvc.perform(entfernen(welt.projekt(), welt.kundeId()).header(TOKEN_HEADER, zugang))
          .andExpect(status().isForbidden());
      mvc.perform(get(pfad(welt.projekt())).header(TOKEN_HEADER, zugang))
          .andExpect(status().isForbidden());
    }
    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.kundeId());
  }

  @Test
  @DisplayName(
      "Wechsel auf Viewer gleichzeitig mit dem Hinzufügen lässt die Person nicht auf der Liste")
  void wechselAufViewerGleichzeitigMitDemHinzufuegen() throws Exception {
    // Given
    Welt welt = welt("rennen");

    // When: Der Rollenwechsel hält seine Transaktion offen; das Hinzufügen muss auf die Sperre der
    // Mitgliedschaftszeile warten (sonst bricht TransactionRace ab) und sieht danach Viewer.
    TransactionRace.Result rennen =
        new TransactionRace(transactionManager, dataSource)
            .run(
                () ->
                    membershipService.changeRole(
                        welt.ownerId(), welt.projekt(), welt.memberId(), ProjectRole.VIEWER),
                () -> approvers.hinzufuegen(welt.ownerId(), welt.projekt(), welt.memberId()));

    // Then
    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isInstanceOf(ApproverIsViewerException.class);
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  // --- Wer Viewer wird oder das Projekt verlässt (Issue #2318, Plan #2310 E7) ---

  @Test
  @DisplayName("Entfernen aus dem Projekt nimmt die Person von der Liste")
  void entfernenAusDemProjektNimmtVonDerListe() throws Exception {
    // Given
    Welt welt = welt("raus");
    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));

    // When
    erfolgreich(delete(mitgliedPfad(welt.projekt(), welt.memberId())).cookie(welt.owner()));

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Wer das Projekt verlässt, fällt von der Liste")
  void verlassenDesProjektsNimmtVonDerListe() throws Exception {
    // Given: Der Admin steht auf der Liste und nimmt sich selbst aus dem Projekt.
    Welt welt = welt("verlassen");
    erfolgreich(hinzufuegen(welt.projekt(), welt.adminId()).cookie(welt.owner()));

    // When
    erfolgreich(delete(mitgliedPfad(welt.projekt(), welt.adminId())).cookie(welt.admin()));

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Wechsel auf Viewer von Mitglied, Admin und Kunde nimmt die Person von der Liste")
  void wechselAufViewerNimmtVonDerListe() throws Exception {
    // Given
    Welt welt = welt("viewer-wechsel");
    List<Long> personen = List.of(welt.memberId(), welt.adminId(), welt.kundeId());
    for (long person : personen) {
      erfolgreich(hinzufuegen(welt.projekt(), person).cookie(welt.owner()));
    }

    // When
    for (long person : personen) {
      erfolgreich(rolleSetzen(welt.projekt(), person, ProjectRole.VIEWER).cookie(welt.owner()));
    }

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Erneute Einladung als Viewer nimmt Mitglied, Admin und Kunde von der Liste")
  void erneuteEinladungAlsViewerNimmtVonDerListe() throws Exception {
    // Given
    Welt welt = welt("viewer-einladung");
    List<Long> personen = List.of(welt.memberId(), welt.adminId(), welt.kundeId());
    for (long person : personen) {
      erfolgreich(hinzufuegen(welt.projekt(), person).cookie(welt.owner()));
    }

    // When
    for (String rolle : List.of("member", "admin", "kunde")) {
      erfolgreich(
          einladen(welt.projekt(), email("viewer-einladung", rolle), ProjectRole.VIEWER)
              .cookie(welt.owner()));
    }

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Nach der Rückkehr zu Mitglied steht die Person nicht wieder auf der Liste")
  void nachRueckkehrNichtWiederAufDerListe() throws Exception {
    // Given: Das Mitglied wird Viewer und wieder Mitglied; der Kunde verlässt das Projekt und
    // kommt per Einladung als Mitglied zurück.
    Welt welt = welt("rueckkehr");
    erfolgreich(hinzufuegen(welt.projekt(), welt.memberId()).cookie(welt.owner()));
    erfolgreich(hinzufuegen(welt.projekt(), welt.kundeId()).cookie(welt.owner()));
    erfolgreich(
        rolleSetzen(welt.projekt(), welt.memberId(), ProjectRole.VIEWER).cookie(welt.owner()));
    erfolgreich(delete(mitgliedPfad(welt.projekt(), welt.kundeId())).cookie(welt.owner()));

    // When
    erfolgreich(
        rolleSetzen(welt.projekt(), welt.memberId(), ProjectRole.MEMBER).cookie(welt.owner()));
    erfolgreich(
        einladen(welt.projekt(), email("rueckkehr", "kunde"), ProjectRole.MEMBER)
            .cookie(welt.owner()));

    // Then
    assertThat(liste(welt.projekt(), welt.owner())).isEmpty();
  }

  @Test
  @DisplayName("Wechsel von Admin auf Mitglied lässt die Person auf der Liste")
  void wechselVonAdminAufMitgliedBleibtAufDerListe() throws Exception {
    // Given
    Welt welt = welt("admin-mitglied");
    erfolgreich(hinzufuegen(welt.projekt(), welt.adminId()).cookie(welt.owner()));

    // When
    erfolgreich(
        rolleSetzen(welt.projekt(), welt.adminId(), ProjectRole.MEMBER).cookie(welt.owner()));

    // Then
    assertThat(userIds(welt.projekt(), welt.owner())).containsExactly(welt.adminId());
  }

  // --- Aufbau ----------------------------------------------------------------

  private Welt welt(String kennung) throws Exception {
    String ownerEmail = "freigabe-" + kennung + "-owner@example.com";
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    long projekt =
        lesen(
                mvc.perform(
                        post("/api/projects")
                            .cookie(plattformAdmin())
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}"
                                    .formatted("Freigabe " + kennung, ownerEmail)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    long board =
        lesen(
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
        id(email(kennung, "viewer")),
        kunde,
        id(email(kennung, "kunde")));
  }

  private Cookie person(String kennung, String rolle, long projekt, ProjectRole projektRolle) {
    String email = email(kennung, rolle);
    Cookie cookie = anmeldung.anmelden(email, PlatformRole.USER);
    mitglied(projekt, id(email), projektRolle);
    return cookie;
  }

  private static String email(String kennung, String rolle) {
    return "freigabe-" + kennung + "-" + rolle + "@example.com";
  }

  private void mitglied(long projekt, long userId, ProjectRole rolle) {
    memberships.save(new ProjectMembership(null, projekt, userId, rolle, Instant.now()));
  }

  private long id(String email) {
    return anmeldung.konto(email, PlatformRole.USER).requireId();
  }

  private Cookie plattformAdmin() {
    return anmeldung.anmelden("plattform-admin-ohne-rolle@example.com", PlatformRole.ADMIN);
  }

  private String token(Cookie owner, String pfad, String rumpf) throws Exception {
    return lesen(erfolgreich(post(pfad).cookie(owner).contentType(JSON).content(rumpf)))
        .get(PLAINTEXT)
        .asText();
  }

  // --- Aufrufe ---------------------------------------------------------------

  private static String pfad(long projekt) {
    return "/api/projects/" + projekt + "/publish-approvers";
  }

  private static MockHttpServletRequestBuilder hinzufuegen(long projekt, long userId) {
    return post(pfad(projekt)).contentType(JSON).content("{\"userId\":%d}".formatted(userId));
  }

  private static String mitgliedPfad(long projekt, long userId) {
    return "/api/projects/" + projekt + "/members/" + userId;
  }

  private static MockHttpServletRequestBuilder rolleSetzen(
      long projekt, long userId, ProjectRole rolle) {
    return patch(mitgliedPfad(projekt, userId))
        .contentType(JSON)
        .content("{\"role\":\"%s\"}".formatted(rolle.name()));
  }

  private static MockHttpServletRequestBuilder einladen(
      long projekt, String email, ProjectRole rolle) {
    return post("/api/projects/" + projekt + "/invitations")
        .contentType(JSON)
        .content("{\"email\":\"%s\",\"role\":\"%s\"}".formatted(email, rolle.name()));
  }

  private static MockHttpServletRequestBuilder entfernen(long projekt, long userId) {
    return delete(pfad(projekt) + "/" + userId);
  }

  private JsonNode liste(long projekt, Cookie wer) throws Exception {
    return lesen(mvc.perform(get(pfad(projekt)).cookie(wer)).andExpect(status().isOk()));
  }

  private List<Long> userIds(long projekt, Cookie wer) throws Exception {
    return liste(projekt, wer).findValues(USER_ID).stream().map(JsonNode::asLong).toList();
  }

  private int antwortcode(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andReturn().getResponse().getStatus();
  }

  private ResultActions erfolgreich(MockHttpServletRequestBuilder anfrage) throws Exception {
    return mvc.perform(anfrage).andExpect(status().is2xxSuccessful());
  }

  private JsonNode lesen(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }
}
