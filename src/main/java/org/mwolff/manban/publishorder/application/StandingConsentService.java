package org.mwolff.manban.publishorder.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.publishorder.application.StandingConsentStore.Tafel;
import org.mwolff.manban.publishorder.application.StandingConsentStore.Zustimmbarkeit;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Endgrund;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die dauerhafte Zustimmung zum Veröffentlichen je Tafel: zustimmen, widerrufen und lesen (Issue
 * #2480, Plan #2477 E3 bis E6, E9, E10, E16; fachlich #2476 Kriterien 1, 4 bis 9). Welche Art
 * Zugang ankommt, prüft {@code web}; hier zählen Person und Tafel.
 *
 * <p><b>Zählen (E3):</b> Eine Zustimmung zählt nur, wenn ihre Zeile offen ist und die Person beim
 * Lesen freigabeberechtigt ist. Beim Zustimmen und Widerrufen ist das unter der Sperre gelesen.
 *
 * <p><b>Zustimmen (E4, E5):</b> Zustimmen kann nur, wer jetzt freigabeberechtigt ist; jeder andere
 * bekommt 403, auch der Plattform-Admin ohne eigene Rolle. Geprüft wird erst unter den Sperren aus
 * {@link StandingConsentStore#sperreZumZustimmen}, damit Zustimmen und Entzug sich nicht überholen.
 * Eine zählende Zustimmung bleibt stehen und wird zurückgegeben; eine nicht mehr zählende endet mit
 * {@code eligibility-lost} und wird ersetzt. Ein gleichzeitiges Zustimmen fängt der Teilindex ab.
 *
 * <p><b>Widerrufen (E6):</b> Widerrufen kann, wer auf der Liste steht, auch die Zustimmung einer
 * anderen Person, dazu Owner und Admin mit eigener Rolle. Ohne offene Zustimmung geschieht nichts.
 *
 * <p><b>Fremdes Board (E10) und archivierte Tafel (E16):</b> Zustimmen und Widerrufen lehnen an
 * einem fremden Board nach der Rechteprüfung mit 409 ab; eine archivierte Tafel ist für beide nicht
 * da (404). Gelesen werden beide, ohne Zustimmung.
 *
 * <p>Ein Nichtmitglied bekommt überall 404, ohne zu erfahren, ob es die Tafel gibt.
 */
@Service
public class StandingConsentService {

  /** Wie oft das Zustimmen einfügt, bevor es aufgibt (E5): einmal und eine Wiederholung. */
  private static final int VERSUCHE = 2;

  private final StandingConsentStore store;
  private final PermissionChecker permissions;
  private final BoardQuelle boardQuelle;
  private final Clock clock;

  public StandingConsentService(
      StandingConsentStore store,
      PermissionChecker permissions,
      BoardQuelle boardQuelle,
      Clock clock) {
    this.store = store;
    this.permissions = permissions;
    this.boardQuelle = boardQuelle;
    this.clock = clock;
  }

  /**
   * Stand und Verlauf der Zustimmung an der Tafel, für jedes Mitglied des Projekts, auch Viewer und
   * Kunde. Der Stand folgt der jüngsten Zeile (E9); an einem fremden Board oder einer archivierten
   * Tafel gibt es keinen.
   *
   * @throws BoardNotFoundException wenn es die Tafel nicht gibt (404)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn die Person kein
   *     Mitglied ist (404)
   */
  @Transactional(readOnly = true)
  public ZustimmungsStand lesen(long userId, long boardId) {
    Tafel tafel = tafel(boardId);
    long projectId = tafel.projectId();
    permissions.requireMembership(userId, projectId);
    boolean available = !tafel.archiviert() && !boardQuelle.istFremd(projectId);
    List<DauerhafteZustimmung> verlauf = store.verlauf(boardId);
    return new ZustimmungsStand(
        available,
        available && store.istFreigabeberechtigt(projectId, userId),
        available && darfWiderrufen(userId, projectId),
        store.listeNenntJemanden(projectId),
        available ? stand(verlauf) : null,
        verlauf);
  }

  /**
   * Stimmt dem Veröffentlichen an der Tafel auf Dauer zu, oder liefert die zählende Zustimmung, die
   * schon steht (E5).
   *
   * @return die offene, zählende Zustimmung der Tafel
   * @throws BoardNotFoundException wenn es die Tafel nicht gibt oder sie archiviert ist (404)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn die Person kein
   *     Mitglied ist (404)
   * @throws StandingConsentNotEligibleException wenn die Person nicht freigabeberechtigt ist (403)
   * @throws org.mwolff.manban.project.application.FremdesBoardException bei fremdem Board (409)
   */
  @Transactional
  public DauerhafteZustimmung zustimmen(long userId, long boardId, Bestaetigung.Weg weg) {
    long projectId = offeneTafel(userId, boardId);
    Zustimmbarkeit pruefung = store.sperreZumZustimmen(projectId, boardId, userId);
    if (pruefung.archiviert()) {
      throw new BoardNotFoundException();
    }
    if (!pruefung.berechtigt()) {
      throw new StandingConsentNotEligibleException();
    }
    boardQuelle.pruefeSchreibbar(projectId);
    // Die Uhr erst nach den Sperren: Das Warten auf sie gehört zur Zeit vor der Zustimmung.
    Instant jetzt = clock.instant();
    Optional<DauerhafteZustimmung> offen = store.sperreOffene(boardId);
    if (offen.isPresent()) {
      if (offen.get().eligible()) {
        return offen.get();
      }
      store.beende(offen.get().id(), jetzt, null, null, Endgrund.ELIGIBILITY_LOST);
    }
    for (int versuch = 0; versuch < VERSUCHE; versuch++) {
      store.fuegeEin(projectId, boardId, userId, jetzt, weg);
      Optional<DauerhafteZustimmung> nachgelesen = store.offene(boardId);
      if (nachgelesen.isPresent()) {
        return nachgelesen.get();
      }
    }
    throw new IllegalStateException(
        "Nach dem Einfügen steht an der Tafel " + boardId + " keine offene Zustimmung.");
  }

  /**
   * Widerruft die offene Zustimmung der Tafel, gleich wer sie gegeben hat. Ohne offene Zustimmung
   * geschieht nichts.
   *
   * @throws BoardNotFoundException wenn es die Tafel nicht gibt oder sie archiviert ist (404)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn die Person kein
   *     Mitglied ist (404)
   * @throws StandingConsentRevokeDeniedException wenn die Person weder auf der Liste steht noch
   *     echter Owner oder Admin ist (403)
   * @throws org.mwolff.manban.project.application.FremdesBoardException bei fremdem Board (409)
   */
  @Transactional
  public void widerrufen(long userId, long boardId, Bestaetigung.Weg weg) {
    long projectId = offeneTafel(userId, boardId);
    if (!darfWiderrufen(userId, projectId)) {
      throw new StandingConsentRevokeDeniedException();
    }
    boardQuelle.pruefeSchreibbar(projectId);
    store
        .sperreOffene(boardId)
        .ifPresent(
            offen -> store.beende(offen.id(), clock.instant(), userId, weg, Endgrund.REVOKED));
  }

  /** Die Tafel, auch eine archivierte; eine unbekannte ist nicht da. */
  private Tafel tafel(long boardId) {
    return store.tafel(boardId).orElseThrow(BoardNotFoundException::new);
  }

  /**
   * Das Projekt der Tafel nach der Mitgliedschaft; eine archivierte Tafel ist zum Zustimmen und
   * Widerrufen nicht da (E16).
   */
  private long offeneTafel(long userId, long boardId) {
    Tafel tafel = tafel(boardId);
    permissions.requireMembership(userId, tafel.projectId());
    if (tafel.archiviert()) {
      throw new BoardNotFoundException();
    }
    return tafel.projectId();
  }

  /** Wer auf der Liste steht, oder echter Owner oder Admin (E6). */
  private boolean darfWiderrufen(long userId, long projectId) {
    return store.stehtAufDerListe(projectId, userId)
        || permissions.istEchterOwnerOderAdmin(userId, projectId);
  }

  /** Der Stand nach der jüngsten Zeile (E9). */
  private static @Nullable DauerhafteZustimmung stand(List<DauerhafteZustimmung> verlauf) {
    if (verlauf.isEmpty()) {
      return null;
    }
    DauerhafteZustimmung juengste = verlauf.getFirst();
    return juengste.giltAlsStand() ? juengste : null;
  }
}
