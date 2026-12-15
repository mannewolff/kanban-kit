package org.mwolff.manban.card;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Verifiziert {@code V87__intake_ohne_status.sql} (Issue #2428): Eine vor Issue #2387 gespeicherte
 * Karte {@code [Intake]} trägt noch den Status eines Arbeitspakets. Die Migration stellt sie auf
 * die Dokumentregel um — mit denselben Folgen wie ein Artwechsel durch Umbenennen ({@code
 * KartenGrundlage.folgeArtwechsel}): kein Status, Done-Zeitstempel nach der Spalte, der offene
 * Zustandsaufenthalt endet.
 *
 * <p>Vorher/Nachher-Aufbau wie in {@link CardStatusMigrationIT}: bis {@code V86} migrieren, Bestand
 * säen, dann {@code V87} anwenden.
 */
class IntakeOhneStatusMigrationIT {

  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16.16");

  private static final Instant EINTRITT = Instant.parse("2026-11-01T08:00:00Z");
  private static final Instant FERTIG = Instant.parse("2026-11-02T08:00:00Z");

  private static JdbcTemplate jdbc;
  private static final Map<String, Long> KARTEN = new HashMap<>();

  static {
    POSTGRES.start();
  }

  @BeforeAll
  static void bestandBisV86AnlegenUndDannNachV87Migrieren() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    jdbc = new JdbcTemplate(dataSource);

    migrateTo(dataSource, "86");
    seedBestand();
    migrateTo(dataSource, "87");
  }

  @Test
  void intakeKartenVerlierenIhrenStatus() {
    assertThat(status("review")).isNull();
    assertThat(status("done")).isNull();
    assertThat(status("tabKlein")).as("führender Tabulator, kleine Schreibung").isNull();
    assertThat(status("archiviert")).isNull();
    assertThat(status("papierkorb")).isNull();
  }

  @Test
  void doneZeitstempelFolgtDerSpalte() {
    assertThat(doneAm("done")).as("in der Done-Spalte bleibt er").isEqualTo(FERTIG);
    assertThat(doneAm("doneNurStatus")).as("erledigt war nur der Status").isNull();
    assertThat(doneAm("doneNurSpalte")).as("jetzt zählt die Spalte").isAfter(FERTIG);
    assertThat(doneAm("review")).isNull();
  }

  @Test
  void offenerAufenthaltEndetMitVerlassenDesFlusses() {
    assertThat(offeneAufenthalte("review")).isZero();
    assertThat(offeneAufenthalte("done")).isZero();
    Map<String, Object> aufenthalt =
        jdbc.queryForMap(
            "SELECT status, ended_by, left_at > entered_at AS danach FROM card_flow_stay"
                + " WHERE card_id = ? AND status = 'IN_REVIEW'",
            KARTEN.get("review"));
    assertThat(aufenthalt)
        .containsEntry("status", "IN_REVIEW")
        .containsEntry("ended_by", "EXIT")
        .containsEntry("danach", true);
  }

  @Test
  void schonBeendeterAufenthaltBleibtUnveraendert() {
    Map<String, Object> aufenthalt =
        jdbc.queryForMap(
            "SELECT ended_by, left_at = ? AS unveraendert FROM card_flow_stay"
                + " WHERE card_id = ? AND status = 'READY'",
            zeit(EINTRITT),
            KARTEN.get("review"));
    assertThat(aufenthalt).containsEntry("ended_by", "STATUS").containsEntry("unveraendert", true);
  }

  @Test
  void arbeitspaketeBleibenUnberuehrt() {
    assertThat(status("task")).isEqualTo("DONE");
    assertThat(doneAm("task")).isEqualTo(FERTIG);
    assertThat(offeneAufenthalte("task")).isOne();
    assertThat(status("intakeImTitel")).as("Präfix nur am Titelanfang").isEqualTo("IN_REVIEW");
    assertThat(offeneAufenthalte("intakeImTitel")).isOne();
  }

  private static void seedBestand() {
    long user =
        id(
            "INSERT INTO app_user (email, display_name)"
                + " VALUES ('intake@example.com', 'I') RETURNING id");
    long project =
        id("INSERT INTO project (name, owner_user_id) VALUES ('P', ?) RETURNING id", user);
    long board = id("INSERT INTO board (project_id, name) VALUES (?, 'B') RETURNING id", project);
    long review = spalte(board, "In Review", 0);
    long done = spalte(board, "Done", 1);
    long eigene = spalte(board, "Anstehend", 2);
    long doneArchiv = spalte(board, "Done (Archiv)", 3);

    Seed seed = new Seed(project, board);
    seed.karte("review", review, "[Intake] Audit", "IN_REVIEW", null);
    seed.karte("done", done, "[Intake] Fertig", "DONE", FERTIG);
    seed.karte("doneNurStatus", eigene, "[Intake] Status fertig", "DONE", FERTIG);
    seed.karte("doneNurSpalte", doneArchiv, "[Intake] Spalte fertig", "BACKLOG", null);
    seed.karte("tabKlein", review, "\t[intake] klein", "IN_REVIEW", null);
    seed.karte("archiviert", done, "[Intake] Archiv", "DONE", FERTIG);
    seed.karte("papierkorb", review, "[Intake] Weg", "IN_REVIEW", null);
    seed.karte("task", done, "[Task] Paket", "DONE", FERTIG);
    seed.karte("intakeImTitel", review, "Karte für [Intake] bauen", "IN_REVIEW", null);

    jdbc.update("UPDATE card SET archived = true WHERE id = ?", KARTEN.get("archiviert"));
    jdbc.update("UPDATE card SET deleted_at = now() WHERE id = ?", KARTEN.get("papierkorb"));
    jdbc.update(
        "INSERT INTO card_flow_stay (card_id, board_id, status, entered_at, left_at,"
            + " entered_known, ended_by) VALUES (?, ?, 'READY', ?, ?, true, 'STATUS')",
        KARTEN.get("review"),
        board,
        zeit(EINTRITT.minusSeconds(3600)),
        zeit(EINTRITT));
  }

  /** Legt Karten mit fortlaufender Nummer, Position und offenem Zustandsaufenthalt an. */
  private static final class Seed {
    private final long project;
    private final long board;
    private int number;

    Seed(long project, long board) {
      this.project = project;
      this.board = board;
    }

    void karte(
        String schluessel, long column, String title, String status, @Nullable Instant fertig) {
      number++;
      long cardId =
          id(
              "INSERT INTO card (project_id, board_id, column_id, number, title,"
                  + " position_in_column, status, moved_to_done_at)"
                  + " VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
              project,
              board,
              column,
              number,
              title,
              number,
              status,
              fertig == null ? null : zeit(fertig));
      KARTEN.put(schluessel, cardId);
      jdbc.update(
          "INSERT INTO card_flow_stay (card_id, board_id, status, entered_at, entered_known)"
              + " VALUES (?, ?, ?, ?, true)",
          cardId,
          board,
          status,
          zeit(EINTRITT));
    }
  }

  private static long spalte(long board, String name, int position) {
    return id(
        "INSERT INTO board_column (board_id, name, position) VALUES (?, ?, ?) RETURNING id",
        board,
        name,
        position);
  }

  private static @Nullable String status(String schluessel) {
    return jdbc.queryForObject(
        "SELECT status FROM card WHERE id = ?", String.class, KARTEN.get(schluessel));
  }

  private static @Nullable Instant doneAm(String schluessel) {
    OffsetDateTime wert =
        jdbc.queryForObject(
            "SELECT moved_to_done_at FROM card WHERE id = ?",
            OffsetDateTime.class,
            KARTEN.get(schluessel));
    return wert == null ? null : wert.toInstant();
  }

  private static int offeneAufenthalte(String schluessel) {
    Integer anzahl =
        jdbc.queryForObject(
            "SELECT count(*) FROM card_flow_stay WHERE card_id = ? AND left_at IS NULL",
            Integer.class,
            KARTEN.get(schluessel));
    return anzahl == null ? 0 : anzahl;
  }

  private static OffsetDateTime zeit(Instant zeitpunkt) {
    return zeitpunkt.atOffset(ZoneOffset.UTC);
  }

  private static void migrateTo(DriverManagerDataSource dataSource, String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  private static long id(String sql, @Nullable Object... args) {
    Long generated = jdbc.queryForObject(sql, Long.class, args);
    return generated == null ? 0L : generated;
  }
}
