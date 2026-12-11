package org.mwolff.manban.publishorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.auth.application.AuthProperties;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Dienst des Veröffentlichungsauftrags (Issue #2319, Plan #2310 E8, E9, E10, E12, E14): Anlegen mit
 * wörtlichem Vergleich bei Wiederholung, Lesen mit berechneter Auskunft.
 */
class PublishOrderServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
  private static final long USER = 2L;
  private static final long PROJECT = 1L;
  private static final long BOARD = 5L;
  private static final String RUN = "lauf-1";
  private static final AnlegenderZugang KIT =
      new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner");

  private PublishOrderStore store;
  private PermissionChecker permissions;
  private PublishOrderService service;

  @BeforeEach
  void setUp() {
    store = mock(PublishOrderStore.class);
    permissions = mock(PermissionChecker.class);
    service = dienst("https://board.example.org/");
  }

  private PublishOrderService dienst(String baseUrl) {
    AuthProperties auth = new AuthProperties(baseUrl, null, null, null, null);
    return new PublishOrderService(store, permissions, auth, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static Auftragsangaben angaben(boolean mergeProduction) {
    return new Auftragsangaben(
        RUN,
        "3f2c",
        mergeProduction,
        "rechner",
        "2026-12-11T10:00:00Z",
        "2026-12-11T12:00:00+01:00");
  }

  private static PublishOrder auftrag(Auftragsangaben angaben) {
    return new PublishOrder(42L, PROJECT, BOARD, angaben, KIT, Auftragszustand.OPEN, null);
  }

  // --- Anlegen ---------------------------------------------------------------

  @Test
  void anlegenSpeichertMitVerfallAlsZeitpunkt() {
    when(store.legeAn(
            PROJECT, BOARD, angaben(false), Instant.parse("2026-12-11T11:00:00Z"), KIT, NOW))
        .thenReturn(OptionalLong.of(42L));

    long id = service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT);

    assertThat(id).isEqualTo(42L);
    verify(permissions).require(USER, PROJECT, Permission.TICKET_CREATE);
  }

  @Test
  void gleichesZweitesAnlegenLiefertDenVorhandenenEintrag() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThat(service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT)).isEqualTo(42L);
  }

  @Test
  void abweichendesZweitesAnlegenIstEinKonflikt() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(true), KIT))
        .isInstanceOf(PublishOrderConflictException.class);
  }

  @Test
  void verschwindetDerEintragZwischenAnlegenUndLesenIstEsEinKonflikt() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT))
        .isInstanceOf(PublishOrderConflictException.class);
  }

  @Test
  void einZeitpunktOhneZoneWirdAbgewiesenOhneZuSpeichern() {
    Auftragsangaben ohneZone =
        new Auftragsangaben(RUN, "3f2c", false, "r", "2026-12-11T10:00:00", "2026-12-11T11:00:00Z");

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, ohneZone, KIT))
        .isInstanceOf(InvalidPublishOrderTimeException.class);
    verifyNoInteractions(store);
  }

  @Test
  void ohneRechtWirdNichtGespeichert() {
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .require(USER, PROJECT, Permission.TICKET_CREATE);

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(store, never()).legeAn(anyLong(), anyLong(), any(), any(), any(), any());
  }

  // --- Lesen -----------------------------------------------------------------

  @Test
  void lesenNenntListeUndAdresseDerSeite() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));
    when(store.listeNenntJemanden(PROJECT)).thenReturn(true);

    GelesenerAuftrag gelesen = service.lesen(USER, PROJECT, BOARD, RUN);

    verify(permissions).requireMembership(USER, PROJECT);
    assertThat(gelesen.auftrag().id()).isEqualTo(42L);
    assertThat(gelesen.approversDefined()).isTrue();
    assertThat(gelesen.approversUrl())
        .isEqualTo("https://board.example.org/projects/1/publish-approvers");
    assertThat(gelesen.requestedOn()).isEqualTo("rechner");
  }

  @Test
  void ohneSchraegstrichAmEndeDerBasisStehtGenauEiner() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThat(dienst("http://localhost:8080").lesen(USER, PROJECT, BOARD, RUN).approversUrl())
        .isEqualTo("http://localhost:8080/projects/1/publish-approvers");
  }

  @Test
  void einKundeLiestDenRechnerLeer() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));
    when(permissions.istEchterKunde(USER, PROJECT)).thenReturn(true);

    GelesenerAuftrag gelesen = service.lesen(USER, PROJECT, BOARD, RUN);

    assertThat(gelesen.requestedOn()).isEmpty();
    assertThat(gelesen.approversDefined()).isFalse();
  }

  @Test
  void ohneEintragGibtEs404() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.lesen(USER, PROJECT, BOARD, RUN))
        .isInstanceOf(PublishOrderNotFoundException.class);
  }

  @Test
  void einNichtmitgliedLiestNichts() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.lesen(USER, PROJECT, BOARD, RUN))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(store);
  }
}
