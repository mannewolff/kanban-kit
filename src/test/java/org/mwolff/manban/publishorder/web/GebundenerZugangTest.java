package org.mwolff.manban.publishorder.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.publishorder.application.PublishOrderConfirmDeniedException;
import org.mwolff.manban.publishorder.application.TokenNotBoundForPublishOrderException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/** Die Helfer für den gebundenen Zugang (Issue #2482, Plan #2477 E15). */
class GebundenerZugangTest {

  private static final long USER = 7L;
  private static final long PROJECT = 3L;
  private static final long BOARD = 5L;

  private static Authentication mit(Object details) {
    var authentication = new UsernamePasswordAuthenticationToken(USER, null, List.of());
    authentication.setDetails(details);
    return authentication;
  }

  private static KanbanPrincipal gebunden(boolean app) {
    return new KanbanPrincipal(USER, 11L, PROJECT, BOARD, "Rechner", app);
  }

  @Test
  void principalLiefertDenZugangAusDenDetails() {
    KanbanPrincipal zugang = gebunden(false);

    assertThat(GebundenerZugang.principal(mit(zugang))).isSameAs(zugang);
  }

  @Test
  void principalWeistFehlendeAnmeldungAb() {
    assertThatThrownBy(() -> GebundenerZugang.principal(null))
        .isInstanceOf(TokenNotBoundForPublishOrderException.class);
  }

  @Test
  void principalWeistAnmeldungOhneZugangAb() {
    assertThatThrownBy(() -> GebundenerZugang.principal(mit("kein Zugang")))
        .isInstanceOf(TokenNotBoundForPublishOrderException.class);
  }

  @Test
  void projektIdLiefertDasGebundeneProjekt() {
    assertThat(GebundenerZugang.projektId(gebunden(false))).isEqualTo(PROJECT);
  }

  @Test
  void projektIdWeistFehlendeBindungAb() {
    KanbanPrincipal zugang = new KanbanPrincipal(USER, 11L, null, null, "Laptop");

    assertThatThrownBy(() -> GebundenerZugang.projektId(zugang))
        .isInstanceOf(TokenNotBoundForPublishOrderException.class);
  }

  @Test
  void boardIdLiefertDasGebundeneBoard() {
    assertThat(GebundenerZugang.boardId(gebunden(false))).isEqualTo(BOARD);
  }

  @Test
  void boardIdWeistFehlendeBindungAb() {
    KanbanPrincipal zugang = new KanbanPrincipal(USER, 11L, PROJECT, null, "Laptop");

    assertThatThrownBy(() -> GebundenerZugang.boardId(zugang))
        .isInstanceOf(TokenNotBoundForPublishOrderException.class);
  }

  @Test
  void appZugangLiefertDenZugangDerDesktopApp() {
    KanbanPrincipal zugang = gebunden(true);

    assertThat(GebundenerZugang.appZugang(mit(zugang), PublishOrderConfirmDeniedException::new))
        .isSameAs(zugang);
  }

  @Test
  void appZugangWirftBeiAndererZugangsartDieUebergebeneAusnahme() {
    Authentication anmeldung = mit(gebunden(false));

    assertThatThrownBy(
            () -> GebundenerZugang.appZugang(anmeldung, PublishOrderConfirmDeniedException::new))
        .isInstanceOf(PublishOrderConfirmDeniedException.class);
  }

  @Test
  void appZugangWeistFehlendeAnmeldungAbOhneDieUebergebeneAusnahme() {
    assertThatThrownBy(
            () -> GebundenerZugang.appZugang(null, PublishOrderConfirmDeniedException::new))
        .isInstanceOf(TokenNotBoundForPublishOrderException.class);
  }
}
