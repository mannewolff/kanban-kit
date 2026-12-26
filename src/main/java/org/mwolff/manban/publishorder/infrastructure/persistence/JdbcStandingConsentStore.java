package org.mwolff.manban.publishorder.infrastructure.persistence;

import static org.mwolff.manban.publishorder.infrastructure.persistence.Freigabeberechtigung.BERECHTIGT;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.application.StandingConsentStore;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * JDBC-Adapter der dauerhaften Zustimmung (Issue #2480, Plan #2477 E1, E3 bis E5) — Tabelle {@code
 * publish_standing_consent} aus {@code V89}. Ob eine Zustimmung zählt, rechnet jede lesende Abfrage
 * nach {@link Freigabeberechtigung}: offen und die Person jetzt berechtigt. Höchstens eine offene
 * Zeile je Tafel hält der Teilindex {@code uq_publish_standing_consent_open}. Die Transaktion
 * stellt der Dienst.
 */
@Component
class JdbcStandingConsentStore implements StandingConsentStore {

  private static final String P_PROJECT_ID = "projectId";
  private static final String P_BOARD_ID = "boardId";
  private static final String P_USER_ID = "userId";

  private static final String SELECT_TAFEL =
      "SELECT project_id, archived_at IS NOT NULL AS archiviert FROM board WHERE id = :boardId";

  /** Die Spalten einer Zustimmung, mit Namen und ob sie jetzt zählt (E3). */
  private static final String SPALTEN =
      "SELECT c.id, c.given_by, g.display_name AS given_name, c.given_at, c.given_via,"
          + " c.ended_at, c.ended_by, e.display_name AS ended_name, c.ended_via, c.end_reason,"
          + " (c.ended_at IS NULL AND "
          + BERECHTIGT
          + "(c.project_id, c.given_by))) AS eligible"
          + " FROM publish_standing_consent c"
          + " LEFT JOIN app_user g ON g.id = c.given_by"
          + " LEFT JOIN app_user e ON e.id = c.ended_by";

  private static final String SELECT_VERLAUF =
      SPALTEN + " WHERE c.board_id = :boardId ORDER BY c.given_at DESC, c.id DESC";

  private static final String SELECT_OFFENE =
      SPALTEN + " WHERE c.board_id = :boardId AND c.ended_at IS NULL";

  private static final String SPERRE_OFFENE =
      "SELECT id FROM publish_standing_consent WHERE board_id = :boardId AND ended_at IS NULL"
          + " FOR UPDATE";

  private static final String LISTE_NENNT_JEMANDEN =
      "SELECT EXISTS (SELECT 1 FROM project_publish_approver WHERE project_id = :projectId)";

  private static final String IST_BERECHTIGT = "SELECT " + BERECHTIGT + "(:projectId, :userId))";

  private static final String STEHT_AUF_DER_LISTE =
      "SELECT EXISTS (SELECT 1 FROM project_publish_approver"
          + " WHERE project_id = :projectId AND user_id = :userId)";

  /**
   * Die drei Sperren des Zustimmens (E4), je eine Anweisung, immer in dieser Reihenfolge: Tafel,
   * Konto, Listeneintrag. {@code FOR SHARE} wartet auf ein laufendes Archivieren, Sperren des
   * Kontos und Entfernen von der Liste und hält jedes spätere bis zum Ende der Transaktion an.
   */
  private static final List<String> SPERREN_ZUM_ZUSTIMMEN =
      List.of(
          "SELECT id FROM board WHERE id = :boardId FOR SHARE",
          "SELECT id FROM app_user WHERE id = :userId FOR SHARE",
          "SELECT user_id FROM project_publish_approver"
              + " WHERE project_id = :projectId AND user_id = :userId FOR SHARE");

  private static final String PRUEFE_ZUSTIMMBARKEIT =
      "SELECT COALESCE((SELECT archived_at IS NOT NULL FROM board WHERE id = :boardId), true)"
          + " AS archiviert, "
          + BERECHTIGT
          + "(:projectId, :userId)) AS berechtigt";

  private static final String INSERT =
      "INSERT INTO publish_standing_consent (project_id, board_id, given_by, given_at, given_via)"
          + " VALUES (:projectId, :boardId, :userId, :zeitpunkt, :weg)"
          + " ON CONFLICT (board_id) WHERE ended_at IS NULL DO NOTHING";

  private static final String UPDATE_ENDE =
      "UPDATE publish_standing_consent SET ended_at = GREATEST(:zeitpunkt, given_at),"
          + " ended_by = :userId, ended_via = :weg, end_reason = :grund"
          + " WHERE id = :id AND ended_at IS NULL";

  private static final RowMapper<DauerhafteZustimmung> ZUSTIMMUNG =
      (rs, zeile) -> alsZustimmung(rs);

  private final NamedParameterJdbcTemplate jdbc;

  JdbcStandingConsentStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Tafel> tafel(long boardId) {
    return jdbc
        .query(
            SELECT_TAFEL,
            new MapSqlParameterSource(P_BOARD_ID, boardId),
            (rs, zeile) -> new Tafel(rs.getLong("project_id"), rs.getBoolean("archiviert")))
        .stream()
        .findFirst();
  }

