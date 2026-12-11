package org.mwolff.manban.publishorder.application;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Port der Veröffentlichungsaufträge (Issue #2319, Plan #2310 E8, E9). Die Transaktion stellt der
 * Dienst.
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
}
