package org.mwolff.manban.publishorder.web;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.publishorder.application.TokenNotBoundForPublishOrderException;
import org.springframework.security.core.Authentication;

/**
 * Die Prüfungen des gebundenen Zugangs auf der {@code /api/kanban/**}-Strecke, gemeinsam für die
 * Controller dieses Pakets (Issue #2482, Plan #2477 E15). Projekt und Board kommen aus der Bindung
 * des Zugangs; fehlen Anmeldung oder Bindung, gilt {@link TokenNotBoundForPublishOrderException}.
 */
final class GebundenerZugang {

  private GebundenerZugang() {}

  /**
   * Erlaubt ist genau der Zugang der Desktop-App; jede andere Art, auch eine künftige, bekommt die
   * Ausnahme des Aufrufers.
   */
  static KanbanPrincipal appZugang(
      @Nullable Authentication authentication, Supplier<? extends RuntimeException> abweisung) {
    KanbanPrincipal zugang = principal(authentication);
    if (!zugang.appZugang()) {
      throw abweisung.get();
    }
    return zugang;
  }

  static KanbanPrincipal principal(@Nullable Authentication authentication) {
    if (authentication != null && authentication.getDetails() instanceof KanbanPrincipal p) {
      return p;
    }
    throw new TokenNotBoundForPublishOrderException();
  }

  static long projektId(KanbanPrincipal zugang) {
    Long projectId = zugang.projectId();
    if (projectId == null) {
      throw new TokenNotBoundForPublishOrderException();
    }
    return projectId;
  }

  static long boardId(KanbanPrincipal zugang) {
    Long boardId = zugang.boardId();
    if (boardId == null) {
      throw new TokenNotBoundForPublishOrderException();
    }
    return boardId;
  }
}
