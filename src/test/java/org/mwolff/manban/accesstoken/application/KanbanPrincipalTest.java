package org.mwolff.manban.accesstoken.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Verhaltenstests der Token-Bindung eines {@link KanbanPrincipal}. */
class KanbanPrincipalTest {

  @Test
  void isBound_returnsTrue_whenProjectAndBoardSet() {
    // Given / When / Then
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "Token").isBound()).isTrue();
  }

  @Test
  void isBound_returnsFalse_whenBoardMissing() {
    // Given / When / Then
    assertThat(new KanbanPrincipal(1L, 2L, 5L, null, "Token").isBound()).isFalse();
  }

  @Test
  void isBound_returnsFalse_whenProjectMissing() {
    // Given / When / Then
    assertThat(new KanbanPrincipal(1L, 2L, null, 10L, "Token").isBound()).isFalse();
  }

  @Test
  void appZugang_isFalse_whenConstructedWithThePreviousParameters() {
    // Given / When / Then: bestehende Aufrufer bleiben unverändert (Plan #2100, E3).
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "Token").appZugang()).isFalse();
  }

  @Test
  void appZugang_isKept_whenGivenExplicitly() {
    // Given / When / Then
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "App", true).appZugang()).isTrue();
  }

  @Test
  void pruefZugang_isFalse_whenConstructedWithThePreviousParameters() {
    // Given / When / Then: bestehende Aufrufer bleiben unverändert (Issue #2364).
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "Token").pruefZugang()).isFalse();
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "App", true).pruefZugang()).isFalse();
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "Kit", false, true).pruefZugang()).isFalse();
  }

  @Test
  void kitZugang_isKept_whenConstructedWithThePreviousParameters() {
    // Given / When / Then
    assertThat(new KanbanPrincipal(1L, 2L, 5L, 10L, "Kit", false, true).kitZugang()).isTrue();
  }

  @Test
  void pruefZugang_isKept_whenGivenExplicitly() {
    // Given / When / Then
    assertThat(
            new KanbanPrincipal(1L, 2L, 5L, 10L, "Build-Dienst", false, false, true).pruefZugang())
        .isTrue();
  }
}
