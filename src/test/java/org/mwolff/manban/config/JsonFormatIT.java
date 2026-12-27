package org.mwolff.manban.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.nightrun.domain.NightRunStage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hält das JSON der laufenden Anwendung Zeichen für Zeichen fest (Issue #2499): Oberfläche, {@code
 * tbx} und das Kit lesen es, darum darf ein Wechsel der JSON-Bibliothek es nicht verändern.
 *
 * <p>Die Erwartungen entstanden mit Jackson 2. Geprüft wird über HTTP an einem eigenen
 * Probe-Controller, damit der Test keine Klasse der Bibliothek braucht und beim Wechsel unverändert
 * bleibt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(JsonFormatIT.Probe.class)
class JsonFormatIT extends AbstractIntegrationTest {

  private static final String PFAD = "/json-probe";

  @Autowired private MockMvc mvc;

  enum Zustand {
    IN_ARBEIT,
    FERTIG;

    @Override
    public String toString() {
      return "Anzeige " + name();
    }
  }

  record Zeiten(
      Instant genau,
      Instant sekunde,
      LocalDate tag,
      LocalTime uhrzeit,
      @JsonFormat(pattern = "HH:mm") LocalTime kurz) {}

  record Felder(
      String zuletzt,
      @Nullable String leer,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String weggelassen,
      List<String> liste,
      Map<String, Integer> zuordnung,
      @JsonProperty("final") String endzustand,
      boolean aktiv,
      Zustand zustand,
      long anfang) {}

  record Zahlen(BigDecimal betrag, BigDecimal gross, double anteil, Double ganz, int zahl) {}

  record Eingabe(
      @Nullable String text,
      int zahl,
      boolean schalter,
      @Nullable Long id,
      @Nullable Instant zeit,
      @Nullable LocalDate tag,
      @Nullable Zustand zustand,
      @Nullable NightRunStage stufe,
      @Nullable List<String> liste) {}

  record Einzelwert(@Nullable String text) {}

  @TestComponent
  @RestController
  @RequestMapping(PFAD)
  static class Probe {

    @GetMapping("/zeiten")
    Zeiten zeiten() {
      return new Zeiten(
          Instant.parse("2026-12-27T13:13:48.163411Z"),
          Instant.parse("2026-12-27T13:00:00Z"),
          LocalDate.of(2026, 1, 5),
          LocalTime.of(7, 30),
          LocalTime.of(7, 30));
    }

    @GetMapping("/felder")
    Felder felder() {
      Map<String, Integer> zuordnung = new LinkedHashMap<>();
      zuordnung.put("z", 1);
      zuordnung.put("a", null);
      return new Felder("z", null, null, List.of(), zuordnung, "ende", true, Zustand.IN_ARBEIT, 1L);
    }

    @GetMapping("/zahlen")
    Zahlen zahlen() {
      return new Zahlen(new BigDecimal("1.250"), new BigDecimal("1E+3"), 0.1, 100.0, -7);
    }

    @GetMapping("/zeichen")
    Einzelwert zeichen() {
      return new Einzelwert("/pfad <b> & \"ä\" \\ \t\u0001  😀");
    }

    @PostMapping("/eingabe")
    String eingabe(@RequestBody Eingabe eingabe) {
      return eingabe.toString();
    }

    @PostMapping("/einzelwert")
    String einzelwert(@RequestBody Einzelwert eingabe) {
      return eingabe.toString();
    }
  }

  @Test
  void zeitwerte_stehenAlsIsoText() throws Exception {
    assertThat(lies("/zeiten"))
        .isEqualTo(
            "{\"genau\":\"2026-12-27T13:13:48.163411Z\",\"sekunde\":\"2026-12-27T13:00:00Z\","
                + "\"tag\":\"2026-01-05\",\"uhrzeit\":\"07:30:00\",\"kurz\":\"07:30\"}");
  }

  @Test
  void felder_behaltenReihenfolge_undLeereWerte() throws Exception {
    assertThat(lies("/felder"))
        .isEqualTo(
            "{\"zuletzt\":\"z\",\"leer\":null,\"liste\":[],\"zuordnung\":{\"z\":1,\"a\":null},"
                + "\"final\":\"ende\",\"aktiv\":true,\"zustand\":\"IN_ARBEIT\",\"anfang\":1}");
  }

  @Test
  void zahlen_behaltenIhreSchreibweise() throws Exception {
    assertThat(lies("/zahlen"))
        .isEqualTo("{\"betrag\":1.250,\"gross\":1E+3,\"anteil\":0.1,\"ganz\":100.0,\"zahl\":-7}");
  }

  @Test
  void sonderzeichen_werdenWieBisherMaskiert() throws Exception {
    assertThat(lies("/zeichen"))
        .isEqualTo("{\"text\":\"/pfad <b> & \\\"ä\\\" \\\\ \\t\\u0001  \\uD83D\\uDE00\"}");
  }

  @Test
  void fehlendeFelder_werdenLeerOderNull() throws Exception {
    assertThat(sende("/eingabe", "{}")).isEqualTo(eingabe("null", "0", "false", "null", "null"));
  }

  @Test
  void ausdruecklichesNull_giltWieEinFehlendesFeld() throws Exception {
    assertThat(
            sende(
                "/eingabe",
                "{\"text\":null,\"zahl\":null,\"schalter\":null,\"id\":null,\"zeit\":null}"))
        .isEqualTo(eingabe("null", "0", "false", "null", "null"));
  }

