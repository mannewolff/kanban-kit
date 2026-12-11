package org.mwolff.manban.project.application;

import java.util.Optional;

/**
 * Port für den Zugang des Kits in der laufenden Anfrage (Issue #2314, Plan #2310 E2, E18). Nennt
 * dem {@link PermissionChecker} Konto und gebundenes Projekt, falls die Anfrage mit einem Zugang
 * des Kits läuft. Hält die Rechteprüfung frei von {@code accesstoken.web}.
 *
 * <p>Das Konto des Kits hat keine Mitgliedschaft. Seine Rechte gelten nur, solange eine Anfrage mit
 * diesem Zugang läuft, und nur im gebundenen Projekt — außerhalb einer Anfrage (Hintergrundjob,
 * andere Anfrage desselben Kontos ohne diesen Zugang) ist das Ergebnis leer.
 */
@FunctionalInterface
public interface ProjektDienstzugang {

  /** Konto und gebundenes Projekt; leer, wenn die Anfrage nicht mit einem Zugang des Kits läuft. */
  Optional<Dienstzugang> aktuell();

  /**
   * Konto und Projekt eines Zugangs des Kits.
   *
   * @param kontoId das technische Konto des Kits, Inhaber des Zugangs
   * @param projektId das Projekt, an dessen Board der Zugang gebunden ist
   */
  record Dienstzugang(long kontoId, long projektId) {}
}
