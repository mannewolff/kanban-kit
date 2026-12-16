package org.mwolff.manban.card.application;

import java.time.Clock;
import java.time.ZoneId;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.card.application.CardFlowStayRepository.ErfassungsMarke;
import org.mwolff.manban.card.domain.FlussErmittlung;
import org.mwolff.manban.project.application.PermissionChecker;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Platte „Fluss“ eines Boards (Plan #1765, E9, E13): lädt die Aufenthalte des Boards und die
 * Erfassungsmarke, lässt {@link FlussErmittlung} rechnen und bildet auf die Antwort ab. Recht wie
 * das Dashboard: die Mitgliedschaft im Projekt des Boards (AK 10).
 *
 * <p>Ein eigener Dienst neben {@link CardCycleTimeService}, weil jener an der PMD-Kopplungsgrenze
 * steht und nur „Fluss“ die Zone braucht (E13).
 */
@Service
public class BoardFlussService {

  private final CardFlowStayRepository aufenthalte;
  private final BoardService boardService;
  private final PermissionChecker permissions;
  private final Clock clock;

  public BoardFlussService(
      CardFlowStayRepository aufenthalte,
      BoardService boardService,
      PermissionChecker permissions,
      Clock clock) {
    this.aufenthalte = aufenthalte;
    this.boardService = boardService;
    this.permissions = permissions;
    this.clock = clock;
  }

  /**
   * Die 84 Tage der Platte „Fluss“ bis einschließlich heute in der Zone des Lesers (E9).
   *
   * @param zone Regionszone des Lesers — die Prüfung auf eine Regionszone liegt am Controller
   */
  @Transactional(readOnly = true)
  public BoardFlowView flow(long userId, long boardId, ZoneId zone) {
    permissions.requireMembership(userId, boardService.requireProjectId(boardId));
    ErfassungsMarke marke = aufenthalte.marke();
    FlussErmittlung.Fluss fluss =
        FlussErmittlung.ermittle(
            FlussErmittlung.TAGE,
            zone,
            clock.instant(),
            boardId,
            aufenthalte.findByBoardId(boardId),
            marke.reconstructedAt() != null,
            marke.since());
    return new BoardFlowView(
        fluss.tage().stream()
            .map(
                tag ->
                    new BoardFlowView.Day(
                        tag.datum(),
                        tag.known(),
                        tag.backlog(),
                        tag.ready(),
                        tag.inProgress(),
                        tag.inReview(),
                        tag.done()))
            .toList(),
        fluss.dataSince());
  }
}
