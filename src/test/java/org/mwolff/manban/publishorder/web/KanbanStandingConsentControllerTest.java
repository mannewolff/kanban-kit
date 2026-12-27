package org.mwolff.manban.publishorder.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.publishorder.application.StandingConsentService;
import org.mwolff.manban.publishorder.application.ZustimmungsStand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die dauerhafte Zustimmung über die Zugänge an HTTP (Issue #2483, Plan #2477 E8, E9, E15), Dienst
 * gemockt — Muster {@code KanbanPublishOrderControllerTest}: Der Zugang steht in den Details der
 * Authentication, die als Principal der Anfrage kommt.
 */
class KanbanStandingConsentControllerTest {

  private static final long USER = 7L;
  private static final long PROJECT = 1L;
  private static final long BOARD = 3L;
  private static final String PFAD = "/api/kanban/publish-standing-consent";
  private static final Instant AT = Instant.parse("2026-12-26T10:00:00Z");

  private StandingConsentService service;
  private MockMvc mvc;
  private @Nullable Authentication anmeldung;

  @BeforeEach
  void setUp() {
    service = mock(StandingConsentService.class);
    MappingJackson2HttpMessageConverter jackson =
        new MappingJackson2HttpMessageConverter(
            Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build());
    mvc =
        MockMvcBuilders.standaloneSetup(new KanbanStandingConsentController(service))
            .setMessageConverters(jackson)
            .build();
  }

  private void zugang(KanbanPrincipal principal) {
    var authentication = new UsernamePasswordAuthenticationToken(USER, null, List.of());
    authentication.setDetails(principal);
    anmeldung = authentication;
  }

  private MockHttpServletRequestBuilder mitZugang(MockHttpServletRequestBuilder anfrage) {
    return anmeldung == null ? anfrage : anfrage.principal(anmeldung);
  }

  private static KanbanPrincipal gebunden(boolean app, boolean kit) {
    return new KanbanPrincipal(USER, 11L, PROJECT, BOARD, "Rechner", app, kit);
  }

  private static KanbanPrincipal ungebunden() {
    return new KanbanPrincipal(USER, 11L, null, null, "Laptop", false, false);
  }

  private static DauerhafteZustimmung zustimmung(
      @Nullable Long userId, @Nullable String name, boolean eligible) {
    return new DauerhafteZustimmung(5L, userId, name, AT, Bestaetigung.Weg.APP, eligible, null);
  }

  private static ZustimmungsStand stand(@Nullable DauerhafteZustimmung consent) {
    return new ZustimmungsStand(
        true, true, true, true, consent, consent == null ? List.of() : List.of(consent));
  }

  // --- GET -------------------------------------------------------------------

  @ParameterizedTest
  @ValueSource(strings = {"kit", "gewoehnlich", "app"})
  void jederGebundeneZugangLiestDenStand(String art) throws Exception {
    zugang(gebunden("app".equals(art), "kit".equals(art)));
    when(service.lesen(USER, BOARD)).thenReturn(stand(zustimmung(9L, "Erika", true)));

    mvc.perform(mitZugang(get(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approversDefined").value(true))
        .andExpect(jsonPath("$.consent.userId").value(9))
        .andExpect(jsonPath("$.consent.name").value("Erika"))
        .andExpect(jsonPath("$.consent.at").value("2026-12-26T10:00:00Z"))
        .andExpect(jsonPath("$.consent.access").value("APP"))
        .andExpect(jsonPath("$.consent.eligible").value(true))
        // Nur die Auskunft des Vertrags, keine Rechte und kein Verlauf der Oberfläche.
        .andExpect(jsonPath("$.history").doesNotExist())
        .andExpect(jsonPath("$.available").doesNotExist())
        .andExpect(jsonPath("$.mayConsent").doesNotExist());
  }

  @Test
  void ohneZustimmungIstConsentNull() throws Exception {
    zugang(gebunden(false, true));
    when(service.lesen(USER, BOARD))
        .thenReturn(new ZustimmungsStand(true, false, false, false, null, List.of()));

    mvc.perform(mitZugang(get(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approversDefined").value(false))
        .andExpect(jsonPath("$.consent").isEmpty());
  }

  @Test
  void eineZustimmungDieNichtZaehltStehtMitEligibleFalse() throws Exception {
    zugang(gebunden(false, true));
    when(service.lesen(USER, BOARD)).thenReturn(stand(zustimmung(9L, "Erika", false)));

    mvc.perform(mitZugang(get(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent.eligible").value(false));
  }

  @Test
  void eineZustimmungOhnePersonNenntDasKitNicht() throws Exception {
    zugang(gebunden(false, true));
    when(service.lesen(USER, BOARD)).thenReturn(stand(zustimmung(null, null, false)));

    mvc.perform(mitZugang(get(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent").isEmpty());
  }

  @Test
  void eineZustimmungOhneNamenNenntDasKitNicht() throws Exception {
    zugang(gebunden(false, true));
    when(service.lesen(USER, BOARD)).thenReturn(stand(zustimmung(9L, null, true)));

    mvc.perform(mitZugang(get(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent").isEmpty());
  }

  @Test
  void einUngebundenerZugangLiestNicht() throws Exception {
    zugang(ungebunden());

    mvc.perform(mitZugang(get(PFAD))).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  @Test
  void ohneZugangLiestNiemand() throws Exception {
    mvc.perform(get(PFAD)).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  // --- POST ------------------------------------------------------------------

  @Test
  void dieDesktopAppStimmtFuerIhrenInhaberZuUndBekommtDenStand() throws Exception {
    zugang(gebunden(true, false));
    when(service.lesen(USER, BOARD)).thenReturn(stand(zustimmung(USER, "Manne", true)));

    mvc.perform(mitZugang(post(PFAD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consent.userId").value(USER))
        .andExpect(jsonPath("$.consent.access").value("APP"));

    verify(service).zustimmen(USER, BOARD, Bestaetigung.Weg.APP);
  }

  @ParameterizedTest
  @ValueSource(strings = {"kit", "gewoehnlich", "ungebunden"})
  void jederAndereZugangStimmtNichtZu(String art) throws Exception {
    zugang("ungebunden".equals(art) ? ungebunden() : gebunden(false, "kit".equals(art)));

    mvc.perform(mitZugang(post(PFAD)))
        .andExpect(status().isForbidden())
        .andExpect(content().string(""));

    verify(service, never()).zustimmen(anyLong(), anyLong(), any());
  }

  // --- DELETE ----------------------------------------------------------------

  @Test
  void dieDesktopAppWiderruftOhneRumpf() throws Exception {
    zugang(gebunden(true, false));

    mvc.perform(mitZugang(delete(PFAD)))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(service).widerrufen(USER, BOARD, Bestaetigung.Weg.APP);
  }

  @ParameterizedTest
  @ValueSource(strings = {"kit", "gewoehnlich", "ungebunden"})
  void jederAndereZugangWiderruftNicht(String art) throws Exception {
    zugang("ungebunden".equals(art) ? ungebunden() : gebunden(false, "kit".equals(art)));

    mvc.perform(mitZugang(delete(PFAD))).andExpect(status().isForbidden());

    verifyNoInteractions(service);
  }
}
