package org.mwolff.manban.publishorder.application;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;

/**
 * Die dauerhafte Zustimmung einer Tafel, wie die lesende Person sie sieht (Issue #2480, Plan #2477
 * E6, E9, E10, E16; fachlich #2476 Kriterien 7 bis 9).
 *
 * @param available ob an der Tafel zugestimmt und widerrufen werden kann: Sie liegt nicht in einem
 *     fremden System und ist nicht archiviert
 * @param mayConsent ob die lesende Person jetzt zustimmen dürfte; eine zählende Zustimmung bliebe
 *     dabei stehen (E5)
 * @param mayRevoke ob die lesende Person widerrufen dürfte; ohne offene Zustimmung geschähe nichts
 * @param approversDefined ob die Liste der Freigabeberechtigten jemanden nennt
 * @param consent der Stand nach der jüngsten Zeile (E9), {@code null} ohne Zustimmung
 * @param verlauf jede Zustimmung der Tafel, jüngste zuerst
 */
public record ZustimmungsStand(
    boolean available,
    boolean mayConsent,
    boolean mayRevoke,
    boolean approversDefined,
    @Nullable DauerhafteZustimmung consent,
    List<DauerhafteZustimmung> verlauf) {

  public ZustimmungsStand {
    verlauf = List.copyOf(verlauf);
  }
}
