package org.mwolff.manban.publishorder.domain;

import java.util.Locale;

/**
 * Zustand eines Veröffentlichungsauftrags, wie Vertrag V3 ihn nennt (Issue #2319, fachlich #2306
 * Kriterium 10). Ein neuer Eintrag steht auf {@link #OPEN}.
 */
public enum Auftragszustand {
  /** Offen, noch nicht bestätigt. */
  OPEN,
  /** Mit einem Klick bestätigt. */
  CONFIRMED,
  /** Vom Kit als gestartet gemeldet. */
  STARTED,
  /** Vom Kit als abgelehnt gemeldet. */
  REJECTED,
  /** Vom Kit als verfallen gemeldet. */
  EXPIRED;

  /**
   * Ob der Zustand endgültig ist (Issue #2320, Plan #2310 E11; fachlich #2306 Kriterium 11):
   * Gestartet, abgelehnt und verfallen ändern sich nicht mehr.
   */
  public boolean endgueltig() {
    return this == STARTED || this == REJECTED || this == EXPIRED;
  }

  /** Der Wert aus V3, wie ihn auch die Spalte {@code publish_order.state} führt. */
  public String wert() {
    return name().toLowerCase(Locale.ROOT);
  }

  /**
   * Der Zustand zum Wert aus V3.
   *
   * @throws IllegalArgumentException wenn der Wert keinen Zustand nennt
   */
  public static Auftragszustand ausWert(String wert) {
    for (Auftragszustand zustand : values()) {
      if (zustand.wert().equals(wert)) {
        return zustand;
      }
    }
    throw new IllegalArgumentException("Unbekannter Zustand: " + wert);
  }
}
