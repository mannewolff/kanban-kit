package org.mwolff.manban.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mwolff.manban.auth.application.PlatformAdminChecker;
import org.mwolff.manban.project.application.ProjektDienstzugang.Dienstzugang;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;

/** Verhaltenstests der zentralen Rechteprüfung (Mockito an den Ports). */
// PMD.TooManyMethods: Je Fassade der Rechteprüfung kleine Testmethoden für Erfolg, Abweisung und
// Nichtmitglied; mit requireEchterAppInhaber (Issue #2212) überschreitet ihre Zahl die Schwelle.
@SuppressWarnings("PMD.TooManyMethods")
class PermissionCheckerTest {

  private static final Instant FIXED = Instant.parse("2026-01-02T03:04:05Z");

  /** Das technische Konto des Kits in den Fällen des Zugangs des Kits (Issue #2314). */
  private static final long KIT = 99L;

  private ProjectMembershipRepository memberships;
  private RolePermissionRepository rolePermissions;
  private PlatformAdminChecker platformAdminChecker;
  private PermissionChecker checker;
  private Optional<Dienstzugang> dienst;

  private static ProjectMembership membership(long projectId, long userId, ProjectRole role) {
    return new ProjectMembership(1L, projectId, userId, role, FIXED);
  }

  @BeforeEach
  void setUp() {
    memberships = mock(ProjectMembershipRepository.class);
    rolePermissions = mock(RolePermissionRepository.class);
    platformAdminChecker = mock(PlatformAdminChecker.class);
    Clock clock = Clock.fixed(FIXED, ZoneOffset.UTC);
    dienst = Optional.empty();
    checker =
        new PermissionChecker(
            memberships,
            rolePermissions,
            platformAdminChecker,
            mock(ProjectRepository.class),
            clock,
            Optional::empty,
            () -> dienst);
  }

  /** Die laufende Anfrage kommt mit einem Zugang des Kits, gebunden an Projekt 7. */
  private void kitZugangAnProjekt7() {
    dienst = Optional.of(new Dienstzugang(KIT, 7L));
  }

