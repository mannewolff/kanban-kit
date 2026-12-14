package org.mwolff.manban.publishorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Die Einträge je Board und mobil (Issue #2320, Plan #2310 E12, E14): die zehn jüngsten, für jedes
 * Mitglied, ohne Rechner für einen Kunden.
 */
class PublishOrderListeServiceTest {

  private static final long USER = 2L;
  private static final long PROJECT = 1L;
  private static final long BOARD = 5L;

  private PublishOrderStore store;
  private BoardService boards;
  private PermissionChecker permissions;
  private PublishOrderListeService service;

  @BeforeEach
  void setUp() {
    store = mock(PublishOrderStore.class);
    boards = mock(BoardService.class);
    permissions = mock(PermissionChecker.class);
    service = new PublishOrderListeService(store, boards, permissions);
  }

  private static ListenEintrag eintrag(boolean kunde) {
    PublishOrder auftrag =
        new PublishOrder(
            42L,
            PROJECT,
            BOARD,
            new Auftragsangaben(
                "lauf-1", "3f2c", false, "rechner", "2026-12-11T10:00:00Z", "2026-12-11T11:00Z"),
            new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner"),
            Auftragszustand.OPEN,
            null,
            null,
            null);
    return new ListenEintrag(auftrag, "Projekt", "Board", kunde);
  }

  @Test
  void jeBoardLiefertDieZehnJuengstenFuerEinMitglied() {
    when(boards.requireProjectId(BOARD)).thenReturn(PROJECT);
    when(store.juengsteDesBoards(USER, BOARD, 10)).thenReturn(List.of(eintrag(false)));

    List<ListenEintrag> liste = service.jeBoard(USER, BOARD);

    verify(permissions).requireMembership(USER, PROJECT);
    assertThat(liste).containsExactly(eintrag(false));
  }

  @Test
  void einNichtmitgliedSiehtDieListeDesBoardsNicht() {
    when(boards.requireProjectId(BOARD)).thenReturn(PROJECT);
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.jeBoard(USER, BOARD))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(store);
  }

  @Test
  void einUnbekanntesBoardGibtEs404() {
    when(boards.requireProjectId(BOARD)).thenThrow(new BoardNotFoundException());

    assertThatThrownBy(() -> service.jeBoard(USER, BOARD))
        .isInstanceOf(BoardNotFoundException.class);
    verifyNoInteractions(store, permissions);
  }

  @Test
  void mobilLiefertDieZehnJuengstenDerEigenenProjekte() {
    when(store.juengsteDerPerson(USER, 10)).thenReturn(List.of(eintrag(true)));

    assertThat(service.mobil(USER)).containsExactly(eintrag(true));
  }

  @Test
  void einKundeBekommtKeinenRechner() {
    assertThat(eintrag(true).rechner()).isNull();
    assertThat(eintrag(false).rechner()).isEqualTo("rechner");
  }
}
