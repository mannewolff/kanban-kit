package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Zugang der Desktop-App meldet keinen Stand eines Veröffentlichungsauftrags (Issue #2320, Plan
 * #2310 E10; fachlich #2306 Kriterium 12): falsche Zugangsart, 403.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PublishOrderReportDeniedException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderReportDeniedException() {
    super(
        "Mit dem Zugang der Desktop-App lässt sich kein Stand eines Veröffentlichungsauftrags"
            + " melden; das können der Zugang des Kits und ein gewöhnlicher Zugang.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.app-meldet-nicht";
  }
}
