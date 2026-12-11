package org.mwolff.manban.anbieter;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.StellbareUhrConfig;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.mwolff.manban.ratelimit.MutableClock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Gesamttest „Das Rechenzentrum ist nicht erreichbar“ (Issue #2216, Plan #2206 E12, Fachplan #2202
 * Kriterium 10): Der Zugang des Rechenzentrums — ein gewöhnlicher Zugang des Owners, an das Board
 * gebunden — hat die Karten zuletzt vor 10 Minuten gelesen; der Kunde sieht „gerade nicht
 * erreichbar“. Nach dem nächsten Lesen mit diesem Zugang ist der Hinweis weg. Der frisch benutzte
 * gewöhnliche Zugang eines Mitglieds nimmt den Hinweis nicht weg. Ein genutzter Zugang des Kits
 * nimmt ihn weg (Issue #2315, Plan #2310 E17).
 *
 * <p>Die Zeit steuert die stellbare Uhr ({@link StellbareUhrConfig}), wie in {@code
 * AccessTokenLastUsedThrottleIT}: Die Drosselung des Nutzungsstempels liegt im Arbeitsspeicher des
 * geteilten Spring-Kontexts und überlebt das {@code TRUNCATE} der Basisklasse, während die
 * Token-IDs wieder bei 1 beginnen. Ohne das Weiterstellen träfe das Lesen des Rechenzentrums auf
 * den Stempel eines Zugangs aus einem früheren Test und würde nicht gestempelt (Issue #2252).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(StellbareUhrConfig.class)
class AnbieterLageIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String OWNER_EMAIL = "lage-owner@example.com";
  private static final String KUNDE_EMAIL = "lage-kunde@example.com";
  private static final String MITGLIED_EMAIL = "lage-mitglied@example.com";

  @Autowired private MockMvc mvc;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;
  @Autowired private AppUserRepository users;
  @Autowired private ProjectMembershipRepository memberships;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MutableClock clock;

  @BeforeEach
  void letTheThrottleForgetPreviousTests() {
    clock.advance(Duration.ofMinutes(10));
  }

  @Test
  @DisplayName("Szenario: Das Rechenzentrum ist nicht erreichbar")
  void dasRechenzentrumIstNichtErreichbar() throws Exception {
    Lage lage = lageAnlegen();
    Cookie mitglied = anmeldung.anmelden(MITGLIED_EMAIL, PlatformRole.USER);
    mitgliedMitRolle(lage.projekt(), MITGLIED_EMAIL, ProjectRole.MEMBER);

    // Vor dem ersten Lesen steht kein Hinweis.
    JsonNode rechenzentrum = zugang(lage.owner(), lage.projekt(), lage.board(), "Rechenzentrum");
    JsonNode zugangDesMitglieds = zugang(mitglied, lage.projekt(), lage.board(), "CLI");
    mvc.perform(get(lage.pfad()).cookie(lage.kunde()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(false));

    // Angenommen das Rechenzentrum hat die Karten des Boards seit 10 Minuten nicht gelesen —
    // und das Mitglied hat mit seinem gewöhnlichen Zugang gerade gelesen.
    zuletztGenutztVorZehnMinuten(rechenzentrum);
    lesen(zugangDesMitglieds);

    // Wenn der Kunde sein Projekt öffnet, dann steht oben „gerade nicht erreichbar“.
    mvc.perform(get(lage.pfad()).cookie(lage.kunde()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(true))
        .andExpect(jsonPath("$.boards[0].boardId").value(lage.board()))
        .andExpect(jsonPath("$.boards[0].nichtErreichbar").value(true));
    // Ein Mitglied ohne die Rolle Kunde sieht den Hinweis nicht.
    mvc.perform(get(lage.pfad()).cookie(lage.owner()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(false));

    // Und nach dem nächsten Lesen durch das Rechenzentrum ist der Hinweis verschwunden.
    lesen(rechenzentrum);
    mvc.perform(get(lage.pfad()).cookie(lage.kunde()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(false))
        .andExpect(jsonPath("$.boards[0].nichtErreichbar").value(false));
  }

  /**
   * Ein Zugang des Kits gehört keinem Mitglied und hat im Projekt keine Rolle; er zählt trotzdem
   * für „erreichbar“ (Issue #2315, Plan #2310 E17) — sonst stünde beim Kunden nach 6 Minuten „nicht
   * erreichbar“, obwohl das Kit arbeitet.
   */
  @Test
  @DisplayName("Ein genutzter Zugang des Kits lässt den Kunden „erreichbar“ sehen")
  void genutzterKitZugangLaesstDenKundenErreichbarSehen() throws Exception {
    Lage lage = lageAnlegen();
    JsonNode kit =
        anlegen(
            lage.owner(),
            "/api/access-tokens/kit",
            "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Rechner im Keller\"}"
                .formatted(lage.projekt(), lage.board()));

    // Angenommen das Kit hat die Karten des Boards seit 10 Minuten nicht gelesen.
    zuletztGenutztVorZehnMinuten(kit);
    mvc.perform(get(lage.pfad()).cookie(lage.kunde()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(true));

    // Wenn das Kit mit seinem Zugang liest, dann sieht der Kunde das Board erreichbar.
    lesen(kit);
    mvc.perform(get(lage.pfad()).cookie(lage.kunde()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nichtErreichbar").value(false))
        .andExpect(jsonPath("$.boards[0].boardId").value(lage.board()))
        .andExpect(jsonPath("$.boards[0].nichtErreichbar").value(false));
  }

  /** Projekt mit Owner und Kunde und ein Board mit dem Label {@code kit:provider}. */
  private record Lage(Cookie owner, Cookie kunde, long projekt, long board, String pfad) {}

  private Lage lageAnlegen() throws Exception {
    Cookie owner = anmeldung.anmelden(OWNER_EMAIL, PlatformRole.USER);
    Cookie kunde = anmeldung.anmelden(KUNDE_EMAIL, PlatformRole.USER);
    Cookie admin = anmeldung.anmelden("lage-admin@example.com", PlatformRole.ADMIN);
    long projekt =
        anlegen(
                admin,
                "/api/projects",
                "{\"name\":\"Lage\",\"ownerEmail\":\"%s\"}".formatted(OWNER_EMAIL))
            .get("id")
            .asLong();
    mitgliedMitRolle(projekt, KUNDE_EMAIL, ProjectRole.CUSTOMER);
    long board =
        anlegen(owner, "/api/projects/" + projekt + "/boards", "{\"name\":\"B\"}")
            .get("id")
            .asLong();
    anlegen(
        owner,
        "/api/boards/" + board + "/labels",
        "{\"name\":\"kit:provider\",\"color\":\"#111\"}");
    return new Lage(owner, kunde, projekt, board, "/api/projects/" + projekt + "/anbieter/lage");
  }

  private void zuletztGenutztVorZehnMinuten(JsonNode zugang) {
    jdbc.update(
        "update kanban_access_token set last_used_at = ? where id = ?",
        Timestamp.from(clock.instant().minus(Duration.ofMinutes(10))),
        zugang.get("id").asLong());
  }

  private void mitgliedMitRolle(long projekt, String email, ProjectRole rolle) {
    memberships.save(
        new ProjectMembership(
            null, projekt, users.findByEmail(email).orElseThrow().id(), rolle, clock.instant()));
  }

  /** Ein gewöhnlicher, an das Board gebundener Zugang. */
  private JsonNode zugang(Cookie session, long projekt, long board, String name) throws Exception {
    return anlegen(
        session,
        "/api/access-tokens",
        "{\"name\":\"%s\",\"projectId\":%d,\"boardId\":%d}".formatted(name, projekt, board));
  }

  /** Liest die Karten des Boards mit dem Zugang — so liest das Rechenzentrum. */
  private void lesen(JsonNode zugang) throws Exception {
    mvc.perform(get("/api/kanban/items").header(TOKEN_HEADER, zugang.get("plaintext").asText()))
        .andExpect(status().isOk());
  }

  private JsonNode anlegen(Cookie session, String pfad, String inhalt) throws Exception {
    return json.readTree(
        mvc.perform(post(pfad).cookie(session).contentType(JSON).content(inhalt))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8));
  }
}
