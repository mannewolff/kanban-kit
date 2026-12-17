package org.mwolff.manban.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.ColorScheme;
import org.mwolff.manban.auth.domain.PlatformRole;

/** Verhaltenstests der modulfremden Benutzer-Ports (Issue #460). */
class UserDirectoryServiceTest {

  private AppUserRepository users;
  private UserDirectoryService service;

  private static AppUser user() {
    return new AppUser(7L, "ada@x.de", "Ada", true, PlatformRole.USER);
  }

  @BeforeEach
  void setUp() {
    users = mock(AppUserRepository.class);
    service = new UserDirectoryService(users);
  }

  @Test
  void findByEmail_mapsAggregateToSummary() {
    // Given
    when(users.findByEmail("ada@x.de")).thenReturn(Optional.of(user()));

    // When
    Optional<UserSummary> found = service.findByEmail("ada@x.de");

    // Then
    assertThat(found).contains(new UserSummary(7L, "ada@x.de", "Ada", true));
  }

  @Test
  void findByEmail_isEmpty_whenUnknown() {
    // Given
    when(users.findByEmail("nobody@x.de")).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.findByEmail("nobody@x.de")).isEmpty();
  }

  @Test
  void findById_mapsAggregateToSummary() {
    // Given
    when(users.findById(7L)).thenReturn(Optional.of(user()));

    // When
    Optional<UserSummary> found = service.findById(7L);

    // Then
    assertThat(found).contains(new UserSummary(7L, "ada@x.de", "Ada", true));
  }

  @Test
  void findById_isEmpty_whenUnknown() {
    // Given
    when(users.findById(7L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.findById(7L)).isEmpty();
  }

  @Test
  void findById_reportsPendingUserAsNotApproved() {
    // Given: kanonischer Konstruktor mit approvedAt=null — noch nicht freigegeben.
    when(users.findById(7L))
        .thenReturn(
            Optional.of(new AppUser(7L, "ada@x.de", "Ada", true, PlatformRole.USER, null, null)));

    // When / Then
    assertThat(service.findById(7L)).map(UserSummary::approved).contains(false);
  }

  @Test
  void findById_reportsApprovalTimestampAsApproved() {
    // Given
    when(users.findById(7L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    7L,
                    "ada@x.de",
                    "Ada",
                    true,
                    PlatformRole.USER,
                    Instant.parse("2026-01-02T03:04:05Z"),
                    1L)));

    // When / Then
    assertThat(service.findById(7L)).map(UserSummary::approved).contains(true);
  }

  @Test
  void findById_reportsPendingPlatformAdminAsApproved() {
    // Ein Plattform-Admin braucht keine Fremdfreigabe (Issue #556). Modulfremde Aufrufer fragen
    // ueber diesen Port "darf mitwirken?" — die Rolle selbst bleibt im auth-Modul.
    when(users.findById(7L))
        .thenReturn(
            Optional.of(
                new AppUser(7L, "root@x.de", "Root", true, PlatformRole.ADMIN, null, null)));

    // When / Then
    assertThat(service.findById(7L)).map(UserSummary::approved).contains(true);
  }

  @Test
  void findByEmail_reportsPendingPlatformAdminAsApproved() {
    // Given
    when(users.findByEmail("root@x.de"))
        .thenReturn(
            Optional.of(
                new AppUser(7L, "root@x.de", "Root", true, PlatformRole.ADMIN, null, null)));

    // When / Then
    assertThat(service.findByEmail("root@x.de")).map(UserSummary::approved).contains(true);
  }

  @Test
  void updateDisplayName_trimsAndPersists() {
    // Given
    when(users.findById(7L)).thenReturn(Optional.of(user()));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
    service.updateDisplayName(7L, "  Neuer Name  ");

    // Then
    verify(users).save(saved.capture());
    assertThat(saved.getValue().displayName()).isEqualTo("Neuer Name");
  }

  @Test
  void updateDisplayName_returnsUpdatedSummary() {
    // Given
    when(users.findById(7L)).thenReturn(Optional.of(user()));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    Optional<UserSummary> updated = service.updateDisplayName(7L, "  Neuer Name  ");

    // Then
    assertThat(updated).contains(new UserSummary(7L, "ada@x.de", "Neuer Name", true));
  }

  @Test
  void updateDisplayName_returnsEmpty_whenUnknown() {
    // Given: der Port meldet den unbekannten Benutzer als leeres Optional — der Aufrufer setzt
    // daraus sein eigenes 404-Vokabular (Issue #472), ohne eine auth-Exception zu kennen.
    when(users.findById(7L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.updateDisplayName(7L, "X")).isEmpty();
    verify(users, never()).save(any(AppUser.class));
  }

  @Test
  void updateDisplayName_doesNotCheckPermissions() {
    // Der Port ist bewusst rechteprüfungsfrei (Issue #460): Er kennt keinen Aufrufer und hat
    // ausser dem Benutzer-Port keine Kollaborateure — die Autorisierung bleibt beim Aufrufer.
    // Ein Regressionsschutz gegen eine nachtraeglich eingebaute Admin-Pruefung: derselbe Aufruf
    // gelingt ohne jeden Akteur-Kontext.
    when(users.findById(7L)).thenReturn(Optional.of(user()));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    assertThat(service.updateDisplayName(7L, "Neuer Name"))
        .map(UserSummary::displayName)
        .contains("Neuer Name");
  }

  // --- istAktiv (Issue #1998, Plan #1989 E12) ----------------------------------------------

  @Test
  void istAktiv_wahrBeiFreigegebenemUndNichtGesperrtemKonto() {
    when(users.findById(7L)).thenReturn(Optional.of(user()));

    assertThat(service.istAktiv(7L)).isTrue();
  }

  @Test
  void istAktiv_falschBeiGesperrtemKonto() {
    when(users.findById(7L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    7L,
                    "ada@x.de",
                    "Ada",
                    true,
                    PlatformRole.USER,
                    Instant.parse("2026-01-01T00:00:00Z"),
                    1L,
                    Instant.parse("2026-02-01T00:00:00Z"))));

    assertThat(service.istAktiv(7L)).isFalse();
  }

  @Test
  void istAktiv_falschBeiNichtFreigegebenemKonto() {
    when(users.findById(7L))
        .thenReturn(
            Optional.of(new AppUser(7L, "ada@x.de", "Ada", true, PlatformRole.USER, null, null)));

    assertThat(service.istAktiv(7L)).isFalse();
  }

  @Test
  void istAktiv_wahrFuerPlattformAdminOhneFreigabeZeitstempel() {
    // Wie UserSummary.approved: Ein Plattform-Admin gilt als freigegeben (Issue #556).
    when(users.findById(7L))
        .thenReturn(
            Optional.of(new AppUser(7L, "ada@x.de", "Ada", true, PlatformRole.ADMIN, null, null)));

    assertThat(service.istAktiv(7L)).isTrue();
  }

  @Test
  void istAktiv_falschBeiUnbekanntemKonto() {
    when(users.findById(7L)).thenReturn(Optional.empty());

    assertThat(service.istAktiv(7L)).isFalse();
  }

  // ---------------------------------------------------------------- Kit-Konto (Issue #2312, E5)

  private static AppUser kitKonto() {
    return new AppUser(
        9L,
        "kit-abc@kit.invalid",
        "Kit",
        false,
        PlatformRole.USER,
        Instant.EPOCH,
        null,
        null,
        ColorScheme.SYSTEM,
        true);
  }

  @Test
  void findByEmail_isEmpty_forSystemAccount() {
    // Given
    when(users.findByEmail("kit-abc@kit.invalid")).thenReturn(Optional.of(kitKonto()));

    // When / Then
    assertThat(service.findByEmail("kit-abc@kit.invalid")).isEmpty();
  }

  @Test
  void findById_findsSystemAccount() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(kitKonto()));

    // When / Then
    assertThat(service.findById(9L))
        .contains(new UserSummary(9L, "kit-abc@kit.invalid", "Kit", true));
  }

  @Test
  void istSystemkonto_isTrue_onlyForSystemAccount() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(kitKonto()));
    when(users.findById(7L)).thenReturn(Optional.of(user()));
    when(users.findById(8L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.istSystemkonto(9L)).isTrue();
    assertThat(service.istSystemkonto(7L)).isFalse();
    assertThat(service.istSystemkonto(8L)).isFalse();
  }

  @Test
  void systemkontoId_liefertDieIdDesKitKontos() {
    // Given (Issue #2468)
    when(users.findSystemAccount()).thenReturn(Optional.of(kitKonto()));

    // When / Then
    assertThat(service.systemkontoId()).contains(9L);
  }

  @Test
  void systemkontoId_istLeer_ohneKitKonto() {
    // Given
    when(users.findSystemAccount()).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.systemkontoId()).isEmpty();
  }

  @Test
  void updateDisplayName_leavesSystemAccountUntouched() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(kitKonto()));

    // When / Then
    assertThat(service.updateDisplayName(9L, "Mensch")).isEmpty();
    verify(users, never()).save(any());
  }
}
