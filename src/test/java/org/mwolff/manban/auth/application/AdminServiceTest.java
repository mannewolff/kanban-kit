package org.mwolff.manban.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.ColorScheme;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.springframework.context.ApplicationEventPublisher;

/** Verhaltenstests der Plattform-Administration (Mockito am AppUserRepository-Port). */
@SuppressWarnings("PMD.TooManyMethods")
class AdminServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-13T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private AppUserRepository users;
  private PlatformAdminChecker platformAdminChecker;
  private ApplicationEventPublisher events;
  private AdminService service;

  private static AppUser user(long id, PlatformRole role) {
    return new AppUser(id, "u" + id + "@x.de", "U" + id, true, role);
  }

  /** Noch nicht freigegebener Benutzer (kanonischer Konstruktor, {@code approvedAt=null}). */
  private static AppUser pendingUser(long id) {
    return pendingUser(id, PlatformRole.USER);
  }

  /** Noch nicht freigegebener Benutzer mit frei wählbarer Plattform-Rolle. */
  private static AppUser pendingUser(long id, PlatformRole role) {
    return new AppUser(id, "u" + id + "@x.de", "U" + id, true, role, null, null);
  }

  @BeforeEach
  void setUp() {
    users = mock(AppUserRepository.class);
    platformAdminChecker = new PlatformAdminChecker(users);
    events = mock(ApplicationEventPublisher.class);
    service = new AdminService(users, CLOCK, platformAdminChecker, events);
  }

  @Test
  void isPlatformAdmin_returnsTrue_whenUserHasAdminRole() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));

    // When / Then
    assertThat(service.isPlatformAdmin(1L)).isTrue();
  }

  @Test
  void isPlatformAdmin_returnsFalse_whenUserIsPlainUser() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.USER)));

    // When / Then
    assertThat(service.isPlatformAdmin(1L)).isFalse();
  }

  @Test
  void isPlatformAdmin_returnsFalse_whenUserUnknown() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.isPlatformAdmin(1L)).isFalse();
  }

  @Test
  void listUsers_returnsAllUsers_whenActorIsAdmin() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findAll())
        .thenReturn(List.of(user(1, PlatformRole.ADMIN), user(2, PlatformRole.USER)));

    // When
    List<AdminService.UserView> result = service.listUsers(1L);

    // Then
    assertThat(result).hasSize(2);
  }

  @Test
  void listUsers_mapsUserFieldsIntoView() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findAll()).thenReturn(List.of(user(2, PlatformRole.USER)));

    // When
    List<AdminService.UserView> result = service.listUsers(1L);

    // Then
    assertThat(result)
        .singleElement()
        .extracting(AdminService.UserView::email)
        .isEqualTo("u2@x.de");
  }

  @Test
  void listUsers_throwsAdminAccessDenied_whenActorIsNotAdmin() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    // When / Then
    assertThatThrownBy(() -> service.listUsers(9L)).isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void listUsers_mapsApprovalTimestampIntoView() {
    // Given: freigegebener Nutzer (Bequem-Konstruktor => approvedAt gesetzt).
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findAll()).thenReturn(List.of(user(2, PlatformRole.USER)));

    // When
    List<AdminService.UserView> result = service.listUsers(1L);

    // Then
    assertThat(result).singleElement().extracting(AdminService.UserView::approvedAt).isNotNull();
  }

  @Test
  void approve_setsApprovedAtAndBy_whenTargetPending() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(pendingUser(2)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    AdminService.UserView view = service.approve(1L, 2L);

    // Then
    verify(users).save(captor.capture());
    assertThat(captor.getValue().approvedAt()).isEqualTo(NOW);
    assertThat(captor.getValue().approvedBy()).isEqualTo(1L);
    assertThat(view.approvedAt()).isEqualTo(NOW);
  }

  @Test
  void approve_isIdempotent_whenTargetAlreadyApproved() {
    // Given: Ziel ist bereits freigegeben (Bequem-Konstruktor).
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));

    // When
    AdminService.UserView view = service.approve(1L, 2L);

    // Then: kein erneutes Speichern, Freigabe unverändert.
    verify(users, never()).save(any(AppUser.class));
    assertThat(view.approvedAt()).isNotNull();
  }

  @Test
  void approve_throwsAdminAccessDenied_whenActorIsNotAdmin() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    // When / Then
    assertThatThrownBy(() -> service.approve(9L, 2L))
        .isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void approve_throwsUserNotFound_whenTargetUnknown() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.approve(1L, 2L)).isInstanceOf(UserNotFoundException.class);
  }

  @Test
  void changePlatformRole_promotesUser_whenActorIsAdmin() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.ADMIN);

    // Then
    assertThat(view.platformRole()).isEqualTo(PlatformRole.ADMIN);
  }

  @Test
  void changePlatformRole_demotesAdmin_whenAnotherAdminRemains() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then
    verify(users).save(captor.capture());
    assertThat(captor.getValue().platformRole()).isEqualTo(PlatformRole.USER);
  }

  @Test
  void changePlatformRole_throwsAdminAccessDenied_whenActorIsNotAdmin() {
    // Given
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    // When / Then
    assertThatThrownBy(() -> service.changePlatformRole(9L, 2L, PlatformRole.ADMIN))
        .isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void changePlatformRole_throwsUserNotFound_whenTargetUnknown() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.changePlatformRole(1L, 2L, PlatformRole.ADMIN))
        .isInstanceOf(UserNotFoundException.class);
  }

  @Test
  void changePlatformRole_keepsAdmin_whenNewRoleAlsoAdmin() {
    // Given: Ziel ist der EINZIGE Admin, die neue Rolle ist aber ebenfalls ADMIN -> der
    // Aussperr-Schutz darf nicht greifen, denn die Admin-Menge schrumpft nicht.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.ADMIN);

    // Then
    assertThat(view.platformRole()).isEqualTo(PlatformRole.ADMIN);
  }

  @Test
  void changePlatformRole_demotesAdmin_whenAnotherAdminAmongNonAdmins() {
    // Given: mehrere Admins -> Degradierung erlaubt. Die gesperrte Menge enthält genau die Admins;
    // Nicht-Admins tauchen darin gar nicht erst auf (die Auswahl trifft die Datenbank).
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then
    assertThat(view.platformRole()).isEqualTo(PlatformRole.USER);
  }

  @Test
  void changePlatformRole_throwsLastAdmin_whenDemotingSoleAdmin() {
    // Given: die gesperrte Admin-Menge besteht nur aus dem Ziel selbst.
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(2L));

    // When / Then
    assertThatThrownBy(() -> service.changePlatformRole(2L, 2L, PlatformRole.USER))
        .isInstanceOf(LastAdminException.class);
  }

  @Test
  void changePlatformRole_throwsLastAdmin_whenOnlyDisabledAdminsRemainBesideTheTarget() {
    // Given: neben dem Ziel trägt zwar noch ein weiterer Benutzer die Admin-Rolle, dieser ist aber
    // gesperrt. Ein gesperrter Admin hält die Instanz nicht handlungsfähig und gehört deshalb nicht
    // in die Menge — im Dienst bildet sich das darin ab, dass die gesperrte Menge nur das Ziel
    // enthält (die Auswahl trifft die Datenbank).
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(2L));

    // When / Then
    assertThatThrownBy(() -> service.changePlatformRole(2L, 2L, PlatformRole.USER))
        .isInstanceOf(LastAdminException.class);
  }

  @Test
  void changePlatformRole_succeeds_whenTargetIsNotAmongLockedAdmins() {
    // Given: Ziel steht NICHT in der gesperrten Admin-Menge, obwohl es dort nur einen Admin gibt
    // und die neue Rolle nicht ADMIN ist (die beiden anderen Bedingungen sind wahr). Der
    // Aussperr-Schutz darf nicht greifen — das Degradieren eines Nicht-Admins nimmt niemandem
    // die Admin-Rolle.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then
    assertThat(view.platformRole()).isEqualTo(PlatformRole.USER);
  }

  @Test
  void changePlatformRole_trustsLockedSet_notTheRoleOnTheLoadedUser() {
    // Given: der geladene Benutzer trägt noch die Rolle ADMIN, die gesperrte Menge kennt ihn aber
    // nicht mehr — genau die Lage, wenn eine andere Transaktion ihn soeben degradiert hat. Der
    // Aussperr-Schutz muss der gesperrten Menge folgen, sonst würde hier fälschlich abgelehnt,
    // obwohl Benutzer 1 als Admin bestehen bleibt (Issue #498).
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then
    assertThat(view.platformRole()).isEqualTo(PlatformRole.USER);
  }

  @Test
  void changePlatformRole_approvesTarget_whenPendingUserIsPromotedToAdmin() {
    // Given: das Ziel wartet noch auf Freigabe.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(pendingUser(2)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.ADMIN);

    // Then: Rolle und Freigabe in einem einzigen Speichervorgang.
    verify(users).save(captor.capture());
    assertThat(captor.getValue().platformRole()).isEqualTo(PlatformRole.ADMIN);
    assertThat(captor.getValue().approvedAt()).isEqualTo(NOW);
    assertThat(captor.getValue().approvedBy()).isEqualTo(1L);
    assertThat(view.approvedAt()).isEqualTo(NOW);
  }

  @Test
  void changePlatformRole_keepsOriginalApproval_whenTargetAlreadyApproved() {
    // Given: das Ziel ist bereits freigegeben (durch Admin 7, zu einem früheren Zeitpunkt).
    Instant earlier = NOW.minusSeconds(3600);
    AppUser approved = new AppUser(2L, "u2@x.de", "U2", true, PlatformRole.USER, earlier, 7L);
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(approved));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    service.changePlatformRole(1L, 2L, PlatformRole.ADMIN);

    // Then: Zeitstempel und Freigebender bleiben unangetastet (idempotent, analog approve).
    verify(users).save(captor.capture());
    assertThat(captor.getValue().approvedAt()).isEqualTo(earlier);
    assertThat(captor.getValue().approvedBy()).isEqualTo(7L);
  }

  @Test
  void changePlatformRole_leavesApprovalUnset_whenPendingAdminIsDemoted() {
    // Given: ein noch nicht freigegebener Admin wird degradiert; ein weiterer Admin bleibt übrig.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(pendingUser(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then: eine Degradierung gibt niemanden frei.
    verify(users).save(captor.capture());
    assertThat(captor.getValue().approvedAt()).isNull();
    assertThat(captor.getValue().approvedBy()).isNull();
  }

  @Test
  void changePlatformRole_keepsApproval_whenApprovedAdminIsDemoted() {
    // Given: ein freigegebener Admin wird degradiert; ein weiterer Admin bleibt übrig.
    Instant earlier = NOW.minusSeconds(3600);
    AppUser approvedAdmin = new AppUser(2L, "u2@x.de", "U2", true, PlatformRole.ADMIN, earlier, 7L);
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(approvedAdmin));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then: die Degradierung nimmt die Freigabe nicht zurück.
    verify(users).save(captor.capture());
    assertThat(captor.getValue().approvedAt()).isEqualTo(earlier);
    assertThat(captor.getValue().approvedBy()).isEqualTo(7L);
  }

  @Test
  void changePlatformRole_doesNotApprove_whenNewRoleIsUser() {
    // Given: ein wartender Nutzer bekommt (erneut) die Rolle USER zugewiesen.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(pendingUser(2)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    AdminService.UserView view = service.changePlatformRole(1L, 2L, PlatformRole.USER);

    // Then: nur die Beförderung zum Plattform-Admin gibt frei, kein anderer Rollenwechsel.
    verify(users).save(captor.capture());
    assertThat(captor.getValue().approvedAt()).isNull();
    assertThat(view.approvedAt()).isNull();
  }

  // --- disable / enable -------------------------------------------------

  private static AppUser disabledUser(long id, PlatformRole role) {
    return new AppUser(id, "u" + id + "@x.de", "U" + id, true, role, Instant.EPOCH, null, NOW);
  }

  @Test
  void disable_setsDisabledAt_forOtherUser() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    AdminService.UserView view = service.disable(1L, 2L);

    verify(users).save(captor.capture());
    assertThat(captor.getValue().disabledAt()).isEqualTo(NOW);
    assertThat(view.disabled()).isTrue();
  }

  @Test
  void disable_meldetDieKontosperre() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    service.disable(1L, 2L);

    verify(events).publishEvent(new KontoGesperrtEvent(2L));
  }

  @Test
  void disable_meldetNichts_wennDasKontoSchonGesperrtIst() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(disabledUser(2, PlatformRole.USER)));

    service.disable(1L, 2L);

    verify(events, never()).publishEvent(any(Object.class));
  }

  @Test
  void disable_rejectsSelf() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));

    assertThatThrownBy(() -> service.disable(1L, 1L))
        .isInstanceOf(CannotDisableSelfException.class);
    verify(users, never()).save(any());
  }

  @Test
  void disable_isIdempotent_whenAlreadyDisabled() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(disabledUser(2, PlatformRole.USER)));

    AdminService.UserView view = service.disable(1L, 2L);

    assertThat(view.disabled()).isTrue();
    verify(users, never()).save(any());
  }

  @Test
  void disable_throwsLastAdmin_whenTargetIsSoleActiveAdmin() {
    // Given: die gesperrte Menge der aktiven Administratoren besteht nur aus dem Ziel — der
    // Aufrufer selbst steht nicht darin. Genau so sieht die Lage die zweite Transaktion eines
    // Rennens, nachdem die erste den Aufrufer gesperrt hat.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(2L));

    // When / Then: dieselbe Ablehnung wie beim Herabstufen, und nichts wird geschrieben.
    assertThatThrownBy(() -> service.disable(1L, 2L)).isInstanceOf(LastAdminException.class);
    verify(users, never()).save(any());
  }

  @Test
  void disable_disablesAdmin_whenAnotherActiveAdminRemains() {
    // Given: zwei aktive Administratoren — das Sperren des einen lässt den anderen übrig.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.disable(1L, 2L);

    // Then
    assertThat(view.disabled()).isTrue();
  }

  @Test
  void disable_leavesNonAdminTargetUntouchedByTheGuard() {
    // Given: nur der Aufrufer trägt die Admin-Rolle; das Ziel steht nicht in der gesperrten Menge,
    // obwohl diese nur einen Eintrag hat. Das Sperren eines gewöhnlichen Benutzers nimmt der
    // Plattform keine Führung und darf nicht abgelehnt werden.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    // When
    AdminService.UserView view = service.disable(1L, 2L);

    // Then
    assertThat(view.disabled()).isTrue();
  }

  @Test
  void disable_staysIdempotent_beforeReachingTheGuard() {
    // Given: das Ziel ist bereits gesperrt und stünde — hypothetisch — als einziges in der
    // gesperrten Menge. Der Idempotenz-Zweig kommt zuerst: Ein zweites Sperren desselben Kontos
    // ändert nichts und darf deshalb auch nicht abgelehnt werden.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(disabledUser(2, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(2L));

    // When
    AdminService.UserView view = service.disable(1L, 2L);

    // Then
    assertThat(view.disabled()).isTrue();
    verify(users, never()).save(any());
  }

  @Test
  void disable_rejectsSelf_whenActorIsTheSoleActiveAdmin() {
    // Given: der Aufrufer ist der einzige aktive Administrator. Die Selbstsperre bleibt der
    // Ablehnungsgrund — der neue Schutz darf sie nicht verdecken, sonst bekäme der häufigste
    // Fehlgriff plötzlich eine Meldung über fremde Konten.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));

    // When / Then
    assertThatThrownBy(() -> service.disable(1L, 1L))
        .isInstanceOf(CannotDisableSelfException.class);
  }

  @Test
  void disable_rejectsSelf_whenSeveralActiveAdminsExist() {
    // Given: mehrere aktive Administratoren — der neue Schutz griffe hier gar nicht.
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L, 2L));

    // When / Then
    assertThatThrownBy(() -> service.disable(1L, 1L))
        .isInstanceOf(CannotDisableSelfException.class);
  }

  @Test
  void disable_throwsUserNotFound_whenTargetUnknown() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.disable(1L, 2L)).isInstanceOf(UserNotFoundException.class);
  }

  @Test
  void disable_deniedForNonAdmin() {
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    assertThatThrownBy(() -> service.disable(9L, 2L))
        .isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void enable_clearsDisabledAt() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(disabledUser(2, PlatformRole.USER)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
    AdminService.UserView view = service.enable(1L, 2L);

    verify(users).save(captor.capture());
    assertThat(captor.getValue().disabledAt()).isNull();
    assertThat(view.disabled()).isFalse();
  }

  @Test
  void enable_deniedForNonAdmin() {
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    assertThatThrownBy(() -> service.enable(9L, 2L)).isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void enable_isIdempotent_whenActive() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));

    AdminService.UserView view = service.enable(1L, 2L);

    assertThat(view.disabled()).isFalse();
    verify(users, never()).save(any());
  }

  @Test
  void changeDisplayName_trimsAndUpdatesName_whenActorIsAdmin() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.of(user(2, PlatformRole.USER)));
    when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

    AdminService.UserView view = service.changeDisplayName(1L, 2L, "  Neuer Name  ");

    assertThat(view.displayName()).isEqualTo("Neuer Name");
    ArgumentCaptor<AppUser> saved = ArgumentCaptor.forClass(AppUser.class);
    verify(users).save(saved.capture());
    assertThat(saved.getValue().displayName()).isEqualTo("Neuer Name");
  }

  @Test
  void changeDisplayName_throwsUserNotFound_whenTargetUnknown() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(2L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.changeDisplayName(1L, 2L, "X"))
        .isInstanceOf(UserNotFoundException.class);
  }

  @Test
  void changeDisplayName_deniedForNonAdmin() {
    when(users.findById(9L)).thenReturn(Optional.of(user(9, PlatformRole.USER)));

    assertThatThrownBy(() -> service.changeDisplayName(9L, 2L, "X"))
        .isInstanceOf(AdminAccessDeniedException.class);
  }

  // ---------------------------------------------------------------- Kit-Konto (Issue #2312, E5)

  private static final long KIT = 42L;

  private static AppUser kitKonto() {
    return new AppUser(
        KIT,
        "kit-abc@kit.invalid",
        "Kit",
        false,
        PlatformRole.USER,
        NOW,
        null,
        null,
        ColorScheme.SYSTEM,
        true);
  }

  private void kitUndAdminLiegenVor() {
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findById(KIT)).thenReturn(Optional.of(kitKonto()));
    when(users.lockActivePlatformAdminIds()).thenReturn(List.of(1L));
  }

  @Test
  void listUsers_omitsSystemAccount() {
    // Given
    when(users.findById(1L)).thenReturn(Optional.of(user(1, PlatformRole.ADMIN)));
    when(users.findAll()).thenReturn(List.of(user(1, PlatformRole.ADMIN), kitKonto()));

    // When / Then
    assertThat(service.listUsers(1L)).extracting(AdminService.UserView::id).containsExactly(1L);
  }

  @Test
  void approve_rejectsSystemAccount() {
    kitUndAdminLiegenVor();
    assertThatThrownBy(() -> service.approve(1L, KIT)).isInstanceOf(UserNotFoundException.class);
    verify(users, never()).save(any());
  }

  @Test
  void disable_rejectsSystemAccount() {
    kitUndAdminLiegenVor();
    assertThatThrownBy(() -> service.disable(1L, KIT)).isInstanceOf(UserNotFoundException.class);
    verify(users, never()).save(any());
    verify(events, never()).publishEvent(any());
  }

  @Test
  void enable_rejectsSystemAccount() {
    kitUndAdminLiegenVor();
    assertThatThrownBy(() -> service.enable(1L, KIT)).isInstanceOf(UserNotFoundException.class);
    verify(users, never()).save(any());
  }

  @Test
  void changePlatformRole_rejectsSystemAccount() {
    kitUndAdminLiegenVor();
    assertThatThrownBy(() -> service.changePlatformRole(1L, KIT, PlatformRole.ADMIN))
        .isInstanceOf(UserNotFoundException.class);
    verify(users, never()).save(any());
  }

  @Test
  void changeDisplayName_rejectsSystemAccount() {
    kitUndAdminLiegenVor();
    assertThatThrownBy(() -> service.changeDisplayName(1L, KIT, "Mensch"))
        .isInstanceOf(UserNotFoundException.class);
    verify(users, never()).save(any());
  }
}
