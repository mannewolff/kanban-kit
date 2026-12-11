package org.mwolff.manban.publishorder.application;

import java.time.Clock;
import java.time.Instant;
import java.util.OptionalLong;
import org.mwolff.manban.auth.application.AuthProperties;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldung;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anlegen, Lesen, Melden und Bestätigen eines Veröffentlichungsauftrags (Issues #2319, #2320 und
 * #2321, Plan #2310 E8 bis E12, E14; Verträge V2 bis V5; fachlich #2306 Kriterien 7 bis 12).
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
 *
 * <p><b>Melden (V5):</b> Melden darf, wer anlegen darf. Die Zeile wird gesperrt, damit Meldung und
 * Klick sich nicht überschreiben; die Regeln aus E11 stehen in {@link Meldung}. An einem beendeten
 * Eintrag wird nur die wortgleiche Wiederholung angenommen, ohne Wirkung (E10).
 *
 * <p><b>Bestätigen (V4):</b> Bestätigen darf jedes echte Mitglied des Projekts, auch Viewer und
 * Kunde; ob die Bestätigung zählt, sagt die Liste. Der Plattform-Admin ohne eigene Rolle gehört
 * nicht dazu. Beurteilt wird der Eintrag erst unter der Sperre seiner Zeile.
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

  /**
   * Schreibt die Meldung des Kits an den Eintrag mit dieser Kennung am Board des Zugangs.
   *
   * @throws PublishOrderNotFoundException wenn das Board keinen Eintrag mit dieser Kennung hat
   *     (404)
   * @throws PublishOrderFinishedException wenn der Eintrag beendet ist und die Meldung von seinem
   *     Stand abweicht (409)
   */
  @Transactional
  public void melden(long userId, long projectId, long boardId, long id, Meldung meldung) {
    permissions.require(userId, projectId, Permission.TICKET_CREATE);
    PublishOrder auftrag =
        store.sperre(boardId, id).orElseThrow(PublishOrderNotFoundException::new);
    if (auftrag.zustand().endgueltig()) {
      if (meldung.wiederholt(auftrag)) {
        return;
      }
      throw new PublishOrderFinishedException();
    }
    store.melde(
        id,
        meldung.zustandNach(auftrag.zustand()),
        meldung.grund(),
        meldung.satz(),
        meldung.nimmtBestaetigung());
  }

  /**
   * Bestätigt den Eintrag für die im Browser angemeldete Person. Steht schon eine Bestätigung, die
   * jetzt zählt, geschieht nichts, gleich wer klickt; jede andere wird ersetzt (E10, E11). Grund
   * und Satz der letzten Meldung bleiben stehen, sie gehören dem Kit.
   *
   * @throws PublishOrderNotFoundException wenn es den Eintrag nicht gibt oder die Person kein
   *     echtes Mitglied seines Projekts ist (404, kein Existenz-Leak)
   * @throws PublishOrderNotConfirmableException wenn der Eintrag beendet ist (409)
   * @throws PublishOrderLapsedException wenn der Verfallszeitpunkt vorbei ist (409)
   */
  @Transactional
  public void bestaetigen(long userId, long id) {
    long projectId = store.projekt(id).orElseThrow(PublishOrderNotFoundException::new);
    if (!permissions.isRealProjectMember(userId, projectId)) {
      throw new PublishOrderNotFoundException();
    }
    PublishOrder auftrag =
        store.sperreZumBestaetigen(id).orElseThrow(PublishOrderNotFoundException::new);
    if (auftrag.zustand().endgueltig()) {
      throw new PublishOrderNotConfirmableException();
    }
    // Die Uhr erst nach der Sperre: Das Warten auf sie kann über den Verfall hinausreichen.
    Instant jetzt = clock.instant();
    if (auftrag.verfallszeitpunktVorbei(jetzt)) {
      throw new PublishOrderLapsedException();
    }
    if (auftrag.zaehlendBestaetigt()) {
      return;
    }
    store.bestaetige(id, userId, jetzt, Bestaetigung.Weg.SESSION);
  }

  /** Adresse der Seite mit der Liste der Freigabeberechtigten (E14). */
  private String seiteDerListe(long projectId) {
    return auth.baseUrl().replaceAll("/+$", "") + "/projects/" + projectId + "/publish-approvers";
  }
}
