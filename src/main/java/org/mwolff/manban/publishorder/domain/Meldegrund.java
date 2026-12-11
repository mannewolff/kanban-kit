package org.mwolff.manban.publishorder.domain;

import java.util.Locale;

/**
 * Der Grund, den das Kit mit dem Stand eines Veröffentlichungsauftrags meldet (Issue #2320, Vertrag
 * V5; fachlich #2306 Kriterium 10). Die Gründe vergibt das Kit; das Board zeigt sie an und
 * beurteilt sie nicht (Plan #2310 E11).
 */
public enum Meldegrund {
  /** Bestätigung fehlt. */
  CONFIRMATION_MISSING,
  /** Bestätigung passt nicht zum Auftrag. */
  CONFIRMATION_MISMATCH,
  /** Bestätigung von einer Person ohne Freigaberecht. */
  CONFIRMER_NOT_ELIGIBLE,
  /** Niemand auf der Liste der Freigabeberechtigten. */
  NO_APPROVERS,
  /** Kit und Mensch unter derselben Anmeldung. */
  SHARED_LOGIN,
  /** Verfallen. */
  EXPIRED;

  /** Der Wert aus V5, wie ihn auch die Spalte {@code publish_order.reason} führt. */
  public String wert() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /**
   * Der Grund zum Wert aus V5.
   *
   * @throws IllegalArgumentException wenn der Wert keinen Grund nennt
   */
  public static Meldegrund ausWert(String wert) {
    for (Meldegrund grund : values()) {
      if (grund.wert().equals(wert)) {
        return grund;
      }
    }
    throw new IllegalArgumentException("Unbekannter Grund: " + wert);
  }
}
