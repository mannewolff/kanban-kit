package org.mwolff.manban.kanbancompat.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.kanbancompat.application.KanbanDialogService;
import org.mwolff.manban.kanbancompat.application.KanbanDialogService.DialogItem;
import org.mwolff.manban.kanbancompat.application.TokenNotBoundException;
import org.mwolff.manban.kanbancompat.web.KanbanZugangController.Zugangsart;
import org.springframework.security.core.Authentication;

/** Unit-Tests von {@code GET /api/kanban/dialog-items} (Issue #2460; Dienst gemockt). */
class KanbanDialogControllerTest {

  private static final Instant ANGELEGT = Instant.parse("2026-12-15T08:00:00Z");

  private KanbanDialogService service;
  private KanbanDialogController controller;

  @BeforeEach
  void setUp() {
    service = mock(KanbanDialogService.class);
    controller = new KanbanDialogController(service);
  }

  private static Authentication anmeldung(KanbanPrincipal principal) {
    Authentication authentication = mock(Authentication.class);
    when(authentication.getDetails()).thenReturn(principal);
    return authentication;
  }

  static Stream<Arguments> zugaenge() {
    return Stream.of(
        Arguments.of(new KanbanPrincipal(7L, 1L, 2L, 3L, "Kit", false, true), Zugangsart.KIT),
        Arguments.of(new KanbanPrincipal(7L, 1L, 2L, 3L, "Token"), Zugangsart.STANDARD),
        Arguments.of(new KanbanPrincipal(7L, 1L, 2L, 3L, "App", true, false), Zugangsart.APP));
  }

  @ParameterizedTest
  @MethodSource("zugaenge")
  void nenntDieArtDesZugangs_undReichtDieKartenDurch(KanbanPrincipal zugang, Zugangsart art) {
    // Given
    List<DialogItem> karten =
        List.of(
            new DialogItem(3537, "[Idea] X", "Text", "BACKLOG", List.of(), ANGELEGT, List.of()));
    when(service.dialogItems(zugang)).thenReturn(karten);

    // When
    KanbanDialogController.DialogItems antwort = controller.dialogItems(anmeldung(zugang));

    // Then
    assertThat(antwort.access()).isEqualTo(art);
    assertThat(antwort.items()).isSameAs(karten);
  }

  @Test
  void ohneAnmeldung_wirdAbgewiesen() {
    assertThatThrownBy(() -> controller.dialogItems(null))
        .isInstanceOf(TokenNotBoundException.class);
    verifyNoInteractions(service);
  }
}
