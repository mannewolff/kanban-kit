package org.mwolff.manban.auth.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.ColorScheme;
import org.mwolff.manban.auth.domain.PlatformRole;

/**
 * JPA-Abbildung der Tabelle {@code app_user}. Zeitstempel (created_at/updated_at) verwaltet die
 * Datenbank (Default + Trigger) und sind hier bewusst nicht gemappt.
 */
@Entity
@Table(name = "app_user")
class AppUserEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "email", nullable = false)
  private String email;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(name = "email_verified", nullable = false)
  private boolean emailVerified;

  @Enumerated(EnumType.STRING)
  @Column(name = "platform_role", nullable = false)
  private PlatformRole platformRole;

  @Column(name = "approved_at")
  private @Nullable Instant approvedAt;

  @Column(name = "approved_by")
  private @Nullable Long approvedBy;

  @Column(name = "disabled_at")
  private @Nullable Instant disabledAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "color_scheme", nullable = false)
  private ColorScheme colorScheme;

  /**
   * Kennzeichen des technischen Kontos „Kit“ (Issue #2312, Plan #2310 E1). Nicht änderbar: Kein
   * Speichern über JPA kann ein Konto nachträglich zum Kit-Konto machen oder es ihm nehmen;
   * angelegt wird das Konto allein über {@link AppUserJpaRepository#insertSystemAccountIfAbsent}.
   */
  @Column(name = "system_account", nullable = false, updatable = false)
  private boolean systemAccount;

  protected AppUserEntity() {
    // für JPA
  }

  /** Baut die Entity direkt aus dem Domänenobjekt (statt aus 9 Einzelparametern, Sonar S107). */
  AppUserEntity(AppUser u) {
    this.id = u.id();
    this.email = u.email();
    this.displayName = u.displayName();
    this.emailVerified = u.emailVerified();
    this.platformRole = u.platformRole();
    this.approvedAt = u.approvedAt();
    this.approvedBy = u.approvedBy();
    this.disabledAt = u.disabledAt();
    this.colorScheme = u.colorScheme();
    this.systemAccount = u.systemAccount();
  }

  @Nullable Long getId() {
    return id;
  }

  String getEmail() {
    return email;
  }

  String getDisplayName() {
    return displayName;
  }

  boolean isEmailVerified() {
    return emailVerified;
  }

  PlatformRole getPlatformRole() {
    return platformRole;
  }

  @Nullable Instant getApprovedAt() {
    return approvedAt;
  }

  @Nullable Long getApprovedBy() {
    return approvedBy;
  }

  @Nullable Instant getDisabledAt() {
    return disabledAt;
  }

  ColorScheme getColorScheme() {
    return colorScheme;
  }

  boolean isSystemAccount() {
    return systemAccount;
  }
}
