package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * {@code requestedAt} oder {@code expiresAt} ist kein Zeitpunkt in ISO-8601 mit Zeitzone (Issue
 * #2319, Plan #2310 E9). Gespeichert wird nichts.
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidPublishOrderTimeException extends RuntimeException
    implements UebersetzbareMeldung {

  public InvalidPublishOrderTimeException() {
    super("requestedAt und expiresAt müssen Zeitpunkte in ISO-8601 mit Zeitzone sein.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.zeitpunkt";
  }
}
