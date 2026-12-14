package org.mwolff.manban.publishorder.domain;

import org.jspecify.annotations.Nullable;

/**
 * Ob eine Person auf die Liste der Freigabeberechtigten darf (Issue #2317, Plan #2310 E20, fachlich
 * #2306 Kriterium 4): jedes Mitglied des Projekts außer der Rolle Viewer, auch ein Kunde.
 */
public enum Berechtigbarkeit {
  /** Die Person hat im Projekt keine Mitgliedschaft. */
  KEIN_MITGLIED,
  /** Die Person ist Mitglied mit der Rolle Viewer. */
  VIEWER,
  /** Die Person ist Mitglied mit einer anderen Rolle und darf auf die Liste. */
  BERECHTIGBAR;

  /** Name der Projektrolle Viewer, wie ihn die Mitgliedschaft führt. */
  private static final String ROLLE_VIEWER = "VIEWER";

  /**
   * Die Berechtigbarkeit zur Projektrolle der Mitgliedschaft.
   *
   * @param rolle Name der Projektrolle; {@code null} ohne Mitgliedschaft
   */
  public static Berechtigbarkeit ausRolle(@Nullable String rolle) {
    if (rolle == null) {
      return KEIN_MITGLIED;
    }
    return ROLLE_VIEWER.equals(rolle) ? VIEWER : BERECHTIGBAR;
  }
}
