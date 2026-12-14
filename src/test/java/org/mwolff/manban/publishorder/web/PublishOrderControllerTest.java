package org.mwolff.manban.publishorder.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.publishorder.application.ListenEintrag;
import org.mwolff.manban.publishorder.application.PublishOrderListeService;
import org.mwolff.manban.publishorder.application.PublishOrderService;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Einträge je Board und mobil (Issue #2320, Plan #2310 E12, E14) und der Klick zum Bestätigen
 * (Issue #2321, E10) an HTTP, Dienst gemockt — Muster {@code PublishApproverControllerTest}.
 */
class PublishOrderControllerTest {

  private static final long USER = 7L;
  private static final long BOARD = 3L;

  private PublishOrderListeService service;
  private PublishOrderService auftraege;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    service = mock(PublishOrderListeService.class);
    auftraege = mock(PublishOrderService.class);
    MappingJackson2HttpMessageConverter jackson =
        new MappingJackson2HttpMessageConverter(
            Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build());
    mvc =
        MockMvcBuilders.standaloneSetup(new PublishOrderController(service, auftraege))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(jackson)
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(USER, null, List.of()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private static ListenEintrag eintrag(
      boolean kunde, @Nullable Bestaetigung bestaetigung, @Nullable Meldegrund grund) {
    PublishOrder auftrag =
        new PublishOrder(
            42L,
            1L,
            BOARD,
            new Auftragsangaben(
                "lauf-1", "3f2c1a9e", true, "rechner", "2026-12-11T10:00:00Z", "2026-12-11T11Z"),
            new AnlegenderZugang(AnlegenderZugang.Art.STANDARD, "CI"),
            Auftragszustand.EXPIRED,
            bestaetigung,
            grund,
            "<b>Verfallen</b> & weg");
    return new ListenEintrag(auftrag, "Projekt A", "Board B", kunde);
  }

  @Test
  void jeBoardLiefertAlleFelderDesEintrags() throws Exception {
    Bestaetigung bestaetigung =
        new Bestaetigung(
            9L,
            "Erika",
            Instant.parse("2026-12-11T19:30:00Z"),
            Bestaetigung.Weg.SESSION,
            false,
            false);
    when(service.jeBoard(USER, BOARD))
        .thenReturn(List.of(eintrag(false, bestaetigung, Meldegrund.EXPIRED)));

    mvc.perform(get("/api/boards/" + BOARD + "/publish-orders"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("42"))
        .andExpect(jsonPath("$[0].runId").value("lauf-1"))
        .andExpect(jsonPath("$[0].commit").value("3f2c1a9e"))
        .andExpect(jsonPath("$[0].mergeProduction").value(true))
        .andExpect(jsonPath("$[0].requestedOn").value("rechner"))
        .andExpect(jsonPath("$[0].requestedAt").value("2026-12-11T10:00:00Z"))
        .andExpect(jsonPath("$[0].expiresAt").value("2026-12-11T11Z"))
        .andExpect(jsonPath("$[0].state").value("expired"))
        .andExpect(jsonPath("$[0].reason").value("expired"))
        .andExpect(jsonPath("$[0].text").value("<b>Verfallen</b> & weg"))
        .andExpect(jsonPath("$[0].creatorAccess").value("STANDARD"))
        .andExpect(jsonPath("$[0].confirmation.userId").value(9))
        .andExpect(jsonPath("$[0].confirmation.name").value("Erika"))
        .andExpect(jsonPath("$[0].confirmation.at").value("2026-12-11T19:30:00Z"))
        .andExpect(jsonPath("$[0].confirmation.access").value("SESSION"))
        .andExpect(jsonPath("$[0].confirmation.eligible").value(false))
        .andExpect(jsonPath("$[0].confirmation.typed").value(false))
        .andExpect(jsonPath("$[0].projectId").value(1))
        .andExpect(jsonPath("$[0].projectName").value("Projekt A"))
        .andExpect(jsonPath("$[0].boardId").value(BOARD))
        .andExpect(jsonPath("$[0].boardName").value("Board B"));
  }

  @Test
  void einKundeBekommtKeinenRechnerUndOhneGrundStehtNull() throws Exception {
    when(service.jeBoard(USER, BOARD)).thenReturn(List.of(eintrag(true, null, null)));

    mvc.perform(get("/api/boards/" + BOARD + "/publish-orders"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].requestedOn").doesNotExist())
        .andExpect(jsonPath("$[0].reason").isEmpty())
        .andExpect(jsonPath("$[0].confirmation").isEmpty());
  }

  @Test
  void mobilLiefertDieEintraegeDerEigenenProjekte() throws Exception {
    when(service.mobil(USER)).thenReturn(List.of(eintrag(true, null, Meldegrund.SHARED_LOGIN)));

    mvc.perform(get("/api/mobil/publish-orders"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].runId").value("lauf-1"))
        .andExpect(jsonPath("$[0].reason").value("shared-login"))
        .andExpect(jsonPath("$[0].requestedOn").doesNotExist());
  }

  @Test
  void derKlickBestaetigtFuerDieAngemeldetePersonUndAntwortetOhneRumpf() throws Exception {
    mvc.perform(post("/api/publish-orders/42/confirmation"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(auftraege).bestaetigen(USER, 42L);
  }
}
