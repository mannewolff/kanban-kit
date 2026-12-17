package org.mwolff.manban.auth.application;

import java.util.Optional;

/**
 * Fachlicher Lese-Port des {@code auth}-Moduls für andere Module (Issue #460). Ersetzt den direkten
 * Zugriff auf {@link AppUserRepository} und {@code auth.domain.AppUser}: Aufrufer bekommen nur die
 * {@link UserSummary}, nicht die Aggregat-Wurzel.
 *
 * <p>Führt <strong>keine</strong> Rechteprüfung durch — reines Nachschlagen. Die Autorisierung
 * bleibt beim aufrufenden Modul.
 */
public interface UserLookup {

  /**
   * Benutzer zu einer E-Mail-Adresse; leer, wenn keiner registriert ist. Das technische Konto „Kit“
   * findet die Suche nie (Issue #2312, Plan #2310 E5): Einladen und Owner-Zuordnung erreichen es so
   * nicht.
   */
  Optional<UserSummary> findByEmail(String email);

  /** Benutzer zu einer technischen ID; leer, wenn unbekannt. */
  Optional<UserSummary> findById(long userId);

  /**
   * Ob das Konto mitwirken darf: freigegeben und nicht gesperrt (Issue #1998, Plan #1989 E12). Ein
   * Plattform-Admin gilt wie in {@link UserSummary#approved()} als freigegeben; ein unbekanntes
   * Konto ist nicht aktiv.
   */
  boolean istAktiv(long userId);

  /**
   * Ob die ID das technische Konto „Kit“ ist (Issue #2312, Plan #2310 E1); ein unbekanntes Konto
   * ist es nicht.
   */
  boolean istSystemkonto(long userId);

  /**
   * Die ID des technischen Kontos „Kit“; leer, solange es nicht angelegt ist (Issue #2468). Es gibt
   * höchstens eines: Wer viele Autoren auf einmal einordnet, fragt hier einmal statt je Autor
   * {@link #istSystemkonto}.
   */
  Optional<Long> systemkontoId();
}
