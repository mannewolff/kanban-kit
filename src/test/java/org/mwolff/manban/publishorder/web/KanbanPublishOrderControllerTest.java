package org.mwolff.manban.publishorder.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.publishorder.application.GelesenerAuftrag;
import org.mwolff.manban.publishorder.application.PublishOrderService;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.Meldung;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Verträge V2 bis V5 an HTTP (Issues #2319, #2320, #2322) und das Tippen der Phrase (Issue
 * #2350), Dienst gemockt — Muster {@code PublishApproverControllerTest} mit standalone MockMvc; der
 * Zugang steht wie beim {@code PatAuthenticationFilter} in den Details der Authentication, die als
 * Principal der Anfrage kommt.
 */
class KanbanPublishOrderControllerTest {

  private static final long USER = 7L;
  private static final long PROJECT = 1L;
  private static final long BOARD = 3L;
  private static final String PFAD = "/api/kanban/publish-orders";
  private static final String RUMPF =
      """
      {"runId":"lauf-1","commit":"3f2c","mergeProduction":true,"requestedOn":"rechner",\
      "requestedAt":"2026-12-11T10:00:00Z","expiresAt":"2026-12-11T11:00:00+01:00"}""";
  private static final Auftragsangaben ANGABEN =
      new Auftragsangaben(
          "lauf-1", "3f2c", true, "rechner", "2026-12-11T10:00:00Z", "2026-12-11T11:00:00+01:00");

  private PublishOrderService service;
  private MockMvc mvc;
  private Authentication anmeldung;

  @BeforeEach
  void setUp() {
    service = mock(PublishOrderService.class);
    MappingJackson2HttpMessageConverter jackson =
        new MappingJackson2HttpMessageConverter(
            Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build());
    mvc =
        MockMvcBuilders.standaloneSetup(new KanbanPublishOrderController(service))
            .setMessageConverters(jackson)
            .build();
  }

  private void zugang(KanbanPrincipal principal) {
    var authentication = new UsernamePasswordAuthenticationToken(USER, null, List.of());
    authentication.setDetails(principal);
    anmeldung = authentication;
  }

  private MockHttpServletRequestBuilder anlegen(String rumpf) {
    return post(PFAD).principal(anmeldung).contentType(MediaType.APPLICATION_JSON).content(rumpf);
  }

  private MockHttpServletRequestBuilder lesen(String runId) {
    return get(PFAD + "/" + runId).principal(anmeldung);
  }

  private static KanbanPrincipal gebunden(boolean app, boolean kit) {
    return new KanbanPrincipal(USER, 11L, PROJECT, BOARD, "Rechner", app, kit);
  }

  // --- V2 --------------------------------------------------------------------

  @Test
  void derKitZugangLegtAnUndBekommtDieIdAlsZeichenkette() throws Exception {
    zugang(gebunden(false, true));
    when(service.anlegen(
            USER,
            PROJECT,
            BOARD,
            ANGABEN,
            new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner")))
        .thenReturn(42L);

    mvc.perform(anlegen(RUMPF))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("42"));
  }

  @Test
  void einGewoehnlicherZugangLegtAlsStandardAn() throws Exception {
    zugang(gebunden(false, false));
    when(service.anlegen(any(Long.class), any(Long.class), any(Long.class), any(), any()))
        .thenReturn(43L);

    mvc.perform(anlegen(RUMPF)).andExpect(status().isCreated());

    verify(service)
        .anlegen(
            USER,
            PROJECT,
            BOARD,
            ANGABEN,
            new AnlegenderZugang(AnlegenderZugang.Art.STANDARD, "Rechner"));
  }

  @Test
  void derZugangDerDesktopAppLegtNichtAn() throws Exception {
    zugang(gebunden(true, false));

    mvc.perform(anlegen(RUMPF)).andExpect(status().isForbidden());

    verifyNoInteractions(service);
  }

  @Test
  void einUngebundenerZugangLegtNichtAn() throws Exception {
    zugang(new KanbanPrincipal(USER, 11L, null, null, "Laptop"));

    mvc.perform(anlegen(RUMPF)).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  @Test
  void ohneZugangInDenDetailsIstEsKeinGebundenerZugang() throws Exception {
    anmeldung = new UsernamePasswordAuthenticationToken(USER, null, List.of());

    mvc.perform(lesen("lauf-1")).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  @Test
  void ohneAnmeldungIstEsKeinGebundenerZugang() throws Exception {
    mvc.perform(get(PFAD + "/lauf-1")).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  @Test
  void einZugangMitProjektAberOhneBoardIstNichtGebunden() throws Exception {
    zugang(new KanbanPrincipal(USER, 11L, PROJECT, null, "Laptop"));

    mvc.perform(lesen("lauf-1")).andExpect(status().isConflict());

    verifyNoInteractions(service);
  }

  @Test
  void einRumpfMitVerboteneZeichenImLaufIstUngueltig() throws Exception {
    zugang(gebunden(false, true));

    mvc.perform(anlegen(RUMPF.replace("lauf-1", "lauf/1"))).andExpect(status().isBadRequest());

    verifyNoInteractions(service);
  }

  // --- V3 --------------------------------------------------------------------

  @Test
  void lesenLiefertAlleFelderAusV3() throws Exception {
    zugang(gebunden(true, false));
    Bestaetigung bestaetigung =
        new Bestaetigung(
            9L, "Erika", Instant.parse("2026-12-11T19:30:00Z"), Bestaetigung.Weg.APP, true, true);
    PublishOrder auftrag =
        new PublishOrder(
            42L,
            PROJECT,
            BOARD,
            ANGABEN,
            new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner"),
            Auftragszustand.CONFIRMED,
            bestaetigung,
            null,
            null);
    when(service.lesen(USER, PROJECT, BOARD, "lauf-1"))
        .thenReturn(
            new GelesenerAuftrag(
                auftrag, "", true, "https://board.example.org/projects/1/publish-approvers"));

    mvc.perform(lesen("lauf-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("42"))
        .andExpect(jsonPath("$.runId").value("lauf-1"))
        .andExpect(jsonPath("$.commit").value("3f2c"))
        .andExpect(jsonPath("$.mergeProduction").value(true))
        .andExpect(jsonPath("$.requestedOn").value(""))
        .andExpect(jsonPath("$.requestedAt").value("2026-12-11T10:00:00Z"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-11T11:00:00+01:00"))
        .andExpect(jsonPath("$.state").value("confirmed"))
        .andExpect(jsonPath("$.confirmation.userId").value(9))
        .andExpect(jsonPath("$.confirmation.name").value("Erika"))
        .andExpect(jsonPath("$.confirmation.at").value("2026-12-11T19:30:00Z"))
        .andExpect(jsonPath("$.confirmation.access").value("APP"))
        .andExpect(jsonPath("$.confirmation.eligible").value(true))
        .andExpect(jsonPath("$.confirmation.typed").value(true))
        .andExpect(jsonPath("$.approversDefined").value(true))
        .andExpect(
            jsonPath("$.approversUrl")
                .value("https://board.example.org/projects/1/publish-approvers"));
  }

  @Test
  void ohneBestaetigungStehtConfirmationAufNull() throws Exception {
    zugang(gebunden(false, true));
    PublishOrder auftrag =
        new PublishOrder(
            42L,
            PROJECT,
            BOARD,
            ANGABEN,
            new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner"),
            Auftragszustand.OPEN,
            null,
            null,
            null);
    when(service.lesen(USER, PROJECT, BOARD, "lauf-1"))
        .thenReturn(new GelesenerAuftrag(auftrag, "rechner", false, "u"));

    mvc.perform(lesen("lauf-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("open"))
        .andExpect(jsonPath("$.requestedOn").value("rechner"))
        .andExpect(jsonPath("$.confirmation").isEmpty())
        .andExpect(jsonPath("$.approversDefined").value(false));
  }

  // --- V4 --------------------------------------------------------------------

  private MockHttpServletRequestBuilder bestaetigen() {
    return post(PFAD + "/42/confirmation").principal(anmeldung);
  }

  @Test
  void derZugangDerDesktopAppBestaetigtFuerSeinenInhaber() throws Exception {
    zugang(gebunden(true, false));

    mvc.perform(bestaetigen()).andExpect(status().isNoContent()).andExpect(content().string(""));

    verify(service).bestaetigenMitApp(USER, PROJECT, BOARD, 42L);
  }

  @Test
  void jederAndereZugangBestaetigtNicht() throws Exception {
    for (KanbanPrincipal anderer :
        List.of(
            gebunden(false, true),
            gebunden(false, false),
            new KanbanPrincipal(USER, 11L, null, null, "Laptop"))) {
      zugang(anderer);

      mvc.perform(bestaetigen()).andExpect(status().isForbidden());
    }
    verifyNoInteractions(service);
  }

  // --- Tippen der Phrase (Issue #2350, Plan #2347 E2, E4) ----------------------

  private MockHttpServletRequestBuilder tippen(String rumpf) {
    return post(PFAD + "/42/phrase-confirmation")
        .principal(anmeldung)
        .contentType(MediaType.APPLICATION_JSON)
        .content(rumpf);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void derZugangDerDesktopAppMeldetDasTippenMitDemZusatz(boolean mergeProduction) throws Exception {
    zugang(gebunden(true, false));

    mvc.perform(tippen("{\"mergeProduction\":" + mergeProduction + "}"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(service).bestaetigenDurchTippen(USER, PROJECT, BOARD, 42L, mergeProduction);
  }

  @Test
  void jederAndereZugangMeldetKeinTippen() throws Exception {
    for (KanbanPrincipal anderer :
        List.of(
            gebunden(false, true),
            gebunden(false, false),
            new KanbanPrincipal(USER, 11L, null, null, "Laptop"))) {
      zugang(anderer);

      mvc.perform(tippen("{\"mergeProduction\":false}")).andExpect(status().isForbidden());
    }
    verifyNoInteractions(service);
  }

  @Test
  void ohneZusatzWirdDasTippenAbgewiesen() throws Exception {
    zugang(gebunden(true, false));

    for (String rumpf : List.of("{}", "{\"mergeProduction\":null}", "")) {
      mvc.perform(tippen(rumpf)).andExpect(status().isBadRequest());
    }
    verifyNoInteractions(service);
  }

  // --- V5 --------------------------------------------------------------------

  private MockHttpServletRequestBuilder melden(String rumpf) {
    return post(PFAD + "/42/state")
        .principal(anmeldung)
        .contentType(MediaType.APPLICATION_JSON)
        .content(rumpf);
  }

  @Test
  void eineAngenommeneMeldungAntwortet204OhneRumpf() throws Exception {
    zugang(gebunden(false, true));

    mvc.perform(melden("{\"state\":\"open\",\"reason\":\"shared-login\",\"text\":\"<b>x</b>\"}"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));

    verify(service)
        .melden(
            USER,
            PROJECT,
            BOARD,
            42L,
            new Meldung(Auftragszustand.OPEN, Meldegrund.SHARED_LOGIN, "<b>x</b>"));
  }

  @Test
  void eineMeldungOhneGrundUndSatzGehtDurch() throws Exception {
    zugang(gebunden(false, false));

    mvc.perform(melden("{\"state\":\"started\",\"reason\":null}"))
        .andExpect(status().isNoContent());

    verify(service)
        .melden(USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.STARTED, null, null));
  }

  @Test
  void ungueltigeMeldungenWerdenMit400Abgewiesen() throws Exception {
    zugang(gebunden(false, true));

    for (String rumpf :
        List.of(
            "{\"state\":\"confirmed\",\"text\":\"x\"}",
            "{\"state\":\"OPEN\",\"text\":\"x\"}",
            "{\"state\":\"paused\",\"text\":\"x\"}",
            "{\"text\":\"x\"}",
            "{\"state\":\"open\",\"reason\":\"anders\",\"text\":\"x\"}",
            "{\"state\":\"open\",\"reason\":\"\",\"text\":\"x\"}",
            "{\"state\":\"open\",\"text\":\"" + "a".repeat(501) + "\"}")) {
      mvc.perform(melden(rumpf)).andExpect(status().isBadRequest());
    }
    verifyNoInteractions(service);
  }

  @Test
  void einSatzMit500ZeichenWirdAngenommen() throws Exception {
    zugang(gebunden(false, true));

    mvc.perform(melden("{\"state\":\"open\",\"text\":\"" + "a".repeat(500) + "\"}"))
        .andExpect(status().isNoContent());
  }

  @Test
  void derZugangDerDesktopAppMeldetNicht() throws Exception {
    zugang(gebunden(true, false));

    mvc.perform(melden("{\"state\":\"started\",\"text\":\"x\"}")).andExpect(status().isForbidden());
    verifyNoInteractions(service);
  }

  @Test
  void einUngebundenerZugangMeldetNicht() throws Exception {
    zugang(new KanbanPrincipal(USER, 11L, null, null, "Laptop", false, false));

    mvc.perform(melden("{\"state\":\"started\",\"text\":\"x\"}")).andExpect(status().isConflict());
    verify(service, never()).melden(anyLong(), anyLong(), anyLong(), anyLong(), any());
  }
}
