package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Über einen Zugang stimmt nur der Zugang der Desktop-App auf Dauer zu oder widerruft; der Zugang
 * des Kits und ein gewöhnlicher Zugang, auch ohne Bindung an ein Board, können beides nie (Issue
 * #2483, Plan #2477 E8, E15; fachlich #2476 Kriterium 3): falsche Zugangsart, 403, und nichts
 * ändert sich.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class StandingConsentAccessDeniedException extends RuntimeException
    implements UebersetzbareMeldung {

  public StandingConsentAccessDeniedException() {
    super(
        "Mit diesem Zugang lässt sich dem Veröffentlichen weder auf Dauer zustimmen noch die"
            + " Zustimmung widerrufen; das geht nur nach Anmeldung im Browser oder mit dem Zugang"
            + " der Desktop-App. Nichts hat sich geändert.");
  }

  @Override
  public String schluessel() {
    return "publishorder.zustimmung.zugang-nicht-erlaubt";
  }
}
