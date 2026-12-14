package org.mwolff.manban.publishorder.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.mwolff.manban.publishorder.application.PublishApproverStore;
import org.mwolff.manban.publishorder.domain.Berechtigbarkeit;
import org.mwolff.manban.publishorder.domain.PublishApprover;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * JDBC-Adapter der Liste der Freigabeberechtigten (Issue #2317) — Tabelle {@code
 * project_publish_approver} aus {@code V84}. Der Fremdschlüssel auf die Mitgliedschaft löscht einen
 * Eintrag mit ihr (Plan #2310 E7); die Rolle prüft {@link #sperreMitgliedschaft} unter Sperre der
 * Mitgliedschaftszeile (E20). Die Transaktion stellt der Dienst.
 */
@Component
class JdbcPublishApproverStore implements PublishApproverStore {

  private static final String P_PROJECT_ID = "projectId";

  private static final String P_USER_ID = "userId";

  private static final String SELECT_LISTE =
      "SELECT a.user_id, u.display_name, a.created_at FROM project_publish_approver a"
          + " JOIN app_user u ON u.id = a.user_id WHERE a.project_id = :projectId"
          + " ORDER BY a.created_at, a.user_id";

  /**
   * {@code FOR UPDATE} wie {@code ProjectMembershipJpaRepository.lockIdsByProjectId}, das {@code
   * changeRole} und die Aktualisierung einer Mitgliedschaft vor dem Schreiben nehmen: Wer zuerst
   * sperrt, schreibt zuerst; der andere sieht danach die neue Zeile.
   */
  private static final String SPERRE_ROLLE =
      "SELECT role FROM project_membership WHERE project_id = :projectId AND user_id = :userId"
          + " FOR UPDATE";

  private static final String INSERT =
      "INSERT INTO project_publish_approver (project_id, user_id, created_at)"
          + " VALUES (:projectId, :userId, :createdAt)"
          + " ON CONFLICT (project_id, user_id) DO NOTHING";

  private static final String DELETE =
      "DELETE FROM project_publish_approver WHERE project_id = :projectId AND user_id = :userId";

  private static final RowMapper<PublishApprover> EINTRAG =
      (rs, n) ->
          new PublishApprover(
              rs.getLong("user_id"),
              rs.getString("display_name"),
              rs.getObject("created_at", OffsetDateTime.class).toInstant());

  private final NamedParameterJdbcTemplate jdbc;

  JdbcPublishApproverStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<PublishApprover> liste(long projectId) {
    return jdbc.query(SELECT_LISTE, new MapSqlParameterSource(P_PROJECT_ID, projectId), EINTRAG);
  }

  @Override
  public Berechtigbarkeit sperreMitgliedschaft(long projectId, long userId) {
    List<String> rolle = jdbc.queryForList(SPERRE_ROLLE, person(projectId, userId), String.class);
    return Berechtigbarkeit.ausRolle(rolle.isEmpty() ? null : rolle.getFirst());
  }

  @Override
  public void fuegeHinzu(long projectId, long userId, Instant zeitpunkt) {
    jdbc.update(
        INSERT,
        person(projectId, userId)
            .addValue("createdAt", OffsetDateTime.ofInstant(zeitpunkt, ZoneOffset.UTC)));
  }

  @Override
  public void entferne(long projectId, long userId) {
    jdbc.update(DELETE, person(projectId, userId));
  }

  private static MapSqlParameterSource person(long projectId, long userId) {
    return new MapSqlParameterSource()
        .addValue(P_PROJECT_ID, projectId)
        .addValue(P_USER_ID, userId);
  }
}
