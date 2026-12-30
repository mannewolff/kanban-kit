package org.mwolff.manban.attachment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.auth.web.security.SessionCookieManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Größengrenze für Anhänge gegen den echten Server (Issue #2515, Plan #2513 A4, E1). MockMvc setzt
 * die Grenze nicht durch — sie greift erst, wenn Tomcat die multipart-Anfrage liest —, darum läuft
 * dieser Test mit {@code RANDOM_PORT} und echtem HTTP.
 *
 * <p>Die Prüfungen sind nach dem Weg des Hochladens aufgebaut ({@link Hochladen}): Dieselben Größen
 * gelten im Browser und mit dem Zugang der Desktop-App (Issue #2517).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
// Kleiner Pool: Der zusätzliche Kontext soll das Verbindungsbudget der geteilten Testdatenbank
// kaum belasten (Issue #900).
@TestPropertySource(
    properties = {
      "spring.datasource.hikari.maximum-pool-size=3",
      "spring.datasource.hikari.minimum-idle=1"
    })
class AnhangGroesseIT extends AbstractIntegrationTest {

  /** 10 MB je Datei (10.485.760 Byte), wie in {@code application.yml}. */
  static final int GRENZE = 10 * 1024 * 1024;

  private static final String ZU_GROSS_DE = "Die Datei ist zu groß.";

  /** Ein Weg, eine Datei an eine Karte zu hängen; liefert die Antwort des Servers. */
  @FunctionalInterface
  interface Hochladen {
    HttpResponse<String> datei(long cardId, byte[] inhalt) throws Exception;
  }

  @LocalServerPort private int port;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;

  private final HttpClient http =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  private String sitzung;
  private String appZugang;
  private long cardId;

  @BeforeEach
  void karteMitPlatz() throws Exception {
    String email = "anhang-groesse@example.com";
    sitzung = cookie(anmeldung.anmelden(email, PlatformRole.USER).getValue());
    String admin =
        cookie(anmeldung.anmelden("groesse-admin@example.com", PlatformRole.ADMIN).getValue());
    long projectId =
        post(admin, "/api/projects", "{\"name\":\"P\",\"ownerEmail\":\"%s\"}".formatted(email))
            .get("id")
            .asLong();
    JsonNode board = post(sitzung, "/api/projects/" + projectId + "/boards", "{\"name\":\"B\"}");
    long columnId = board.get("columns").get(0).get("id").asLong();
    appZugang =
        post(
                sitzung,
                "/api/access-tokens/app",
                "{\"projectId\":%d,\"boardId\":%d}".formatted(projectId, board.get("id").asLong()))
            .get("plaintext")
            .asString();
    cardId =
        post(
                sitzung,
                "/api/boards/" + board.get("id").asLong() + "/cards",
                "{\"columnId\":%d,\"title\":\"K\"}".formatted(columnId))
            .get("id")
            .asLong();
  }

  @Test
  @DisplayName("Szenario: Datei mit genau 10 MB (Browser)")
  void dateiMitGenau10MbImBrowser() throws Exception {
    genau10MbHaengtAnDerKarte(this::imBrowser);
  }

  @Test
  @DisplayName("Szenario: Datei über 10 MB (Browser)")
  void dateiUeber10MbImBrowser() throws Exception {
    zuGrossOhneNeuenAnhang(this::imBrowser, GRENZE + 1);
  }

  @Test
  @DisplayName("Datei mit 20 MB (Browser): 413 statt getrennter Verbindung")
  void datei20MbImBrowser() throws Exception {
    zuGrossOhneNeuenAnhang(this::imBrowser, 2 * GRENZE);
  }

  @Test
  @DisplayName("Szenario: Datei mit genau 10 MB (Zugang der Desktop-App)")
  void dateiMitGenau10MbMitDerApp() throws Exception {
    genau10MbHaengtAnDerKarte(this::mitDerApp);
  }

  @Test
  @DisplayName("Szenario: Datei über 10 MB (Zugang der Desktop-App)")
  void dateiUeber10MbMitDerApp() throws Exception {
    zuGrossOhneNeuenAnhang(this::mitDerApp, GRENZE + 1);
    zuGrossOhneNeuenAnhang(this::mitDerApp, 2 * GRENZE);
  }

  // --- Prüfungen je Weg ------------------------------------------------------------------------

  void genau10MbHaengtAnDerKarte(Hochladen weg) throws Exception {
    HttpResponse<String> antwort = weg.datei(cardId, new byte[GRENZE]);

    assertThat(antwort.statusCode()).as(antwort.body()).isEqualTo(201);
    assertThat(json.readTree(antwort.body()).get("size").asLong()).isEqualTo(GRENZE);
    JsonNode anhaenge = anhaenge();
    assertThat(anhaenge.size()).isEqualTo(1);
    assertThat(anhaenge.get(0).get("size").asLong()).isEqualTo(GRENZE);
  }

  void zuGrossOhneNeuenAnhang(Hochladen weg, int groesse) throws Exception {
    int vorher = anhaenge().size();

    // Eine getrennte Verbindung käme hier als IOException an und ließe den Test scheitern.
    HttpResponse<String> antwort = weg.datei(cardId, new byte[groesse]);

    assertThat(antwort.statusCode()).as(antwort.body()).isEqualTo(413);
    assertThat(json.readTree(antwort.body()).get("detail").asString()).isEqualTo(ZU_GROSS_DE);
    assertThat(anhaenge().size()).isEqualTo(vorher);
  }

  // --- Wege ------------------------------------------------------------------------------------

  /** Der Weg des Browsers: multipart-Anfrage mit Sitzungs-Cookie. */
  private HttpResponse<String> imBrowser(long karte, byte[] inhalt) throws Exception {
    return senden("/api/cards/" + karte + "/attachments", "Cookie", sitzung, inhalt);
  }

  /** Der Weg der Desktop-App: multipart-Anfrage mit ihrem Zugang an die Kanban-Strecke. */
  private HttpResponse<String> mitDerApp(long karte, byte[] inhalt) throws Exception {
    return senden(
        "/api/kanban/items/" + karte + "/attachments", "X-Kanban-Token", appZugang, inhalt);
  }

  private HttpResponse<String> senden(String pfad, String kopf, String wert, byte[] inhalt)
      throws Exception {
    String grenze = "----grenze" + UUID.randomUUID();
    HttpRequest anfrage =
        HttpRequest.newBuilder(uri(pfad))
            .header(kopf, wert)
            .header("Content-Type", "multipart/form-data; boundary=" + grenze)
            .POST(HttpRequest.BodyPublishers.ofByteArray(multipart(grenze, inhalt)))
            .build();
    return http.send(anfrage, HttpResponse.BodyHandlers.ofString());
  }

  // --- Hilfen ----------------------------------------------------------------------------------

  /** Ein multipart-Rumpf mit genau einem Teil {@code file}. */
  static byte[] multipart(String grenze, byte[] inhalt) {
    ByteArrayOutputStream rumpf = new ByteArrayOutputStream(inhalt.length + 512);
    String kopf =
        "--"
            + grenze
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"datei.bin\""
            + "\r\nContent-Type: application/octet-stream\r\n\r\n";
    rumpf.writeBytes(kopf.getBytes(StandardCharsets.UTF_8));
    rumpf.writeBytes(inhalt);
    rumpf.writeBytes(("\r\n--" + grenze + "--\r\n").getBytes(StandardCharsets.UTF_8));
    return rumpf.toByteArray();
  }

  private JsonNode anhaenge() throws Exception {
    HttpRequest anfrage =
        HttpRequest.newBuilder(uri("/api/cards/" + cardId + "/attachments"))
            .header("Cookie", sitzung)
            .GET()
            .build();
    HttpResponse<String> antwort = http.send(anfrage, HttpResponse.BodyHandlers.ofString());
    assertThat(antwort.statusCode()).as(antwort.body()).isEqualTo(200);
    return json.readTree(antwort.body());
  }

  private JsonNode post(String cookie, String pfad, String rumpf) throws Exception {
    HttpRequest anfrage =
        HttpRequest.newBuilder(uri(pfad))
            .header("Cookie", cookie)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(rumpf))
            .build();
    HttpResponse<String> antwort = http.send(anfrage, HttpResponse.BodyHandlers.ofString());
    assertThat(antwort.statusCode()).as(pfad + ": " + antwort.body()).isEqualTo(201);
    return json.readTree(antwort.body());
  }

  private URI uri(String pfad) {
    return URI.create("http://localhost:" + port + pfad);
  }

  private static String cookie(String wert) {
    return SessionCookieManager.COOKIE_NAME + "=" + wert;
  }
}
