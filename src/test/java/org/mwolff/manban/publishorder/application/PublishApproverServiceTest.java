package org.mwolff.manban.publishorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.publishorder.domain.Berechtigbarkeit;
import org.mwolff.manban.publishorder.domain.PublishApprover;

/**
 * Dienst der Liste der Freigabeberechtigten (Issue #2317, Plan #2310 E20): Lesen für Mitglieder,
 * Ändern nur für echten Owner oder Admin, Hinzufügen nur nach gesperrter Prüfung der
 * Mitgliedschaft.
 */
class PublishApproverServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
  private static final long PROJECT = 1L;
  private static final long ACTOR = 2L;
  private static final long TARGET = 3L;

  private PublishApproverStore store;
  private PermissionChecker permissions;
  private PublishApproverService service;

  @BeforeEach
  void setUp() {
    store = mock(PublishApproverStore.class);
    permissions = mock(PermissionChecker.class);
    service = new PublishApproverService(store, permissions, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void dieListeVerlangtDieMitgliedschaft() {
    PublishApprover eintrag = new PublishApprover(TARGET, "Person", NOW);
    when(store.liste(PROJECT)).thenReturn(List.of(eintrag));

    assertThat(service.liste(ACTOR, PROJECT)).containsExactly(eintrag);
    verify(permissions).requireMembership(ACTOR, PROJECT);
  }

  @Test
  void ohneMitgliedschaftWirdNichtGelesen() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(ACTOR, PROJECT);

    assertThatThrownBy(() -> service.liste(ACTOR, PROJECT))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(store);
  }

  @Test
  void einBerechtigbaresMitgliedKommtNachDerSperreAufDieListe() {
    when(store.sperreMitgliedschaft(PROJECT, TARGET)).thenReturn(Berechtigbarkeit.BERECHTIGBAR);

    service.hinzufuegen(ACTOR, PROJECT, TARGET);

    InOrder reihenfolge = inOrder(permissions, store);
    reihenfolge.verify(permissions).requireEchterOwnerOderAdmin(ACTOR, PROJECT);
    reihenfolge.verify(store).sperreMitgliedschaft(PROJECT, TARGET);
    reihenfolge.verify(store).fuegeHinzu(PROJECT, TARGET, NOW);
  }

  @Test
  void einViewerKommtNichtAufDieListe() {
    when(store.sperreMitgliedschaft(PROJECT, TARGET)).thenReturn(Berechtigbarkeit.VIEWER);

    assertThatThrownBy(() -> service.hinzufuegen(ACTOR, PROJECT, TARGET))
        .isInstanceOf(ApproverIsViewerException.class)
        .extracting(e -> ((ApproverIsViewerException) e).schluessel())
        .isEqualTo("publishorder.freigabe.viewer");
    verify(store, never()).fuegeHinzu(anyLong(), anyLong(), any());
  }

  @Test
  void einNichtmitgliedKommtNichtAufDieListe() {
    when(store.sperreMitgliedschaft(PROJECT, TARGET)).thenReturn(Berechtigbarkeit.KEIN_MITGLIED);

    assertThatThrownBy(() -> service.hinzufuegen(ACTOR, PROJECT, TARGET))
        .isInstanceOf(ApproverNotMemberException.class)
        .extracting(e -> ((ApproverNotMemberException) e).schluessel())
        .isEqualTo("publishorder.freigabe.kein-mitglied");
    verify(store, never()).fuegeHinzu(anyLong(), anyLong(), any());
  }

  @Test
  void ohneVerwaltungsrolleWirdNichtsGesperrtUndNichtsHinzugefuegt() {
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(ACTOR, PROJECT);

    assertThatThrownBy(() -> service.hinzufuegen(ACTOR, PROJECT, TARGET))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verifyNoInteractions(store);
  }

  @Test
  void entfernenVerlangtEchtenOwnerOderAdmin() {
    service.entfernen(ACTOR, PROJECT, TARGET);

    InOrder reihenfolge = inOrder(permissions, store);
    reihenfolge.verify(permissions).requireEchterOwnerOderAdmin(ACTOR, PROJECT);
    reihenfolge.verify(store).entferne(PROJECT, TARGET);
  }

  @Test
  void ohneVerwaltungsrolleWirdNichtsEntfernt() {
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(ACTOR, PROJECT);

    assertThatThrownBy(() -> service.entfernen(ACTOR, PROJECT, TARGET))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verifyNoInteractions(store);
  }
}
