package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Lauf steht am Board schon mit anderen Angaben (Issue #2319, Plan #2310 E10; fachlich #2306
 * Kriterium 7): Ein angelegter Auftrag ist unveränderlich.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PublishOrderConflictException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderConflictException() {
    super(
        "Für diesen Lauf steht am Board schon ein Auftrag mit anderen Angaben; ein angelegter"
            + " Auftrag lässt sich nicht ändern.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.abweichend";
  }
}
