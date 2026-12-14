package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Person hat im Projekt die Rolle Viewer und darf darum nicht auf die Liste der
 * Freigabeberechtigten (Issue #2317, Plan #2310 E20, fachlich #2306 Kriterium 4).
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class ApproverIsViewerException extends RuntimeException implements UebersetzbareMeldung {

  public ApproverIsViewerException() {
    super("Wer die Rolle Viewer hat, kann nicht auf die Liste der Freigabeberechtigten.");
  }

  @Override
  public String schluessel() {
    return "publishorder.freigabe.viewer";
  }
}
