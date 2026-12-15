package org.mwolff.manban.card.application;

import java.util.ArrayList;
import java.util.List;
import org.mwolff.manban.auth.application.AdminAccessDeniedException;
import org.mwolff.manban.auth.application.PlatformAdminChecker;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.BoardSummary;
import org.mwolff.manban.common.KitNamen;
import org.mwolff.manban.common.KitNamen.Sache;
import org.mwolff.manban.project.application.BoardQuelle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Der feste Satz an Labels, die das claude-workflow-kit, die Laufsteuerung und die Stufenleiste auf
 * jedem Board erwarten, und sein Anlegen auf allen aktiven Boards der Installation (Issue #1485).
 * Beides verlangt einen Plattform-Admin.
 *
 * <p>Das Anlegen ist idempotent: Ein Label, das ein Board schon trägt, bleibt mit Farbe und
 * Zuordnungen unverändert und zählt als übersprungen — auch, wenn ein gleichzeitiger zweiter Aufruf
 * es gerade angelegt hat ({@link LabelRepository#insertIfAbsent}). Nur auf ausdrücklichen Wunsch
 * („Defaultfarben setzen", Issue #2381) bekommen vorhandene Labels des Satzes ihre Standardfarbe.
 *
 * <p>Die Farbe sagt, was ein Label für die Karte bedeutet ({@link Bedeutung}), nicht, woher es
 * kommt. Das claude-workflow-kit übernimmt diese Werte; einen selbsttätigen Abgleich gibt es nicht.
 *
 * <p>Die Namen kommen aus dem Register {@link KitNamen}: Je Sache entsteht genau ein Label, ihr
 * englischer Name — seit Kit 5.0 kennt das Kit nur noch englische Labels (Issue #1636). Die
 * deutschen Namen bleiben im Register, damit der Leitstand sie auf alten Karten weiter als dieselbe
 * Sache erkennt (Issue #1585, Plan #1582 A3, E5, E13).
 */
@Service
public class StandardLabelService {

  private final LabelRepository labels;
  private final BoardService boardService;
  private final PlatformAdminChecker platformAdminChecker;
  private final BoardQuelle boardQuelle;

  /**
   * Die Sachen je Bedeutung, in der Reihenfolge der Anzeige. Eine Sache ohne Eintrag fehlte im
   * Satz; der Test über alle Sachen fängt das.
   */
  private static final List<Zuordnung> ZUORDNUNGEN =
      List.of(
          new Zuordnung(
              Bedeutung.HINWEIS,
              List.of(
                  Sache.LAUF_LAEUFT,
                  Sache.REPARATUR,
                  Sache.REVIEW_BEFUND,
                  Sache.SICHERHEITS_BEFUND,
                  Sache.AUFTRAGSTREUE_BEFUND,
                  Sache.ANBIETER,
                  Sache.REVIEW_OFFEN)),
          new Zuordnung(Bedeutung.FEHLER, List.of(Sache.LAUF_ABGEBROCHEN, Sache.HOTFIX)),
          new Zuordnung(Bedeutung.ERLEDIGT, List.of(Sache.REVIEW_FERTIG, Sache.GEKLAERT)),
          new Zuordnung(
              Bedeutung.WARTET,
              List.of(Sache.KLAEREN, Sache.FREIGABE, Sache.WARTET_EREIGNIS, Sache.LAUF_WARTET)),
          new Zuordnung(
              Bedeutung.FREIGABE,
              List.of(
                  Sache.NIGHT,
                  Sache.NIGHTRUN,
                  Sache.DURCHZIEHEN,
                  Sache.PRUEFEN,
                  Sache.NIGHTPLAN,
                  Sache.NIGHTREVIEW,
                  Sache.NIGHTISSUES)),
          new Zuordnung(
              Bedeutung.EINSTELLUNG,
              List.of(
                  Sache.ZIEL_PLAN,
                  Sache.ZIEL_PAKETE,
                  Sache.ZIEL_UMSETZUNG,
                  Sache.ZIEL_PUSH_VORBEREITET,
                  Sache.PLANREVIEW_1,
                  Sache.PLANREVIEW_2)),
          new Zuordnung(Bedeutung.SPERRE, List.of(Sache.GESCHUETZT, Sache.MANUELL)));

  /** Der Standardsatz in der Reihenfolge, in der die Oberfläche ihn zeigt. */
  private final List<StandardLabel> satz;

  /**
   * Der Konstruktor, den Spring nimmt — mit dem Register der Produktion. Bei zwei Konstruktoren
   * wählte Spring sonst nach Regel statt nach Absicht (Issue #1242).
   */
  @Autowired
  public StandardLabelService(
      LabelRepository labels,
      BoardService boardService,
      PlatformAdminChecker platformAdminChecker,
      BoardQuelle boardQuelle) {
    this(labels, boardService, platformAdminChecker, boardQuelle, KitNamen.STANDARD);
  }

  /**
   * Mit eigenem Register — für Tests, die einen Zusatznamen einbringen (Plan #1582 E13).
   *
   * @param register liefert je Sache ihre Namen; der letzte wird der Eintrag des Satzes
   */
  public StandardLabelService(
      LabelRepository labels,
      BoardService boardService,
      PlatformAdminChecker platformAdminChecker,
      BoardQuelle boardQuelle,
      KitNamen register) {
    this.labels = labels;
    this.boardService = boardService;
    this.platformAdminChecker = platformAdminChecker;
    this.boardQuelle = boardQuelle;
    this.satz = satzAus(register);
  }

  /** Der Standardsatz — nur für Plattform-Admins. */
  public List<StandardLabel> standardsatz(long actorUserId) {
    requireAdmin(actorUserId);
    return satz;
  }

  /**
   * Legt jedes fehlende Label des Standardsatzes auf jedem aktiven Board aller Projekte an. Boards
   * von Projekten mit fremdem Board bleiben unberührt und zählen nicht mit (Issue #2161, Plan #2152
   * A10): Ihre Labels pflegt das fremde System.
   *
   * @param defaultfarben {@code true} gibt auch jedem vorhandenen Label des Satzes seine
   *     Standardfarbe, selbst einem von Hand umgefärbten; Zuordnungen und Zähl-Eigenschaft bleiben
   * @return Zahl der Boards, der neu angelegten, der umgefärbten und der übersprungenen Labels
   */
  @Transactional
  public Ergebnis aufAlleBoardsAnlegen(long actorUserId, boolean defaultfarben) {
    requireAdmin(actorUserId);
    List<BoardSummary> boards =
        boardService.listAllActiveBoards().stream()
            .filter(board -> !boardQuelle.istFremd(boardService.requireProjectId(board.id())))
            .toList();
    int angelegt = 0;
    int umgefaerbt = 0;
    for (BoardSummary board : boards) {
      for (StandardLabel label : satz) {
        if (labels.insertIfAbsent(board.id(), label.name(), label.farbe())) {
          angelegt++;
        } else if (defaultfarben && labels.setzeFarbe(board.id(), label.name(), label.farbe())) {
          umgefaerbt++;
        }
      }
    }
    int uebersprungen = boards.size() * satz.size() - angelegt - umgefaerbt;
    return new Ergebnis(boards.size(), angelegt, umgefaerbt, uebersprungen);
  }

  /**
   * Je Sache genau ein Name: der letzte in Registerreihenfolge, also der englische, weil das
   * Register je Sache „deutsch, dann englisch" führt; eine Sache mit nur einem Namen steht mit
   * diesem da (E5, Issue #1636).
   */
  private static List<StandardLabel> satzAus(KitNamen register) {
    List<StandardLabel> eintraege = new ArrayList<>();
    for (Zuordnung zuordnung : ZUORDNUNGEN) {
      Bedeutung bedeutung = zuordnung.bedeutung();
      for (Sache sache : zuordnung.sachen()) {
        List<String> namen = register.namen(sache);
        String name = namen.get(namen.size() - 1);
        eintraege.add(new StandardLabel(name, bedeutung, bedeutung.farbe()));
      }
    }
    return List.copyOf(eintraege);
  }

  private void requireAdmin(long actorUserId) {
    if (!platformAdminChecker.isPlatformAdmin(actorUserId)) {
      throw new AdminAccessDeniedException();
    }
  }

  /**
   * Was ein Standard-Label für die Karte bedeutet, mit seiner Farbe (Issue #2381). Der Name ist der
   * feste Schlüssel nach außen; die Überschrift dazu übersetzt die Oberfläche.
   *
   * <p>Jede Farbe hält zur Schrift des Labels einen Kontrast von mindestens 4,5:1. Das rechnet ein
   * Test im Frontend nach, weil dort die Schriftfarbe entsteht ({@code
   * frontend/src/test/standardFarben.ts}) — beide Stellen gemeinsam ändern.
   */
  public enum Bedeutung {
    /** So ist die Karte entstanden, oder das passiert gerade. */
    HINWEIS("#1f75cb"),
    /** Fehler oder Störung. */
    FEHLER("#dd2b0e"),
    /** Erledigter Schritt. */
    ERLEDIGT("#108548"),
    /** Wartet auf einen Menschen. */
    WARTET("#ab6100"),
    /** Freigabe für den unbeaufsichtigten Lauf. */
    FREIGABE("#6e49cb"),
    /** Einstellung des Laufs. */
    EINSTELLUNG("#0b7285"),
    /** Der Automat fasst die Karte nicht an. */
    SPERRE("#737278");

    private final String farbwert;

    Bedeutung(String farbwert) {
      this.farbwert = farbwert;
    }

    /** CSS-Farbwert der Standard-Labels dieser Bedeutung. */
    public String farbe() {
      return farbwert;
    }
  }

  /**
   * Ein Label des Standardsatzes.
   *
   * @param gruppe Bedeutung des Labels — für die Anzeige nach Gruppen
   * @param farbe CSS-Farbwert seiner Bedeutung
   */
  public record StandardLabel(String name, Bedeutung gruppe, String farbe) {}

  /** Die Sachen einer Bedeutung. */
  private record Zuordnung(Bedeutung bedeutung, List<Sache> sachen) {}

  /**
   * Ergebnis eines Anlegens.
   *
   * @param boards Zahl der aktiven Boards, auf denen angelegt wurde
   * @param angelegt Zahl der neu angelegten Labels über alle Boards
   * @param umgefaerbt Zahl der vorhandenen Labels, deren Farbe sich geändert hat
   * @param uebersprungen Zahl der vorhandenen Labels, die unverändert blieben
   */
  public record Ergebnis(int boards, int angelegt, int umgefaerbt, int uebersprungen) {}
}
