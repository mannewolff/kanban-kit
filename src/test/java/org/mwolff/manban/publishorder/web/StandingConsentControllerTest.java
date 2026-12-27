package org.mwolff.manban.publishorder.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mwolff.manban.publishorder.application.StandingConsentService;
import org.mwolff.manban.publishorder.application.ZustimmungsStand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Ende;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Endgrund;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Browser-Aufrufe der dauerhaften Zustimmung (Issue #2481, Plan #2477 E7), Dienst gemockt —
 * Muster {@code PublishApproverControllerTest} mit standalone MockMvc.
 */
class StandingConsentControllerTest {

  private static final long USER = 7L;
  private static final long BOARD = 12L;
  private static final String PFAD = "/api/boards/" + BOARD + "/publish-standing-consent";
  private static final Instant BEGINN = Instant.parse("2026-12-26T10:00:00Z");
  private static final Instant ENDE = Instant.parse("2026-12-26T11:00:00Z");

  private StandingConsentService service;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    service = mock(StandingConsentService.class);
    MappingJackson2HttpMessageConverter jackson =
        new MappingJackson2HttpMessageConverter(
            Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build());
    mvc =
        MockMvcBuilders.standaloneSetup(new StandingConsentController(service))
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

  @Test
  void lesenNenntStandRechteUndVerlauf() throws Exception {
    DauerhafteZustimmung offen =
        new DauerhafteZustimmung(2L, 5L, "Manne", ENDE, Bestaetigung.Weg.APP, true, null);
    DauerhafteZustimmung widerrufen =
        new DauerhafteZustimmung(
            1L,
            5L,
            "Manne",
            BEGINN,
            Bestaetigung.Weg.SESSION,
            false,
            new Ende(ENDE, 9L, "Erika", Bestaetigung.Weg.SESSION, Endgrund.REVOKED));
    when(service.lesen(USER, BOARD))
        .thenReturn(
            new ZustimmungsStand(true, false, true, true, offen, List.of(offen, widerrufen)));

    mvc.perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approversDefined").value(true))
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.mayConsent").value(false))
        .andExpect(jsonPath("$.mayRevoke").value(true))
        .andExpect(jsonPath("$.consent.userId").value(5))
        .andExpect(jsonPath("$.consent.name").value("Manne"))
        .andExpect(jsonPath("$.consent.at").value("2026-12-26T11:00:00Z"))
        .andExpect(jsonPath("$.consent.access").value("APP"))
        .andExpect(jsonPath("$.consent.eligible").value(true))
        .andExpect(jsonPath("$.history", hasSize(2)))
        .andExpect(jsonPath("$.history[0].userId").value(5))
        .andExpect(jsonPath("$.history[0].access").value("APP"))
        .andExpect(jsonPath("$.history[0].end").value(nullValue()))
        .andExpect(jsonPath("$.history[1].at").value("2026-12-26T10:00:00Z"))
        .andExpect(jsonPath("$.history[1].access").value("SESSION"))
        .andExpect(jsonPath("$.history[1].end.userId").value(9))
        .andExpect(jsonPath("$.history[1].end.name").value("Erika"))
        .andExpect(jsonPath("$.history[1].end.at").value("2026-12-26T11:00:00Z"))
        .andExpect(jsonPath("$.history[1].end.access").value("SESSION"))
        .andExpect(jsonPath("$.history[1].end.reason").value("revoked"));
  }

  @Test
  void ohneZustimmungIstConsentNullUndEinEndeOhnePersonLeer() throws Exception {
    DauerhafteZustimmung geloescht =
        new DauerhafteZustimmung(
            3L,
            null,
            null,
            BEGINN,
            Bestaetigung.Weg.SESSION,
            false,
            new Ende(ENDE, null, null, null, Endgrund.ELIGIBILITY_LOST));
    when(service.lesen(USER, BOARD))
        .thenReturn(new ZustimmungsStand(false, false, false, false, null, List.of(geloescht)));

    mvc.perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(false))
        .andExpect(jsonPath("$.approversDefined").value(false))
        .andExpect(jsonPath("$.consent").value(nullValue()))
        .andExpect(jsonPath("$.history[0].userId").value(nullValue()))
        .andExpect(jsonPath("$.history[0].name").value(nullValue()))
        .andExpect(jsonPath("$.history[0].end.userId").value(nullValue()))
        .andExpect(jsonPath("$.history[0].end.name").value(nullValue()))
        .andExpect(jsonPath("$.history[0].end.access").value(nullValue()))
        .andExpect(jsonPath("$.history[0].end.reason").value("eligibility-lost"));
  }

  @Test
  void zustimmenGehtUeberDieAnmeldungUndAntwortetMitDemStand() throws Exception {
    DauerhafteZustimmung offen =
        new DauerhafteZustimmung(4L, USER, "Ich", BEGINN, Bestaetigung.Weg.SESSION, true, null);
    when(service.lesen(USER, BOARD))
        .thenReturn(new ZustimmungsStand(true, true, true, true, offen, List.of(offen)));

    mvc.perform(post(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent.userId").value(USER))
        .andExpect(jsonPath("$.consent.access").value("SESSION"))
        .andExpect(jsonPath("$.history", hasSize(1)));

    InOrder reihenfolge = inOrder(service);
    reihenfolge.verify(service).zustimmen(USER, BOARD, Bestaetigung.Weg.SESSION);
    reihenfolge.verify(service).lesen(USER, BOARD);
    verifyNoMoreInteractions(service);
  }

  @Test
  void widerrufenGehtUeberDieAnmeldungUndAntwortetOhneInhalt() throws Exception {
    mvc.perform(delete(PFAD)).andExpect(status().isNoContent()).andExpect(content().string(""));

    verify(service).widerrufen(USER, BOARD, Bestaetigung.Weg.SESSION);
    verifyNoMoreInteractions(service);
  }
}
