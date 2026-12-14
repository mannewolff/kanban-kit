package org.mwolff.manban.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.application.KitKontoService;
import org.mwolff.manban.auth.application.LoginCodeCrypto;
import org.mwolff.manban.auth.application.LoginCodeRepository;
import org.mwolff.manban.auth.application.UserLookup;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.LoginCode;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.auth.web.security.SessionCookieManager;
import org.mwolff.manban.common.SecureTokens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Das technische Konto „Kit“ (Issue #2312, Plan #2310 E1, E5): Es entsteht beim ersten Bedarf genau
 * einmal, steht außerhalb der Personenverwaltung und lässt sich auf keinem Weg anmelden.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KitKontoIT extends AbstractIntegrationTest {

  @Autowired private MockMvc mvc;
  @Autowired private KitKontoService kitKonto;
  @Autowired private AppUserRepository users;
  @Autowired private UserLookup userLookup;
  @Autowired private LoginCodeRepository codes;
  @Autowired private LoginCodeCrypto crypto;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper json;

  private AppUser kit() {
    return users.findById(kitKonto.kitKontoId()).orElseThrow();
  }

  private Cookie admin() {
    return anmeldung.anmelden("kit-admin@example.com", PlatformRole.ADMIN);
  }

  private int anzahlKitKonten() {
    Integer anzahl =
        jdbc.queryForObject("SELECT count(*) FROM app_user WHERE system_account", Integer.class);
    return anzahl == null ? 0 : anzahl;
  }

  @Test
  void zweimaligesAnfordernLiefertDasselbeKonto() {
    long erstes = kitKonto.kitKontoId();
    long zweites = kitKonto.kitKontoId();

    assertThat(zweites).isEqualTo(erstes);
    AppUser kit = kit();
    assertThat(kit.systemAccount()).isTrue();
    assertThat(kit.displayName()).isEqualTo("Kit");
    assertThat(kit.email()).endsWith(".invalid");
    assertThat(userLookup.istSystemkonto(erstes)).isTrue();
    assertThat(anzahlKitKonten()).isEqualTo(1);
    Integer mitgliedschaften =
        jdbc.queryForObject(
            "SELECT count(*) FROM project_membership WHERE user_id = ?", Integer.class, erstes);
    assertThat(mitgliedschaften).isZero();
  }

  @Test
  void zweiGleichzeitigeAnforderungenErgebenGenauEinKonto() throws Exception {
    // Das Konto eines früheren Tests weicht, damit beide Anforderungen wirklich anlegen wollen.
    jdbc.update("DELETE FROM app_user WHERE system_account");
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<Long> a =
          pool.submit(
              () -> {
                start.await();
                return kitKonto.kitKontoId();
              });
      Future<Long> b =
          pool.submit(
              () -> {
                start.await();
                return kitKonto.kitKontoId();
              });
      start.countDown();

      assertThat(a.get(30, TimeUnit.SECONDS)).isEqualTo(b.get(30, TimeUnit.SECONDS));
    }
    assertThat(anzahlKitKonten()).isEqualTo(1);
  }

  @Test
  void kontoStehtNichtInBenutzerlisteUndNichtInSucheNachEmail() throws Exception {
    AppUser kit = kit();

    String liste =
        mvc.perform(get("/api/admin/users").cookie(admin()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    List<Long> ids =
        json.readTree(liste).findValues("id").stream().map(knoten -> knoten.asLong()).toList();
    assertThat(ids).isNotEmpty().doesNotContain(kit.requireId());

    assertThat(userLookup.findByEmail(kit.email())).isEmpty();
    // Der Lese-Port per ID bleibt: Kommentar und Verlauf brauchen den Namen „Kit“.
    assertThat(userLookup.findById(kit.requireId())).isPresent();
  }

  @Test
  void einladenFindetDasKontoNicht() throws Exception {
    AppUser kit = kit();
    Cookie owner = anmeldung.anmelden("kit-owner@example.com", PlatformRole.USER);
    String projekt =
        mvc.perform(
                post("/api/projects")
                    .cookie(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Kit-Konto\",\"ownerEmail\":\"kit-owner@example.com\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long projectId = json.readTree(projekt).get("id").asLong();

    mvc.perform(
            post("/api/projects/" + projectId + "/invitations")
                .cookie(owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"role\":\"MEMBER\"}".formatted(kit.email())))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("invited"));

    Integer mitgliedschaften =
        jdbc.queryForObject(
            "SELECT count(*) FROM project_membership WHERE user_id = ?",
            Integer.class,
            kit.requireId());
    assertThat(mitgliedschaften).isZero();

    // Auch als Owner eines neuen Projekts ist das Konto nicht zu finden.
    mvc.perform(
            post("/api/projects")
                .cookie(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Kit-Owner\",\"ownerEmail\":\"%s\"}".formatted(kit.email())))
        .andExpect(status().isBadRequest());
  }

  @Test
  void personenverwaltungWeistDasKontoAb() throws Exception {
    long kitId = kit().requireId();
    Cookie admin = admin();
    String pfad = "/api/admin/users/" + kitId;

    mvc.perform(post(pfad + "/approve").cookie(admin)).andExpect(status().isNotFound());
    mvc.perform(post(pfad + "/disable").cookie(admin)).andExpect(status().isNotFound());
    mvc.perform(post(pfad + "/enable").cookie(admin)).andExpect(status().isNotFound());
    mvc.perform(
            patch(pfad)
                .cookie(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"platformRole\":\"ADMIN\"}"))
        .andExpect(status().isNotFound());
    mvc.perform(
            patch(pfad + "/display-name")
                .cookie(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Mensch\"}"))
        .andExpect(status().isNotFound());
    mvc.perform(post(pfad + "/vorschau").cookie(admin)).andExpect(status().isNotFound());

    AppUser danach = kit();
    assertThat(danach.displayName()).isEqualTo("Kit");
    assertThat(danach.platformRole()).isEqualTo(PlatformRole.USER);
    assertThat(danach.disabled()).isFalse();
    assertThat(danach.systemAccount()).isTrue();
  }

  @Test
  void anforderungEinesCodesErzeugtFuerDasKontoKeinenCodeUndKeineMail() throws Exception {
    AppUser kit = kit();

    mvc.perform(
            post("/api/auth/code/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\"}".formatted(kit.email())))
        .andExpect(status().isAccepted());

    Integer codesFuerKit =
        jdbc.queryForObject(
            "SELECT count(*) FROM login_code WHERE user_id = ?", Integer.class, kit.requireId());
    assertThat(codesFuerKit).isZero();
    Integer mails =
        jdbc.queryForObject(
            "SELECT count(*) FROM outbox_entry WHERE event_type = 'mail.login-code'"
                + " AND payload LIKE ?",
            Integer.class,
            "%" + kit.email() + "%");
    assertThat(mails).isZero();
  }

  @Test
  void einloesenEinesCodesOderLinksMeldetDasKontoNichtAn() throws Exception {
    AppUser kit = kit();
    String emailHash = SecureTokens.sha256Hex(kit.email());
    String code = crypto.newCode();
    String link = crypto.newLinkToken();
    Instant jetzt = Instant.now();
    // Ein Code, den es auf regulärem Weg nie gibt — er belegt die Abweisung beim Einlösen selbst.
    codes.save(
        new LoginCode(
            null,
            emailHash,
            kit.requireId(),
            crypto.codeHmac(code),
            crypto.linkHash(link),
            jetzt,
            jetzt.plus(10, ChronoUnit.MINUTES),
            0,
            null,
            null));

    MockHttpServletResponse perCode =
        mvc.perform(
                post("/api/auth/code/verify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(kit.email(), code)))
            .andReturn()
            .getResponse();
    assertThat(perCode.getStatus()).isEqualTo(401);
    assertThat(perCode.getCookie(SessionCookieManager.COOKIE_NAME)).isNull();

    codes.save(
        new LoginCode(
            null,
            emailHash,
            kit.requireId(),
            crypto.codeHmac(crypto.newCode()),
            crypto.linkHash(link + "x"),
            jetzt,
            jetzt.plus(10, ChronoUnit.MINUTES),
            0,
            null,
            null));
    MockHttpServletResponse perLink =
        mvc.perform(
                post("/api/auth/code/link")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"token\":\"%s\"}".formatted(link + "x")))
            .andReturn()
            .getResponse();
    assertThat(perLink.getStatus()).isEqualTo(401);
    assertThat(perLink.getCookie(SessionCookieManager.COOKIE_NAME)).isNull();
  }

  @Test
  void anmeldungMitPasswortUndPasswortResetGibtEsFuerDasKontoNicht() throws Exception {
    AppUser kit = kit();
    String anmeldung =
        "{\"email\":\"%s\",\"password\":\"irgendwas-langes-1\"}".formatted(kit.email());

    for (String pfad :
        List.of(
            "/api/auth/login",
            "/api/auth/password-reset/request",
            "/api/auth/password-reset/confirm")) {
      MockHttpServletResponse antwort =
          mvc.perform(post(pfad).contentType(MediaType.APPLICATION_JSON).content(anmeldung))
              .andReturn()
              .getResponse();
      assertThat(antwort.getStatus()).as(pfad).isGreaterThanOrEqualTo(400);
      assertThat(antwort.getCookie(SessionCookieManager.COOKIE_NAME)).as(pfad).isNull();
    }
  }
}
