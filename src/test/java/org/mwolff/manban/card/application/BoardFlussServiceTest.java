package org.mwolff.manban.card.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.card.application.CardFlowStayRepository.ErfassungsMarke;
import org.mwolff.manban.card.domain.CardStatus;
import org.mwolff.manban.card.domain.FlussErmittlung;
import org.mwolff.manban.card.domain.FlussStay;
import org.mwolff.manban.card.domain.FlussStay.EndedBy;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectNotFoundException;

/** Dienst der Platte „Fluss“ (Issue #1773; Ports gemockt, feste Uhr). */
class BoardFlussServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-15T10:00:00Z");
  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
  private static final long BOARD = 10L;
  private static final long PROJECT = 1L;
  private static final long USER = 3L;

  private CardFlowStayRepository aufenthalte;
  private BoardService boardService;
  private PermissionChecker permissions;
  private BoardFlussService service;

  @BeforeEach
  void setUp() {
    aufenthalte = mock(CardFlowStayRepository.class);
    boardService = mock(BoardService.class);
    permissions = mock(PermissionChecker.class);
    service =
        new BoardFlussService(
            aufenthalte, boardService, permissions, Clock.fixed(NOW, ZoneOffset.UTC));
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    when(aufenthalte.marke())
        .thenReturn(new ErfassungsMarke(NOW.minus(Duration.ofDays(200)), NOW.minusSeconds(60)));
  }

  private static FlussStay stay(
      long cardId, CardStatus status, Instant entered, @Nullable Instant left, boolean known) {
    return new FlussStay(
        null, cardId, BOARD, status, entered, left, known, left == null ? null : EndedBy.STATUS);
  }

  // --- Recht ---------------------------------------------------------------------------------

  @Test
  void flow_verlangtDieMitgliedschaft() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.flow(USER, BOARD, BERLIN))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(aufenthalte);
  }

  @Test
  void flow_unbekanntesOderArchiviertesBoardIstNichtGefunden() {
    when(boardService.requireProjectId(BOARD)).thenThrow(new BoardNotFoundException());

    assertThatThrownBy(() -> service.flow(USER, BOARD, BERLIN))
        .isInstanceOf(BoardNotFoundException.class);
  }

  // --- Fluss ---------------------------------------------------------------------------------

  @Test
  void flow_bildetDieTageDerErmittlungAb() {
    List<FlussStay> verlauf =
        List.of(
            stay(1L, CardStatus.READY, NOW.minus(Duration.ofDays(300)), null, true),
            stay(2L, CardStatus.DONE, NOW.minus(Duration.ofHours(2)), null, true),
            stay(3L, CardStatus.DONE, NOW.minus(Duration.ofDays(2)), null, true));
    when(aufenthalte.findByBoardId(BOARD)).thenReturn(verlauf);

    BoardFlowView view = service.flow(USER, BOARD, BERLIN);

    FlussErmittlung.Fluss erwartet =
        FlussErmittlung.ermittle(
            FlussErmittlung.TAGE,
            BERLIN,
            NOW,
            BOARD,
            verlauf,
            true,
            NOW.minus(Duration.ofDays(200)));
    assertThat(view.days()).hasSize(84);
    assertThat(view.dataSince()).isNull();
    assertThat(view.days())
        .extracting(
            BoardFlowView.Day::date,
            BoardFlowView.Day::known,
            BoardFlowView.Day::backlog,
            BoardFlowView.Day::ready,
            BoardFlowView.Day::inProgress,
            BoardFlowView.Day::inReview,
            BoardFlowView.Day::done)
        .containsExactlyElementsOf(
            erwartet.tage().stream()
                .map(
                    t ->
                        tuple(
                            t.datum(),
                            t.known(),
                            t.backlog(),
                            t.ready(),
                            t.inProgress(),
                            t.inReview(),
                            t.done()))
                .toList());
    BoardFlowView.Day heute = view.days().getLast();
    assertThat(heute.date()).isEqualTo(LocalDate.of(2026, 10, 15));
    assertThat(heute.ready()).isEqualTo(1);
    assertThat(heute.done()).isEqualTo(1);
    assertThat(heute.backlog()).isZero();
  }

  @Test
  void flow_ohneNachtragSindDieTageVorDemErfassungsbeginnUnbekannt() {
    Instant since = NOW.minus(Duration.ofDays(10));
    when(aufenthalte.marke()).thenReturn(new ErfassungsMarke(since, null));
    when(aufenthalte.findByBoardId(BOARD)).thenReturn(List.of());

    BoardFlowView view = service.flow(USER, BOARD, BERLIN);

    assertThat(view.days().getFirst().known()).isFalse();
    assertThat(view.days().getFirst().backlog()).isNull();
    assertThat(view.dataSince()).isEqualTo(LocalDate.of(2026, 10, 5));
    assertThat(view.days().getLast().known()).isTrue();
  }

  @Test
  void flow_nachDemNachtragSindAuchDieTageVorDemErfassungsbeginnBekannt() {
    Instant since = NOW.minus(Duration.ofDays(10));
    when(aufenthalte.marke()).thenReturn(new ErfassungsMarke(since, NOW.minusSeconds(60)));
    when(aufenthalte.findByBoardId(BOARD)).thenReturn(List.of());

    BoardFlowView view = service.flow(USER, BOARD, BERLIN);

    assertThat(view.days().getFirst().known()).isTrue();
    assertThat(view.days().getFirst().backlog()).isZero();
    assertThat(view.dataSince()).isNull();
  }

  @Test
  void flow_rechnetDieTageInDerZoneDesLesers() {
    when(aufenthalte.findByBoardId(BOARD)).thenReturn(List.of());

    BoardFlowView view = service.flow(USER, BOARD, ZoneId.of("Pacific/Kiritimati"));

    // 10:00 UTC ist in UTC+14 schon der 16. Oktober.
    assertThat(view.days().getLast().date()).isEqualTo(LocalDate.of(2026, 10, 16));
  }
}
