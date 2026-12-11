package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Verfallszeitpunkt des Auftrags ist vorbei, auch wenn das Kit den Verfall noch nicht gemeldet
 * hat (Issue #2321, Plan #2310 E10; fachlich #2306 Kriterium 11): keine Bestätigung mehr, 409.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PublishOrderLapsedException extends RuntimeException implements UebersetzbareMeldung {

  public PublishOrderLapsedException() {
    super("Der Verfallszeitpunkt des Auftrags ist vorbei; er lässt sich nicht mehr bestätigen.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.verfallszeitpunkt-vorbei";
  }
}
