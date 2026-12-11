package org.mwolff.manban.publishorder.application;

import java.time.Clock;
import java.time.Instant;
import java.util.OptionalLong;
import org.mwolff.manban.auth.application.AuthProperties;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anlegen und Lesen eines Veröffentlichungsauftrags (Issue #2319, Plan #2310 E8, E9, E10, E12, E14;
 * Verträge V2 und V3; fachlich #2306 Kriterien 7, 9 und 12).
 *
 * <p><b>Anlegen (V2):</b> Das Projekt und das Board kommen aus der Bindung des Zugangs. Wer anlegt,
 * braucht im Projekt das Recht, Karten anzulegen — ein Zugang darf nie mehr als die Person, der er
 * gehört; der Zugang des Kits hat seine Rechte über den {@link PermissionChecker}. Ein zweites
 * Anlegen desselben Laufs am Board mit wörtlich gleichen Angaben liefert den vorhandenen Eintrag,
 * mit abweichenden Angaben ist es ein Konflikt (E10). Auch ein gleichzeitiges Anlegen endet so: Die
 * Datenbank hält die Eindeutigkeit, danach wird der Eintrag neu gelesen.
 *
 * <p><b>Lesen (V3):</b> Lesen darf jedes Mitglied des Projekts. Ob die Bestätigung zählt und ob die
 * Liste jemanden nennt, wird beim Lesen berechnet (E8). Den Rechner bekommt ein echter Kunde des
 * Projekts leer, gleich mit welcher Art Zugang er liest (E12).
 */
@Service
public class PublishOrderService {

  private final PublishOrderStore store;
  private final PermissionChecker permissions;
  private final AuthProperties auth;
  private final Clock clock;

  public PublishOrderService(
      PublishOrderStore store, PermissionChecker permissions, AuthProperties auth, Clock clock) {
    this.store = store;
    this.permissions = permissions;
    this.auth = auth;
    this.clock = clock;
  }

  /**
   * Legt den Auftrag an oder liefert den vorhandenen mit wörtlich gleichen Angaben.
   *
   * @return die Kennung des Eintrags
   * @throws InvalidPublishOrderTimeException wenn {@code requestedAt} oder {@code expiresAt} kein
   *     Zeitpunkt in ISO-8601 mit Zeitzone ist (400)
   * @throws PublishOrderConflictException wenn der Lauf am Board schon mit anderen Angaben steht
   *     (409)
   */
  @Transactional
  public long anlegen(
      long userId,
      long projectId,
      long boardId,
      Auftragsangaben angaben,
      AnlegenderZugang anleger) {
    permissions.require(userId, projectId, Permission.TICKET_CREATE);
    Instant verfall = angaben.verfall().orElseThrow(InvalidPublishOrderTimeException::new);
    OptionalLong neu = store.legeAn(projectId, boardId, angaben, verfall, anleger, clock.instant());
    if (neu.isPresent()) {
      return neu.getAsLong();
    }
    PublishOrder vorhanden =
        store.finde(boardId, angaben.runId()).orElseThrow(PublishOrderConflictException::new);
    if (!vorhanden.angaben().equals(angaben)) {
      throw new PublishOrderConflictException();
    }
    return vorhanden.id();
  }

  /**
   * Der Eintrag des Laufs am Board des Zugangs.
   *
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn der Inhaber des
   *     Zugangs kein Mitglied ist (404)
   * @throws PublishOrderNotFoundException wenn das Board keinen Eintrag mit dieser Kennung hat
   *     (404)
   */
  @Transactional(readOnly = true)
  public GelesenerAuftrag lesen(long userId, long projectId, long boardId, String runId) {
    permissions.requireMembership(userId, projectId);
    PublishOrder auftrag =
        store.finde(boardId, runId).orElseThrow(PublishOrderNotFoundException::new);
    String requestedOn =
        permissions.istEchterKunde(userId, projectId) ? "" : auftrag.angaben().requestedOn();
    return new GelesenerAuftrag(
        auftrag, requestedOn, store.listeNenntJemanden(projectId), seiteDerListe(projectId));
  }

  /** Adresse der Seite mit der Liste der Freigabeberechtigten (E14). */
  private String seiteDerListe(long projectId) {
    return auth.baseUrl().replaceAll("/+$", "") + "/projects/" + projectId + "/publish-approvers";
  }
}
