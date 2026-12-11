package org.mwolff.manban.publishorder.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.application.PublishOrderStore;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * JDBC-Adapter der Veröffentlichungsaufträge (Issue #2319) — Tabelle {@code publish_order} aus
 * {@code V84}. Die Angaben aus V2 stehen wörtlich, {@code expires_at} zusätzlich als Zeitpunkt
 * (Plan #2310 E9). Die Eindeutigkeit des Laufs je Board hält {@code uq_publish_order_board_run};
 * ein gleichzeitiges zweites Anlegen wartet an ihr und ändert nichts. Ob die Bestätigung zählt,
 * rechnet die Abfrage beim Lesen (E8). Die Transaktion stellt der Dienst.
 */
@Component
class JdbcPublishOrderStore implements PublishOrderStore {

  private static final String P_PROJECT_ID = "projectId";

  private static final String INSERT =
      "INSERT INTO publish_order (project_id, board_id, run_id, commit_sha, merge_production,"
          + " requested_on, requested_at, expires_at_text, expires_at, creator_access_art,"
          + " creator_access_name, state, created_at)"
          + " VALUES (:projectId, :boardId, :runId, :commit, :mergeProduction, :requestedOn,"
          + " :requestedAt, :expiresAtText, :expiresAt, :art, :name, 'open', :createdAt)"
          + " ON CONFLICT (board_id, run_id) DO NOTHING RETURNING id";

  /**
   * Berechtigt ist die bestätigende Person, wenn sie auf der Liste steht, echtes Mitglied ohne
   * Rolle Viewer ist und ihr Konto nicht gesperrt ist (E8).
   */
  private static final String SELECT =
      "SELECT o.id, o.project_id, o.board_id, o.run_id, o.commit_sha, o.merge_production,"
          + " o.requested_on, o.requested_at, o.expires_at_text, o.creator_access_art,"
          + " o.creator_access_name, o.state, o.confirmed_by, o.confirmed_at, o.confirmed_via,"
          + " u.display_name AS confirmed_name,"
          + " EXISTS (SELECT 1 FROM project_publish_approver a"
          + " JOIN project_membership m ON m.project_id = a.project_id AND m.user_id = a.user_id"
          + " WHERE a.project_id = o.project_id AND a.user_id = o.confirmed_by"
          + " AND m.role <> 'VIEWER' AND u.disabled_at IS NULL) AS eligible"
          + " FROM publish_order o LEFT JOIN app_user u ON u.id = o.confirmed_by"
          + " WHERE o.board_id = :boardId AND o.run_id = :runId";

  private static final String LISTE_NENNT_JEMANDEN =
      "SELECT EXISTS (SELECT 1 FROM project_publish_approver WHERE project_id = :projectId)";

  private static final RowMapper<PublishOrder> EINTRAG = (rs, zeile) -> auftrag(rs);

  private final NamedParameterJdbcTemplate jdbc;

  JdbcPublishOrderStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public OptionalLong legeAn(
      long projectId,
      long boardId,
      Auftragsangaben angaben,
      Instant verfall,
      AnlegenderZugang anleger,
      Instant zeitpunkt) {
    MapSqlParameterSource parameter =
        new MapSqlParameterSource()
            .addValue(P_PROJECT_ID, projectId)
            .addValue("boardId", boardId)
            .addValue("runId", angaben.runId())
            .addValue("commit", angaben.commit())
            .addValue("mergeProduction", angaben.mergeProduction())
            .addValue("requestedOn", angaben.requestedOn())
            .addValue("requestedAt", angaben.requestedAt())
            .addValue("expiresAtText", angaben.expiresAt())
            .addValue("expiresAt", utc(verfall))
            .addValue("art", anleger.art().name())
            .addValue("name", anleger.name())
            .addValue("createdAt", utc(zeitpunkt));
    List<Long> id = jdbc.queryForList(INSERT, parameter, Long.class);
    return id.isEmpty() ? OptionalLong.empty() : OptionalLong.of(id.getFirst());
  }

  @Override
  public Optional<PublishOrder> finde(long boardId, String runId) {
    return jdbc
        .query(
            SELECT,
            new MapSqlParameterSource().addValue("boardId", boardId).addValue("runId", runId),
            EINTRAG)
        .stream()
        .findFirst();
  }

  @Override
  public boolean listeNenntJemanden(long projectId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            LISTE_NENNT_JEMANDEN,
            new MapSqlParameterSource(P_PROJECT_ID, projectId),
            Boolean.class));
  }

  private static PublishOrder auftrag(ResultSet rs) throws SQLException {
    return new PublishOrder(
        rs.getLong("id"),
        rs.getLong("project_id"),
        rs.getLong("board_id"),
        new Auftragsangaben(
            rs.getString("run_id"),
            rs.getString("commit_sha"),
            rs.getBoolean("merge_production"),
            rs.getString("requested_on"),
            rs.getString("requested_at"),
            rs.getString("expires_at_text")),
        new AnlegenderZugang(
            AnlegenderZugang.Art.valueOf(rs.getString("creator_access_art")),
            rs.getString("creator_access_name")),
        Auftragszustand.ausWert(rs.getString("state")),
        bestaetigung(rs));
  }

  /**
   * Die Bestätigung, wenn eine steht. Ist das Konto der bestätigenden Person gelöscht, setzt der
   * Fremdschlüssel {@code confirmed_by} auf {@code null}; dann nennt der Eintrag keine Bestätigung.
   */
  private static @Nullable Bestaetigung bestaetigung(ResultSet rs) throws SQLException {
    Long userId = rs.getObject("confirmed_by", Long.class);
    OffsetDateTime at = rs.getObject("confirmed_at", OffsetDateTime.class);
    String weg = rs.getString("confirmed_via");
    if (userId == null || at == null || weg == null) {
      return null;
    }
    return new Bestaetigung(
        userId,
        rs.getString("confirmed_name"),
        at.toInstant(),
        Bestaetigung.Weg.valueOf(weg),
        rs.getBoolean("eligible"));
  }

  private static OffsetDateTime utc(Instant zeitpunkt) {
    return OffsetDateTime.ofInstant(zeitpunkt, ZoneOffset.UTC);
  }
}
