package org.mwolff.manban.accesstoken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.manban.accesstoken.domain.AccessTokenArt;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Verifiziert {@code V86__zugang_der_pruefung.sql} (Issue #2364, Plan #2363 E8): Die Datenbank
 * kennt die Art {@code PRUEFUNG} und bindet sie immer an ein Board.
 *
 * <p>Eigener Container, um bis {@code V85} zu migrieren, dort einen Bestand anzulegen und ihn über
 * die Migration zu heben.
 */
class PruefZugangSchemaIT {

  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16.16");

  private static final String PRUEFUNG_BOARD = "ck_kanban_access_token_pruefung_board";
  private static final String PRUEFUNG_ART = "ck_kanban_access_token_art";

  private static JdbcTemplate jdbc;
  private static long besitzer;
  private static long projekt;
  private static long bestandsToken;

  private long board;

  static {
    POSTGRES.start();
  }

  @BeforeAll
  static void migriereMitBestand() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    migriereBis(dataSource, "85");
    besitzer = id("INSERT INTO app_user (email, display_name) VALUES ('p@example.com', 'N')");
    projekt = id("INSERT INTO project (name, owner_user_id) VALUES ('P', ?)", besitzer);
    bestandsToken = zugang(neuesBoard(), AccessTokenArt.KIT.name());
    migriereBis(dataSource, "86");
  }

  @BeforeEach
  void legeBoardAn() {
    board = neuesBoard();
  }

  @Test
  void bestehendeZugaengeBehaltenIhreArt() {
    assertThat(artVon(bestandsToken)).isEqualTo(AccessTokenArt.KIT.name());
  }

  @ParameterizedTest
  @EnumSource(AccessTokenArt.class)
  void jedeArtDerAnwendungIstMitBoardMoeglich(AccessTokenArt art) {
    long zugang = zugang(board, art.name());

    assertThat(artVon(zugang)).isEqualTo(art.name());
  }

  @Test
  void pruefZugangOhneBoardVerletztDiePruefbedingung() {
    assertThatThrownBy(() -> zugang(null, AccessTokenArt.PRUEFUNG.name()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_BOARD);
  }

  @Test
  void gewoehnlichesTokenOhneBoardBleibtMoeglich() {
    long zugang = zugang(null, AccessTokenArt.STANDARD.name());

    assertThat(artVon(zugang)).isEqualTo(AccessTokenArt.STANDARD.name());
  }

  @Test
  void eineUnbekannteArtVerletztDiePruefbedingung() {
    assertThatThrownBy(() -> zugang(board, "FREMD"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ART);
  }

  private static void migriereBis(DataSource dataSource, String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  private static long neuesBoard() {
    return id("INSERT INTO board (project_id, name) VALUES (?, 'B')", projekt);
  }

  private static long zugang(Long boardId, String art) {
    return id(
        "INSERT INTO kanban_access_token (user_id, project_id, board_id, name, token_hash, art)"
            + " VALUES (?, ?, ?, 'Z', ?, ?)",
        besitzer,
        projekt,
        boardId,
        UUID.randomUUID().toString(),
        art);
  }

  private static String artVon(long zugang) {
    return jdbc.queryForObject(
        "SELECT art FROM kanban_access_token WHERE id = ?", String.class, zugang);
  }

  private static long id(String insert, Object... argumente) {
    Long generated = jdbc.queryForObject(insert + " RETURNING id", Long.class, argumente);
    return generated == null ? 0L : generated;
  }
}
