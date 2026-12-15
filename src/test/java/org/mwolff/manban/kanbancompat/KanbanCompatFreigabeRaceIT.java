package org.mwolff.manban.kanbancompat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TransactionRace;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.auth.application.AppUserRepository;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.ColumnView;
import org.mwolff.manban.card.application.CardMoveService;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.card.application.CardService;
import org.mwolff.manban.card.application.LabelAction;
import org.mwolff.manban.card.application.LabelService;
import org.mwolff.manban.card.domain.Label;
import org.mwolff.manban.kanbancompat.application.KanbanCompatService;
import org.mwolff.manban.kanbancompat.application.PruefZugangRegelException;
import org.mwolff.manban.project.application.ProjectRepository;
import org.mwolff.manban.project.domain.Project;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Stellt gegen echtes PostgreSQL den Angriff mit einem kompromittierten Zugang der Prüfung nach
 * (Issue #2425): Er ersetzt die Beschreibung einer Prüfkarte in dem Augenblick, in dem ein Mensch
 * sie freigibt. Die Beschreibung ist der Auftrag, den ein Sprachmodell nach der Freigabe ausführt.
 *
 * <p>{@link TransactionRace#run} erzwingt die Lage deterministisch: Der zweite Aufruf muss
 * nachweislich auf einer Sperre warten, sonst schlägt der Lauf fehl. Jeder Weg der Freigabe ({@link
 * Freigabe}) läuft in beiden Reihenfolgen.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class KanbanCompatFreigabeRaceIT extends AbstractIntegrationTest {

  private static final String PRUEFKARTE = "Mutations-Überlebende in src/A.java";
  private static final String GEPRUEFT = "Geprüfter Auftrag";
  private static final String FREMD = "Fremder Auftrag";
  private static final String FREIGABE_LABEL = "kit:nightrun";
  private static final String ANDERES_LABEL = "bald";
  private static final AtomicInteger LAUFENDE_NUMMER = new AtomicInteger();

  /** Die Wege, auf denen ein Mensch eine Karte im Backlog freigibt. */
  enum Freigabe {
    VERSCHIEBEN,
    STATUS,
    LABEL_SETZEN,
    LABELS_ERSETZEN,
    LABEL_MASSENAKTION,
    LABEL_UMBENENNEN
  }

  @Autowired private KanbanCompatService kanban;
  @Autowired private CardService cardService;
  @Autowired private CardMoveService moveService;
  @Autowired private BoardService boardService;
  @Autowired private LabelService labelService;
  @Autowired private AppUserRepository users;
  @Autowired private ProjectRepository projects;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private DataSource dataSource;
  @Autowired private EntityManager entityManager;

  private long mensch;
  private long projektId;
  private long boardId;
  private long karteId;

  @BeforeEach
  void legePruefkarteImBacklogAn() {
    String mail = "race-freigabe-" + LAUFENDE_NUMMER.incrementAndGet() + "@example.com";
    mensch = users.save(new AppUser(null, mail, "A", true, PlatformRole.ADMIN)).requireId();
    projektId =
        projects
            .save(new Project(null, "Rennen", mensch, Instant.now(), null, false, null))
            .requireId();
    boardId = boardService.createBoard(mensch, projektId, "Brett").id();
    karteId =
        cardService
            .create(mensch, boardId, spalte("Backlog"), PRUEFKARTE, GEPRUEFT, null, null)
            .id();
    labelService.create(mensch, boardId, FREIGABE_LABEL, "#f00");
    labelService.create(mensch, boardId, ANDERES_LABEL, "#0f0");
    labelService.addToCard(mensch, karteId, ANDERES_LABEL);
  }

  /** Der Angriff: Die Freigabe läuft schon, der Zugang der Prüfung schreibt dazwischen. */
  @ParameterizedTest
  @EnumSource(Freigabe.class)
  void eineLaufendeFreigabeBehaeltDenGeprueftenAuftrag(Freigabe weg) throws Exception {
    TransactionRace.Result rennen = rennen(() -> freigeben(weg), () -> ergaenzen(FREMD));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isInstanceOf(PruefZugangRegelException.class);
    assertThat(beschreibung()).isEqualTo(GEPRUEFT);
    erwarteFreigegeben(weg);
  }

  /**
   * Die Gegenrichtung: Schreibt der Zugang zuerst, wartet die Freigabe auf das Ende des Schreibens.
   * Danach steht der Auftrag fest.
   */
  @ParameterizedTest
  @EnumSource(Freigabe.class)
  void eineFreigabeWartetAufDasLaufendeErgaenzen(Freigabe weg) throws Exception {
    TransactionRace.Result rennen = rennen(() -> ergaenzen("Ergänzt"), () -> freigeben(weg));

    assertThat(rennen.firstFailure()).isNull();
    assertThat(rennen.secondFailure()).isNull();
    erwarteFreigegeben(weg);
    assertThatThrownBy(() -> ergaenzen(FREMD)).isInstanceOf(PruefZugangRegelException.class);
    assertThat(beschreibung()).isEqualTo("Ergänzt");
  }

  /**
   * Die Sperre greift nur auf dem gebundenen Board: Eine fremde Karte hält der Zugang nicht auf.
   */
  @Test
  void eineKarteEinesAnderenBoardsSperrtDerZugangNicht() throws Exception {
    long anderesBoard = boardService.createBoard(mensch, projektId, "Anderes").id();
    KanbanPrincipal fremderZugang = pruefung(anderesBoard);

    TransactionRace.Result rennen =
        new TransactionRace(transactionManager, dataSource)
            .runUnblocked(
                () ->
                    assertThatThrownBy(
                            () -> kanban.update(fremderZugang, karteId, PRUEFKARTE, FREMD))
                        .isInstanceOf(CardNotFoundException.class),
                () -> freigeben(Freigabe.VERSCHIEBEN));

    assertThat(rennen.secondFailure()).isNull();
    assertThat(beschreibung()).isEqualTo(GEPRUEFT);
    erwarteFreigegeben(Freigabe.VERSCHIEBEN);
  }

  // --- Hilfen ----------------------------------------------------------------------------------

  private TransactionRace.Result rennen(Runnable zuerst, Runnable danach) throws Exception {
    return new TransactionRace(transactionManager, dataSource).run(zuerst, danach);
  }

  /**
   * Gibt die Karte frei und schreibt die Änderung sofort: JPA schriebe das Umbenennen sonst erst
   * beim Commit, den {@link TransactionRace} zurückhält.
   */
  private void freigeben(Freigabe weg) {
    schritt(weg).run();
    entityManager.flush();
  }

  private Runnable schritt(Freigabe weg) {
    return switch (weg) {
      case VERSCHIEBEN -> () -> moveService.move(mensch, karteId, spalte("Ready"), 0);
      case STATUS -> () -> moveService.setStatus(mensch, karteId, "READY");
      case LABEL_SETZEN -> () -> labelService.addToCard(mensch, karteId, FREIGABE_LABEL);
      case LABELS_ERSETZEN ->
          () ->
              cardService.setLabels(
                  mensch, karteId, List.of(label(ANDERES_LABEL), label(FREIGABE_LABEL)));
      case LABEL_MASSENAKTION ->
          () ->
              cardService.bulkLabels(
                  mensch, List.of(karteId), label(FREIGABE_LABEL), LabelAction.ADD);
      case LABEL_UMBENENNEN ->
          () -> labelService.update(mensch, label(ANDERES_LABEL), "kit:night", "#0f0", null);
    };
  }

  private void ergaenzen(String text) {
    kanban.update(pruefung(boardId), karteId, PRUEFKARTE, text);
  }

  private KanbanPrincipal pruefung(long board) {
    return new KanbanPrincipal(mensch, 1L, projektId, board, "Build-Dienst", false, false, true);
  }

  private void erwarteFreigegeben(Freigabe weg) {
    if (weg == Freigabe.VERSCHIEBEN || weg == Freigabe.STATUS) {
      assertThat(status()).isEqualTo("READY");
    } else {
      assertThat(labels())
          .contains(weg == Freigabe.LABEL_UMBENENNEN ? "kit:night" : FREIGABE_LABEL);
    }
  }

  private List<String> labels() {
    Map<Long, List<String>> namen = labelService.namesByCard(boardId, List.of(karteId));
    return namen.getOrDefault(karteId, List.of());
  }

  private long label(String name) {
    return labelService.list(mensch, boardId).stream()
        .filter(l -> name.equals(l.name()))
        .map(Label::requireId)
        .findFirst()
        .orElseThrow();
  }

  private long spalte(String name) {
    return boardService.listColumns(boardId).stream()
        .filter(s -> name.equals(s.name()))
        .map(ColumnView::id)
        .findFirst()
        .orElseThrow();
  }

  /** Direkt per SQL: Die Erwartung prüft den Datenbankstand, nicht die Sicht der Anwendung. */
  private String beschreibung() {
    return spaltenwert("description");
  }

  private String status() {
    return spaltenwert("status");
  }

  private String spaltenwert(String feld) {
    return String.valueOf(
        new JdbcTemplate(dataSource)
            .queryForMap("SELECT description, status FROM card WHERE id = ?", karteId)
            .get(feld));
  }
}
