package org.mwolff.manban.kanbancompat.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.kanbancompat.application.TokenNotBoundException;
import org.mwolff.manban.kanbancompat.web.KanbanZugangController.Zugangsart;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/** Die Auskunft V1 über die Art des eigenen Zugangs (Issue #2313, Plan #2310). */
class KanbanZugangControllerTest {

  private final KanbanZugangController controller = new KanbanZugangController();

  private static Authentication mit(KanbanPrincipal zugang) {
    var authentication = new UsernamePasswordAuthenticationToken(zugang.userId(), null, List.of());
    authentication.setDetails(zugang);
    return authentication;
  }

  @Test
  void nenntKitFuerEinenZugangDesKits() {
    KanbanPrincipal zugang = new KanbanPrincipal(9L, 4L, 5L, 20L, "Rechner", false, true);

    assertThat(controller.access(mit(zugang)).kind()).isEqualTo(Zugangsart.KIT);
  }

  @Test
  void nenntAppFuerDenZugangDerDesktopApp() {
    KanbanPrincipal zugang = new KanbanPrincipal(1L, 4L, 5L, 20L, "Desktop-App", true);

    assertThat(controller.access(mit(zugang)).kind()).isEqualTo(Zugangsart.APP);
  }

  @Test
  void nenntStandardFuerEinenGebundenenGewoehnlichenZugang() {
    KanbanPrincipal zugang = new KanbanPrincipal(1L, 4L, 5L, 20L, "CI");

    assertThat(controller.access(mit(zugang)).kind()).isEqualTo(Zugangsart.STANDARD);
  }

  @Test
  void nenntStandardFuerEinenUngebundenenZugang() {
    KanbanPrincipal zugang = new KanbanPrincipal(1L, 4L, null, null, "Laptop");

    assertThat(controller.access(mit(zugang)).kind()).isEqualTo(Zugangsart.STANDARD);
  }

  @Test
  void ohneZugangGibtEsKeineAuskunft() {
    assertThatThrownBy(() -> controller.access(null)).isInstanceOf(TokenNotBoundException.class);
  }
}
