package org.mwolff.manban.publishorder.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.jupiter.api.Test;
import org.mwolff.manban.project.application.MitgliedWirdViewerEvent;

/** Wer Viewer wird, fällt von der Liste der Freigabeberechtigten (Issue #2318, Plan #2310 E7). */
class FreigabeViewerListenerTest {

  private final PublishApproverStore store = mock(PublishApproverStore.class);
  private final FreigabeViewerListener listener = new FreigabeViewerListener(store);

  @Test
  void wechselAufViewer_nimmtDiePersonNurInDiesemProjektVonDerListe() {
    // When
    listener.onWirdViewer(new MitgliedWirdViewerEvent(9L, 2L));

    // Then
    verify(store).entferne(9L, 2L);
    verifyNoMoreInteractions(store);
  }
}
