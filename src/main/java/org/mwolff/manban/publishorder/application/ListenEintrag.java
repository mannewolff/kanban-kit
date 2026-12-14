package org.mwolff.manban.publishorder.application;

import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Ein Veröffentlichungsauftrag in der Liste je Board oder auf dem Handy (Issue #2320, Plan #2310
 * E12, E14), mit dem Ort, an dem er steht.
 *
 * @param auftrag der Eintrag
 * @param projectName Name des Projekts
 * @param boardName Name des Boards
 * @param kunde ob der Lesende echter Kunde des Projekts ist; dann fehlt der Rechner (E12)
 */
public record ListenEintrag(
    PublishOrder auftrag, String projectName, String boardName, boolean kunde) {

  /** Der Rechner des Auftrags; {@code null} für einen echten Kunden des Projekts (E12). */
  public @Nullable String rechner() {
    return kunde ? null : auftrag.angaben().requestedOn();
  }
}
