package org.mwolff.manban.publishorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TransactionRace;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.publishorder.application.PublishApproverService;
import org.mwolff.manban.publishorder.application.StandingConsentNotEligibleException;
import org.mwolff.manban.publishorder.application.StandingConsentService;
import org.mwolff.manban.publishorder.application.ZustimmungsStand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Endgrund;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Die dauerhafte Zustimmung gegen echtes Postgres (Issue #2480, Plan #2477 E3 bis E5, E9, E16):
 * Zustimmen und Entzug, zwei Zustimmungen und Zustimmen und Archivieren überholen sich nicht, in
 * beiden Reihenfolgen. Nach jedem Rennen steht keine offene Zeile ohne Berechtigung oder an einer
 * archivierten Tafel.
 *
 * <p>Den Entzug führt {@link PublishApproverService#entfernen} aus, wie die Anwendung. Archiviert
 * wird mit derselben Anweisung, die {@code BoardService.deleteBoard} beim Festschreiben schickt,
 * aber sofort: Die Persistenz schriebe sie erst beim Commit, und das Rennen braucht die Sperre
 * vorher.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class StandingConsentStoreIT extends AbstractIntegrationTest {

  private static final Bestaetigung.Weg SESSION = Bestaetigung.Weg.SESSION;

  @Autowired private StandingConsentService zustimmungen;
  @Autowired private PublishApproverService approvers;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private DataSource dataSource;

  private long owner;
  private long projekt;
  private long board;

  @BeforeEach
  void legeProjektUndTafelAn() {
    owner = konto("Owner");
    projekt = id("INSERT INTO project (name, owner_user_id) VALUES ('Zustimmung', ?)", owner);
    mitglied(owner, "OWNER");
    board = id("INSERT INTO board (project_id, name) VALUES (?, 'Tafel')", projekt);
  }

  // --- Zustimmen gegen Entzug (E4) -----------------------------------------------------------

  @Test
  @DisplayName("Kommt der Entzug zuerst, wird das wartende Zustimmen abgewiesen")
  void entzugVorDemZustimmen() throws Exception {
    long person = berechtigt("Anna");

    TransactionRace.Result rennen =
        rennen()
            .run(
                () -> approvers.entfernen(owner, projekt, person),
                () -> zustimmungen.zustimmen(person, board, SESSION));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isInstanceOf(StandingConsentNotEligibleException.class);
    assertThat(alleZeilen()).isEmpty();
    keineOffeneZeileOhneBerechtigung();
  }

  @Test
  @DisplayName("Kommt das Zustimmen zuerst, beendet der wartende Entzug die neue Zustimmung")
  void zustimmenVorDemEntzug() throws Exception {
    long person = berechtigt("Anna");

    TransactionRace.Result rennen =
        rennen()
            .run(
                () -> zustimmungen.zustimmen(person, board, SESSION),
                () -> approvers.entfernen(owner, projekt, person));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    assertThat(alleZeilen()).singleElement().satisfies(z -> endetMit(z, "eligibility-lost"));
    keineOffeneZeileOhneBerechtigung();
  }

  // --- Zwei Zustimmungen zugleich (E5) -------------------------------------------------------

  @Test
  @DisplayName("Zwei gleichzeitige Zustimmungen hinterlassen eine offene Zeile, die der ersten")
  void zweiZustimmungenZugleich() throws Exception {
    long erste = berechtigt("Anna");
    long zweite = berechtigt("Ben");
    DauerhafteZustimmung[] antwort = new DauerhafteZustimmung[1];

    TransactionRace.Result rennen =
        rennen()
            .run(
                () -> zustimmungen.zustimmen(erste, board, SESSION),
                () -> antwort[0] = zustimmungen.zustimmen(zweite, board, Bestaetigung.Weg.APP));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    assertThat(alleZeilen())
        .singleElement()
        .satisfies(z -> assertThat(z).containsEntry("given_by", erste));
    assertThat(antwort[0].userId()).isEqualTo(erste);
    assertThat(antwort[0].eligible()).isTrue();
    keineOffeneZeileOhneBerechtigung();
  }

  // --- Zustimmen gegen Archivieren (E16) -----------------------------------------------------

  @Test
  @DisplayName("Kommt das Archivieren zuerst, ist die Tafel für das wartende Zustimmen nicht da")
  void archivierenVorDemZustimmen() throws Exception {
    long person = berechtigt("Anna");

    TransactionRace.Result rennen =
        rennen().run(this::archiviere, () -> zustimmungen.zustimmen(person, board, SESSION));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isInstanceOf(BoardNotFoundException.class);
    assertThat(alleZeilen()).isEmpty();
  }

  @Test
  @DisplayName("Kommt das Zustimmen zuerst, beendet das wartende Archivieren die neue Zustimmung")
  void zustimmenVorDemArchivieren() throws Exception {
    long person = berechtigt("Anna");

    TransactionRace.Result rennen =
        rennen().run(() -> zustimmungen.zustimmen(person, board, SESSION), this::archiviere);

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    assertThat(alleZeilen()).singleElement().satisfies(z -> endetMit(z, "board-archived"));
    keineOffeneZeileOhneBerechtigung();
  }

  // --- Ein zweites Zustimmen (E5) ------------------------------------------------------------

  @Test
  @DisplayName("Eine nicht mehr zählende offene Zeile wird beim Zustimmen einer zweiten beendet")
  void eineNichtMehrZaehlendeZeileWirdErsetzt() {
    long erste = berechtigt("Anna");
    long zweite = berechtigt("Ben");
    long alt = zustimmungen.zustimmen(erste, board, SESSION).id();
    // Direkt in der Datenbank: Ohne den Rollenwechsel der Anwendung bleibt der Listeneintrag.
    jdbc.update(
        "UPDATE project_membership SET role = 'VIEWER' WHERE project_id = ? AND user_id = ?",
        projekt,
        erste);
    assertThat(zustimmungen.lesen(owner, board).consent().eligible()).isFalse();

    DauerhafteZustimmung neu = zustimmungen.zustimmen(zweite, board, Bestaetigung.Weg.APP);

    assertThat(neu.userId()).isEqualTo(zweite);
    assertThat(neu.weg()).isEqualTo(Bestaetigung.Weg.APP);
    assertThat(neu.eligible()).isTrue();
    Map<String, Object> beendet = zeile(alt);
    assertThat(beendet)
        .containsEntry("end_reason", "eligibility-lost")
        .containsEntry("ended_by", null)
        .containsEntry("ended_via", null);
    assertThat(zustimmungen.lesen(owner, board).verlauf())
        .extracting(DauerhafteZustimmung::id)
        .containsExactly(neu.id(), alt);
    keineOffeneZeileOhneBerechtigung();
  }

  @Test
  @DisplayName("Ein zweites Zustimmen bei zählender Zustimmung ändert den Verlauf nicht")
  void einZweitesZustimmenAendertNichts() {
    long erste = berechtigt("Anna");
    long zweite = berechtigt("Ben");
    DauerhafteZustimmung bestehend = zustimmungen.zustimmen(erste, board, SESSION);

    DauerhafteZustimmung antwort = zustimmungen.zustimmen(zweite, board, SESSION);
    DauerhafteZustimmung nochmal = zustimmungen.zustimmen(erste, board, SESSION);

    assertThat(antwort).isEqualTo(bestehend);
    assertThat(nochmal).isEqualTo(bestehend);
    assertThat(alleZeilen()).hasSize(1);
  }

  // --- Lesen über den Speicher (E3, E9) ------------------------------------------------------

  @Test
  @DisplayName("Lesen nennt Stand, Verlauf mit Personen und die Angaben der lesenden Person")
  void lesenNenntStandUndVerlauf() {
    long anna = berechtigt("Anna");
    long viewer = konto("Vera");
    mitglied(viewer, "VIEWER");
    DauerhafteZustimmung erste = zustimmungen.zustimmen(anna, board, SESSION);
    zustimmungen.widerrufen(owner, board, Bestaetigung.Weg.APP);

    ZustimmungsStand nachWiderruf = zustimmungen.lesen(viewer, board);

    assertThat(nachWiderruf.consent()).isNull();
    assertThat(nachWiderruf.available()).isTrue();
    assertThat(nachWiderruf.approversDefined()).isTrue();
    assertThat(nachWiderruf.mayConsent()).isFalse();
    assertThat(nachWiderruf.mayRevoke()).isFalse();
    DauerhafteZustimmung widerrufen = nachWiderruf.verlauf().getFirst();
    assertThat(widerrufen.id()).isEqualTo(erste.id());
    assertThat(widerrufen.name()).isEqualTo("Anna");
    assertThat(widerrufen.eligible()).isFalse();
    assertThat(widerrufen.ende()).isNotNull();
    assertThat(widerrufen.ende().grund()).isEqualTo(Endgrund.REVOKED);
    assertThat(widerrufen.ende().userId()).isEqualTo(owner);
    assertThat(widerrufen.ende().name()).isEqualTo("Owner");
    assertThat(widerrufen.ende().weg()).isEqualTo(Bestaetigung.Weg.APP);
    assertThat(widerrufen.ende().at()).isAfterOrEqualTo(widerrufen.at());

    DauerhafteZustimmung zweite = zustimmungen.zustimmen(anna, board, Bestaetigung.Weg.APP);
    ZustimmungsStand nachZustimmung = zustimmungen.lesen(anna, board);

    assertThat(nachZustimmung.consent()).isEqualTo(zweite);
    assertThat(nachZustimmung.mayConsent()).isTrue();
    assertThat(nachZustimmung.mayRevoke()).isTrue();
    assertThat(nachZustimmung.verlauf())
        .extracting(DauerhafteZustimmung::id)
        .containsExactly(zweite.id(), erste.id());
  }

  @Test
  @DisplayName("Eine unbekannte Tafel ist nicht da")
  void eineUnbekannteTafelIstNichtDa() {
    long unbekannt = board + 1_000_000L;

    assertThatThrownBy(() -> zustimmungen.lesen(owner, unbekannt))
        .isInstanceOf(BoardNotFoundException.class);
  }

  // --- Hilfen --------------------------------------------------------------------------------

  private TransactionRace rennen() {
    return new TransactionRace(transactionManager, dataSource);
  }

  private void archiviere() {
    jdbc.update("UPDATE board SET archived_at = now() WHERE id = ?", board);
  }

  /**
   * Keine offene Zeile der Tafel, deren Person nicht berechtigt ist oder deren Tafel archiviert.
   */
  private void keineOffeneZeileOhneBerechtigung() {
    Integer verwaist =
        jdbc.queryForObject(
            "SELECT count(*) FROM publish_standing_consent c JOIN board b ON b.id = c.board_id"
                + " WHERE c.board_id = ? AND c.ended_at IS NULL AND (b.archived_at IS NOT NULL"
                + " OR NOT EXISTS (SELECT 1 FROM project_publish_approver a"
                + " JOIN project_membership m ON m.project_id = a.project_id"
                + " AND m.user_id = a.user_id JOIN app_user u ON u.id = a.user_id"
                + " WHERE a.project_id = c.project_id AND a.user_id = c.given_by"
                + " AND m.role <> 'VIEWER' AND u.disabled_at IS NULL))",
            Integer.class,
            board);
    assertThat(verwaist).isZero();
  }

  private static void endetMit(Map<String, Object> zeile, String grund) {
    assertThat(zeile).containsEntry("end_reason", grund);
    assertThat(zeile.get("ended_at")).isNotNull();
  }

  private List<Map<String, Object>> alleZeilen() {
    return jdbc.queryForList(
        "SELECT * FROM publish_standing_consent WHERE board_id = ? ORDER BY id", board);
  }

  private Map<String, Object> zeile(long id) {
    return jdbc.queryForMap("SELECT * FROM publish_standing_consent WHERE id = ?", id);
  }

  private long berechtigt(String name) {
    long person = konto(name);
    mitglied(person, "MEMBER");
    approvers.hinzufuegen(owner, projekt, person);
    return person;
  }

  private long konto(String name) {
    return id(
        "INSERT INTO app_user (email, display_name) VALUES (?, ?)",
        UUID.randomUUID() + "@example.invalid",
        name);
  }

  private void mitglied(long person, String rolle) {
    jdbc.update(
        "INSERT INTO project_membership (project_id, user_id, role) VALUES (?, ?, ?)",
        projekt,
        person,
        rolle);
  }

  private long id(String insert, Object... argumente) {
    Long generated = jdbc.queryForObject(insert + " RETURNING id", Long.class, argumente);
    return generated == null ? 0L : generated;
  }
}
