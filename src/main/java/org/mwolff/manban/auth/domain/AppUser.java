package org.mwolff.manban.auth.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.common.Identifiable;

/**
 * Domänen-Repräsentation eines Benutzers. Frei von Persistenz- und Framework-Bezug.
 *
 * @param id technische ID; {@code null} für einen noch nicht persistierten Benutzer
 * @param email eindeutige E-Mail-Adresse (Login-Kennung)
 * @param displayName Anzeigename
 * @param emailVerified ob die E-Mail bestätigt wurde
 * @param platformRole plattformweite Rolle
 * @param approvedAt Zeitpunkt der Admin-Freigabe; {@code null} = noch nicht freigegeben (pending)
 * @param approvedBy ID des freigebenden Plattform-Admins; {@code null} wenn nicht (durch einen
 *     Admin) freigegeben
 * @param disabledAt Zeitpunkt der Sperre; {@code null} = aktiv (nicht gesperrt)
 * @param colorScheme gewähltes Erscheinungsbild der Oberfläche (Issue #1911)
 * @param systemAccount ob es das technische Konto „Kit“ ist, das keinem Menschen gehört (Issue
 *     #2312, Plan #2310 E1, E5): Es steht außerhalb der Personenverwaltung und lässt sich nicht
 *     anmelden
 */
public record AppUser(
    @Nullable Long id,
    String email,
    String displayName,
    boolean emailVerified,
    PlatformRole platformRole,
    @Nullable Instant approvedAt,
    @Nullable Long approvedBy,
    @Nullable Instant disabledAt,
    ColorScheme colorScheme,
    boolean systemAccount)
    implements Identifiable {

  /**
   * Sentinel-Zeitstempel für „bereits freigegeben, ohne echten Freigabe-Zeitpunkt". Wird
   * ausschließlich vom Bequem-Konstruktor gesetzt (geseedete/importierte bzw. Test-Benutzer).
   */
  private static final Instant PRE_APPROVED = Instant.EPOCH;

  /**
   * Bequem-Konstruktor für bereits im System bestehende Benutzer (geseedet, importiert oder in
   * Tests aufgebaut): Der so erzeugte Benutzer gilt als <strong>freigegeben</strong> und aktiv. Der
   * Registrierungs-Pfad ({@code RegisterUserService}) nutzt bewusst den kanonischen Konstruktor mit
   * {@code approvedAt=null}, um einen noch nicht freigegebenen (pending) Benutzer zu erzeugen.
   */
  public AppUser(
      @Nullable Long id,
      String email,
      String displayName,
      boolean emailVerified,
      PlatformRole platformRole) {
    this(id, email, displayName, emailVerified, platformRole, PRE_APPROVED, null, null);
  }

  /**
   * Bequem-Konstruktor für ein Konto eines Menschen ({@code systemAccount=false}) — jedes Konto
   * außer dem technischen Konto „Kit“.
   */
  public AppUser(
      @Nullable Long id,
      String email,
      String displayName,
      boolean emailVerified,
      PlatformRole platformRole,
      @Nullable Instant approvedAt,
      @Nullable Long approvedBy,
      @Nullable Instant disabledAt,
      ColorScheme colorScheme) {
    this(
        id,
        email,
        displayName,
        emailVerified,
        platformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        colorScheme,
        false);
  }

  /**
   * Bequem-Konstruktor ohne Farbwahl: erzeugt einen Benutzer mit der Vorgabe {@link
   * ColorScheme#SYSTEM}.
   */
  public AppUser(
      @Nullable Long id,
      String email,
      String displayName,
      boolean emailVerified,
      PlatformRole platformRole,
      @Nullable Instant approvedAt,
      @Nullable Long approvedBy,
      @Nullable Instant disabledAt) {
    this(
        id,
        email,
        displayName,
        emailVerified,
        platformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        ColorScheme.SYSTEM);
  }

  /**
   * Bequem-Konstruktor ohne Sperr-Feld: erzeugt einen aktiven Benutzer ({@code disabledAt=null}).
   */
  public AppUser(
      @Nullable Long id,
      String email,
      String displayName,
      boolean emailVerified,
      PlatformRole platformRole,
      @Nullable Instant approvedAt,
      @Nullable Long approvedBy) {
    this(id, email, displayName, emailVerified, platformRole, approvedAt, approvedBy, null);
  }

  /** Ob der Benutzer von einem Plattform-Admin (bzw. beim Seed/Import) freigegeben wurde. */
  public boolean approved() {
    return approvedAt != null;
  }

  /**
   * Ob der Benutzer mitwirken darf. Zusätzlich zu {@link #approved()} gilt jeder Plattform-Admin
   * als freigegeben: Die Freigabe ist eine Entscheidung eines Plattform-Admins über einen anderen
   * Benutzer, und über einem Plattform-Admin gibt es niemanden, der sie treffen könnte — ein „auf
   * Freigabe wartender Admin" wäre eine Sackgasse (Issue #556).
   *
   * <p>Diese Prüfung gehört bewusst in die Domäne und nicht in die einzelnen Aufrufer: Sie muss
   * auch dann greifen, wenn die Rolle per rohem SQL-{@code UPDATE} gesetzt wurde, das jeden Service
   * umgeht — genau so entstand der Fall, der die Regel ausgelöst hat.
   *
   * <p>Nicht zu verwechseln mit {@link #approved()}: Dort geht es um den echten
   * Freigabe-Zeitstempel (Admin-Übersicht, Freigabe-Verwaltung), hier um die Berechtigung.
   */
  public boolean effectivelyApproved() {
    return approved() || platformRole == PlatformRole.ADMIN;
  }

  /** Ob der Benutzer gesperrt (deaktiviert) ist. */
  public boolean disabled() {
    return disabledAt != null;
  }

  /** Kopie mit gesetztem E-Mail-Verifikations-Status. */
  public AppUser withEmailVerified(boolean verified) {
    return new AppUser(
        id,
        email,
        displayName,
        verified,
        platformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        colorScheme,
        systemAccount);
  }

  /** Kopie mit neuem Anzeigenamen. */
  public AppUser withDisplayName(String newDisplayName) {
    return new AppUser(
        id,
        email,
        newDisplayName,
        emailVerified,
        platformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        colorScheme,
        systemAccount);
  }

  /** Kopie mit neuer Plattform-Rolle. */
  public AppUser withPlatformRole(PlatformRole newPlatformRole) {
    return new AppUser(
        id,
        email,
        displayName,
        emailVerified,
        newPlatformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        colorScheme,
        systemAccount);
  }

  /** Kopie mit gesetzter Freigabe (Zeitpunkt + ID des freigebenden Admins). */
  public AppUser withApproved(Instant when, @Nullable Long by) {
    return new AppUser(
        id,
        email,
        displayName,
        emailVerified,
        platformRole,
        when,
        by,
        disabledAt,
        colorScheme,
        systemAccount);
  }

  /** Kopie mit gesetzter/aufgehobener Sperre ({@code null} = entsperrt). */
  public AppUser withDisabledAt(@Nullable Instant when) {
    return new AppUser(
        id,
        email,
        displayName,
        emailVerified,
        platformRole,
        approvedAt,
        approvedBy,
        when,
        colorScheme,
        systemAccount);
  }

  /** Kopie mit neuer Farbwahl. */
  public AppUser withColorScheme(ColorScheme newColorScheme) {
    return new AppUser(
        id,
        email,
        displayName,
        emailVerified,
        platformRole,
        approvedAt,
        approvedBy,
        disabledAt,
        newColorScheme,
        systemAccount);
  }
}
