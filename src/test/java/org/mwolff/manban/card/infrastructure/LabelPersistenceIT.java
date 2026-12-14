package org.mwolff.manban.card.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.card.application.CardLabelRepository;
import org.mwolff.manban.card.application.LabelRepository;
import org.mwolff.manban.card.domain.Label;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Adapter-Test für Labels (LabelRepository) und die Zuordnung (card_label). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LabelPersistenceIT extends AbstractIntegrationTest {

  @Autowired private LabelRepository labels;
  @Autowired private CardLabelRepository cardLabels;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transaktion;

  private long boardId;
  private long columnId;
  private long cardId;

  @BeforeEach
  void seed() {
    long userId =
        insert(
            "INSERT INTO app_user (email, display_name) "
                + "VALUES ('a@example.com', 'A') RETURNING id");
    long projectId =
        insert(
            "INSERT INTO project (name, owner_user_id) VALUES ('P', " + userId + ") RETURNING id");
    boardId =
        insert("INSERT INTO board (project_id, name) VALUES (" + projectId + ", 'B') RETURNING id");
    columnId =
        insert(
            "INSERT INTO board_column (board_id, name, position) VALUES ("
                + boardId
                + ", 'Ready', 0) RETURNING id");
    cardId =
        insert(
            "INSERT INTO card (board_id, column_id, number, title, position_in_column) "
                + "VALUES ("
                + boardId
                + ", "
                + columnId
                + ", 1, 'A', 0) RETURNING id");
  }

  private long insert(String sql) {
    Long id = jdbc.queryForObject(sql, Long.class);
    return id == null ? 0L : id;
  }

  @Test
  void saveFindAndDeleteLabels() {
    Label saved = labels.save(new Label(null, boardId, "Bug", "#f00", false));
    assertThat(saved.id()).isNotNull();
    assertThat(labels.findById(saved.requireId())).isPresent();
    assertThat(labels.existsByBoardIdAndName(boardId, "Bug")).isTrue();
    assertThat(labels.existsByBoardIdAndName(boardId, "Ux")).isFalse();
    assertThat(labels.findByBoardId(boardId)).extracting(Label::name).containsExactly("Bug");

    labels.deleteById(saved.requireId());
    assertThat(labels.findByBoardId(boardId)).isEmpty();
  }

  /**
   * Die Migration V28 ist rein additiv: Ein Label, das ohne die neue Spalte angelegt wird — wie
   * jeder Bestand, den die Migration vorfand —, steht auf {@code false}. Der Standard "nicht
   * zählen" verhindert, dass eine Migration auf jedem Bestandsboard stillschweigend alle Labels auf
   * die Kacheln holt.
   */
  @Test
  void existingLabelsDefaultToNotCountingOnEpicTile() {
    long legacy =
        insert(
            "INSERT INTO label (board_id, name, color) VALUES ("
                + boardId
                + ", 'Bestand', '#ccc') RETURNING id");

    assertThat(labels.findById(legacy)).get().extracting(Label::countOnEpicTile).isEqualTo(false);
  }

  @Test
  void countOnEpicTileSurvivesRoundTrip() {
    Label saved = labels.save(new Label(null, boardId, "Zaehlt", "#0f0", true));

    assertThat(labels.findById(saved.requireId()))
        .get()
        .extracting(Label::countOnEpicTile)
        .isEqualTo(true);
    assertThat(labels.findByBoardId(boardId))
        .extracting(Label::countOnEpicTile)
        .containsExactly(true);
  }

  /** Nur die Farbe ändert sich, und gemeldet wird nur eine tatsächliche Änderung (Issue #2381). */
  @Test
  void setzeFarbeAendertNurDieFarbeUndMeldetNurEineAenderung() {
    long zweitesBoard =
        insert(
            "INSERT INTO board (project_id, name) SELECT project_id, 'C' FROM board WHERE id = "
                + boardId
                + " RETURNING id");
    long bug = labels.save(new Label(null, boardId, "Bug", "#f00", true)).requireId();
    long ux = labels.save(new Label(null, boardId, "Ux", "#0f0", false)).requireId();
    long andererBug = labels.save(new Label(null, zweitesBoard, "Bug", "#f00", false)).requireId();

    assertThat(setzeFarbe("Bug", "#00f")).isTrue();
    assertThat(setzeFarbe("Bug", "#00f")).isFalse();
    assertThat(setzeFarbe("Fehlt", "#00f")).isFalse();

    assertThat(labels.findById(bug)).contains(new Label(bug, boardId, "Bug", "#00f", true));
    assertThat(labels.findById(ux)).get().extracting(Label::color).isEqualTo("#0f0");
    assertThat(labels.findById(andererBug)).get().extracting(Label::color).isEqualTo("#f00");
  }

  private boolean setzeFarbe(String name, String farbe) {
    return Boolean.TRUE.equals(
        transaktion.execute(status -> labels.setzeFarbe(boardId, name, farbe)));
  }

  @Test
  void replaceAndFindCardLabels() {
    long bug = labels.save(new Label(null, boardId, "Bug", "#f00", false)).requireId();
    long ux = labels.save(new Label(null, boardId, "Ux", "#0f0", false)).requireId();

    cardLabels.replaceLabels(cardId, List.of(ux, bug));
    assertThat(cardLabels.findByCardId(cardId)).containsExactly(bug, ux); // sortiert nach id

    cardLabels.replaceLabels(cardId, List.of(bug));
    assertThat(cardLabels.findByCardId(cardId)).containsExactly(bug);
  }

  @Test
  void findByCardIdsBatchesMultipleCardsAndSkipsUnlabeled() {
    long bug = labels.save(new Label(null, boardId, "Bug", "#f00", false)).requireId();
    long ux = labels.save(new Label(null, boardId, "Ux", "#0f0", false)).requireId();
    long second =
        insert(
            "INSERT INTO card (board_id, column_id, number, title, position_in_column) "
                + "VALUES ("
                + boardId
                + ", "
                + columnId
                + ", 2, 'B', 1) RETURNING id");
    long third =
        insert(
            "INSERT INTO card (board_id, column_id, number, title, position_in_column) "
                + "VALUES ("
                + boardId
                + ", "
                + columnId
                + ", 3, 'C', 2) RETURNING id");

    cardLabels.replaceLabels(cardId, List.of(ux, bug));
    cardLabels.replaceLabels(second, List.of(bug));
    // dritte Karte bleibt ohne Labels

    Map<Long, List<Long>> byCard = cardLabels.findByCardIds(List.of(cardId, second, third));

    // je Karte aufsteigend nach label_id; Karte ohne Labels fehlt in der Map
    assertThat(byCard).containsOnlyKeys(cardId, second);
    assertThat(byCard.get(cardId)).containsExactly(bug, ux);
    assertThat(byCard.get(second)).containsExactly(bug);
  }

  @Test
  void findByCardIdsReturnsEmptyMapForEmptyInput() {
    assertThat(cardLabels.findByCardIds(List.of())).isEmpty();
  }

  @Test
  void deletingLabelCascadesToCardLabel() {
    long bug = labels.save(new Label(null, boardId, "Bug", "#f00", false)).requireId();
    cardLabels.replaceLabels(cardId, List.of(bug));

    labels.deleteById(bug);

    assertThat(cardLabels.findByCardId(cardId)).isEmpty();
  }
}
