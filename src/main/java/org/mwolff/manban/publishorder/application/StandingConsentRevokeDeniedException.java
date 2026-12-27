package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Widerrufen kann, wer auf der Liste der Freigabeberechtigten steht, dazu Owner und Admin mit
 * eigener Rolle im Projekt (Issue #2480, Plan #2477 E6; fachlich #2476 Kriterium 4): sonst 403,
 * auch für den Plattform-Admin ohne eigene Rolle, und die Zustimmung bleibt bestehen.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class StandingConsentRevokeDeniedException extends RuntimeException
    implements UebersetzbareMeldung {

  public StandingConsentRevokeDeniedException() {
    super(
        "Die Zustimmung widerrufen können die Freigabeberechtigten sowie Owner und Admin des"
            + " Projekts. Die Zustimmung bleibt bestehen.");
  }

  @Override
  public String schluessel() {
    return "publishorder.zustimmung.widerruf-nicht-berechtigt";
  }
}
