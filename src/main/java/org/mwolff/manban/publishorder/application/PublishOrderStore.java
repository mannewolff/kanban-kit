package org.mwolff.manban.publishorder.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Port der Veröffentlichungsaufträge (Issue #2319, Plan #2310 E8, E9; Issue #2320, E11, E14). Die
 * Transaktion stellt der Dienst.
 */
public interface PublishOrderStore {

  /**
   * Legt den Auftrag im Zustand {@code open} an. Steht am Board schon ein Eintrag mit derselben
   * Kennung des Laufs, auch aus einem gleichzeitigen Anlegen, bleibt er unverändert, und das
   * Ergebnis ist leer; die Eindeutigkeit hält die Datenbank.
   *
   * @return die Kennung des neuen Eintrags, leer wenn es den Lauf am Board schon gab
   */
  OptionalLong legeAn(
      long projectId,
      long boardId,
      Auftragsangaben angaben,
      Instant verfall,
      AnlegenderZugang anleger,
      Instant zeitpunkt);

  /**
   * Der Eintrag des Laufs am Board, mit der Bestätigung und ihrer Berechtigung im Augenblick des
   * Lesens (E8): Person auf der Liste, echtes Mitglied ohne Rolle Viewer, Konto nicht gesperrt.
   */
  Optional<PublishOrder> finde(long boardId, String runId);

  /** Ob die Liste der Freigabeberechtigten des Projekts jemanden nennt (E8). */
  boolean listeNenntJemanden(long projectId);

  /**
   * Der Eintrag mit dieser Kennung am Board, die Zeile gesperrt bis zum Ende der Transaktion (E11),
   * damit sich Meldung und Klick nicht überschreiben.
   */
  Optional<PublishOrder> sperre(long boardId, long id);

  /**
   * Schreibt Zustand, Grund und Satz einer Meldung (V5).
   *
   * @param bestaetigungLoeschen ob die Bestätigung vom Eintrag genommen wird
   */
  void melde(
      long id,
      Auftragszustand zustand,
      @Nullable Meldegrund grund,
      @Nullable String satz,
      boolean bestaetigungLoeschen);

  /**
   * Die jüngsten Einträge des Boards, jüngster zuerst; {@code kunde} sagt, ob {@code userId} echter
   * Kunde des Projekts ist (E12).
   */
  List<ListenEintrag> juengsteDesBoards(long userId, long boardId, int anzahl);

  /**
   * Die jüngsten Einträge aus allen Projekten, in denen {@code userId} eine Mitgliedschaft hat,
   * jüngster zuerst.
   */
  List<ListenEintrag> juengsteDerPerson(long userId, int anzahl);
}
