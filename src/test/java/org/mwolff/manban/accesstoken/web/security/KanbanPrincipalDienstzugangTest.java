package org.mwolff.manban.accesstoken.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.project.application.ProjektDienstzugang.Dienstzugang;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Der Port nennt Konto und gebundenes Projekt nur für eine Anfrage mit einem Zugang des Kits (Issue
 * #2314, Plan #2310 E2).
 */
class KanbanPrincipalDienstzugangTest {

  private final KanbanPrincipalDienstzugang port = new KanbanPrincipalDienstzugang();

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  private static void angemeldet(Object details) {
    var authentication =
        new UsernamePasswordAuthenticationToken(
            42L, null, List.of(new SimpleGrantedAuthority(PatAuthenticationFilter.AUTHORITY)));
    authentication.setDetails(details);
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }

  @Test
  void nenntKontoUndProjektEinesZugangsDesKits() {
    // Given
    angemeldet(new KanbanPrincipal(42L, 3L, 7L, 11L, "Rechner im Keller", false, true));

    // When / Then
    assertThat(port.aktuell()).contains(new Dienstzugang(42L, 7L));
  }

  @Test
  void istFuerEinenGewoehnlichenZugangLeer() {
    // Given
    angemeldet(new KanbanPrincipal(42L, 3L, 7L, 11L, "CI", false, false));

    // When / Then
    assertThat(port.aktuell()).isEmpty();
  }

  @Test
  void istFuerDenZugangDerAppLeer() {
    // Given
    angemeldet(new KanbanPrincipal(42L, 3L, 7L, 11L, "App", true, false));

    // When / Then
    assertThat(port.aktuell()).isEmpty();
  }

  @Test
  void istOhneBindungLeer() {
    // Given: ein Zugang des Kits ist immer gebunden; ohne Projekt gilt er nirgends.
    angemeldet(new KanbanPrincipal(42L, 3L, null, null, "Kit", false, true));

    // When / Then
    assertThat(port.aktuell()).isEmpty();
  }

  @Test
  void istOhneAuthentifizierungLeer() {
    assertThat(port.aktuell()).isEmpty();
  }

  @Test
  void istBeiAnderenDetailsLeer() {
    // Given: eine Anmeldung im Browser trägt keinen KanbanPrincipal.
    angemeldet("Sitzung");

    // When / Then
    assertThat(port.aktuell()).isEmpty();
  }
}
