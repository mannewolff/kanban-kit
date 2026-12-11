package org.mwolff.manban.publishorder.domain;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Was das Kit an einen Veröffentlichungsauftrag meldet (Issue #2320, Vertrag V5; Plan #2310 E11;
 * fachlich #2306 Kriterien 10 und 11): Zustand, Grund und Satz.
 *
 * <p>Die Regeln aus E11: {@code open} mit Grund nimmt die Bestätigung und setzt „offen“; {@code
 * open} ohne Grund ändert nur Grund und Satz, ein bestätigter Eintrag bleibt bestätigt; {@code
 * started}, {@code rejected} und {@code expired} sind endgültig und behalten die Bestätigung.
 * „Bestätigt“ setzt allein das Board beim Klick.
 *
 * @param zustand der gemeldete Zustand; nie {@link Auftragszustand#CONFIRMED}
 * @param grund der Grund; {@code null}, wenn das Kit keinen nennt
 * @param satz der Satz als reiner Text; {@code null}, wenn das Kit keinen nennt
 */
public record Meldung(Auftragszustand zustand, @Nullable Meldegrund grund, @Nullable String satz) {

  public Meldung {
    if (zustand == Auftragszustand.CONFIRMED) {
      throw new IllegalArgumentException("Bestätigt setzt nur das Board beim Klick.");
    }
  }

  /** Ob die Meldung die vorhandene Bestätigung vom Eintrag nimmt. */
  public boolean nimmtBestaetigung() {
    return zustand == Auftragszustand.OPEN && grund != null;
  }

  /** Der Zustand des Eintrags nach dieser Meldung, wenn er vorher {@code vorher} war. */
  public Auftragszustand zustandNach(Auftragszustand vorher) {
    return zustand == Auftragszustand.OPEN && grund == null ? vorher : zustand;
  }

  /**
   * Ob die Meldung den Stand des Eintrags wortgleich wiederholt — Zustand, Grund und Satz. Eine
   * solche Meldung an einem beendeten Eintrag wird angenommen und ändert nichts (E10).
   */
  public boolean wiederholt(PublishOrder auftrag) {
    return auftrag.zustand() == zustand
        && auftrag.grund() == grund
        && Objects.equals(auftrag.satz(), satz);
  }
}
