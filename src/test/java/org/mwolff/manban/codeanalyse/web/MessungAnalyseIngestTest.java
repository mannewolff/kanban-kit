package org.mwolff.manban.codeanalyse.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.codeanalyse.application.GemeldeteMessung;
import org.mwolff.manban.codeanalyse.application.MessungService;
import org.mwolff.manban.codeanalyse.domain.Analyse;
import org.mwolff.manban.codeanalyse.domain.Messung;
import org.mwolff.manban.common.i18n.SprachFixture;
import org.mwolff.manban.common.i18n.Sprache;
import org.mwolff.manban.common.web.FehlerbehandlungFixture;
import org.mwolff.manban.config.SpracheLocaleConfig;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Felder {@code analysis} und {@code analysisSince} der Meldung (Issue #2475;
 * claude-workflow-kit Plan #4040 Vertrag V1): Sie sind freiwillig, ohne sie stammt die Messung aus
 * SonarQube, und eine gemischte Messung zählt nie. Der Dienst ist gemockt; was er mit der Meldung
 * tut, belegen {@code MessungServiceTest} und {@code JdbcMessungStoreIT}.
 */
class MessungAnalyseIngestTest {

  private static final String PFAD = "/api/kanban/code-analysis-measurements";
  private static final String ZUSTAND =
      """
      {"bugs": 1, "vulnerabilities": 0, "codeSmells": 2, "changedLines": 100}""";
  private static final String GEMISCHT_ZAEHLT_DE =
      "Eine gemischte Messung zählt nie; sie kommt mit counts false.";
  private static final String GEMISCHT_ZAEHLT_EN =
      "A mixed measurement never counts; it comes with counts false.";

  private final MessungService service = mock(MessungService.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    eingestellt(Sprache.DE);
    when(service.melden(anyLong(), anyLong(), anyString(), any()))
        .thenReturn(
            new Messung(
                "abc123",
                Instant.parse("2026-11-26T11:00:00Z"),
                "base000",
                "3.30.0",
                false,
                "missing-before",
                1,
                null,
                null));
  }

  @AfterEach
  void tearDown() {
    SprachFixture.abmelden();
  }

  private void eingestellt(Sprache sprache) {
    var texte = SprachFixture.mit(sprache);
    mvc =
        MockMvcBuilders.standaloneSetup(new MessungIngestController(service))
            .setControllerAdvice(FehlerbehandlungFixture.handler(texte))
            .setLocaleResolver(new SpracheLocaleConfig().localeResolver(texte))
            .build();
  }

  private static String meldung(boolean counts, String zusatz) {
    String reason = counts ? "null" : "\"missing-before\"";
    String before = counts ? ZUSTAND : "null";
    return """
        {"publishedAt": "2026-11-26T11:00:00Z", "publishedCommit": "abc123",
         "baseCommit": "base000", "kitVersion": "3.30.0", "counts": %s, "reason": %s,
         "cards": 1, "before": %s, "final": %s%s}"""
        .formatted(counts, reason, before, ZUSTAND, zusatz);
  }

  private ResultActions melde(String rumpf) throws Exception {
    TestingAuthenticationToken auth = new TestingAuthenticationToken("token", null, List.of());
    auth.setDetails(new KanbanPrincipal(1L, 2L, 42L, 7L, "kit"));
    return mvc.perform(
        post(PFAD).contentType(MediaType.APPLICATION_JSON).content(rumpf).principal(auth));
  }

  private GemeldeteMessung gemeldet() {
    ArgumentCaptor<GemeldeteMessung> meldung = ArgumentCaptor.forClass(GemeldeteMessung.class);
    verify(service).melden(anyLong(), anyLong(), anyString(), meldung.capture());
    return meldung.getValue();
  }

  @Test
  void ohneDieNeuenFelderStammtDieMeldungAusSonarQube() throws Exception {
    melde(meldung(true, "")).andExpect(status().isOk());

    assertThat(gemeldet().analyse()).isEqualTo(Analyse.SONARQUBE);
    assertThat(gemeldet().analyseSeit()).isNull();
  }

  @Test
  void eigeneAnalyseMitWechseltagWirdUebergeben() throws Exception {
    melde(meldung(true, ", \"analysis\": \"own\", \"analysisSince\": \"2026-12-01\""))
        .andExpect(status().isOk());

    GemeldeteMessung m = gemeldet();
    assertThat(m.zaehlt()).isTrue();
    assertThat(m.analyse()).isEqualTo(Analyse.EIGENE);
    assertThat(m.analyseSeit()).isEqualTo(LocalDate.parse("2026-12-01"));
  }

  @Test
  void eineGemischteNichtZaehlendeMeldungWirdUebergeben() throws Exception {
    melde(meldung(false, ", \"analysis\": \"mixed\", \"analysisSince\": \"2026-12-01\""))
        .andExpect(status().isOk());

    GemeldeteMessung m = gemeldet();
    assertThat(m.zaehlt()).isFalse();
    assertThat(m.analyse()).isEqualTo(Analyse.GEMISCHT);
    assertThat(m.grund()).isEqualTo("missing-before");
  }

  @Test
  void eineGemischteZaehlendeMeldungWirdMitFeldAnalysisAbgewiesen() throws Exception {
    melde(meldung(true, ", \"analysis\": \"mixed\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.analysis").value(GEMISCHT_ZAEHLT_DE));

    eingestellt(Sprache.EN);
    melde(meldung(true, ", \"analysis\": \"mixed\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.analysis").value(GEMISCHT_ZAEHLT_EN));

    verifyNoInteractions(service);
  }

  @Test
  void eineUnbekannteAnalyseWirdMitFeldAnalysisAbgewiesen() throws Exception {
    melde(meldung(true, ", \"analysis\": \"sonarqube\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.analysis").exists());

    verifyNoInteractions(service);
  }
}
