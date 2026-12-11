package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Nur der Zugang der Desktop-App bestätigt einen Veröffentlichungsauftrag; der Zugang des Kits und
 * ein gewöhnlicher Zugang, auch ohne Bindung an ein Board, bestätigen nie (Issue #2322, Plan #2310
 * E10; fachlich #2306 Kriterien 3 und 8): falsche Zugangsart, 403.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PublishOrderConfirmDeniedException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderConfirmDeniedException() {
    super(
        "Mit diesem Zugang lässt sich kein Veröffentlichungsauftrag bestätigen; das geht nur nach"
            + " Anmeldung im Browser oder mit dem Zugang der Desktop-App.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.zugang-bestaetigt-nicht";
  }
}
