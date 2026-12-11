package org.mwolff.manban.publishorder.application;

import java.util.List;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.project.application.PermissionChecker;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Einträge zum Anzeigen (Issue #2320, Plan #2310 E12, E14; fachlich #2306 Kriterium 10): die
 * zehn jüngsten eines Boards für die Platte im Board-Leitstand und die zehn jüngsten aus allen
 * eigenen Projekten für die mobile Läufe-Seite.
 *
 * <p>Sehen darf jedes Mitglied des Projekts, auch Viewer und Kunde; ein echter Kunde bekommt den
 * Rechner nicht (E12). Dass nur eine Anmeldung im Browser liest, regelt der Zugang zum Pfad ({@code
 * ApiZugang}, E13).
 */
@Service
public class PublishOrderListeService {

  /** Wie viele Einträge eine Liste höchstens nennt (E14). */
  static final int ANZAHL = 10;

  private final PublishOrderStore store;
  private final BoardService boards;
  private final PermissionChecker permissions;

  public PublishOrderListeService(
      PublishOrderStore store, BoardService boards, PermissionChecker permissions) {
    this.store = store;
    this.boards = boards;
    this.permissions = permissions;
  }

  /**
   * Die zehn jüngsten Einträge des Boards, jüngster zuerst.
   *
   * @throws org.mwolff.manban.board.application.BoardNotFoundException wenn es das Board nicht gibt
   *     oder es archiviert ist (404)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn der Aufrufer kein
   *     Mitglied ist (404)
   */
  @Transactional(readOnly = true)
  public List<ListenEintrag> jeBoard(long userId, long boardId) {
    long projectId = boards.requireProjectId(boardId);
    permissions.requireMembership(userId, projectId);
    return store.juengsteDesBoards(userId, boardId, ANZAHL);
  }

  /** Die zehn jüngsten Einträge aus allen Projekten, in denen der Aufrufer Mitglied ist. */
  @Transactional(readOnly = true)
  public List<ListenEintrag> mobil(long userId) {
    return store.juengsteDerPerson(userId, ANZAHL);
  }
}
