package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die getippte Phrase und der Auftrag nennen den Zusatz für den Produktionszweig verschieden (Issue
 * #2350, Plan #2347 E4): Das Tippen bestätigt nichts, 409. Den Eintrag legt eine KI-Sitzung an; was
 * der Mensch nicht getippt hat, darf sie ihm nicht unterschieben.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class PublishOrderPhraseMismatchException extends RuntimeException
    implements UebersetzbareMeldung {

  public PublishOrderPhraseMismatchException() {
    super(
        "Die getippte Phrase passt nicht zum Auftrag: Der Zusatz für den Produktionszweig weicht"
            + " ab. Nichts ist bestätigt.");
  }

  @Override
  public String schluessel() {
    return "publishorder.auftrag.zusatz-weicht-ab";
  }
}
