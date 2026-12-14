package org.mwolff.manban.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.ColorScheme;
import org.mwolff.manban.auth.domain.PlatformRole;

/** Verhaltenstests des technischen Kontos „Kit“ (Issue #2312, Plan #2310 E1). */
class KitKontoServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

  private AppUserRepository users;
  private KitKontoService service;

  private static AppUser kit(long id) {
    return new AppUser(
        id,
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

  @BeforeEach
  void setUp() {
    users = mock(AppUserRepository.class);
    service = new KitKontoService(users, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void kitKontoId_liefertDasVorhandeneKontoOhneAnzulegen() {
    // Given
    when(users.findSystemAccount()).thenReturn(Optional.of(kit(42L)));

    // When / Then
    assertThat(service.kitKontoId()).isEqualTo(42L);
    verify(users, never()).insertSystemAccountIfAbsent(anyString(), anyString(), any());
  }

  @Test
  void kitKontoId_legtDasKontoBeimErstenBedarfAnUndLiestEsDanach() {
    // Given
    when(users.findSystemAccount()).thenReturn(Optional.empty()).thenReturn(Optional.of(kit(7L)));

    // When
    long id = service.kitKontoId();

    // Then
    assertThat(id).isEqualTo(7L);
    ArgumentCaptor<String> email = ArgumentCaptor.forClass(String.class);
    InOrder reihenfolge = inOrder(users);
    reihenfolge.verify(users).findSystemAccount();
    reihenfolge
        .verify(users)
        .insertSystemAccountIfAbsent(email.capture(), eq(KitKontoService.ANZEIGENAME), eq(NOW));
    reihenfolge.verify(users).findSystemAccount();
    assertThat(email.getValue()).matches("kit-[0-9a-f]{32}@kit\\.invalid");
  }

  @Test
  void kitKontoId_ziehtBeiJedemAnlegenEineAndereAdresse() {
    // Given
    when(users.findSystemAccount())
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(kit(7L)))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(kit(7L)));

    // When
    service.kitKontoId();
    service.kitKontoId();

    // Then
    ArgumentCaptor<String> email = ArgumentCaptor.forClass(String.class);
    verify(users, times(2)).insertSystemAccountIfAbsent(email.capture(), anyString(), any());
    assertThat(email.getAllValues().get(0)).isNotEqualTo(email.getAllValues().get(1));
  }

  @Test
  void kitKontoId_scheitertLaut_wennDasKontoNachDemAnlegenFehlt() {
    // Given
    when(users.findSystemAccount()).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.kitKontoId()).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void anzeigenameIstKit() {
    assertThat(KitKontoService.ANZEIGENAME).isEqualTo("Kit");
  }
}
