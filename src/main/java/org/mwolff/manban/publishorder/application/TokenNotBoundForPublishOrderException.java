package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Ein Zugang ohne Board-Bindung kann keinen Veröffentlichungsauftrag anlegen oder lesen (Issue
 * #2319, fachlich #2306 Kriterium 12: jeder nur an seinem Board). {@code 409} wie die übrige
 * Kanban-Schnittstelle unter {@code /api/kanban/**}.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class TokenNotBoundForPublishOrderException extends RuntimeException
    implements UebersetzbareMeldung {

  public TokenNotBoundForPublishOrderException() {
    super(
        "Dieser Zugang gehört zu keinem Board. Bitte einen Zugang verwenden, der an ein Board"
            + " gebunden ist.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.token-ohne-board";
  }
}