  @Override
  public List<DauerhafteZustimmung> verlauf(long boardId) {
    return jdbc.query(SELECT_VERLAUF, new MapSqlParameterSource(P_BOARD_ID, boardId), ZUSTIMMUNG);
  }

  @Override
  public boolean listeNenntJemanden(long projectId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            LISTE_NENNT_JEMANDEN,
            new MapSqlParameterSource(P_PROJECT_ID, projectId),
            Boolean.class));
  }

  @Override
  public boolean istFreigabeberechtigt(long projectId, long userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(IST_BERECHTIGT, person(projectId, userId), Boolean.class));
  }

  @Override
  public boolean stehtAufDerListe(long projectId, long userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(STEHT_AUF_DER_LISTE, person(projectId, userId), Boolean.class));
  }

  /**
   * Sperren und Prüfen sind getrennte Anweisungen: Nach dem Warten auf eine Sperre liest Postgres
   * nur die gesperrte Zeile neu, jede andere Tabelle derselben Anweisung bliebe auf dem Stand von
   * vor dem Warten. Die Prüfung danach sieht den festgeschriebenen Stand von jetzt ({@code READ
   * COMMITTED}).
   */
  @Override
  public Zustimmbarkeit sperreZumZustimmen(long projectId, long boardId, long userId) {
    MapSqlParameterSource parameter = person(projectId, userId).addValue(P_BOARD_ID, boardId);
    for (String sperre : SPERREN_ZUM_ZUSTIMMEN) {
      jdbc.queryForList(sperre, parameter, Long.class);
    }
    return jdbc.query(
            PRUEFE_ZUSTIMMBARKEIT,
            parameter,
            (rs, zeile) ->
                new Zustimmbarkeit(rs.getBoolean("archiviert"), rs.getBoolean("berechtigt")))
        .getFirst();
  }

  /** Wie {@link #sperreZumZustimmen}: erst sperren, dann in eigener Anweisung lesen. */
  @Override
  public Optional<DauerhafteZustimmung> sperreOffene(long boardId) {
    jdbc.queryForList(SPERRE_OFFENE, new MapSqlParameterSource(P_BOARD_ID, boardId), Long.class);
    return offene(boardId);
  }

  @Override
  public Optional<DauerhafteZustimmung> offene(long boardId) {
    return jdbc
        .query(SELECT_OFFENE, new MapSqlParameterSource(P_BOARD_ID, boardId), ZUSTIMMUNG)
        .stream()
        .findFirst();
  }

  @Override
  public void fuegeEin(
      long projectId, long boardId, long userId, Instant zeitpunkt, Bestaetigung.Weg weg) {
    jdbc.update(
        INSERT,
        person(projectId, userId)
            .addValue(P_BOARD_ID, boardId)
            .addValue("zeitpunkt", utc(zeitpunkt))
            .addValue("weg", weg.name()));
  }

  @Override
  public void beende(
      long id,
      Instant zeitpunkt,
      @Nullable Long userId,
      Bestaetigung.@Nullable Weg weg,
      DauerhafteZustimmung.Endgrund grund) {
    jdbc.update(
        UPDATE_ENDE,
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("zeitpunkt", utc(zeitpunkt))
            .addValue(P_USER_ID, userId, Types.BIGINT)
            .addValue("weg", weg == null ? null : weg.name(), Types.VARCHAR)
            .addValue("grund", grund.wert()));
  }

  private static DauerhafteZustimmung alsZustimmung(ResultSet rs) throws SQLException {
    return new DauerhafteZustimmung(
        rs.getLong("id"),
        rs.getObject("given_by", Long.class),
        rs.getString("given_name"),
        rs.getObject("given_at", OffsetDateTime.class).toInstant(),
        Bestaetigung.Weg.valueOf(rs.getString("given_via")),
        rs.getBoolean("eligible"),
        ende(rs));
  }

  /**
   * Das Ende, wenn die Zeile eines trägt. Die Prüfbedingung von V89 hält Zeit und Grund zusammen:
   * Mit der Zeit steht auch der Grund.
   */
  private static DauerhafteZustimmung.@Nullable Ende ende(ResultSet rs) throws SQLException {
    OffsetDateTime at = rs.getObject("ended_at", OffsetDateTime.class);
    if (at == null) {
      return null;
    }
    String weg = rs.getString("ended_via");
    return new DauerhafteZustimmung.Ende(
        at.toInstant(),
        rs.getObject("ended_by", Long.class),
        rs.getString("ended_name"),
        weg == null ? null : Bestaetigung.Weg.valueOf(weg),
        DauerhafteZustimmung.Endgrund.ausWert(rs.getString("end_reason")));
  }

  private static MapSqlParameterSource person(long projectId, long userId) {
    return new MapSqlParameterSource()
        .addValue(P_PROJECT_ID, projectId)
        .addValue(P_USER_ID, userId);
  }

  private static OffsetDateTime utc(Instant zeitpunkt) {
    return OffsetDateTime.ofInstant(zeitpunkt, ZoneOffset.UTC);
  }
}
