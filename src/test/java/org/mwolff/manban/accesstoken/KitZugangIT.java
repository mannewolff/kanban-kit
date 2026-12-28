package org.mwolff.manban.accesstoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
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
 * Einträge eines Zugangs des Kits stehen unter dem Namen „Kit“ (Issue #2316, Plan #2310 E3, E4,
 * fachlich #2306 Kriterium 1): Kommentare und Verlauf tragen das Kennzeichen {@code kitZugang} und
 * den Namen des Zugangs, die Entscheidungskette nennt „Kit · &lt;Name des Zugangs&gt;“. Ein Mensch,
 * der sich „Kit“ nennt, bekommt das Kennzeichen nicht.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KitZugangIT extends AbstractIntegrationTest {

  private static final String JSON = "application/json";
  private static final String TOKEN_HEADER = "X-Kanban-Token";
  private static final String ZUGANG = "Rechner im Keller";
  private static final String KIT_ZUGANG = "kitZugang";
  private static final String TOKEN_NAME = "tokenName";
  private static final String AUTHOR_NAME = "authorName";
  private static final String CARDS = "/api/cards/";
  private static final String ITEMS = "/api/kanban/items/";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private JdbcTemplate jdbc;

  /** Ein Projekt mit Board, dessen Owner, und ein Zugang des Kits an diesem Board. */
  private record Ort(long board, Cookie owner, String ownerName, String kit) {}

  @Test
  @DisplayName("Szenario: Ein Eintrag des Kits erscheint unter dem Namen des Kits")
  void eintragDesKitsErscheintUnterDemNamenDesKits() throws Exception {
    // Given: für ein Board gibt es einen Zugang der Art „Kit“
    Ort o = ort("kommentar");
    long karte = karte(o, "Karte");

    // When: ein Lauf mit diesem Zugang schreibt einen Kommentar an die Karte
    mvc.perform(
            post(ITEMS + karte + "/comments")
                .header(TOKEN_HEADER, o.kit())
                .contentType(JSON)
                .content("{\"body\":\"Bericht des Laufs\"}"))
        .andExpect(status().isCreated());

    // Then: der Kommentar steht unter dem Namen des Kits, nicht unter dem der Person
    JsonNode kommentar = letzter(lesen(sitzung(o.owner(), get(CARDS + karte + "/comments"))));
    assertThat(kommentar.get(AUTHOR_NAME).asString()).isEqualTo("Kit");
    assertThat(kommentar.get(AUTHOR_NAME).asString()).isNotEqualTo(o.ownerName());
    assertThat(kommentar.toString()).doesNotContain(o.ownerName());
    assertThat(kommentar.get(KIT_ZUGANG).asBoolean()).isTrue();
    assertThat(kommentar.get(TOKEN_NAME).asString()).isEqualTo(ZUGANG);
    assertThat(kommentar.get("vonKi").asBoolean()).isTrue();
    assertThat(kommentar.get("zugangArt").asString()).isEqualTo("STANDARD");
  }

  @Test
  @DisplayName("Eine Kartenänderung des Kits steht im Verlauf mit Kennzeichen und Zugangsnamen")
  void kartenaenderungDesKitsStehtImVerlaufMitKennzeichen() throws Exception {
    // Given
    Ort o = ort("verlauf");
    long karte = karte(o, "Karte");

    // When
    mvc.perform(
            put(ITEMS + karte + "/move")
                .header(TOKEN_HEADER, o.kit())
                .contentType(JSON)
                .content("{\"column\":\"READY\",\"position\":0}"))
        .andExpect(status().isOk());

    // Then
    JsonNode verlauf = lesen(sitzung(o.owner(), get(CARDS + karte + "/activity")));
    JsonNode zug = letzter(verlauf);
    assertThat(zug.get("type").asString()).isEqualTo("MOVED");
    assertThat(zug.get(KIT_ZUGANG).asBoolean()).isTrue();
    assertThat(zug.get(TOKEN_NAME).asString()).isEqualTo(ZUGANG);
    assertThat(verlauf.get(0).get(KIT_ZUGANG).asBoolean())
        .as("Die Anlage durch den Owner ist kein Eintrag des Kits")
        .isFalse();
  }

  @Test
  @DisplayName("Ein Mensch mit dem Anzeigenamen „Kit“ bekommt das Kennzeichen nicht")
  void menschNamensKitBekommtDasKennzeichenNicht() throws Exception {
    // Given: der Owner nennt sich „Kit“
    Ort o = ort("mensch");
    jdbc.update("UPDATE app_user SET display_name = 'Kit' WHERE email = ?", email("mensch"));
    long karte = karte(o, "Karte");

    // When
    sitzung(
        o.owner(),
        post(CARDS + karte + "/comments").contentType(JSON).content("{\"body\":\"Ich bin Kit\"}"));
    sitzung(o.owner(), patch(CARDS + karte).contentType(JSON).content("{\"title\":\"Umbenannt\"}"));

    // Then
    JsonNode kommentar = letzter(lesen(sitzung(o.owner(), get(CARDS + karte + "/comments"))));
    assertThat(kommentar.get(AUTHOR_NAME).asString()).isEqualTo("Kit");
    assertThat(kommentar.get(KIT_ZUGANG).asBoolean()).isFalse();
    assertThat(kommentar.get("vonKi").asBoolean()).isFalse();
    JsonNode verlauf = lesen(sitzung(o.owner(), get(CARDS + karte + "/activity")));
    assertThat(verlauf).isNotEmpty();
    verlauf.forEach(e -> assertThat(e.get(KIT_ZUGANG).asBoolean()).as(e.toString()).isFalse());
  }

  @Test
  @DisplayName("Die Entscheidungskette nennt den Zugang des Kits „Kit · <Name des Zugangs>“")
  void entscheidungsketteNenntKitMitZugangsnamen() throws Exception {
    // Given: Plan und Paket legt das Kit an, das Paket geht über das Kit in Arbeit
    Ort o = ort("kette");
    Item plan = kitAnlegen(o, "[Plan] Weg", "Plan-Modell: claude-opus-5-5", null);
    Item paket = kitAnlegen(o, "Paket", "Plan: Issue #" + plan.number(), plan.number());
    for (String spalte : List.of("IN_PROGRESS", "IN_REVIEW")) {
      mvc.perform(
              put(ITEMS + paket.id() + "/move")
                  .header(TOKEN_HEADER, o.kit())
                  .contentType(JSON)
                  .content("{\"column\":\"%s\",\"position\":0}".formatted(spalte)))
          .andExpect(status().isOk());
    }

    // When
    JsonNode kette = lesen(sitzung(o.owner(), get(CARDS + paket.id() + "/entscheidungskette")));

    // Then: Umsetzung und Herkunft des Pakets führte der Zugang des Kits aus
    List<String> namen = new ArrayList<>();
    for (JsonNode abschnitt : kette.get("abschnitte")) {
      if (!"PAKET".equals(abschnitt.get("art").asString())) {
        continue;
      }
      for (JsonNode glied : abschnitt.get("glieder")) {
        String art = glied.get("art").asString();
        if ("UMSETZUNG".equals(art) || "HERKUNFT".equals(art)) {
          namen.add(glied.get("ausgefuehrtVon").get("name").asString());
        }
      }
    }
    assertThat(namen).hasSize(2).containsOnly("Kit · " + ZUGANG);
  }

  // --- Aufbau ----------------------------------------------------------------

  private record Item(long id, int number) {}

  private static String email(String kennung) {
    return "kit-zugang-" + kennung + "@example.com";
  }

  private Ort ort(String kennung) throws Exception {
    String ownerEmail = email(kennung);
    Cookie owner = anmeldung.anmelden(ownerEmail, PlatformRole.USER);
    Cookie admin = anmeldung.anmelden("kit-zugang-admin@example.com", PlatformRole.ADMIN);
    long projekt =
        lesen(
                mvc.perform(
                        post("/api/projects")
                            .cookie(admin)
                            .contentType(JSON)
                            .content(
                                "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}"
                                    .formatted("Kit " + kennung, ownerEmail)))
                    .andExpect(status().isCreated()))
            .get("id")
            .asLong();
    long board =
        lesen(
                sitzung(
                    owner,
                    post("/api/projects/" + projekt + "/boards")
                        .contentType(JSON)
                        .content("{\"name\":\"Board\"}")))
            .get("id")
            .asLong();
    String kit =
        lesen(
                sitzung(
                    owner,
                    post("/api/access-tokens/kit")
                        .contentType(JSON)
                        .content(
                            "{\"projectId\":%d,\"boardId\":%d,\"name\":\"%s\"}"
                                .formatted(projekt, board, ZUGANG))))
            .get("plaintext")
            .asString();
    String ownerName =
        jdbc.queryForObject(
            "SELECT display_name FROM app_user WHERE email = ?", String.class, ownerEmail);
    return new Ort(board, owner, String.valueOf(ownerName), kit);
  }

  private long karte(Ort o, String titel) throws Exception {
    JsonNode board = lesen(sitzung(o.owner(), get("/api/boards/" + o.board())));
    long spalte = board.get("columns").get(0).get("id").asLong();
    return lesen(
            sitzung(
                o.owner(),
                post("/api/boards/" + o.board() + "/cards")
                    .contentType(JSON)
                    .content("{\"columnId\":%d,\"title\":\"%s\"}".formatted(spalte, titel))))
        .get("id")
        .asLong();
  }

  private Item kitAnlegen(Ort o, String titel, String text, @Nullable Integer herkunft)
      throws Exception {
    Map<String, Object> karte = new LinkedHashMap<>();
    karte.put("title", titel);
    karte.put("body", text);
    karte.put("column", "BACKLOG");
    if (herkunft != null) {
      karte.put("derivedFrom", herkunft);
    }
    JsonNode angelegt =
        lesen(
            mvc.perform(
                    post("/api/kanban/items")
                        .header(TOKEN_HEADER, o.kit())
                        .contentType(JSON)
                        .content(json.writeValueAsString(karte)))
                .andExpect(status().isCreated()));
    return new Item(angelegt.get("id").asLong(), angelegt.get("number").asInt());
  }

  private ResultActions sitzung(Cookie session, MockHttpServletRequestBuilder anfrage)
      throws Exception {
    return mvc.perform(anfrage.cookie(session)).andExpect(status().is2xxSuccessful());
  }

  private JsonNode lesen(ResultActions antwort) throws Exception {
    return json.readTree(antwort.andReturn().getResponse().getContentAsString());
  }

  private static JsonNode letzter(JsonNode liste) {
    assertThat(liste).isNotEmpty();
    return liste.get(liste.size() - 1);
  }
}