  @Test
  void isPlatformAdmin_returnsTrue_forAdminUser() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);

    // When / Then
    assertThat(checker.isPlatformAdmin(1L)).isTrue();
  }

  @Test
  void isPlatformAdmin_returnsFalse_forUnknownUser() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(false);

    // When / Then
    assertThat(checker.isPlatformAdmin(1L)).isFalse();
  }

  @Test
  void hasPermission_returnsTrue_forPlatformAdmin_withoutMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(1L, 7L, Permission.TICKET_CREATE)).isTrue();
  }

  @Test
  void hasPermission_returnsTrue_whenMemberRoleGrantsPermission() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.MEMBER)));
    when(rolePermissions.isGranted(ProjectRole.MEMBER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(2L, 7L, Permission.TICKET_CREATE)).isTrue();
  }

  @Test
  void hasPermission_returnsFalse_whenMemberRoleLacksPermission() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.VIEWER)));
    when(rolePermissions.isGranted(ProjectRole.VIEWER, Permission.TICKET_CREATE)).thenReturn(false);

    // When / Then
    assertThat(checker.hasPermission(2L, 7L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void hasPermission_returnsFalse_forNonMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(checker.hasPermission(2L, 7L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void isRealProjectMember_returnsTrue_forMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.VIEWER)));

    // When / Then
    assertThat(checker.isRealProjectMember(2L, 7L)).isTrue();
  }

  @Test
  void isRealProjectMember_returnsFalse_forNonMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(checker.isRealProjectMember(2L, 7L)).isFalse();
  }

  @Test
  void isRealProjectMember_returnsFalse_forPlatformAdmin_withoutMembership() {
    // Given — bewusst ohne Super-User-Bypass: isRealProjectMember beantwortet die Frage nach der
    // echten Mitgliedschaft (z. B. „darf diese dritte Person Zuständige einer Karte sein?"), nicht
    // die nach dem Zugriffsrecht des Aufrufers.
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(checker.isRealProjectMember(1L, 7L)).isFalse();
  }

  @Test
  void require_returnsMembership_whenMemberRoleGrantsPermission() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.OWNER)));
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.BOARD_CREATE)).thenReturn(true);

    // When
    ProjectMembership result = checker.require(2L, 7L, Permission.BOARD_CREATE);

    // Then
    assertThat(result.role()).isEqualTo(ProjectRole.OWNER);
  }

  @Test
  void require_returnsRealMembership_forAdminWithMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, ProjectRole.MEMBER)));

    // When
    ProjectMembership result = checker.require(1L, 7L, Permission.BOARD_CREATE);

    // Then
    assertThat(result.role()).isEqualTo(ProjectRole.MEMBER);
  }

  @Test
  void require_syntheticAdminMembership_usesInjectedClock() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When
    ProjectMembership result = checker.require(1L, 7L, Permission.BOARD_CREATE);

    // Then
    assertThat(result.createdAt()).isEqualTo(FIXED);
  }

  @Test
  void require_throwsProjectNotFound_forNonMemberNonAdmin() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.require(2L, 7L, Permission.BOARD_CREATE))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void require_throwsProjectAccessDenied_whenRoleLacksPermission() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.VIEWER)));
    when(rolePermissions.isGranted(ProjectRole.VIEWER, Permission.BOARD_CREATE)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> checker.require(2L, 7L, Permission.BOARD_CREATE))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  @Test
  void requireMembership_returnsMembership_forMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.VIEWER)));

    // When
    ProjectMembership result = checker.requireMembership(2L, 7L);

    // Then
    assertThat(result.role()).isEqualTo(ProjectRole.VIEWER);
  }

  @Test
  void requireMembership_returnsSyntheticOwner_forAdminWithoutMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When
    ProjectMembership result = checker.requireMembership(1L, 7L);

    // Then
    assertThat(result.role()).isEqualTo(ProjectRole.OWNER);
  }

  @Test
  void requireMembership_throwsProjectNotFound_forNonMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.requireMembership(2L, 7L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireOwner_passes_forOwnerMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.OWNER)));

    // When / Then
    assertThatCode(() -> checker.requireOwner(2L, 7L)).doesNotThrowAnyException();
  }

  @Test
  void requireOwner_passes_forPlatformAdmin_withoutMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);

    // When / Then
    assertThatCode(() -> checker.requireOwner(1L, 7L)).doesNotThrowAnyException();
  }

  @Test
  void requireOwner_throwsProjectNotFound_forNonMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.requireOwner(2L, 7L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireOwner_throwsProjectAccessDenied_forNonOwnerMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.ADMIN)));

    // When / Then
    assertThatThrownBy(() -> checker.requireOwner(2L, 7L))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  @Test
  void requireRealRole_passes_forAllowedRole() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.ADMIN)));

    // When / Then
    assertThatCode(() -> checker.requireRealRole(2L, 7L, ProjectRole.OWNER, ProjectRole.ADMIN))
        .doesNotThrowAnyException();
  }

  @Test
  void requireRealRole_throwsProjectNotFound_forNonMember() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.requireRealRole(2L, 7L, ProjectRole.OWNER))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireRealRole_throwsProjectAccessDenied_forDisallowedRole() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 2L))
        .thenReturn(Optional.of(membership(7L, 2L, ProjectRole.MEMBER)));

    // When / Then
    assertThatThrownBy(() -> checker.requireRealRole(2L, 7L, ProjectRole.OWNER, ProjectRole.ADMIN))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  /**
   * Der Kern der Methode (Issue #1077, AK 16): Ein Plattform-Admin passiert jede andere Prüfung
   * dieser Klasse, diese eine nicht. Ohne eigene Mitgliedschaft ist er ein Nichtmitglied und
   * bekommt 404 — {@link PlatformAdminChecker} wird dafür gar nicht erst befragt.
   */
  @Test
  void requireRealRole_throwsProjectNotFound_forPlatformAdminWithoutMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.requireRealRole(1L, 7L, ProjectRole.OWNER, ProjectRole.ADMIN))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireRealRole_passes_forPlatformAdminWithRealOwnerMembership() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, ProjectRole.OWNER)));

    // When / Then
    assertThatCode(() -> checker.requireRealRole(1L, 7L, ProjectRole.OWNER, ProjectRole.ADMIN))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @CsvSource({"OWNER,true", "ADMIN,true", "CUSTOMER,true", "MEMBER,false", "VIEWER,false"})
  void istEchterAppInhaber_folgtDerEchtenRolle(ProjectRole rolle, boolean erwartet) {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, rolle)));

    // When
    boolean inhaber = checker.istEchterAppInhaber(1L, 7L);

    // Then
    assertThat(inhaber).isEqualTo(erwartet);
  }

  @Test
  void istEchterAppInhaber_falsch_fuerPlattformAdminOhneMitgliedschaft() {
    // Given
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When
    boolean inhaber = checker.istEchterAppInhaber(1L, 7L);

    // Then
    assertThat(inhaber).isFalse();
  }

  @ParameterizedTest
  @CsvSource({"OWNER,false", "ADMIN,false", "CUSTOMER,true", "MEMBER,false", "VIEWER,false"})
  void istEchterKunde_folgtDerEchtenRolle(ProjectRole rolle, boolean erwartet) {
    // Given (Issue #2216)
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, rolle)));

    // When / Then
    assertThat(checker.istEchterKunde(1L, 7L)).isEqualTo(erwartet);
  }

  @Test
  void istEchterKunde_falsch_ohneMitgliedschaft() {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(checker.istEchterKunde(1L, 7L)).isFalse();
  }

  @ParameterizedTest
  @CsvSource({"OWNER", "ADMIN", "CUSTOMER"})
  void requireEchterAppInhaber_laesstDieRollenMitAppZugangDurch(ProjectRole rolle) {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, rolle)));

    // When / Then
    assertThatCode(() -> checker.requireEchterAppInhaber(1L, 7L)).doesNotThrowAnyException();
  }

  @ParameterizedTest
  @CsvSource({"MEMBER", "VIEWER"})
  void requireEchterAppInhaber_weistAndereRollenAb(ProjectRole rolle) {
    // Given
    when(memberships.findByProjectIdAndUserId(7L, 1L))
        .thenReturn(Optional.of(membership(7L, 1L, rolle)));

    // When / Then
    assertThatThrownBy(() -> checker.requireEchterAppInhaber(1L, 7L))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  @Test
  void requireEchterAppInhaber_verraetEinemNichtmitgliedNichts() {
    // Given: auch ein Plattform-Admin ohne Mitgliedschaft ist hier ein Nichtmitglied.
    when(platformAdminChecker.isPlatformAdmin(1L)).thenReturn(true);
    when(memberships.findByProjectIdAndUserId(7L, 1L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> checker.requireEchterAppInhaber(1L, 7L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  // --- Zugang des Kits (Issue #2314, Plan #2310 E2, E18) --------------------------------------

  @Test
  void hasPermission_kitZugang_hatImGebundenenProjektDieRechteDesOwners() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(KIT, 7L, Permission.TICKET_CREATE)).isTrue();
  }

  @Test
  void hasPermission_kitZugang_nichtMehrAlsDerOwner() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(false);

    // When / Then
    assertThat(checker.hasPermission(KIT, 7L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void hasPermission_kitZugang_keineRechteInEinemAnderenProjekt() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(KIT, 8L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void hasPermission_kitZugang_giltNichtFuerEinAnderesKonto() {
    // Given: Der Zugang nennt das Kit-Konto, gefragt wird nach einer anderen Person.
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(5L, 7L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void hasPermission_kitKonto_ohneZugangInDerAnfrage_keineRechte() {
    // Given: dasselbe Konto, aber die Anfrage läuft nicht mit einem Zugang des Kits.
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThat(checker.hasPermission(KIT, 7L, Permission.TICKET_CREATE)).isFalse();
  }

  @Test
  void require_kitZugang_liefertEineMitgliedschaftMitDerRolleOwner() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When
    ProjectMembership m = checker.require(KIT, 7L, Permission.TICKET_CREATE);

    // Then
    assertThat(m.role()).isEqualTo(ProjectRole.OWNER);
    assertThat(m.projectId()).isEqualTo(7L);
    assertThat(m.userId()).isEqualTo(KIT);
  }

  @Test
  void require_kitZugang_weistAbWasDerOwnerNichtDarf() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> checker.require(KIT, 7L, Permission.TICKET_CREATE))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  @Test
  void require_kitZugang_verraetEinAnderesProjektNicht() {
    // Given
    kitZugangAnProjekt7();
    when(rolePermissions.isGranted(ProjectRole.OWNER, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    assertThatThrownBy(() -> checker.require(KIT, 8L, Permission.TICKET_CREATE))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireOwner_kitZugang_passiertImGebundenenProjekt() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatCode(() -> checker.requireOwner(KIT, 7L)).doesNotThrowAnyException();
  }

  @Test
  void requireOwner_kitZugang_verraetEinAnderesProjektNicht() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatThrownBy(() -> checker.requireOwner(KIT, 8L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireMembership_kitZugang_liefertEineMitgliedschaftMitDerRolleOwner() {
    // Given
    kitZugangAnProjekt7();

    // When
    ProjectMembership m = checker.requireMembership(KIT, 7L);

    // Then
    assertThat(m.role()).isEqualTo(ProjectRole.OWNER);
    assertThat(m.projectId()).isEqualTo(7L);
    assertThat(m.userId()).isEqualTo(KIT);
    assertThat(m.createdAt()).isEqualTo(FIXED);
  }

  @Test
  void requireMembership_kitZugang_verraetEinAnderesProjektNicht() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatThrownBy(() -> checker.requireMembership(KIT, 8L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void requireNightRunAccess_kitZugang_passiertImGebundenenProjekt() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatCode(() -> checker.requireNightRunAccess(KIT, 7L)).doesNotThrowAnyException();
  }

  @Test
  void requireNightRunAccess_kitZugang_verraetEinAnderesProjektNicht() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatThrownBy(() -> checker.requireNightRunAccess(KIT, 8L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void isRealProjectMember_kitZugang_bleibtFalsch() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThat(checker.isRealProjectMember(KIT, 7L)).isFalse();
  }

  @Test
  void requireRealRole_kitZugang_greiftNicht() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThatThrownBy(() -> checker.requireRealRole(KIT, 7L, ProjectRole.OWNER))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void echteRollen_kitZugang_bleibenFalsch() {
    // Given
    kitZugangAnProjekt7();

    // When / Then
    assertThat(checker.hatEchteRolle(KIT, 7L, ProjectRole.OWNER)).isFalse();
    assertThat(checker.istEchterOwner(KIT, 7L)).isFalse();
    assertThat(checker.istEchterOwnerOderAdmin(KIT, 7L)).isFalse();
    assertThat(checker.istEchterAppInhaber(KIT, 7L)).isFalse();
    assertThat(checker.istEchterKunde(KIT, 7L)).isFalse();
    assertThat(checker.hatNachtlaufZugriff(KIT, 7L)).isFalse();
  }
}
