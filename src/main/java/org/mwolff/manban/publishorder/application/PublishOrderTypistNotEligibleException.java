package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Wer die Phrase getippt hat, ist nicht freigabeberechtigt (Issue #2350, Plan #2347 E3; fachlich
 * #2345): Anders als ein Klick wird das Tippen nicht festgehalten, der Auftrag bleibt, wie er war,
 * 403.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class PublishOrderTypistNotEligibleException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderTypistNotEligibleException() {
    super(
        "Das Tippen der Phrase bestätigt den Auftrag nur, wenn die Person freigabeberechtigt ist."
            + " Nichts ist bestätigt.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.tippen-ohne-freigabe";
  }
}
