package org.mwolff.manban.accesstoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.domain.AppUser;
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

/**
 * Verwaltung der Zugänge des Kits über die echten Filter (Issue #2313, Plan #2310 E1, E13, E16):
 * Anlegen, Auflisten und Widerrufen unter {@code /api/access-tokens/kit} sowie die Auskunft über
 * die eigene Art unter {@code GET /api/kanban/access} (Vertrag V1).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KitZugangVerwaltungIT extends AbstractIntegrationTest {

  private static final String PFAD = "/api/access-tokens/kit";
  private static final String AUSKUNFT_PFAD = "/api/kanban/access";
  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String PLAINTEXT = "plaintext";
  private static final String KIND = "$.kind";
  private static final String ADMIN_EMAIL = "kit-admin@example.com";
  private static final String OWNER_EMAIL = "kit-owner@example.com";
  private static final String ADMIN_NAME = "Adam Admin";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private AppUserRepository users;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private DataSource dataSource;

  /** Ein Projekt mit einem Board, seinem Owner und einem Admin. */
  private record Projekt(long id, long board, Cookie owner, Cookie admin) {}

  private Cookie person(String email, String name) {
    AppUser konto =
        users
            .findByEmail(email)
            .orElseGet(() -> users.save(new AppUser(null, email, name, true, PlatformRole.USER)));
    return anmeldung.anmelden(konto.email(), PlatformRole.USER);
  }

  private Cookie plattformAdmin() {
    return anmeldung.anmelden("kit-plattform-admin@example.com", PlatformRole.ADMIN);
  }

  private long userId(String email) {
    return users.findByEmail(email).orElseThrow().requireId();
  }

  private void mitglied(long projektId, String email, ProjectRole rolle) {
    memberships.save(new ProjectMembership(null, projektId, userId(email), rolle, Instant.now()));
  }

  /** Eine Person mit dieser Rolle im Projekt, angemeldet im Browser. */
  private Cookie mitRolle(Projekt projekt, ProjectRole rolle) {
    String email = "kit-" + rolle.name().toLowerCase(java.util.Locale.ROOT) + "@example.com";
    Cookie session = person(email, "Person " + rolle.name());
    mitglied(projekt.id(), email, rolle);
    return session;
  }

  private JsonNode lesen(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }

  private Projekt projekt() throws Exception {
    Cookie owner = person(OWNER_EMAIL, "Olga Owner");
    long id =
        lesen(
                mvc.perform(
                        post("/api/projects")
                            .cookie(plattformAdmin())
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"Kit\",\"ownerEmail\":\"%s\"}".formatted(OWNER_EMAIL)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    Cookie admin = person(ADMIN_EMAIL, ADMIN_NAME);
    mitglied(id, ADMIN_EMAIL, ProjectRole.ADMIN);
    long board =
        lesen(
                mvc.perform(
                        post("/api/projects/" + id + "/boards")
                            .cookie(owner)
                            .contentType(JSON)
                            .content("{\"name\":\"Veröffentlichung\"}"))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    return new Projekt(id, board, owner, admin);
  }

  private ResultActions anlegen(Cookie session, Projekt projekt, String name) throws Exception {
    return mvc.perform(
        post(PFAD).cookie(session).contentType(JSON).content(anlegeRumpf(projekt, name)));
  }

  private static String anlegeRumpf(Projekt projekt, String name) {
    return "{\"projectId\":%d,\"boardId\":%d,\"name\":\"%s\"}"
        .formatted(projekt.id(), projekt.board(), name);
  }

  private JsonNode angelegt(Cookie session, Projekt projekt, String name) throws Exception {
    return lesen(anlegen(session, projekt, name).andExpect(status().isCreated()));
  }

  private ResultActions auflisten(Cookie session, Projekt projekt) throws Exception {
    return mvc.perform(get(PFAD).param("projectId", String.valueOf(projekt.id())).cookie(session));
  }

  private ResultActions widerrufen(Cookie session, long id) throws Exception {
    return mvc.perform(delete(PFAD + "/" + id).cookie(session));
  }

  private ResultActions auskunft(String klartext) throws Exception {
    return mvc.perform(get(AUSKUNFT_PFAD).header(TOKEN_HEADER, klartext));
  }

  private int kitZugaenge(long boardId) {
    return Objects.requireNonNull(
        new JdbcTemplate(dataSource)
            .queryForObject(
                "SELECT count(*) FROM kanban_access_token WHERE board_id = ? AND art = 'KIT'",
                Integer.class,
                boardId));
  }

  /** Ein gewöhnliches Token des Owners; mit Projekt gebunden, sonst ungebunden. */
  private String gewoehnlichesToken(Projekt projekt, boolean gebunden) throws Exception {
    String rumpf =
        gebunden
            ? "{\"name\":\"CI\",\"projectId\":%d,\"boardId\":%d}"
                .formatted(projekt.id(), projekt.board())
            : "{\"name\":\"Laptop\"}";
    return lesen(
            mvc.perform(
                    post("/api/access-tokens")
                        .cookie(projekt.owner())
                        .contentType(JSON)
                        .content(rumpf))
                .andExpect(status().isCreated()))
        .get(PLAINTEXT)
        .asText();
  }

  private String appZugang(Projekt projekt) throws Exception {
    return lesen(
            mvc.perform(
                    post("/api/access-tokens/app")
                        .cookie(projekt.owner())
                        .contentType(JSON)
                        .content(
                            "{\"projectId\":%d,\"boardId\":%d}"
                                .formatted(projekt.id(), projekt.board())))
                .andExpect(status().isCreated()))
        .get(PLAINTEXT)
        .asText();
  }

  // --- Szenarien ------------------------------------------------------------

  @Test
  @DisplayName("Owner legt an, listet und widerruft; der Klartext steht nur in der Antwort")
  void ownerLegtAnListetUndWiderruft() throws Exception {
    // Given
    Projekt projekt = projekt();

    // When
    JsonNode zugang = angelegt(projekt.owner(), projekt, "Rechner im Keller");

    // Then
    String klartext = zugang.get(PLAINTEXT).asText();
    assertThat(klartext).isNotBlank();
    assertThat(zugang.get("name").asText()).isEqualTo("Rechner im Keller");
    String liste =
        auflisten(projekt.owner(), projekt)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(zugang.get("id").asLong()))
            .andExpect(jsonPath("$[0].name").value("Rechner im Keller"))
            .andExpect(jsonPath("$[0].boardId").value(projekt.board()))
            .andExpect(jsonPath("$[0].boardName").value("Veröffentlichung"))
            .andExpect(jsonPath("$[0].angelegtVon").value("Olga Owner"))
            .andExpect(jsonPath("$[0].art").value("KIT"))
            .andExpect(jsonPath("$[0].revoked").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(liste).doesNotContain(klartext).doesNotContain(PLAINTEXT);
    auskunft(klartext).andExpect(status().isOk()).andExpect(jsonPath(KIND).value("KIT"));

    widerrufen(projekt.owner(), zugang.get("id").asLong()).andExpect(status().isNoContent());
    auflisten(projekt.owner(), projekt).andExpect(jsonPath("$[0].revoked").value(true));
  }

  @Test
  @DisplayName("Ein widerrufener Zugang des Kits wird abgewiesen")
  void einWiderrufenerZugangWirdAbgewiesen() throws Exception {
    // Given
    Projekt projekt = projekt();
    JsonNode zugang = angelegt(projekt.admin(), projekt, "Rechner");

    // When
    widerrufen(projekt.admin(), zugang.get("id").asLong()).andExpect(status().isNoContent());

    // Then
    auskunft(zugang.get(PLAINTEXT).asText()).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("Admin des Projekts legt an, listet und widerruft")
  void adminLegtAnListetUndWiderruft() throws Exception {
    // Given
    Projekt projekt = projekt();

    // When
    JsonNode zugang = angelegt(projekt.admin(), projekt, "Rechner");

    // Then
    auflisten(projekt.admin(), projekt)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].angelegtVon").value(ADMIN_NAME));
    widerrufen(projekt.admin(), zugang.get("id").asLong()).andExpect(status().isNoContent());
  }

  @Test
  @DisplayName("Der Zugang gehört dem Kit-Konto, die anlegende Person steht daneben")
  void derZugangGehoertDemKitKonto() throws Exception {
    // Given
    Projekt projekt = projekt();

    // When
    long id = angelegt(projekt.owner(), projekt, "Rechner").get("id").asLong();

    // Then
    Map<String, Object> zeile =
        new JdbcTemplate(dataSource)
            .queryForMap(
                "SELECT u.system_account, t.created_by FROM kanban_access_token t"
                    + " JOIN app_user u ON u.id = t.user_id WHERE t.id = ?",
                id);
    assertThat(zeile.get("system_account")).isEqualTo(true);
    assertThat(((Number) zeile.get("created_by")).longValue()).isEqualTo(userId(OWNER_EMAIL));
  }

  @Test
  @DisplayName("Mitglied, Viewer, Kunde und Plattform-Admin ohne Rolle werden abgewiesen")
  void ohneOwnerOderAdminWirdAbgewiesen() throws Exception {
    // Given
    Projekt projekt = projekt();
    long id = angelegt(projekt.owner(), projekt, "Rechner").get("id").asLong();
    Cookie[] abgewiesene = {
      mitRolle(projekt, ProjectRole.MEMBER),
      mitRolle(projekt, ProjectRole.VIEWER),
      mitRolle(projekt, ProjectRole.CUSTOMER),
      plattformAdmin()
    };

    // When / Then
    for (Cookie session : abgewiesene) {
      anlegen(session, projekt, "Fremd").andExpect(status().is4xxClientError());
      auflisten(session, projekt).andExpect(status().is4xxClientError());
      widerrufen(session, id).andExpect(status().is4xxClientError());
    }
    assertThat(kitZugaenge(projekt.board())).isEqualTo(1);
    auflisten(projekt.owner(), projekt).andExpect(jsonPath("$[0].revoked").value(false));
  }

  @Test
  @DisplayName("Mit einem Zugriffs-Token, auch dem der Desktop-App, entsteht kein Zugang")
  void mitEinemTokenEntstehtKeinZugang() throws Exception {
    // Given
    Projekt projekt = projekt();
    String[] tokens = {gewoehnlichesToken(projekt, false), appZugang(projekt)};

    // When / Then
    for (String token : tokens) {
      mvc.perform(
              post(PFAD)
                  .header(TOKEN_HEADER, token)
                  .contentType(JSON)
                  .content(anlegeRumpf(projekt, "Per Token")))
          .andExpect(status().isForbidden());
      mvc.perform(
              get(PFAD)
                  .param("projectId", String.valueOf(projekt.id()))
                  .header(TOKEN_HEADER, token))
          .andExpect(status().isForbidden());
    }
    assertThat(kitZugaenge(projekt.board())).isZero();
  }

  @Test
  @DisplayName("Je Board sind mehrere Zugänge des Kits möglich")
  void jeBoardMehrereZugaenge() throws Exception {
    // Given
    Projekt projekt = projekt();

    // When
    String erster = angelegt(projekt.owner(), projekt, "Rechner A").get(PLAINTEXT).asText();
    String zweiter = angelegt(projekt.admin(), projekt, "Rechner B").get(PLAINTEXT).asText();

    // Then
    assertThat(kitZugaenge(projekt.board())).isEqualTo(2);
    auskunft(erster).andExpect(jsonPath(KIND).value("KIT"));
    auskunft(zweiter).andExpect(jsonPath(KIND).value("KIT"));
    auflisten(projekt.owner(), projekt).andExpect(jsonPath("$.length()").value(2));
  }

  @Test
  @DisplayName("Nach dem Austritt der anlegenden Person bleibt der Zugang wirksam")
  void nachDemAustrittBleibtDerZugangWirksam() throws Exception {
    // Given
    Projekt projekt = projekt();
    String klartext = angelegt(projekt.admin(), projekt, "Rechner").get(PLAINTEXT).asText();

    // When
    mvc.perform(
            delete("/api/projects/" + projekt.id() + "/members/" + userId(ADMIN_EMAIL))
                .cookie(projekt.owner()))
        .andExpect(status().isNoContent());

    // Then
    auskunft(klartext).andExpect(status().isOk()).andExpect(jsonPath(KIND).value("KIT"));
    auflisten(projekt.owner(), projekt)
        .andExpect(jsonPath("$[0].revoked").value(false))
        .andExpect(jsonPath("$[0].angelegtVon").value(ADMIN_NAME));
  }

  @Test
  @DisplayName("V1: bestehende Zugänge bleiben STANDARD bzw. APP")
  void bestehendeZugaengeBleibenStandardUndApp() throws Exception {
    // Given
    Projekt projekt = projekt();
    String gebunden = gewoehnlichesToken(projekt, true);
    String ungebunden = gewoehnlichesToken(projekt, false);
    String app = appZugang(projekt);

    // When / Then
    auskunft(gebunden).andExpect(status().isOk()).andExpect(jsonPath(KIND).value("STANDARD"));
    auskunft(ungebunden).andExpect(status().isOk()).andExpect(jsonPath(KIND).value("STANDARD"));
    auskunft(app).andExpect(status().isOk()).andExpect(jsonPath(KIND).value("APP"));
    mvc.perform(get("/api/access-tokens").cookie(projekt.owner()))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].art", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("STANDARD"))));
    auflisten(projekt.owner(), projekt).andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  @DisplayName("V1 ist mit einer Anmeldung im Browser nicht erreichbar")
  void auskunftMitAnmeldungWirdAbgewiesen() throws Exception {
    // Given
    Projekt projekt = projekt();

    // When / Then
    mvc.perform(get(AUSKUNFT_PFAD).cookie(projekt.owner())).andExpect(status().isForbidden());
    mvc.perform(get(AUSKUNFT_PFAD)).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("Die eigenen Tokens der anlegenden Person enthalten keinen Zugang des Kits")
  void eigeneListeOhneKitZugang() throws Exception {
    // Given
    Projekt projekt = projekt();
    angelegt(projekt.owner(), projekt, "Rechner");

    // When / Then
    mvc.perform(get("/api/access-tokens").cookie(projekt.owner()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }
}
