package org.mwolff.manban.auth.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring-Data-Repository für {@link AppUserEntity}. */
interface AppUserJpaRepository extends JpaRepository<AppUserEntity, Long> {

  Optional<AppUserEntity> findByEmail(String email);

  boolean existsByEmail(String email);

  List<AppUserEntity> findByPlatformRole(PlatformRole platformRole);

  /** Das technische Konto „Kit“; leer, solange es noch nicht angelegt ist (Issue #2312). */
  Optional<AppUserEntity> findBySystemAccountTrue();

  /**
   * Legt das technische Konto „Kit“ an, wenn es noch keines gibt (Issue #2312, Plan #2310 E1).
   *
   * <p>Der Konfliktfall zielt auf den partiellen eindeutigen Index {@code
   * uq_app_user_system_account} aus V84: Legen zwei Aufrufer gleichzeitig an, wartet der zweite auf
   * den ersten und fügt dann nichts ein — ohne Ausnahme, die seine Transaktion unbrauchbar machte.
   * Danach liest der Aufrufer das Konto neu. Das Konto ist freigegeben und hat keine bestätigte
   * Adresse: Die Adresse ist zufällig und unter {@code .invalid} kein Postfach.
   */
  @Modifying
  @Query(
      value =
          "insert into app_user (email, display_name, email_verified, platform_role,"
              + " approved_at, system_account)"
              + " values (:email, :displayName, false, 'USER', :approvedAt, true)"
              + " on conflict (system_account) where system_account do nothing",
      nativeQuery = true)
  void insertSystemAccountIfAbsent(
      @Param("email") String email,
      @Param("displayName") String displayName,
      @Param("approvedAt") Instant approvedAt);

  /**
   * Sperrt die Zeilen aller <strong>nicht gesperrten</strong> Benutzer mit der angegebenen
   * Plattform-Rolle bis zum Transaktionsende und liefert deren IDs (Issue #498, Begründung am Port
   * {@code AppUserRepository.lockActivePlatformAdminIds}).
   *
   * <p>{@code disabled_at is null} gehört in die Bedingung, weil ein gesperrter Träger der Rolle
   * die Instanz nicht handlungsfähig hält: Er kann sich nicht anmelden und damit niemanden
   * befördern oder entsperren. Zählte er mit, genügte neben einem aktiven Administrator ein
   * gesperrter, damit der aktive herabgestuft werden kann — und die Instanz stünde führungslos da
   * (Issue #880).
   *
   * <p>Bewusst als native Abfrage mit <strong>Skalar-Projektion</strong> statt als
   * {@code @Lock}-Abfrage auf Entities: Gäbe die Abfrage {@link AppUserEntity} zurück, lieferte
   * Hibernate für bereits im Persistenzkontext liegende Benutzer (der Aufrufer schlägt sich selbst
   * über {@code PlatformAdminChecker} nach) die <em>zwischengespeicherte</em> Instanz samt alter
   * Rolle — genau die veraltete Sicht, die das Sperren verhindern soll. IDs umgehen den
   * Persistenzkontext.
   *
   * <p>{@code ORDER BY id} legt die Sperrreihenfolge fest: Zwei Aufrufer greifen dieselbe Menge in
   * derselben Folge, deshalb kann kein Deadlock entstehen.
   */
  @Query(
      value =
          "select id from app_user where platform_role = :role and disabled_at is null"
              + " order by id for update",
      nativeQuery = true)
  List<Long> lockActiveIdsByPlatformRole(@Param("role") String role);

  /**
   * Die aktuelle Sitzungs-Generation des Kontos (Issue #884); leer, wenn es die Zeile nicht gibt.
   *
   * <p>Native Abfrage mit <strong>Skalar-Projektion</strong> aus demselben Grund wie bei {@link
   * #lockActiveIdsByPlatformRole}: Eine Entity-Projektion lieferte für einen bereits im
   * Persistenzkontext liegenden Benutzer die zwischengespeicherte Instanz — und die trägt den Wert
   * aus der Zeit vor dem Hochzählen. Ein Skalar umgeht den Persistenzkontext und liest die Zeile.
   *
   * <p>{@link AppUserEntity} mappt die Spalte bewusst nicht (Plan #883, E5), eine JPQL-Abfrage käme
   * an sie also ohnehin nicht heran.
   */
  @Query(value = "select session_generation from app_user where id = :id", nativeQuery = true)
  Optional<Long> findSessionGeneration(@Param("id") long id);
}
