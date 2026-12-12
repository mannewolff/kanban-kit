package org.mwolff.manban.publishorder.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.application.ListenEintrag;
import org.mwolff.manban.publishorder.application.PublishOrderStore;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * JDBC-Adapter der Veröffentlichungsaufträge (Issues #2319 bis #2321) — Tabelle {@code
 * publish_order} aus {@code V84} und {@code V85}. Die Angaben aus V2 stehen wörtlich, {@code
 * expires_at} zusätzlich als Zeitpunkt (Plan #2310 E9). Die Eindeutigkeit des Laufs je Board hält
 * {@code uq_publish_order_board_run}; ein gleichzeitiges zweites Anlegen wartet an ihr und ändert
 * nichts. Ob die Bestätigung zählt, rechnet die Abfrage beim Lesen (E8). Die Transaktion stellt der
 * Dienst.
 */
@Component
class JdbcPublishOrderStore implements PublishOrderStore {

  private static final String P_PROJECT_ID = "projectId";
  private static final String P_USER_ID = "userId";

  private static final String INSERT =
      "INSERT INTO publish_order (project_id, board_id, run_id, commit_sha, merge_production,"
          + " requested_on, requested_at, expires_at_text, expires_at, creator_access_art,"
          + " creator_access_name, state, created_at)"
          + " VALUES (:projectId, :boardId, :runId, :commit, :mergeProduction, :requestedOn,"
          + " :requestedAt, :expiresAtText, :expiresAt, :art, :name, 'open', :createdAt)"
          + " ON CONFLICT (board_id, run_id) DO NOTHING RETURNING id";

  /**
   * Wann eine Person freigabeberechtigt ist: Sie steht auf der Liste, ist echtes Mitglied ohne
   * Rolle Viewer, und ihr Konto ist nicht gesperrt (E8). Die Bedingung steht nur hier; wer sie
   * verwendet, hängt das Paar aus Projekt und Person und die schließende Klammer an.
   */
  private static final String BERECHTIGT =
      "EXISTS (SELECT 1 FROM project_publish_approver a"
          + " JOIN project_membership am ON am.project_id = a.project_id"
          + " AND am.user_id = a.user_id"
          + " JOIN app_user au ON au.id = a.user_id"
          + " WHERE am.role <> 'VIEWER' AND au.disabled_at IS NULL"
          + " AND (a.project_id, a.user_id) = ";

  /** Die Spalten eines Eintrags, mit der Berechtigung der bestätigenden Person (E8). */
  private static final String SPALTEN =
      "SELECT o.id, o.project_id, o.board_id, o.run_id, o.commit_sha, o.merge_production,"
          + " o.requested_on, o.requested_at, o.expires_at_text, o.creator_access_art,"
          + " o.creator_access_name, o.state, o.reason, o.text, o.confirmed_by, o.confirmed_at,"
          + " o.confirmed_via, o.confirmed_typed, u.display_name AS confirmed_name,"
          + " "
          + BERECHTIGT
          + "(o.project_id, o.confirmed_by)) AS eligible";

  private static final String IST_BERECHTIGT = "SELECT " + BERECHTIGT + "(:projectId, :userId))";

  private static final String BESTAETIGER = " LEFT JOIN app_user u ON u.id = o.confirmed_by";

  private static final String SELECT =
      SPALTEN
          + " FROM publish_order o"
          + BESTAETIGER
          + " WHERE o.board_id = :boardId AND o.run_id = :runId";

  /** Die Zeile wird bis zum Ende der Transaktion gesperrt, nur sie (E11). */
  private static final String SELECT_GESPERRT =
      SPALTEN
          + " FROM publish_order o"
          + BESTAETIGER
          + " WHERE o.board_id = :boardId AND o.id = :id FOR UPDATE OF o";

  private static final String SELECT_PROJEKT =
      "SELECT project_id FROM publish_order WHERE id = :id";

  private static final String SPERRE_ZEILE =
      "SELECT id FROM publish_order WHERE id = :id FOR UPDATE";

  private static final String SELECT_NACH_ID =
      SPALTEN + " FROM publish_order o" + BESTAETIGER + " WHERE o.id = :id";

  private static final String UPDATE_BESTAETIGUNG =
      "UPDATE publish_order SET state = 'confirmed', confirmed_by = :userId,"
          + " confirmed_at = :zeitpunkt, confirmed_via = :weg, confirmed_typed = :typed"
          + " WHERE id = :id";

  private static final String UPDATE_MELDUNG =
      "UPDATE publish_order SET state = :state, reason = :reason, text = :text,"
          + " confirmed_by = CASE WHEN :loeschen THEN NULL ELSE confirmed_by END,"
          + " confirmed_at = CASE WHEN :loeschen THEN NULL ELSE confirmed_at END,"
          + " confirmed_via = CASE WHEN :loeschen THEN NULL ELSE confirmed_via END,"
          + " confirmed_typed = CASE WHEN :loeschen THEN false ELSE confirmed_typed END"
          + " WHERE id = :id";

  /** Die Spalten eines Listeneintrags: dazu Ort und ob der Lesende echter Kunde ist (E12). */
  private static final String LISTE =
      SPALTEN
          + ", p.name AS project_name, b.name AS board_name,"
          + " COALESCE(m.role = 'CUSTOMER', false) AS kunde"
          + " FROM publish_order o"
          + BESTAETIGER
          + " JOIN project p ON p.id = o.project_id"
          + " JOIN board b ON b.id = o.board_id";

  private static final String LISTE_DES_BOARDS =
      LISTE
          + " LEFT JOIN project_membership m ON m.project_id = o.project_id"
          + " AND m.user_id = :userId"
          + " WHERE o.board_id = :boardId"
          + " ORDER BY o.created_at DESC, o.id DESC LIMIT :anzahl";

  private static final String LISTE_DER_PERSON =
      LISTE
          + " JOIN project_membership m ON m.project_id = o.project_id AND m.user_id = :userId"
          + " ORDER BY o.created_at DESC, o.id DESC LIMIT :anzahl";

  private static final String LISTE_NENNT_JEMANDEN =
      "SELECT EXISTS (SELECT 1 FROM project_publish_approver WHERE project_id = :projectId)";

  private static final RowMapper<PublishOrder> EINTRAG = (rs, zeile) -> auftrag(rs);

  private static final RowMapper<ListenEintrag> LISTENEINTRAG =
      (rs, zeile) ->
          new ListenEintrag(
              auftrag(rs),
              rs.getString("project_name"),
              rs.getString("board_name"),
              rs.getBoolean("kunde"));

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

  @Override
  public boolean istFreigabeberechtigt(long projectId, long userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            IST_BERECHTIGT,
            new MapSqlParameterSource()
                .addValue(P_PROJECT_ID, projectId)
                .addValue(P_USER_ID, userId),
            Boolean.class));
  }

  @Override
  public Optional<PublishOrder> sperre(long boardId, long id) {
    return jdbc
        .query(
            SELECT_GESPERRT,
            new MapSqlParameterSource().addValue("boardId", boardId).addValue("id", id),
            EINTRAG)
        .stream()
        .findFirst();
  }

  @Override
  public OptionalLong projekt(long id) {
    return jdbc
        .queryForList(SELECT_PROJEKT, new MapSqlParameterSource("id", id), Long.class)
        .stream()
        .mapToLong(Long::longValue)
        .findFirst();
  }

  /**
   * Sperren und Lesen sind zwei Anweisungen. Nach dem Warten auf eine Sperre liest Postgres nur die
   * gesperrte Zeile neu; Konto, Mitgliedschaft und Liste blieben in derselben Anweisung auf dem
   * Stand von vor dem Warten, und die Bestätigung eines gesperrten Kontos gälte als berechtigt. Die
   * zweite Anweisung sieht den festgeschriebenen Stand von jetzt ({@code READ COMMITTED}).
   */
  @Override
  public Optional<PublishOrder> sperreZumBestaetigen(long id) {
    MapSqlParameterSource parameter = new MapSqlParameterSource("id", id);
    jdbc.queryForList(SPERRE_ZEILE, parameter, Long.class);
    return jdbc.query(SELECT_NACH_ID, parameter, EINTRAG).stream().findFirst();
  }

  @Override
  public void bestaetige(
      long id, long userId, Instant zeitpunkt, Bestaetigung.Weg weg, boolean typed) {
    jdbc.update(
        UPDATE_BESTAETIGUNG,
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue(P_USER_ID, userId)
            .addValue("zeitpunkt", utc(zeitpunkt))
            .addValue("weg", weg.name())
            .addValue("typed", typed));
  }

  @Override
  public void melde(
      long id,
      Auftragszustand zustand,
      @Nullable Meldegrund grund,
      @Nullable String satz,
      boolean bestaetigungLoeschen) {
    jdbc.update(
        UPDATE_MELDUNG,
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("state", zustand.wert())
            .addValue("reason", grund == null ? null : grund.wert(), Types.VARCHAR)
            .addValue("text", satz, Types.VARCHAR)
            .addValue("loeschen", bestaetigungLoeschen));
  }

  @Override
  public List<ListenEintrag> juengsteDesBoards(long userId, long boardId, int anzahl) {
    return jdbc.query(
        LISTE_DES_BOARDS,
        new MapSqlParameterSource()
            .addValue(P_USER_ID, userId)
            .addValue("boardId", boardId)
            .addValue("anzahl", anzahl),
        LISTENEINTRAG);
  }

  @Override
  public List<ListenEintrag> juengsteDerPerson(long userId, int anzahl) {
    return jdbc.query(
        LISTE_DER_PERSON,
        new MapSqlParameterSource().addValue(P_USER_ID, userId).addValue("anzahl", anzahl),
        LISTENEINTRAG);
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
        bestaetigung(rs),
        grund(rs.getString("reason")),
        rs.getString("text"));
  }

  private static @Nullable Meldegrund grund(@Nullable String wert) {
    return wert == null ? null : Meldegrund.ausWert(wert);
  }

  /**
   * Die Bestätigung, wenn eine steht. Ist das Konto der bestätigenden Person gelöscht, setzt der
   * Fremdschlüssel {@code confirmed_by} auf {@code null}; dann nennt der Eintrag keine Bestätigung.
   *
   * <p>Getippt gilt nur zusammen mit dem Weg {@code APP}: Eine ältere Version setzt die Spalte beim
   * Klick im Browser nicht zurück (Plan #2347 E5).
   */
  private static @Nullable Bestaetigung bestaetigung(ResultSet rs) throws SQLException {
    Long userId = rs.getObject("confirmed_by", Long.class);
    OffsetDateTime at = rs.getObject("confirmed_at", OffsetDateTime.class);
    String weg = rs.getString("confirmed_via");
    if (userId == null || at == null || weg == null) {
      return null;
    }
    Bestaetigung.Weg bestaetigtUeber = Bestaetigung.Weg.valueOf(weg);
    return new Bestaetigung(
        userId,
        rs.getString("confirmed_name"),
        at.toInstant(),
        bestaetigtUeber,
        rs.getBoolean("eligible"),
        bestaetigtUeber == Bestaetigung.Weg.APP && rs.getBoolean("confirmed_typed"));
  }

  private static OffsetDateTime utc(Instant zeitpunkt) {
    return OffsetDateTime.ofInstant(zeitpunkt, ZoneOffset.UTC);
  }
}
