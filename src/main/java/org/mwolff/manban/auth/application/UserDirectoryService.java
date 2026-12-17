package org.mwolff.manban.auth.application;

import java.util.Optional;
import org.mwolff.manban.auth.domain.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementierung der modulfremden Benutzer-Ports (Issue #460): Sie ist die einzige Stelle, an der
 * ein Zugriff von außen auf {@link AppUserRepository} und das Benutzer-Aggregat landet.
 *
 * <p>Beide Ports sind bewusst rechteprüfungsfrei (siehe {@link UserDisplayNameWriter}); die
 * Autorisierung liegt beim aufrufenden Modul.
 *
 * <p>Die Klasse selbst ist paketprivat (#472): Sie vereint als einzige beide Ports und wäre als
 * öffentlicher Typ von außen injizierbar — womit die Lese-/Schreib-Trennung, die der Zweck des
 * Umbaus ist, mit einer einzigen Feld-Deklaration umgangen wäre. Fremde Module injizieren {@link
 * UserLookup} oder {@link UserDisplayNameWriter}, nie beides in einem Typ.
 */
@Service
class UserDirectoryService implements UserLookup, UserDisplayNameWriter {

  private final AppUserRepository users;

  UserDirectoryService(AppUserRepository users) {
    this.users = users;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UserSummary> findByEmail(String email) {
    return users
        .findByEmail(email)
        .filter(user -> !user.systemAccount())
        .map(UserDirectoryService::toSummary);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UserSummary> findById(long userId) {
    return users.findById(userId).map(UserDirectoryService::toSummary);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean istAktiv(long userId) {
    return users
        .findById(userId)
        .filter(user -> user.effectivelyApproved() && !user.disabled())
        .isPresent();
  }

  @Override
  @Transactional(readOnly = true)
  public boolean istSystemkonto(long userId) {
    return users.findById(userId).filter(AppUser::systemAccount).isPresent();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Long> systemkontoId() {
    return users.findSystemAccount().map(AppUser::requireId);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Das technische Konto „Kit“ behält seinen festen Namen und gilt hier als unbekannt (Issue
   * #2312, Plan #2310 E5).
   */
  @Override
  @Transactional
  public Optional<UserSummary> updateDisplayName(long userId, String displayName) {
    return users
        .findById(userId)
        .filter(user -> !user.systemAccount())
        .map(user -> toSummary(users.save(user.withDisplayName(displayName.trim()))));
  }

  /**
   * Bildet das Aggregat auf die modulfremde Sicht ab. Das Freigabe-Feld trägt bewusst {@link
   * AppUser#effectivelyApproved()} und nicht {@link AppUser#approved()}: Fremde Module fragen „darf
   * mitwirken?", und ein Plattform-Admin darf das auch ohne Freigabe-Zeitstempel (Issue #556). So
   * bleibt die Plattform-Rolle im auth-Modul gekapselt, statt sie für diese eine Entscheidung nach
   * außen zu reichen.
   */
  private static UserSummary toSummary(AppUser user) {
    return new UserSummary(
        user.requireId(), user.email(), user.displayName(), user.effectivelyApproved());
  }
}
