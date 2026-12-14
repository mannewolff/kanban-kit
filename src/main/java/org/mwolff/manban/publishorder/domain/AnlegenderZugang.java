package org.mwolff.manban.publishorder.domain;

/**
 * Der Zugang, mit dem ein Veröffentlichungsauftrag angelegt wurde (Issue #2319, fachlich #2306
 * Kriterium 8): seine Art und sein Name. Beides bleibt am Eintrag lesbar, auch wenn der Zugang
 * später widerrufen wird.
 *
 * @param art Art des Zugangs
 * @param name Name des Zugangs
 */
public record AnlegenderZugang(Art art, String name) {

  /** Die Arten, die einen Auftrag anlegen dürfen (Kriterium 12). */
  public enum Art {
    /** Gewöhnlicher, an ein Board gebundener Zugang einer Person. */
    STANDARD,
    /** Zugang des Kits. */
    KIT
  }
}
