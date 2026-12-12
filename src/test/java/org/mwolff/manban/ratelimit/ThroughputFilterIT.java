package org.mwolff.manban.ratelimit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Die Durchsatzbremse in der echten Filterkette (Issue #1002, Plan #995 E1): Sie greift auf dem
 * PAT-Pfad, und die Weboberfläche derselben Person bleibt davon unberührt — strukturell, weil sie
 * über die Session-Authority kommt.
 *
 * <p>Eigener Kontext mit eingeschalteter, eng eingestellter Bremse; die übrigen ITs schalten sie
 * ab. Der Pool ist klein gehalten, damit der zusätzliche Kontext das Verbindungsbudget des
 * geteilten Postgres kaum belastet (Issue #900).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
// @TestPropertySource statt @SpringBootTest(properties): Nur so überschreibt die Subklasse den
// Basiswert, der die Bremse in allen übrigen ITs abschaltet (siehe AbstractIntegrationTest).
@TestPropertySource(
    properties = {
      "manban.ratelimit.throughput.enabled=true",
      "manban.ratelimit.throughput.per-minute=2",
      "manban.ratelimit.throughput.concurrent=10",
      "spring.datasource.hikari.maximum-pool-size=3",
      "spring.datasource.hikari.minimum-idle=1"
    })
@AutoConfigureMockMvc
class ThroughputFilterIT extends AbstractIntegrationTest {

  private static final String EMAIL = "throughput@example.com";

  @Autowired private MockMvc mvc;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;

  @Test
  void exhaustedPatQuota_rejectsThePat_butTheWebInterfaceKeepsAnswering() throws Exception {
    // Given: eine Person mit Sitzung und einem ungebundenen Token.
    Cookie session = session();
    String token = unboundToken(session);

    // When: Das Kontingent (2 je Minute) wird über das Token ausgeschöpft.
    mvc.perform(get("/api/projects").header("X-Kanban-Token", token)).andExpect(status().isOk());
    mvc.perform(get("/api/projects").header("X-Kanban-Token", token)).andExpect(status().isOk());
    mvc.perform(get("/api/projects").header("X-Kanban-Token", token))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.type").value("urn:manban:overload"));

    // Then: Dieselbe Person arbeitet in der Oberfläche ungebremst weiter.
    for (int i = 0; i < 10; i++) {
      mvc.perform(get("/api/projects").cookie(session)).andExpect(status().is2xxSuccessful());
    }
  }

  /**
   * Der Angriff aus Issue #2329: Alle Zugänge des Kits gehören demselben technischen Konto. Zählte
   * die Bremse sie unter diesem Konto, sperrte der Inhaber eines Zugangs die Zugänge aller anderen
   * Projekte mit aus. Mit echten Zugängen zweier Projekte, weil der Schlüssel aus der Auflösung des
   * Tokens kommt und nicht aus dem Filter allein.
   */
  @Test
  void exhaustedKitQuotaOfOneProject_leavesTheKitAccessOfAnotherProjectUntouched()
      throws Exception {
    // Given: zwei Projekte verschiedener Owner, jedes mit einem Zugang des Kits.
    String angreifer = kitToken("kit-angreifer@example.com", "Angreifer");
    String opfer = kitToken("kit-opfer@example.com", "Opfer");

    // When: Der Inhaber des ersten Zugangs schöpft sein Kontingent (2 je Minute) aus.
    kitAufruf(angreifer).andExpect(status().isOk());
    kitAufruf(angreifer).andExpect(status().isOk());
    kitAufruf(angreifer)
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.type").value("urn:manban:overload"));

    // Then: Der Zugang des anderen Projekts hat sein volles eigenes Kontingent.
    kitAufruf(opfer).andExpect(status().isOk());
    kitAufruf(opfer).andExpect(status().isOk());
  }

  private ResultActions kitAufruf(String token) throws Exception {
    return mvc.perform(get("/api/kanban/items").header("X-Kanban-Token", token));
  }

  /** Legt ein Projekt mit Board für den Owner an und darin einen Zugang des Kits. */
  private String kitToken(String ownerEmail, String name) throws Exception {
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    Cookie admin = anmeldung.anmelden("throughput-admin@example.com", PlatformRole.ADMIN);
    long projekt =
        anlegen(
                admin,
                "/api/projects",
                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}".formatted(name, ownerEmail))
            .get("id")
            .asLong();
    long board =
        anlegen(owner, "/api/projects/" + projekt + "/boards", "{\"name\":\"B\"}")
            .get("id")
            .asLong();
    return anlegen(
            owner,
            "/api/access-tokens/kit",
            "{\"projectId\":%d,\"boardId\":%d,\"name\":\"Kit %s\"}".formatted(projekt, board, name))
        .get("plaintext")
        .asText();
  }

  private String unboundToken(Cookie session) throws Exception {
    return anlegen(session, "/api/access-tokens", "{\"name\":\"cli\"}").get("plaintext").asText();
  }

  private JsonNode anlegen(Cookie session, String pfad, String inhalt) throws Exception {
    return json.readTree(
        mvc.perform(post(pfad).cookie(session).contentType("application/json").content(inhalt))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private Cookie session() {
    return anmeldung.anmelden(EMAIL, PlatformRole.USER);
  }
}
