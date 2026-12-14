package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Auftrag ist beendet, und die Meldung weicht von seinem Stand ab (Issue #2320, Plan #2310 E10,
 * E11; fachlich #2306 Kriterium 11): Gestartet, abgelehnt und verfallen sind endgültig, 409.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PublishOrderFinishedException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderFinishedException() {
    super(
        "Der Auftrag ist gestartet, abgelehnt oder verfallen; sein Stand lässt sich nicht mehr"
            + " ändern.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.beendet";
  }
}
