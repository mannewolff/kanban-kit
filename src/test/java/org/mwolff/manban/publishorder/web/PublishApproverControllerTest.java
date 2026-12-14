package org.mwolff.manban.publishorder.web;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.publishorder.application.PublishApproverService;
import org.mwolff.manban.publishorder.domain.PublishApprover;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Der Endpunkt der Liste der Freigabeberechtigten (Issue #2317), Dienst gemockt — Muster {@code
 * CodeanalyseDashboardControllerTest} mit standalone MockMvc.
 */
class PublishApproverControllerTest {

  private static final long USER = 7L;
  private static final long PROJECT = 1L;
  private static final long TARGET = 9L;
  private static final String PFAD = "/api/projects/" + PROJECT + "/publish-approvers";

  private PublishApproverService service;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    service = mock(PublishApproverService.class);
    MappingJackson2HttpMessageConverter jackson =
        new MappingJackson2HttpMessageConverter(
            Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build());
    mvc =
        MockMvcBuilders.standaloneSetup(new PublishApproverController(service))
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
  void dieListeNenntPersonNameUndZeitpunkt() throws Exception {
    when(service.liste(USER, PROJECT))
        .thenReturn(
            List.of(new PublishApprover(TARGET, "Erika", Instant.parse("2026-12-11T10:00:00Z"))));

    mvc.perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].userId").value(TARGET))
        .andExpect(jsonPath("$[0].displayName").value("Erika"))
        .andExpect(jsonPath("$[0].addedAt").value("2026-12-11T10:00:00Z"));
  }

  @Test
  void hinzufuegenAntwortetOhneInhalt() throws Exception {
    mvc.perform(
            post(PFAD)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":" + TARGET + "}"))
        .andExpect(status().isNoContent());

    verify(service).hinzufuegen(USER, PROJECT, TARGET);
  }

  @Test
  void ohnePersonIstDerRumpfUngueltig() throws Exception {
    mvc.perform(post(PFAD).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(service);
  }

  @Test
  void entfernenAntwortetOhneInhalt() throws Exception {
    mvc.perform(delete(PFAD + "/" + TARGET)).andExpect(status().isNoContent());

    verify(service).entfernen(USER, PROJECT, TARGET);
  }
}
