package org.mwolff.manban.kanbancompat.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Über die Kanban-Strecke lädt nur der Zugang der Desktop-App Anhänge hoch (Issue #2517, Plan #2513
 * A2, fachlich #2512 Kriterium 2); der gewöhnliche Zugang, der des Kits und der der Prüfung nie:
 * falsche Zugangsart, 403.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class AnhangNurMitAppZugangException extends RuntimeException
    implements UebersetzbareMeldung {

  public AnhangNurMitAppZugangException() {
    super(
        "Mit diesem Zugang lassen sich keine Anhänge hochladen; das geht nur nach Anmeldung im"
            + " Browser oder mit dem Zugang der Desktop-App.");
  }

  @Override
  public String schluessel() {
    return "kanbancompat.anhang.nur-app-zugang";
  }
}
