package org.mwolff.manban.kanbancompat.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Zugang der Prüfung im Build-Dienst ruft einen erlaubten Endpunkt mit einem Inhalt auf, den er
 * nicht schreiben darf (Issue #2366, Plan #2363 E8). Ergibt HTTP 403: Derselbe Aufruf ist mit einem
 * gewöhnlichen gebundenen Token gültig, es fehlt das Recht.
 *
 * <p>Welche Endpunkte er überhaupt erreicht, entscheidet vorher die Filterkette.
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public final class PruefZugangRegelException extends RuntimeException
    implements UebersetzbareMeldung {

  private final String meldungsschluessel;

  private PruefZugangRegelException(String schluessel, String text) {
    super(text);
    this.meldungsschluessel = schluessel;
  }

  /** Angelegt wird nur im Backlog und ohne Zusatzfelder. */
  public static PruefZugangRegelException anlegen() {
    return new PruefZugangRegelException(
        "kanbancompat.pruefzugang.anlegen",
        "Der Zugang der Prüfung legt Karten nur mit column BACKLOG an, ohne direct, number,"
            + " externalKey und derivedFrom.");
  }

  /**
   * Ergänzt wird nur die Beschreibung einer nicht freigegebenen Prüfkarte im Backlog, nie der Titel
   * und nie ein Vorhaben (Issue #2382).
   */
  public static PruefZugangRegelException ergaenzen() {
    return new PruefZugangRegelException(
        "kanbancompat.pruefzugang.ergaenzen",
        "Der Zugang der Prüfung ersetzt nur die Beschreibung einer Prüfkarte im Backlog, die noch"
            + " nicht freigegeben ist: Der Titel bleibt gleich, body enthält Text, und ein Vorhaben"
            + " ist ausgenommen.");
  }

  @Override
  public String schluessel() {
    return meldungsschluessel;
  }
}
