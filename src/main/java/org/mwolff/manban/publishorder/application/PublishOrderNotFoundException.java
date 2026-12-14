package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Am Board des Zugangs steht kein Veröffentlichungsauftrag mit dieser Kennung des Laufs (Issue
 * #2319, Vertrag V3) oder mit dieser Kennung des Eintrags (Issue #2320, Vertrag V5). Ein Eintrag an
 * einem anderen Board ist für den Zugang ebenso nicht da.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class PublishOrderNotFoundException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderNotFoundException() {
    super("An diesem Board gibt es keinen solchen Veröffentlichungsauftrag.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.nicht-gefunden";
  }
}