  @Test
  void unbekannteFelder_werdenUebergangen() throws Exception {
    assertThat(sende("/eingabe", "{\"neu\":{\"a\":[1]},\"text\":\"t\",\"auch\":1}"))
        .isEqualTo(eingabe("t", "0", "false", "null", "null"));
  }

  @Test
  void einRecordMitEinemFeld_liestDasObjekt() throws Exception {
    assertThat(sende("/einzelwert", "{\"text\":\"t\"}")).isEqualTo("Einzelwert[text=t]");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"zahl\":\"5\"} | zahl=5",
        "{\"zahl\":5.9} | zahl=5",
        "{\"zahl\":\"\"} | zahl=0",
        "{\"schalter\":\"true\"} | schalter=true",
        "{\"schalter\":1} | schalter=true",
        "{\"id\":\"\"} | id=null",
        "{\"text\":5} | text=5",
        "{\"text\":true} | text=true",
        "{\"zeit\":\"2026-12-27T14:13:48+01:00\"} | zeit=2026-12-27T13:13:48Z",
        "{\"zeit\":1798377228} | zeit=2026-12-27T13:13:48Z",
        "{\"zeit\":\"\"} | zeit=null",
        "{\"tag\":\"2026-01-05\"} | tag=2026-01-05",
        "{\"tag\":\"2026-01-05T10:00:00Z\"} | tag=2026-01-05",
        "{\"zustand\":\"FERTIG\"} | zustand=Anzeige FERTIG",
        "{\"zustand\":1} | zustand=Anzeige FERTIG",
        "{\"stufe\":\"packages\"} | stufe=PAKETE",
        "{\"text\":\"a\",\"text\":\"b\"} | text=b",
        "{\"text\":\"a\"} {\"text\":\"b\"} | text=a",
        "{\"text\":\"a\"} rest | text=a"
      })
  void angenommeneSchreibweisen_bleibenLesbar(String rumpf, String erwartet) throws Exception {
    assertThat(sende("/eingabe", rumpf)).containsPattern("[\\[ ]" + erwartet + "[,\\]]");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "{\"text\":",
        "{text:\"a\"}",
        "kein json",
        "[]",
        "\"text\"",
        "{\"zahl\":\"fünf\"}",
        "{\"zahl\":99999999999}",
        "{\"text\":{}}",
        "{\"liste\":\"a\"}",
        "{\"zeit\":\"gestern\"}",
        "{\"zustand\":\"fertig\"}",
        "{\"zustand\":\"\"}",
        "{\"zustand\":\"Anzeige FERTIG\"}",
        "{\"stufe\":\"unbekannt\"}"
      })
  void unlesbareAnfragen_werdenMit400Beantwortet(String rumpf) throws Exception {
    MockHttpServletResponse antwort = antwortAuf("/eingabe", rumpf);

    assertThat(antwort.getStatus()).isEqualTo(400);
    assertThat(antwort.getContentType()).isEqualTo("application/problem+json");
    assertThat(antwort.getContentAsString(StandardCharsets.UTF_8))
        .isEqualTo(
            "{\"type\":\"about:blank\",\"title\":\"Bad Request\",\"status\":400,"
                + "\"detail\":\"Failed to read request\"}");
  }

  /** Eine echte Schnittstelle: kaputtes JSON bleibt ein Fehler der Anfrage, nicht des Servers. */
  @Test
  void kaputtesJson_anEinemEchtenEndpunkt_ist400() throws Exception {
    MockHttpServletResponse antwort =
        mvc.perform(
                post("/api/auth/code/request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":"))
            .andReturn()
            .getResponse();

    assertThat(antwort.getStatus()).isEqualTo(400);
  }

  /** Eigene Angaben einer Fehlerantwort stehen flach neben den Feldern des Standards. */
  @Test
  void feldfehler_stehenInDerFehlerantwort() throws Exception {
    MockHttpServletResponse antwort =
        mvc.perform(
                post("/api/auth/code/request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"\"}"))
            .andReturn()
            .getResponse();

    assertThat(antwort.getContentAsString(StandardCharsets.UTF_8))
        .isEqualTo(
            "{\"type\":\"about:blank\",\"title\":\"Bad Request\",\"status\":400,"
                + "\"detail\":\"Validierung fehlgeschlagen\","
                + "\"fieldErrors\":{\"email\":\"darf nicht leer sein\"}}");
  }

  private static String eingabe(String text, String zahl, String schalter, String id, String zeit) {
    return ("Eingabe[text=%s, zahl=%s, schalter=%s, id=%s, zeit=%s, tag=null, zustand=null,"
            + " stufe=null, liste=null]")
        .formatted(text, zahl, schalter, id, zeit);
  }

  private String lies(String pfad) throws Exception {
    return mvc.perform(get(PFAD + pfad).accept(MediaType.APPLICATION_JSON))
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private String sende(String pfad, String rumpf) throws Exception {
    MockHttpServletResponse antwort = antwortAuf(pfad, rumpf);
    assertThat(antwort.getStatus()).isEqualTo(200);
    return antwort.getContentAsString(StandardCharsets.UTF_8);
  }

  private MockHttpServletResponse antwortAuf(String pfad, String rumpf) throws Exception {
    return mvc.perform(
            post(PFAD + pfad)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf.getBytes(StandardCharsets.UTF_8)))
        .andReturn()
        .getResponse();
  }
}
