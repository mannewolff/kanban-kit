package org.mwolff.manban.publishorder.application;

import java.time.Clock;
import java.util.List;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.publishorder.domain.Berechtigbarkeit;
import org.mwolff.manban.publishorder.domain.PublishApprover;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Liste der Freigabeberechtigten je Projekt (Issue #2317, Plan #2310 E13, E20; fachlich #2306
 * Kriterien 4 bis 6).
 *
 * <p>Lesen darf jedes Mitglied des Projekts, auch Viewer und Kunde. Ändern dürfen nur Owner und
 * Admin mit ihrer eigenen Rolle im Projekt: {@link PermissionChecker#requireEchterOwnerOderAdmin}
 * kennt keinen Plattform-Admin-Bypass und keine Rechte eines Zugangs des Kits. Dass nur eine
 * Anmeldung im Browser ändert, regelt der Zugang zum Pfad ({@code ApiZugang}, E13).
 *
 * <p>Auf die Liste kommt nur ein Mitglied ohne Rolle Viewer (E20). Die Prüfung sperrt dafür die
 * Mitgliedschaftszeile, damit ein gleichzeitiger Wechsel auf Viewer entweder vorher sichtbar ist
 * oder auf das Ende des Hinzufügens wartet.
 */
@Service
public class PublishApproverService {

  private final PublishApproverStore store;
  private final PermissionChecker permissions;
  private final Clock clock;

  public PublishApproverService(
      PublishApproverStore store, PermissionChecker permissions, Clock clock) {
    this.store = store;
    this.permissions = permissions;
    this.clock = clock;
  }

  /** Die Liste des Projekts; Nichtmitglied → 404. */
  @Transactional(readOnly = true)
  public List<PublishApprover> liste(long userId, long projectId) {
    permissions.requireMembership(userId, projectId);
    return store.liste(projectId);
  }

  /**
   * Setzt die Person auf die Liste; steht sie schon darauf, bleibt es dabei.
   *
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn der Aufrufer keine
   *     eigene Mitgliedschaft hat (404)
   * @throws org.mwolff.manban.project.application.ProjectAccessDeniedException wenn der Aufrufer
   *     weder Owner noch Admin ist (403)
   * @throws ApproverNotMemberException wenn die Person kein Mitglied ist (404)
   * @throws ApproverIsViewerException wenn die Person die Rolle Viewer hat (400)
   */
  @Transactional
  public void hinzufuegen(long actorUserId, long projectId, long targetUserId) {
    permissions.requireEchterOwnerOderAdmin(actorUserId, projectId);
    Berechtigbarkeit berechtigbarkeit = store.sperreMitgliedschaft(projectId, targetUserId);
    if (berechtigbarkeit == Berechtigbarkeit.KEIN_MITGLIED) {
      throw new ApproverNotMemberException();
    }
    if (berechtigbarkeit == Berechtigbarkeit.VIEWER) {
      throw new ApproverIsViewerException();
    }
    store.fuegeHinzu(projectId, targetUserId, clock.instant());
  }

  /**
   * Nimmt die Person von der Liste; steht sie nicht darauf, geschieht nichts.
   *
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn der Aufrufer keine
   *     eigene Mitgliedschaft hat (404)
   * @throws org.mwolff.manban.project.application.ProjectAccessDeniedException wenn der Aufrufer
   *     weder Owner noch Admin ist (403)
   */
  @Transactional
  public void entfernen(long actorUserId, long projectId, long targetUserId) {
    permissions.requireEchterOwnerOderAdmin(actorUserId, projectId);
    store.entferne(projectId, targetUserId);
  }
}
