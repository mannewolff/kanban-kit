package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Verifiziert {@code V84__veroeffentlichungsauftrag.sql} (Issue #2311, Plan #2310 E1, E7, E9, E16):
 * höchstens ein technisches Konto, Zugänge der Art Kit nur mit Board, die Freigabeliste hängt an
 * der Mitgliedschaft, und der Veröffentlichungsauftrag ist je Board und Lauf eindeutig. Dazu {@code
 * V85__bestaetigung_durch_tippen.sql} (Issue #2348, Plan #2347 E5): ob durch Tippen bestätigt
 * wurde, steht in einer eigenen Spalte, die Wege der Bestätigung bleiben.
 *
 * <p>Eigener Container, um bis {@code V83} zu migrieren, dort einen Bestand an Zugängen anzulegen
 * und ihn über die Migration zu heben; bei {@code V84} kommt ein bestätigter Auftrag dazu.
 */
// PMD.TooManyMethods: Je Constraint und Kaskade ein Test, damit ein Fehlschlag seine Regel aus V84
// nennt (Issue #2311, Akzeptanzkriterium).
@SuppressWarnings("PMD.TooManyMethods")
class VeroeffentlichungsauftragSchemaIT {

  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16.16");

  private static final String INDEX_SYSTEMKONTO = "uq_app_user_system_account";
  private static final String PRUEFUNG_KIT_BOARD = "ck_kanban_access_token_kit_board";
  private static final String PRUEFUNG_ART = "ck_kanban_access_token_art";
  private static final String EINDEUTIG_BOARD_LAUF = "uq_publish_order_board_run";
  private static final String FREMDSCHLUESSEL_MITGLIEDSCHAFT = "fk_project_publish_approver_member";
  private static final String PRUEFUNG_ZUSTAND = "ck_publish_order_state";
  private static final String PRUEFUNG_GRUND = "ck_publish_order_reason";
  private static final String PRUEFUNG_SATZ = "ck_publish_order_text";
  private static final String PRUEFUNG_WEG = "ck_publish_order_confirmed_via";
  private static final String SPALTE_GETIPPT = "confirmed_typed";

  private static JdbcTemplate jdbc;
  private static long besitzer;
  private static long projekt;
  private static long bestandsBoard;
  private static long bestandsStandard;
  private static long bestandsApp;
  private static long bestandsAuftrag;
  private static Map<String, Object> auftragVorV85;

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
    migriereBis(dataSource, "83");
    besitzer = id("INSERT INTO app_user (email, display_name) VALUES ('a@example.com', 'N')");
    projekt = id("INSERT INTO project (name, owner_user_id) VALUES ('P', ?)", besitzer);
    bestandsBoard = id("INSERT INTO board (project_id, name) VALUES (?, 'Alt')", projekt);
    bestandsStandard =
        id(
            "INSERT INTO kanban_access_token (user_id, name, token_hash) VALUES (?, 'Alt', 'alt')",
            besitzer);
    bestandsApp =
        id(
            "INSERT INTO kanban_access_token (user_id, project_id, board_id, name, token_hash, art)"
                + " VALUES (?, ?, ?, 'App', 'app', 'APP')",
            besitzer,
            projekt,
            bestandsBoard);
    migriereBis(dataSource, "84");
    bestandsAuftrag = auftrag(bestandsBoard, "lauf-bestand");
    bestaetige(bestandsAuftrag, besitzer, "APP");
    auftragVorV85 = zeile(bestandsAuftrag);
    migriereBis(dataSource, "85");
  }

  @BeforeEach
  void legeBoardAn() {
    board = neuesBoard();
  }

  // --- app_user.system_account (E1) ---------------------------------------------------------

  @Test
  void bestehendeKontenSindKeineSystemkonten() {
    assertThat(
            jdbc.queryForObject(
                "SELECT system_account FROM app_user WHERE id = ?", Boolean.class, besitzer))
        .isFalse();
  }

  @Test
  void einZweitesSystemkontoVerletztDenIndex() {
    konto(true);

    assertThatThrownBy(() -> konto(true))
        .isInstanceOf(DuplicateKeyException.class)
        .hasMessageContaining(INDEX_SYSTEMKONTO);
  }

  @Test
  void beliebigVieleGewoehnlicheKontenBleibenMoeglich() {
    long erstes = konto(false);
    long zweites = konto(false);

    assertThat(zweites).isNotEqualTo(erstes);
  }

  // --- kanban_access_token: Art KIT und created_by (E16) ------------------------------------

  @Test
  void bestehendeZugaengeBehaltenIhreArt() {
    assertThat(artVon(bestandsStandard)).isEqualTo("STANDARD");
    assertThat(artVon(bestandsApp)).isEqualTo("APP");
  }

  @Test
  void bestehendeZugaengeHabenKeineAnlegendePerson() {
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM kanban_access_token WHERE created_by IS NOT NULL",
                Integer.class))
        .isZero();
  }

  @Test
  void einKitZugangMitBoardIstMoeglich() {
    long zugang = zugang(board, "KIT");

    assertThat(artVon(zugang)).isEqualTo("KIT");
  }

  @Test
  void mehrereKitZugaengeAmSelbenBoardSindMoeglich() {
    zugang(board, "KIT");
    zugang(board, "KIT");

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM kanban_access_token WHERE board_id = ? AND art = 'KIT'",
                Integer.class,
                board))
        .isEqualTo(2);
  }

  @Test
  void einKitZugangOhneBoardVerletztDiePruefbedingung() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO kanban_access_token (user_id, name, token_hash, art)"
                        + " VALUES (?, 'Kit', ?, 'KIT')",
                    besitzer,
                    UUID.randomUUID().toString()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_KIT_BOARD);
  }

  @Test
  void eineUnbekannteArtVerletztWeiterDiePruefbedingung() {
    assertThatThrownBy(() -> zugang(board, "FREMD"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ART);
  }

  @Test
  void dieAnlegendePersonWirdGehaltenUndBeimLoeschenGeleert() {
    long anlegende = konto(false);
    long zugang = zugang(board, "KIT");
    jdbc.update("UPDATE kanban_access_token SET created_by = ? WHERE id = ?", anlegende, zugang);

    jdbc.update("DELETE FROM app_user WHERE id = ?", anlegende);

    assertThat(
            jdbc.queryForObject(
                "SELECT created_by FROM kanban_access_token WHERE id = ?", Long.class, zugang))
        .isNull();
  }

  // --- project_publish_approver (E7) --------------------------------------------------------

  @Test
  void einMitgliedKannAufDieListe() {
    long person = mitglied("MEMBER");

    freigabe(person);

    assertThat(anzahlFreigaben(person)).isEqualTo(1);
  }

  @Test
  void einEintragOhneMitgliedschaftVerletztDenFremdschluessel() {
    long fremd = konto(false);

    assertThatThrownBy(() -> freigabe(fremd))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(FREMDSCHLUESSEL_MITGLIEDSCHAFT);
  }

  @Test
  void dieselbePersonStehtNurEinmalAufDerListe() {
    long person = mitglied("ADMIN");
    freigabe(person);

    assertThatThrownBy(() -> freigabe(person)).isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void dasLoeschenDerMitgliedschaftLoeschtDenListeneintrag() {
    long person = mitglied("MEMBER");
    freigabe(person);

    jdbc.update(
        "DELETE FROM project_membership WHERE project_id = ? AND user_id = ?", projekt, person);

    assertThat(anzahlFreigaben(person)).isZero();
  }

  // --- publish_order (E9) -------------------------------------------------------------------

  @Test
  void einNeuerAuftragStehtAufOffen() {
    long auftrag = auftrag(board, "lauf-offen");

    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM publish_order WHERE id = ?", String.class, auftrag))
        .isEqualTo("open");
  }

  @Test
  void dieZeitangabenWerdenWoertlichGehalten() {
    long auftrag = auftrag(board, "lauf-woertlich");

    assertThat(
            jdbc.queryForObject(
                "SELECT requested_at || '|' || expires_at_text FROM publish_order WHERE id = ?",
                String.class,
                auftrag))
        .isEqualTo("2026-12-11T15:00:00+01:00|2026-12-11T17:00:00.000+01:00");
  }

  @Test
  void eineDoppelteLaufkennungAmSelbenBoardVerletztDieEindeutigkeit() {
    auftrag(board, "lauf-doppelt");

    assertThatThrownBy(() -> auftrag(board, "lauf-doppelt"))
        .isInstanceOf(DuplicateKeyException.class)
        .hasMessageContaining(EINDEUTIG_BOARD_LAUF);
  }

  @Test
  void dieselbeLaufkennungAnZweiBoardsIstErlaubt() {
    long anderes = neuesBoard();
    auftrag(board, "lauf-zwei-boards");

    auftrag(anderes, "lauf-zwei-boards");

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM publish_order WHERE run_id = 'lauf-zwei-boards'",
                Integer.class))
        .isEqualTo(2);
  }

  @Test
  void dasLoeschenDesBoardsLoeschtSeineAuftraege() {
    auftrag(board, "lauf-board-weg");

    jdbc.update("DELETE FROM board WHERE id = ?", board);

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM publish_order WHERE board_id = ?", Integer.class, board))
        .isZero();
  }

  @Test
  void einUnbekannterZustandVerletztDiePruefbedingung() {
    long auftrag = auftrag(board, "lauf-zustand");

    assertThatThrownBy(
            () -> jdbc.update("UPDATE publish_order SET state = 'paused' WHERE id = ?", auftrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ZUSTAND);
  }

  @Test
  void alleZustaendeAusDemVertragSindErlaubt() {
    long auftrag = auftrag(board, "lauf-zustaende");

    for (String zustand : new String[] {"open", "confirmed", "started", "rejected", "expired"}) {
      jdbc.update("UPDATE publish_order SET state = ? WHERE id = ?", zustand, auftrag);
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM publish_order WHERE id = ?", String.class, auftrag))
        .isEqualTo("expired");
  }

  @Test
  void einUnbekannterGrundVerletztDiePruefbedingung() {
    long auftrag = auftrag(board, "lauf-grund");

    assertThatThrownBy(
            () -> jdbc.update("UPDATE publish_order SET reason = 'weil' WHERE id = ?", auftrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_GRUND);
  }

  @Test
  void alleGruendeAusDemVertragUndKeinGrundSindErlaubt() {
    long auftrag = auftrag(board, "lauf-gruende");

    for (String grund :
        new String[] {
          "confirmation-missing",
          "confirmation-mismatch",
          "confirmer-not-eligible",
          "no-approvers",
          "shared-login",
          "expired",
          null
        }) {
      jdbc.update("UPDATE publish_order SET reason = ? WHERE id = ?", grund, auftrag);
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT reason FROM publish_order WHERE id = ?", String.class, auftrag))
        .isNull();
  }

  @Test
  void einSatzMit500ZeichenIstErlaubt() {
    long auftrag = auftrag(board, "lauf-satz-500");

    jdbc.update("UPDATE publish_order SET text = ? WHERE id = ?", "x".repeat(500), auftrag);

    assertThat(
            jdbc.queryForObject(
                "SELECT char_length(text) FROM publish_order WHERE id = ?", Integer.class, auftrag))
        .isEqualTo(500);
  }

  @Test
  void einSatzMit501ZeichenVerletztDiePruefbedingung() {
    long auftrag = auftrag(board, "lauf-satz-501");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_order SET text = ? WHERE id = ?", "x".repeat(501), auftrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_SATZ);
  }

  @Test
  void einUnbekannterBestaetigungswegVerletztDiePruefbedingung() {
    long auftrag = auftrag(board, "lauf-weg");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_order SET confirmed_via = 'MAIL' WHERE id = ?", auftrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_WEG);
  }

  @Test
  void dieBestaetigungHaeltPersonZeitUndWeg() {
    long auftrag = auftrag(board, "lauf-bestaetigt");
    long person = konto(false);

    bestaetige(auftrag, person, "APP");

    assertThat(
            jdbc.queryForObject(
                "SELECT confirmed_by FROM publish_order WHERE id = ?", Long.class, auftrag))
        .isEqualTo(person);
  }

  // --- publish_order.confirmed_typed (V85, Plan #2347 E5) -----------------------------------

  @Test
  void einBestaetigterAuftragAusV84BleibtUnveraendertUndGiltAlsNichtGetippt() {
    Map<String, Object> erwartet = new HashMap<>(auftragVorV85);
    erwartet.put(SPALTE_GETIPPT, false);

    assertThat(auftragVorV85).containsEntry("state", "confirmed").doesNotContainKey(SPALTE_GETIPPT);
    assertThat(zeile(bestandsAuftrag)).isEqualTo(erwartet);
  }

  @Test
  void ohneAngabeGiltEinAuftragAlsNichtGetippt() {
    assertThat(zeile(auftrag(board, "lauf-ungetippt"))).containsEntry(SPALTE_GETIPPT, false);
  }

  @Test
  void dieGetippteBestaetigungIstNieUnbestimmt() {
    long auftrag = auftrag(board, "lauf-unbestimmt");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_order SET confirmed_typed = NULL WHERE id = ?", auftrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(SPALTE_GETIPPT);
  }

  /** Eine ältere Version setzt die Spalte beim Klick nicht zurück; das darf nicht scheitern. */
  @Test
  void keinWegDerBestaetigungSchliesstDieSpalteAus() {
    long auftrag = auftrag(board, "lauf-jeder-weg");
    jdbc.update("UPDATE publish_order SET confirmed_typed = true WHERE id = ?", auftrag);

    for (String weg : new String[] {"SESSION", "APP"}) {
      bestaetige(auftrag, besitzer, weg);

      assertThat(zeile(auftrag))
          .containsEntry("confirmed_via", weg)
          .containsEntry(SPALTE_GETIPPT, true);
    }
  }

  private static void migriereBis(DataSource dataSource, String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  private long neuesBoard() {
    return id("INSERT INTO board (project_id, name) VALUES (?, 'B')", projekt);
  }

  private long konto(boolean systemkonto) {
    return id(
        "INSERT INTO app_user (email, display_name, system_account) VALUES (?, 'K', ?)",
        UUID.randomUUID() + "@example.invalid",
        systemkonto);
  }

  private long mitglied(String rolle) {
    long person = konto(false);
    jdbc.update(
        "INSERT INTO project_membership (project_id, user_id, role) VALUES (?, ?, ?)",
        projekt,
        person,
        rolle);
    return person;
  }

  private void freigabe(long person) {
    jdbc.update(
        "INSERT INTO project_publish_approver (project_id, user_id) VALUES (?, ?)",
        projekt,
        person);
  }

  private int anzahlFreigaben(long person) {
    Integer anzahl =
        jdbc.queryForObject(
            "SELECT count(*) FROM project_publish_approver WHERE project_id = ? AND user_id = ?",
            Integer.class,
            projekt,
            person);
    return anzahl == null ? 0 : anzahl;
  }

  private long zugang(long boardId, String art) {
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

  private static void bestaetige(long auftrag, long person, String weg) {
    jdbc.update(
        "UPDATE publish_order SET state = 'confirmed', confirmed_by = ?, confirmed_at = now(),"
            + " confirmed_via = ? WHERE id = ?",
        person,
        weg,
        auftrag);
  }

  private static Map<String, Object> zeile(long auftrag) {
    return jdbc.queryForMap("SELECT * FROM publish_order WHERE id = ?", auftrag);
  }

  private static long auftrag(long boardId, String lauf) {
    return id(
        "INSERT INTO publish_order (project_id, board_id, run_id, commit_sha, merge_production,"
            + " requested_on, requested_at, expires_at_text, expires_at, creator_access_art,"
            + " creator_access_name) VALUES (?, ?, ?, 'abc123', false, 'rechner',"
            + " '2026-12-11T15:00:00+01:00', '2026-12-11T17:00:00.000+01:00',"
            + " TIMESTAMPTZ '2026-12-11T17:00:00+01:00', 'KIT', 'Kit-Rechner')",
        projekt,
        boardId,
        lauf);
  }

  private static long id(String insert, Object... argumente) {
    Long generated = jdbc.queryForObject(insert + " RETURNING id", Long.class, argumente);
    return generated == null ? 0L : generated;
  }
}
