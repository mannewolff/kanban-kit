package org.mwolff.manban.accesstoken.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.servlet.FilterChain;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.i18n.SprachFixture;
import org.mwolff.manban.common.i18n.Sprache;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Unit-Tests der Sperre für den Zugang der Prüfung (Issue #2364, Plan #2363 E8): genau vier Aufrufe
 * kommen durch, jeder andere endet mit 403.
 */
class PruefZugangFilterTest {

  private static final String DETAIL_DE =
      "Dieser Zugang ist für die Prüfung im Build-Dienst. Er darf nur Karten seines Boards lesen,"
          + " anlegen und ergänzen.";

  private static final String DETAIL_EN =
      "This access is for the check in the build service. It may only read, create and extend cards"
          + " on its board.";

  private Sprache eingestellt;
  private FilterChain chain;
  private PruefZugangFilter filter;
  private MockHttpServletResponse response;

  @BeforeEach
  void setUp() {
    eingestellt = Sprache.DE;
    chain = mock(FilterChain.class);
    filter = new PruefZugangFilter(SprachFixture.mit(() -> eingestellt));
    response = new MockHttpServletResponse();
    SecurityContextHolder.clearContext();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @ParameterizedTest
  @CsvSource({
    "GET, /api/kanban/items",
    "GET, /api/kanban/items/7/activity",
    "POST, /api/kanban/items",
    "PUT, /api/kanban/items/7",
    "PUT, /api/kanban/items/1234567890"
  })
  void pruefZugang_erlaubterAufruf_gehtDurch(String method, String path) throws Exception {
    // Given
    angemeldetMitPruefZugang();

    // When
    MockHttpServletRequest request = run(method, path);

    // Then
    assertPassed(request);
  }

  @ParameterizedTest
  @CsvSource({
    // falsche Methode am erlaubten Pfad
    "PUT, /api/kanban/items",
    "PATCH, /api/kanban/items",
    "DELETE, /api/kanban/items",
    "HEAD, /api/kanban/items",
    "OPTIONS, /api/kanban/items",
    "get, /api/kanban/items",
    "POST, /api/kanban/items/7/activity",
    "PUT, /api/kanban/items/7/activity",
    "HEAD, /api/kanban/items/7/activity",
    "GET, /api/kanban/items/7",
    "POST, /api/kanban/items/7",
    "PATCH, /api/kanban/items/7",
    "DELETE, /api/kanban/items/7",
    // andere Pfade der Kanban-Schnittstelle
    "PUT, /api/kanban/items/7/move",
    "PUT, /api/kanban/items/7/dependencies",
    "POST, /api/kanban/items/7/labels",
    "DELETE, /api/kanban/items/7/labels",
    "POST, /api/kanban/items/7/comments",
    "GET, /api/kanban/items/7/comments",
    "GET, /api/kanban/items/by-number/7",
    "GET, /api/kanban/items/by-number/activity",
    "PUT, /api/kanban/items/alle",
    "PUT, /api/kanban/items/7x",
    "GET, /api/kanban/items/7/activity/8",
    "GET, /api/kanban/itemsx",
    "GET, /x/api/kanban/items",
    "GET, /api/kanban/access",
    "GET, /api/kanban/dialog-items",
    "GET, /api/kanban/epics",
    "POST, /api/kanban/night-runs",
    "GET, /api/kanban/noch-nicht-erfunden",
    // Schrägstrich am Ende
    "GET, /api/kanban/items/",
    "POST, /api/kanban/items/",
    "PUT, /api/kanban/items/7/",
    "GET, /api/kanban/items/7/activity/",
    // übrige Anwendung
    "GET, /api/projects",
    "GET, /api/access-tokens",
    "POST, /api/access-tokens",
    "GET, /"
  })
  void pruefZugang_jederAndereAufruf_wirdAbgewiesen(String method, String path) throws Exception {
    // Given
    angemeldetMitPruefZugang();

    // When
    run(method, path);

    // Then
    assertRejected(DETAIL_DE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/kanban/items/7%2Fmove", "/api/kanban/items/7/%6Dove"})
  void pruefZugang_kodierterPfad_wirdDekodiertGeprueft(String path) throws Exception {
    // Given
    angemeldetMitPruefZugang();

    // When
    run("PUT", path);

    // Then
    assertRejected(DETAIL_DE);
  }

  @Test
  void pruefZugang_mitKontextpfad_prueftDenPfadDahinter() throws Exception {
    // Given
    angemeldetMitPruefZugang();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/manban/api/kanban/items");
    request.setContextPath("/manban");

    // When
    filter.doFilter(request, response, chain);

    // Then
    assertPassed(request);
  }

  @Test
  void pruefZugang_abweisungInDerEingestelltenSprache() throws Exception {
    // Given
    angemeldetMitPruefZugang();
    eingestellt = Sprache.EN;

    // When
    run("PUT", "/api/kanban/items/7/move");

    // Then
    assertRejected(DETAIL_EN);
  }

  @ParameterizedTest
  @CsvSource({"false, false", "true, false", "false, true"})
  void andereArten_bleibenUnberuehrt(boolean app, boolean kit) throws Exception {
    // Given
    angemeldet(new KanbanPrincipal(1L, 2L, 5L, 20L, "Anderer", app, kit, false));

    // When
    MockHttpServletRequest request = run("PUT", "/api/kanban/items/7/move");

    // Then
    assertPassed(request);
  }

  @Test
  void anmeldungImBrowser_bleibtUnberuehrt() throws Exception {
    // Given: Die Session-Authentifizierung trägt keinen KanbanPrincipal in den details.
    angemeldet("details der Sitzung");

    // When
    MockHttpServletRequest request = run("DELETE", "/api/cards/4");

    // Then
    assertPassed(request);
  }

  @Test
  void ohneAnmeldung_bleibtUnberuehrt() throws Exception {
    // When
    MockHttpServletRequest request = run("DELETE", "/api/cards/4");

    // Then
    assertPassed(request);
  }

  private MockHttpServletRequest run(String method, String path) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    filter.doFilter(request, response, chain);
    return request;
  }

  private void assertPassed(MockHttpServletRequest request) throws Exception {
    verify(chain).doFilter(request, response);
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getContentAsString()).isEmpty();
  }

  private void assertRejected(String detail) throws Exception {
    verify(chain, never()).doFilter(any(), any());
    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
    assertThat(response.getContentAsString())
        .isEqualTo(
            "{\"type\":\"%s\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"%s\"}"
                .formatted(PruefZugangFilter.NICHT_ERLAUBT, detail));
  }

  private static void angemeldetMitPruefZugang() {
    angemeldet(new KanbanPrincipal(1L, 2L, 5L, 20L, "Build-Dienst", false, false, true));
  }

  private static void angemeldet(Object details) {
    var authentication = new UsernamePasswordAuthenticationToken(1L, null, List.of());
    authentication.setDetails(details);
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }
}
