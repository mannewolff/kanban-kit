package org.mwolff.manban.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.common.i18n.SprachFixture;
import org.mwolff.manban.common.i18n.Sprache;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * Jede Fehlerantwort nennt ihren {@code type} (Issue #2498). Seit Spring Framework 7 fehlt er im
 * JSON, wenn ihn niemand setzt; für fremde Anbindungen soll sich dadurch nichts ändern.
 */
class ProblemTypTest {

  private GlobalExceptionHandler handler;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    handler = new GlobalExceptionHandler(SprachFixture.mit(Sprache.DE));
    mvc =
        MockMvcBuilders.standaloneSetup(new ProbeController()).setControllerAdvice(handler).build();
  }

  @AfterEach
  void tearDown() {
    SprachFixture.abmelden();
  }

  @ParameterizedTest
  @ValueSource(strings = {"/probe/not-found", "/probe/unexpected"})
  void ohneEigenenProblemTypStehtAboutBlankInDerAntwort(String pfad) throws Exception {
    mvc.perform(get(pfad)).andExpect(jsonPath("$.type").value("about:blank"));
  }

  @Test
  void validierungsfehlerTraegtAboutBlank() throws Exception {
    mvc.perform(
            post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.type").value("about:blank"));
  }

  @Test
  void fehlerDesFrameworksTraegtAboutBlank() throws Exception {
    mvc.perform(post("/probe/not-found"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.type").value("about:blank"))
        .andExpect(jsonPath("$.title").value("Method Not Allowed"));
  }

  @Test
  void integritaetsverstossTraegtAboutBlank() {
    // When
    ProblemDetail problem =
        handler.handleDataIntegrityViolation(new DataIntegrityViolationException("x"));

    // Then
    assertThat(problem.getType()).hasToString("about:blank");
  }

  @Test
  void eigenerTypEinesFrameworkFehlersBleibt() {
    // Given
    ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.CONFLICT);
    problem.setType(URI.create("eigene-art"));

    // When
    antwortMit(problem);

    // Then
    assertThat(problem.getType()).hasToString("eigene-art");
  }

  @Test
  void andererInhaltBleibtUnveraendert() {
    assertThat(antwortMit("Text").getBody()).isEqualTo("Text");
  }

  private ResponseEntity<Object> antwortMit(Object inhalt) {
    return handler.createResponseEntity(
        inhalt,
        new HttpHeaders(),
        HttpStatus.CONFLICT,
        new ServletWebRequest(new MockHttpServletRequest()));
  }

  record ProbeRequest(@NotBlank String title) {}

  @RestController
  static class ProbeController {

    @GetMapping("/probe/not-found")
    void notFound() {
      throw new CardNotFoundException();
    }

    @GetMapping("/probe/unexpected")
    void unexpected() {
      throw new IllegalStateException("intern");
    }

    @PostMapping("/probe/validated")
    void validated(@Valid @RequestBody ProbeRequest request) {
      // Nur die Validierung zählt.
    }
  }
}
