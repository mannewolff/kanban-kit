package org.mwolff.manban.publishorder.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Ein Veröffentlichungsauftrag (Issue #2319, Plan #2310 E9; fachlich #2306 Kriterien 7 bis 10): die
 * unveränderlichen Angaben aus V2, wer ihn angelegt hat, sein Zustand und die Bestätigung.
 *
 * @param id Kennung des Eintrags
 * @param projectId Projekt des Boards
 * @param boardId Board, an dem der Eintrag steht
 * @param angaben die Angaben aus V2, wörtlich
 * @param anleger Art und Name des anlegenden Zugangs
 * @param zustand Zustand des Eintrags
 * @param bestaetigung die Bestätigung; {@code null}, solange keine steht
 * @param grund der zuletzt gemeldete Grund (V5, Issue #2320); {@code null} ohne Grund
 * @param satz der zuletzt gemeldete Satz als reiner Text (V5); {@code null} ohne Satz
 */
public record PublishOrder(
    long id,
    long projectId,
    long boardId,
    Auftragsangaben angaben,
    AnlegenderZugang anleger,
    Auftragszustand zustand,
    @Nullable Bestaetigung bestaetigung,
    @Nullable Meldegrund grund,
    @Nullable String satz) {

  /**
   * Ob der Verfallszeitpunkt zu {@code jetzt} erreicht ist, gleich was das Kit gemeldet hat (Issue
   * #2321, Plan #2310 E10; fachlich #2306 Kriterium 11). Ein nicht lesbarer Zeitpunkt gilt als
   * erreicht.
   */
  public boolean verfallszeitpunktVorbei(Instant jetzt) {
    return angaben.verfall().filter(jetzt::isBefore).isEmpty();
  }

  /** Ob eine Bestätigung steht, die jetzt zählt; jede andere ersetzt der nächste Klick (E10). */
  public boolean zaehlendBestaetigt() {
    return bestaetigung != null && bestaetigung.eligible();
  }
}
