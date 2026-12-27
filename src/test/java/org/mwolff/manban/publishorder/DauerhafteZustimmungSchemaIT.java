package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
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
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Verifiziert {@code V89__dauerhafte_zustimmung.sql} (Issue #2479, Plan #2477 E1, E2, E14, E16):
 * höchstens eine offene Zustimmung je Tafel, vollständige Enden, und vier Trigger beenden eine
 * offene Zustimmung endgültig, sobald die Person ihre Berechtigung verliert oder die Tafel
 * archiviert wird.
 *
 * <p>Eigener Container, um bis {@code V89} zu migrieren. Den Wechsel zu Viewer führt die Anwendung
 * als Löschen des Listeneintrags aus ({@code FreigabeViewerListener}); der Test macht dasselbe in
 * einer Transaktion.
 */
// PMD.TooManyMethods: Je Regel und je Weg des Verlusts ein Test, damit ein Fehlschlag seine Regel
// aus V89 nennt (Issue #2479, Akzeptanzkriterium).
@SuppressWarnings("PMD.TooManyMethods")
class DauerhafteZustimmungSchemaIT {

  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16.16");

  private static final String EINDEUTIG_OFFEN = "uq_publish_standing_consent_open";
  private static final String PRUEFUNG_ENDE = "ck_publish_standing_consent_end";
  private static final String PRUEFUNG_WEG_BEGINN = "ck_publish_standing_consent_given_via";
  private static final String PRUEFUNG_WEG_ENDE = "ck_publish_standing_consent_ended_via";
  private static final String PRUEFUNG_GRUND = "ck_publish_standing_consent_end_reason";
  private static final String VERLUST = "eligibility-lost";
  private static final String ARCHIVIERT = "board-archived";
  private static final String WIDERRUFEN = "revoked";
  private static final String SPALTE_GRUND = "end_reason";
  private static final String SPALTE_ENDE = "ended_at";

  private static JdbcTemplate jdbc;
  private static TransactionTemplate transaktion;
  private static long besitzer;

  private long projekt;
  private long board;

  static {
    POSTGRES.start();
  }

  @BeforeAll
  static void migriere() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    transaktion = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    migriereBis(dataSource, "89");
    besitzer = konto();
  }

  @BeforeEach
  void legeProjektUndBoardAn() {
    projekt = neuesProjekt();
    board = neuesBoard(projekt);
  }

  // --- Eindeutigkeit und Prüfbedingungen (E1) -----------------------------------------------

  @Test
  void eineNeueZustimmungIstOffen() {
    long person = berechtigt(projekt);

    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    assertThat(zeile(zustimmung))
        .containsEntry(SPALTE_ENDE, null)
        .containsEntry(SPALTE_GRUND, null);
  }

  @Test
  void eineZweiteOffeneZustimmungJeTafelVerletztDenTeilindex() {
    stimmeZu(projekt, board, berechtigt(projekt), "SESSION");
    long zweite = berechtigt(projekt);

    assertThatThrownBy(() -> stimmeZu(projekt, board, zweite, "APP"))
        .isInstanceOf(DuplicateKeyException.class)
        .hasMessageContaining(EINDEUTIG_OFFEN);
  }

  @Test
  void nachDemEndeDerErstenIstEineNeueMoeglich() {
    long person = berechtigt(projekt);
    long erste = stimmeZu(projekt, board, person, "SESSION");
    widerrufe(erste, person, "SESSION");

    long neue = stimmeZu(projekt, board, person, "APP");

    assertThat(offeneZustimmungen(board)).containsExactly(neue);
  }

  @Test
  void offeneZustimmungenAnZweiTafelnSindMoeglich() {
    long person = berechtigt(projekt);
    long anderes = neuesBoard(projekt);
    stimmeZu(projekt, board, person, "SESSION");

    stimmeZu(projekt, anderes, person, "SESSION");

    assertThat(offeneZustimmungen(anderes)).hasSize(1);
  }

  @Test
  void einWiderrufHaeltZeitPersonWegUndGrund() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "APP");

    widerrufe(zustimmung, person, "APP");

    assertThat(zeile(zustimmung))
        .containsEntry("ended_by", person)
        .containsEntry("ended_via", "APP")
        .containsEntry(SPALTE_GRUND, WIDERRUFEN);
    assertThat(zeile(zustimmung).get(SPALTE_ENDE)).isNotNull();
  }

  @Test
  void einEndeOhneGrundVerletztDiePruefbedingung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_standing_consent SET ended_at = now() WHERE id = ?",
                    zustimmung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ENDE);
  }

  @Test
  void einGrundOhneZeitVerletztDiePruefbedingung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_standing_consent SET end_reason = 'revoked' WHERE id = ?",
                    zustimmung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ENDE);
  }

  @Test
  void eineOffeneZustimmungMitWiderrufendemVerletztDiePruefbedingung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_standing_consent SET ended_by = ? WHERE id = ?",
                    person,
                    zustimmung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ENDE);
  }

  @Test
  void eineOffeneZustimmungMitWegDesEndesVerletztDiePruefbedingung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_standing_consent SET ended_via = 'APP' WHERE id = ?",
                    zustimmung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_ENDE);
  }

  @Test
  void einEndeOhnePersonUndWegIstErlaubt() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    jdbc.update(
        "UPDATE publish_standing_consent SET ended_at = now(), end_reason = 'eligibility-lost'"
            + " WHERE id = ?",
        zustimmung);

    assertThat(zeile(zustimmung)).containsEntry(SPALTE_GRUND, VERLUST);
  }

  @Test
  void einUnbekannterWegDesBeginnsVerletztDiePruefbedingung() {
    long person = berechtigt(projekt);

    assertThatThrownBy(() -> stimmeZu(projekt, board, person, "KIT"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_WEG_BEGINN);
  }

  @Test
  void einUnbekannterWegDesEndesVerletztDiePruefbedingung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    assertThatThrownBy(() -> widerrufe(zustimmung, person, "MAIL"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_WEG_ENDE);
  }

  @Test
  void einUnbekannterGrundVerletztDiePruefbedingung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE publish_standing_consent SET ended_at = now(), end_reason = 'weil'"
                        + " WHERE id = ?",
                    zustimmung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(PRUEFUNG_GRUND);
  }

  @Test
  void alleGruendeUndWegeAusDemPlanSindErlaubt() {
    long person = berechtigt(projekt);

    for (String grund : new String[] {WIDERRUFEN, VERLUST, ARCHIVIERT}) {
      for (String weg : new String[] {"SESSION", "APP"}) {
        long zustimmung = stimmeZu(projekt, board, person, weg);
        jdbc.update(
            "UPDATE publish_standing_consent SET ended_at = now(), ended_via = ?, end_reason = ?"
                + " WHERE id = ?",
            weg,
            grund,
            zustimmung);
      }
    }

    assertThat(alleZustimmungen(board)).hasSize(6);
  }

  // --- Ende durch Verlust der Berechtigung (E2) ---------------------------------------------

  @Test
  void dasEntfernenVonDerListeBeendetDieZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    nimmVonDerListe(projekt, person);

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
  }

  @Test
  void derWechselZuViewerBeendetDieZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    transaktion.executeWithoutResult(
        status -> {
          jdbc.update(
              "UPDATE project_membership SET role = 'VIEWER' WHERE project_id = ? AND user_id = ?",
              projekt,
              person);
          nimmVonDerListe(projekt, person);
        });

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
  }

  @Test
  void derAustrittAusDemProjektBeendetDieZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "APP");

    jdbc.update(
        "DELETE FROM project_membership WHERE project_id = ? AND user_id = ?", projekt, person);

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
  }

  @Test
  void dieKontosperreBeendetDieZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    sperre(person);

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
  }

  @Test
  void dasLoeschenDesKontosBeendetDieZustimmungUndLeertDenVerweis() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");

    jdbc.update("DELETE FROM app_user WHERE id = ?", person);

    assertThat(zeile(zustimmung))
        .containsEntry(SPALTE_GRUND, VERLUST)
        .containsEntry("given_by", null);
    assertThat(zeile(zustimmung).get(SPALTE_ENDE)).isNotNull();
  }

  @Test
  void dasArchivierenDerTafelBeendetDieZustimmung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");

    archiviere(board);

    assertThat(beendetMit(zustimmung)).isEqualTo(ARCHIVIERT);
  }

  @Test
  void dasEndeLiegtNieVorDemBeginn() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");
    jdbc.update(
        "UPDATE publish_standing_consent SET given_at = now() + interval '1 day' WHERE id = ?",
        zustimmung);

    sperre(person);

    assertThat(
            jdbc.queryForObject(
                "SELECT ended_at = given_at FROM publish_standing_consent WHERE id = ?",
                Boolean.class,
                zustimmung))
        .isTrue();
  }

  @Test
  void eineBeendeteZustimmungBehaeltIhrEndeBeimSpaeterenVerlust() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");
    widerrufe(zustimmung, person, "SESSION");

    sperre(person);

    assertThat(beendetMit(zustimmung)).isEqualTo(WIDERRUFEN);
  }

  @Test
  void derVerlustBeiEinerPersonLaesstAndereZustimmungenOffen() {
    long person = berechtigt(projekt);
    long andere = berechtigt(projekt);
    long andereTafel = neuesBoard(projekt);
    long eigene = stimmeZu(projekt, board, person, "SESSION");
    long fremde = stimmeZu(projekt, andereTafel, andere, "SESSION");

    nimmVonDerListe(projekt, person);

    assertThat(beendetMit(eigene)).isEqualTo(VERLUST);
    assertThat(beendetMit(fremde)).isNull();
  }

  @Test
  void dasEntfernenVonDerListeLaesstZustimmungenInAnderenProjektenOffen() {
    long person = berechtigt(projekt);
    long anderesProjekt = neuesProjekt();
    long anderesBoard = neuesBoard(anderesProjekt);
    mitglied(anderesProjekt, person, "MEMBER");
    freigabe(anderesProjekt, person);
    long hier = stimmeZu(projekt, board, person, "SESSION");
    long dort = stimmeZu(anderesProjekt, anderesBoard, person, "SESSION");

    nimmVonDerListe(projekt, person);

    assertThat(beendetMit(hier)).isEqualTo(VERLUST);
    assertThat(beendetMit(dort)).isNull();
  }

  @Test
  void dasArchivierenLaesstZustimmungenAndererTafelnOffen() {
    long person = berechtigt(projekt);
    long andereTafel = neuesBoard(projekt);
    stimmeZu(projekt, board, person, "SESSION");
    long andere = stimmeZu(projekt, andereTafel, person, "SESSION");

    archiviere(board);

    assertThat(beendetMit(andere)).isNull();
  }

  // --- Kein Wiederaufleben (Fachliche Quelle #2476, Kriterium 6; E16) -----------------------

  @Test
  void dieRueckkehrAufDieListeOeffnetKeineBeendeteZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");
    nimmVonDerListe(projekt, person);

    freigabe(projekt, person);

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
    assertThat(offeneZustimmungen(board)).isEmpty();
  }

  @Test
  void dasEntsperrenOeffnetKeineBeendeteZustimmung() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");
    sperre(person);

    jdbc.update("UPDATE app_user SET disabled_at = NULL WHERE id = ?", person);

    assertThat(beendetMit(zustimmung)).isEqualTo(VERLUST);
    assertThat(offeneZustimmungen(board)).isEmpty();
  }

  @Test
  void dasWiederherstellenDerTafelOeffnetKeineBeendeteZustimmung() {
    long zustimmung = stimmeZu(projekt, board, berechtigt(projekt), "SESSION");
    archiviere(board);

    jdbc.update("UPDATE board SET archived_at = NULL WHERE id = ?", board);

    assertThat(beendetMit(zustimmung)).isEqualTo(ARCHIVIERT);
    assertThat(offeneZustimmungen(board)).isEmpty();
  }

  @Test
  void nachDerRueckkehrKannDiePersonNeuZustimmen() {
    long person = berechtigt(projekt);
    stimmeZu(projekt, board, person, "SESSION");
    sperre(person);
    jdbc.update("UPDATE app_user SET disabled_at = NULL WHERE id = ?", person);

    long neue = stimmeZu(projekt, board, person, "SESSION");

    assertThat(offeneZustimmungen(board)).containsExactly(neue);
  }

  // --- Löschen läuft durch (E14) ------------------------------------------------------------

  @Test
  void dasLoeschenDesKontosDerWiderrufendenPersonLaeuftDurch() {
    long zustimmende = berechtigt(projekt);
    long widerrufende = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, zustimmende, "SESSION");
    widerrufe(zustimmung, widerrufende, "APP");

    jdbc.update("DELETE FROM app_user WHERE id = ?", widerrufende);

    assertThat(zeile(zustimmung))
        .containsEntry("ended_by", null)
        .containsEntry(SPALTE_GRUND, WIDERRUFEN)
        .containsEntry("given_by", zustimmende);
  }

  @Test
  void dasLoeschenDesKontosNachDemWiderrufLaeuftDurch() {
    long person = berechtigt(projekt);
    long zustimmung = stimmeZu(projekt, board, person, "SESSION");
    widerrufe(zustimmung, person, "SESSION");

    jdbc.update("DELETE FROM app_user WHERE id = ?", person);

    assertThat(zeile(zustimmung))
        .containsEntry("given_by", null)
        .containsEntry("ended_by", null)
        .containsEntry(SPALTE_GRUND, WIDERRUFEN);
  }

  @Test
  void dasLoeschenDesBoardsLoeschtSeineZustimmungen() {
    long person = berechtigt(projekt);
    long erste = stimmeZu(projekt, board, person, "SESSION");
    widerrufe(erste, person, "SESSION");
    stimmeZu(projekt, board, person, "SESSION");

    jdbc.update("DELETE FROM board WHERE id = ?", board);

    assertThat(alleZustimmungen(board)).isEmpty();
  }

  @Test
  void dasLoeschenDesProjektsLoeschtSeineZustimmungen() {
    long person = berechtigt(projekt);
    long zweitesBoard = neuesBoard(projekt);
    stimmeZu(projekt, board, person, "SESSION");
    stimmeZu(projekt, zweitesBoard, person, "APP");

    jdbc.update("DELETE FROM project WHERE id = ?", projekt);

    assertThat(alleZustimmungen(board)).isEmpty();
    assertThat(alleZustimmungen(zweitesBoard)).isEmpty();
  }

  // --- Hilfen -------------------------------------------------------------------------------

  private static void migriereBis(DataSource dataSource, String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  private static long konto() {
    return id(
        "INSERT INTO app_user (email, display_name) VALUES (?, 'K')",
        UUID.randomUUID() + "@example.invalid");
  }

  private static long neuesProjekt() {
    return id("INSERT INTO project (name, owner_user_id) VALUES ('P', ?)", besitzer);
  }

  private static long neuesBoard(long projektId) {
    return id("INSERT INTO board (project_id, name) VALUES (?, 'B')", projektId);
  }

  private static void mitglied(long projektId, long person, String rolle) {
    jdbc.update(
        "INSERT INTO project_membership (project_id, user_id, role) VALUES (?, ?, ?)",
        projektId,
        person,
        rolle);
  }

  private static void freigabe(long projektId, long person) {
    jdbc.update(
        "INSERT INTO project_publish_approver (project_id, user_id) VALUES (?, ?)",
        projektId,
        person);
  }

  private static long berechtigt(long projektId) {
    long person = konto();
    mitglied(projektId, person, "MEMBER");
    freigabe(projektId, person);
    return person;
  }

  private static void nimmVonDerListe(long projektId, long person) {
    jdbc.update(
        "DELETE FROM project_publish_approver WHERE project_id = ? AND user_id = ?",
        projektId,
        person);
  }

  private static void sperre(long person) {
    jdbc.update("UPDATE app_user SET disabled_at = now() WHERE id = ?", person);
  }

  private static void archiviere(long boardId) {
    jdbc.update("UPDATE board SET archived_at = now() WHERE id = ?", boardId);
  }

  private static long stimmeZu(long projektId, long boardId, long person, String weg) {
    return id(
        "INSERT INTO publish_standing_consent (project_id, board_id, given_by, given_via)"
            + " VALUES (?, ?, ?, ?)",
        projektId,
        boardId,
        person,
        weg);
  }

  private static void widerrufe(long zustimmung, long person, String weg) {
    jdbc.update(
        "UPDATE publish_standing_consent SET ended_at = now(), ended_by = ?, ended_via = ?,"
            + " end_reason = 'revoked' WHERE id = ?",
        person,
        weg,
        zustimmung);
  }

  private static Map<String, Object> zeile(long zustimmung) {
    return jdbc.queryForMap("SELECT * FROM publish_standing_consent WHERE id = ?", zustimmung);
  }

  /** Grund des Endes, {@code null} für eine offene Zustimmung; ein Ende trägt stets eine Zeit. */
  private static String beendetMit(long zustimmung) {
    Map<String, Object> zeile = zeile(zustimmung);
    assertThat(zeile.get(SPALTE_ENDE) == null).isEqualTo(zeile.get(SPALTE_GRUND) == null);
    return (String) zeile.get(SPALTE_GRUND);
  }

  private static List<Long> offeneZustimmungen(long boardId) {
    return jdbc.queryForList(
        "SELECT id FROM publish_standing_consent WHERE board_id = ? AND ended_at IS NULL",
        Long.class,
        boardId);
  }

  private static List<Long> alleZustimmungen(long boardId) {
    return jdbc.queryForList(
        "SELECT id FROM publish_standing_consent WHERE board_id = ?", Long.class, boardId);
  }

  private static long id(String insert, Object... argumente) {
    Long generated = jdbc.queryForObject(insert + " RETURNING id", Long.class, argumente);
    return generated == null ? 0L : generated;
  }
}
