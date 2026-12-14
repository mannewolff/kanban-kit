package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.project.application.MitgliedWirdViewerEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Nimmt eine Person von der Liste der Freigabeberechtigten, sobald sie im Projekt Viewer wird
 * (Issue #2318, Plan #2310 E7; fachlich #2306 Kriterium 4). Den Austritt aus dem Projekt deckt der
 * Fremdschlüssel der Liste auf die Mitgliedschaft mit {@code ON DELETE CASCADE} (V84).
 *
 * <p>Bewusst ein synchroner {@link EventListener}: Er läuft in der Transaktion des Rollenwechsels,
 * das Löschen committet mit ihr oder gar nicht. Wer danach wieder Mitglied wird, steht darum nicht
 * von selbst wieder auf der Liste.
 */
@Component
class FreigabeViewerListener {

  private final PublishApproverStore store;

  FreigabeViewerListener(PublishApproverStore store) {
    this.store = store;
  }

  @EventListener
  void onWirdViewer(MitgliedWirdViewerEvent event) {
    store.entferne(event.projectId(), event.userId());
  }
}
