package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Auftrag ist beendet und nimmt keine Bestätigung mehr an (Issue #2321, Plan #2310 E10, E11;
 * fachlich #2306 Kriterium 11): Gestartet, abgelehnt und verfallen sind endgültig, 409.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PublishOrderNotConfirmableException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderNotConfirmableException() {
    super(
        "Der Auftrag ist gestartet, abgelehnt oder verfallen; er lässt sich nicht mehr"
            + " bestätigen.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.nicht-bestaetigbar";
  }
}
