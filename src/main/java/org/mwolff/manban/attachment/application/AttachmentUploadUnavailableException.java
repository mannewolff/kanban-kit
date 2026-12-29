package org.mwolff.manban.attachment.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Für dieses Board gibt es kein Hochladen von Anhängen, weil es in einem fremden System liegt
 * (Issue #2518, Plan #2513 E5, fachlich #2512 Kriterium 6).
 *
 * <p>404 wie bei einer Tafel, die das Hochladen nicht kennt: Daran erkennt die App den Fall. Der
 * Text ist bewusst ein eigener und nicht der eines unbekannten Pfads, weil er bei der Fehlersuche
 * hilft; gleich ist nur der Status.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class AttachmentUploadUnavailableException extends RuntimeException
    implements UebersetzbareMeldung {

  public AttachmentUploadUnavailableException() {
    super(
        "Für dieses Board gibt es kein Hochladen von Anhängen: Es liegt in einem fremden"
            + " System.");
  }

  @Override
  public String schluessel() {
    return "attachment.hochladen-nicht-verfuegbar";
  }
}
