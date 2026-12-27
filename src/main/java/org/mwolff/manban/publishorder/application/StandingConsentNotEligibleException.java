package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Zustimmen kann nur, wer in diesem Augenblick freigabeberechtigt ist (Issue #2480, Plan #2477 E4,
 * E5; fachlich #2476 Kriterium 1): sonst 403, und nichts ändert sich.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class StandingConsentNotEligibleException extends RuntimeException
    implements UebersetzbareMeldung {

  public StandingConsentNotEligibleException() {
    super(
        "Dem Veröffentlichen auf Dauer zustimmen kann nur, wer auf der Liste der"
            + " Freigabeberechtigten steht. Nichts hat sich geändert.");
  }

  @Override
  public String schluessel() {
    return "publishorder.zustimmung.nicht-berechtigt";
  }
}
