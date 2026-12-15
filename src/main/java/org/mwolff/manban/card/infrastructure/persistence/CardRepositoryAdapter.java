package org.mwolff.manban.card.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.card.application.CardBestandRepository;
import org.mwolff.manban.card.application.CardMovedConcurrentlyException;
import org.mwolff.manban.card.application.CardRepository;
import org.mwolff.manban.card.application.FremdKartenBestand;
import org.mwolff.manban.card.application.KartenSperre;
import org.mwolff.manban.card.application.SortDirection;
import org.mwolff.manban.card.domain.Card;
import org.mwolff.manban.card.domain.CardStatus;
import org.mwolff.manban.card.domain.CardType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter der Ports {@link CardRepository}, {@link CardBestandRepository} und {@link KartenSperre}
 * auf Spring Data JPA.
 *
 * <p>Jeder Schreibweg auf eine Karte ({@code save}, {@code move}, {@code transfer}, {@code
 * softDelete}, {@code restoreFromTrash}) meldet sie vor dem Schreiben bei der {@link
 * FlussErfassung} (Issue #1768, Plan #1765 E2) — kein Dienst kann die Erfassung der Zustandswechsel
 * umgehen. Diese Wege sind {@code @Transactional}: Im Dienst treten sie dessen Transaktion bei,
 * ohne eine eröffnen sie eine eigene, an deren Commit die Erfassung schreibt.
 */
// PMD.TooManyMethods: 1:1-Implementierung der Karten-Ports — die Methodenzahl folgt dem
// Port-Vertrag (je Lesepfad/Reindex eine kleine Methode), kein God-Class-Smell.
@SuppressWarnings("PMD.TooManyMethods")
@Component
class CardRepositoryAdapter implements CardRepository, CardBestandRepository, KartenSperre {

  /**
   * Temporärer Offset weit außerhalb des realen Positionsbereichs für den Reindex. Implizite
   * Annahme wie bei {@link #PARK_MOVED_CARD}: Reale Positionen bleiben unter 100.000 — bei den
   * Kartenzahlen einer Spalte praktisch garantiert, aber nicht erzwungen. Würde eine Spalte diese
   * Grenze je erreichen, kollidierte der Park-Bereich mit echten Positionen.
   */
  private static final int PARK_OFFSET = 100_000;

  private static final int PARK_MOVED_CARD = 999_999;

  /**
   * Prädikat des aktiven Positions-Namespace — dieselbe Bedingung, unter der die generierte Spalte
   * {@code active_position} einen Wert trägt (V16, ohne den Ideen-Term seit V44). Die einzige
   * Aktiv-Definition dieser Klasse: Jede Stelle, die Positionen liest oder neu vergibt
   * (Move-Reindex, Transfer-Reindex, Sortieren), nutzt sie, damit alle nachweislich dieselbe Menge
   * treffen. Karten außerhalb dieser Menge (archiviert, im Papierkorb, Vorhaben) halten keinen Slot
   * und werden vom Reindex nicht angefasst — ihre {@code position_in_column} bleibt stehen,
   * kollidiert aber nicht, weil ihre {@code active_position} NULL ist. Beim Zurückholen vergibt
   * {@code allocateActivePosition} eine frische Position.
   */
  private static final String ACTIVE_NAMESPACE =
      "AND archived = false AND deleted_at IS NULL AND type <> 'EPIC' ";

  private final CardJpaRepository jpa;
  private final JdbcTemplate jdbc;
  private final EntityManager entityManager;
  private final FlussErfassung erfassung;

  CardRepositoryAdapter(
      CardJpaRepository jpa,
      JdbcTemplate jdbc,
      EntityManager entityManager,
      FlussErfassung erfassung) {
    this.jpa = jpa;
    this.jdbc = jdbc;
    this.entityManager = entityManager;
    this.erfassung = erfassung;
  }

  /**
   * Speichert die Karte. Trägt sie eine Herkunft, verliert eine früher bewahrte Herkunftsnummer
   * ihre Bedeutung und geht auf {@code NULL} (Plan #1574, E17) — die Spalte bildet {@link
   * CardEntity} nicht ab, darum ein eigenes natives Update.
   *
   * <p>Eine neue Karte hat vor {@code jpa.save} keine ID — die vergibt erst die Identity-Spalte.
   * Sie meldet sich darum danach mit der vergebenen ID und gilt vorher als nicht im Fluss.
   */
  @Override
  @Transactional
  public Card save(Card card) {
    Long id = card.id();
    if (id != null) {
      erfassung.beruehrt(id);
    }
    Card gespeichert = toDomain(jpa.save(toEntity(card)));
    if (id == null) {
      erfassung.neu(gespeichert.requireId());
    }
    if (gespeichert.derivedFromCardId() != null) {
      jpa.setzeVerloreneHerkunftsnummerZurueck(gespeichert.requireId());
    }
    return gespeichert;
  }

  @Override
  public Map<Long, Integer> verloreneHerkunftsnummern(long boardId) {
    Map<Long, Integer> nummern = new HashMap<>();
    for (Object[] zeile : jpa.findVerloreneHerkunftsnummern(boardId)) {
      nummern.put(((Number) zeile[0]).longValue(), ((Number) zeile[1]).intValue());
    }
    return nummern;
  }

  @Override
  public void bewahreHerkunftsnummern(Collection<Long> ids) {
    // Leere Sammlung: kein Datenbankzugriff — ein IN () wäre ungültiges SQL.
    if (!ids.isEmpty()) {
      jpa.bewahreHerkunftsnummern(ids);
    }
  }

  @Override
  public Map<Long, String> textFundstellenAufBoard(long boardId, String q) {
    Map<Long, String> fundstellen = new HashMap<>();
    for (Object[] zeile : jpa.findTextFundstellen(boardId, q)) {
      fundstellen.put(((Number) zeile[0]).longValue(), (String) zeile[1]);
    }
    return fundstellen;
  }

  @Override
  public List<KarteImBestand> findImBestand(Collection<Long> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    List<CardEntity> treffer = jpa.findAllById(ids);
    // Die verlorene Nummer zählt nur ohne gesetzte Herkunft (V51) — nur dann eine zweite Abfrage.
    List<Long> ohneHerkunft =
        treffer.stream()
            .filter(e -> e.getDerivedFromCardId() == null)
            .map(CardEntity::getId)
            .toList();
    Map<Long, Integer> verloren = new HashMap<>();
    if (!ohneHerkunft.isEmpty()) {
      for (Object[] zeile : jpa.findVerloreneHerkunftsnummernZu(ohneHerkunft)) {
        verloren.put(((Number) zeile[0]).longValue(), ((Number) zeile[1]).intValue());
      }
    }
    return treffer.stream()
        .map(
            e -> new KarteImBestand(toDomain(e), e.getDeletedAt() != null, verloren.get(e.getId())))
        .toList();
  }

  @Override
  public List<KarteImBestand> findImBestandNachNummern(
      long projectId, Collection<Integer> nummern) {
    if (nummern.isEmpty()) {
      return List.of();
    }
    return findImBestand(jpa.findIdsByProjectIdAndNumberIn(projectId, nummern));
  }

  @Override
  public List<KarteImBestand> findKinderImBestand(Collection<Long> vorfahrIds) {
    if (vorfahrIds.isEmpty()) {
      return List.of();
    }
    return findImBestand(jpa.findIdsByDerivedFromCardIdIn(vorfahrIds));
  }

  /**
   * Der Ausdruck nennt die Nummern als Alternative; {@code ([^0-9]|$)} hält {@code #12} von {@code
   * #123} fern. Die Nummern sind ganze Zahlen, ein Einschleusen in den Ausdruck ist ausgeschlossen.
   */
  @Override
  public List<Card> findMitErgebnisNummer(long projectId, Collection<Integer> nummern) {
    if (nummern.isEmpty()) {
      return List.of();
    }
    String alternativen = String.join("|", nummern.stream().sorted().map(String::valueOf).toList());
    String muster =
        "(?n)^[[:blank:]]*(Ergebnis|Result):[[:blank:]]*(Issue[[:blank:]]+)?#("
            + alternativen
            + ")([^0-9]|$)";
    return jpa.findByProjectIdUndBeschreibungsMuster(projectId, muster).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public boolean hatUeberTokenAngelegteKitKarte(long projectId) {
    return jpa.existsUeberTokenAngelegtMitMuster(
        projectId, "(?n)^[[:blank:]]*(Autor-Modell|Author-Model|Plan-Modell|Plan-Model):");
  }

  @Override
  public Optional<Card> findById(long id) {
    return jpa.findById(id).map(CardRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<Card> findByIdAndDeletedAtIsNull(long id) {
    return jpa.findByIdAndDeletedAtIsNull(id).map(CardRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<Card> findByProjectIdAndNumber(long projectId, int number) {
    return jpa.findByProjectIdAndNumberAndDeletedAtIsNull(projectId, number)
        .map(CardRepositoryAdapter::toDomain);
  }

  @Override
  public java.util.Set<Integer> findExistingNumbers(
      long projectId, java.util.Collection<Integer> numbers) {
    // Leere Menge: kein Datenbankzugriff — ein IN () hätte ohnehin kein Ergebnis.
    return numbers.isEmpty()
        ? java.util.Set.of()
        : java.util.Set.copyOf(jpa.findExistingNumbers(projectId, numbers));
  }

  @Override
  public Optional<Card> findByProjectIdAndExternalKey(long projectId, String externalKey) {
    // Bewusst ohne DeletedAtIsNull: auch Papierkorb-Karten unterdrücken den Re-Ingest (#534).
    return jpa.findByProjectIdAndExternalKey(projectId, externalKey)
        .map(CardRepositoryAdapter::toDomain);
  }

  @Override
  public List<Card> findByNumberInProjects(int number, List<Long> projectIds) {
    return jpa
        .findByNumberAndProjectIdInAndDeletedAtIsNullOrderByProjectId(number, projectIds)
        .stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Card> findByBoardId(long boardId) {
    return jpa.findByBoardIdAndDeletedAtIsNullOrderByNumber(boardId).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Long> findBoardIdsWithEpics() {
    return jpa.findBoardIdsWithEpics();
  }

  @Override
  public List<Long> findAllIdsByBoardId(long boardId) {
    return jpa.findAllIdsByBoardId(boardId);
  }

  @Override
  public List<Card> findByProjectId(long projectId) {
    return jpa.findByProjectIdAndDeletedAtIsNull(projectId).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Card> findByIds(java.util.Collection<Long> ids) {
    return ids.isEmpty()
        ? List.of()
        : StreamSupport.stream(jpa.findAllById(ids).spliterator(), false)
            .map(CardRepositoryAdapter::toDomain)
            .toList();
  }

  @Override
  public List<Card> findByDerivedFrom(long cardId) {
    return jpa.findByDerivedFromCardId(cardId).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Card> findByRequirementCard(long cardId) {
    return jpa.findByRequirementCardId(cardId).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Card> findTrashByBoardId(long boardId) {
    return jpa.findByBoardIdAndDeletedAtIsNotNullOrderByNumber(boardId).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Card> findPurgeableTrash(java.time.Instant threshold) {
    return jpa.findPurgeableTrash(threshold).stream().map(CardRepositoryAdapter::toDomain).toList();
  }

  @Override
  public List<Card> findArchivableDoneCards(java.time.Instant threshold) {
    return jpa.findArchivableDoneCards(threshold).stream()
        .map(CardRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public int nextCardNumber(long projectId) {
    // Untergrenze aus max(number)+1 und der optionalen Projekt-Startnummer. COALESCE fängt leeres
    // Projekt bzw. nicht gesetzte Startnummer (NULL) ab; GREATEST liefert stets einen Wert.
    return java.util.Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT GREATEST("
                + "COALESCE((SELECT MAX(number) FROM card WHERE project_id = ?), 0) + 1, "
                + "COALESCE((SELECT next_card_number FROM project WHERE id = ?), 0))",
            Integer.class,
            projectId,
            projectId));
  }

  @Override
  public int allocateCardNumber(long projectId) {
    // Dieselbe Rechnung wie nextCardNumber — nur unter Sperre auf der Projektzeile, damit zwei
    // gleichzeitige Anlagen nicht dieselbe Nummer ausrechnen (Issue #499, Begründung am Port).
    // Der Floor aus V20 bleibt dadurch unangetastet: Die Formel ändert sich nicht.
    lockCardNumbers(projectId);
    return nextCardNumber(projectId);
  }

  @Override
  public void lockCardNumbers(long projectId) {
    jdbc.queryForList("SELECT id FROM project WHERE id = ? FOR UPDATE", Long.class, projectId);
  }

  @Override
  public FremdKartenBestand.KartenBestand bestand(long projectId) {
    // Eine Zählung über alle Zeilen liefert immer genau eine Zeile.
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FILTER (WHERE deleted_at IS NULL AND type <> 'EPIC' AND NOT archived)"
                + " AS auf_boards,"
                + " count(*) FILTER (WHERE deleted_at IS NULL AND type <> 'EPIC' AND archived)"
                + " AS archiviert,"
                + " count(*) FILTER (WHERE deleted_at IS NOT NULL) AS papierkorb,"
                + " count(*) FILTER (WHERE deleted_at IS NULL AND type = 'EPIC') AS vorhaben"
                + " FROM card WHERE project_id = ?",
            (rs, zeile) ->
                new FremdKartenBestand.KartenBestand(
                    rs.getInt("auf_boards"),
                    rs.getInt("archiviert"),
                    rs.getInt("papierkorb"),
                    rs.getInt("vorhaben")),
            projectId));
  }

  @Override
  public boolean isNumberTaken(long projectId, int number) {
    // Bewusst ohne deleted_at-Filter (#565): Der Unique-Constraint uq_card_number kennt keinen
    // Papierkorb, eine soft-gelöschte Karte belegt die Nummer weiterhin. Dieselbe Begründung wie
    // beim Idempotenz-Check aus #534 — und der Grund, warum findByProjectIdAndNumber hier nicht
    // taugt: die filtert deleted_at IS NULL.
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM card WHERE project_id = ? AND number = ?)",
            Boolean.class,
            projectId,
            number));
  }

  @Override
  public boolean hasCardWithoutExternalKey(long projectId) {
    // Ebenfalls ohne deleted_at-Filter: Eine archivierte oder gelöschte Karte aus der Zeit vor dem
    // Import macht das Projekt genauso zu einem gewachsenen Projekt wie eine sichtbare.
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM card WHERE project_id = ? AND external_key IS NULL)",
            Boolean.class,
            projectId));
  }

  @Override
  public int highestNumberInProject(long projectId) {
    return java.util.Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COALESCE(MAX(number), 0) FROM card WHERE project_id = ?",
            Integer.class,
            projectId));
  }

  @Override
  public int allocateActivePosition(long columnId) {
    lockColumnPositions(List.of(columnId));
    return jpa.maxActivePositionInColumn(columnId) + 1;
  }

  /**
   * Skalar-Projektionen per {@link JdbcTemplate} wie bei {@link #lockColumnPositions(List)}: Es
   * gelangt keine Entity in den Persistenzkontext, das nächste Lesen sieht also den Stand unter der
   * Sperre. {@code FOR UPDATE} an der Karte, weil nur diese Stärke auch die Fremdschlüssel-Sperre
   * einer neuen Label-Zuordnung abweist; an den Labels genügt {@code FOR SHARE} — es hält das
   * Umbenennen auf, nicht aber das Zuordnen desselben Labels an andere Karten.
   */
  @Override
  public void lockAgainstRelease(long cardId, long boardId) {
    jdbc.queryForList(
        "SELECT id FROM card WHERE id = ? AND board_id = ? FOR UPDATE",
        Long.class,
        cardId,
        boardId);
    jdbc.queryForList(
        "SELECT l.id FROM label l JOIN card_label cl ON cl.label_id = l.id"
            + " WHERE cl.card_id = ? AND l.board_id = ? ORDER BY l.id FOR SHARE OF l",
        Long.class,
        cardId,
        boardId);
  }

  /**
   * Sperrt die Spaltenzeilen aufsteigend nach ID (Issue #499, Begründung am Port). Erwartet
   * mindestens eine ID — die Aufrufer kennen die betroffenen Spalten und übergeben sie vollständig.
   *
   * <p>Bewusst eine Skalar-Projektion per {@link JdbcTemplate}: Gäbe die Abfrage Spalten-Entities
   * zurück, lieferte Hibernate für bereits im Persistenzkontext liegende Zeilen die
   * zwischengespeicherte Instanz — und die Sperre bliebe wirkungslos für das, was danach gelesen
   * wird.
   */
  // Sonar java:S2077 (Issue #508, GitHub #402): Der konkatenierte Teil ist ausschließlich
  // "placeholders" — eine Aneinanderreihung des Literals "?" per Collections.nCopies, deren
  // einzige variable Größe die Anzahl der IDs ist. Kein Zeichen der übergebenen Werte gelangt in
  // den SQL-Text; die IDs selbst sind typisierte Long-Bindeparameter. Damit ist die Konkatenation
  // injektionsfest — die Regel greift bereits auf die String-Verknüpfung, ohne den Datenfluss zu
  // prüfen. Ein Umbau auf NamedParameterJdbcTemplate (wie in Issue #473) scheidet hier aus: er
  // würde die Sperr-Abfrage auf ein zweites JDBC-Template umhängen, ohne etwas sicherer zu machen.
  @SuppressWarnings("java:S2077")
  @Override
  public void lockColumnPositions(List<Long> columnIds) {
    List<Long> ordered = columnIds.stream().distinct().sorted().toList();
    String placeholders = String.join(", ", Collections.nCopies(ordered.size(), "?"));
    jdbc.queryForList(
        "SELECT id FROM board_column WHERE id IN (" + placeholders + ") ORDER BY id FOR UPDATE",
        Long.class,
        ordered.toArray());
  }

  @Override
  @Transactional
  public void move(long cardId, long newColumnId, int newPosition) {
    erfassung.beruehrt(cardId);
    entityManager.flush();

    Long oldColumnId = columnIdOf(cardId);
    if (oldColumnId == null) {
      return;
    }
    // Quelle und Ziel in EINEM sortierten Aufruf sperren — erst danach steht der Reindex beider
    // Spalten unter Kontrolle. Der Nachlesen-Schritt deckt den Fall ab, dass die Karte die
    // Quellspalte verlassen hat, während wir auf die Sperren warteten.
    lockColumnPositions(List.of(oldColumnId, newColumnId));
    requireStillIn(cardId, oldColumnId);

    List<Long> targetActive = activeCardIds(newColumnId, cardId);
    int index = Math.clamp(newPosition, 0, targetActive.size());
    List<Long> targetOrder = new ArrayList<>(targetActive);
    targetOrder.add(index, cardId);

    List<Long> sourceOrder = oldColumnId == newColumnId ? null : activeCardIds(oldColumnId, cardId);

    // Phase 1 — parken: die verschobene Karte auf einen eindeutigen Temp-Platz in der
    // Zielspalte, alle anderen aktiven Karten der betroffenen Spalten weit nach oben.
    jdbc.update(
        "UPDATE card SET column_id = ?, position_in_column = ? WHERE id = ?",
        newColumnId,
        PARK_MOVED_CARD,
        cardId);
    jdbc.update(
        "UPDATE card SET position_in_column = position_in_column + ? "
            + "WHERE id <> ? AND column_id IN (?, ?) "
            + ACTIVE_NAMESPACE,
        PARK_OFFSET,
        cardId,
        oldColumnId,
        newColumnId);

    // Phase 2 — finale, lückenlose Positionen (jeweils < PARK_OFFSET, kollisionsfrei).
    if (sourceOrder != null) {
      assignPositions(sourceOrder);
    }
    assignPositions(targetOrder);

    // Direkt-SQL umging den JPA-Kontext -> Cache leeren, damit Folge-Reads frisch sind.
    entityManager.clear();
  }

  // Sonar java:S2077 (Issue #508): Konkateniert werden nur das Literal des Prädikats
  // ACTIVE_NAMESPACE und das Ergebnis von orderKeyword — einer über das geschlossene Enum
  // SortDirection erschöpfenden Abbildung auf genau zwei SQL-Schlüsselwörter. Es gibt keinen Pfad,
  // auf dem ein Aufrufer eigene Zeichen in den SQL-Text bringt; Spalten-ID und Werte sind
  // Bindeparameter. SQL kennt für ASC/DESC keine Bindung, ein Umbau auf Parameter scheidet daher
  // aus. Der erschöpfende switch statt eines Ternärs macht die Vollständigkeit der Abbildung zur
  // Compiler-Bedingung: Ein neuer Enum-Wert bricht den Build, statt still auf DESC zu fallen.
  @SuppressWarnings("java:S2077")
  @Override
  public void sortActiveByNumber(long columnId, SortDirection direction) {
    entityManager.flush();

    // Erst sperren, dann lesen: die neue Ordnung entsteht aus dem gelesenen Bestand (#499).
    lockColumnPositions(List.of(columnId));

    List<Long> sorted =
        jdbc.queryForList(
            "SELECT id FROM card WHERE column_id = ? "
                + ACTIVE_NAMESPACE
                + " ORDER BY number "
                + orderKeyword(direction),
            Long.class,
            columnId);

    // Phase 1 — parken: alle betroffenen Karten weit außerhalb des realen Bereichs, damit die
    // finale Vergabe nicht transient mit einer noch belegten Position kollidiert.
    jdbc.update(
        "UPDATE card SET position_in_column = position_in_column + ? WHERE column_id = ? "
            + ACTIVE_NAMESPACE,
        PARK_OFFSET,
        columnId);

    // Phase 2 — finale, lückenlose Positionen 0..n-1 in der gewünschten Reihenfolge.
    assignPositions(sorted);

    // Direkt-SQL umging den JPA-Kontext -> Cache leeren, damit Folge-Reads frisch sind.
    entityManager.clear();
  }

  @Override
  @Transactional
  public void transfer(long cardId, long targetBoardId, long targetColumnId, int newNumber) {
    erfassung.beruehrt(cardId);
    entityManager.flush();

    Long oldColumnId = columnIdOf(cardId);
    if (oldColumnId == null) {
      return;
    }
    lockColumnPositions(List.of(oldColumnId, targetColumnId));
    requireStillIn(cardId, oldColumnId);

    // Ans Ende der Zielspalte (hinter deren höchste aktive Position) — kollisionsfrei zum
    // active_position-Unique. Bewusst max+1 statt der Anzahl aktiver Karten: Das aktive
    // Positionsband darf Lücken haben (eine Karte in der Mitte wird archiviert oder gelöscht und
    // gibt ihren Slot ohne Reindex frei), und die Anzahl träfe dann eine noch belegte Position.
    int endPosition = jpa.maxActivePositionInColumn(targetColumnId) + 1;
    // project_id muss mit dem Ziel-Board wandern (bei board-/projektübergreifendem Umzug): sonst
    // bliebe project_id am Quellprojekt und die projektweite Nummer (uq (project_id, number)) würde
    // gegen die falsche Menge geprüft.
    jdbc.update(
        "UPDATE card SET board_id = ?, column_id = ?, number = ?, position_in_column = ?, "
            + "project_id = (SELECT project_id FROM board WHERE id = ?) WHERE id = ?",
        targetBoardId,
        targetColumnId,
        newNumber,
        endPosition,
        targetBoardId,
        cardId);

    // Quellspalte lückenlos nachziehen (die verschobene Karte ist dort nicht mehr enthalten).
    assignPositions(activeCardIds(oldColumnId, cardId));

    entityManager.clear();
  }

  /**
   * Übersetzt die Sortierrichtung in das SQL-Schlüsselwort. Erschöpfender Switch über ein
   * geschlossenes Enum: Der Compiler erzwingt für jede Richtung eine eigene, literale Entsprechung.
   * Es gibt damit keinen Zweig, über den etwas anderes als die beiden Schlüsselwörter in den
   * SQL-Text gelangen kann — Grundlage der S2077-Bewertung an {@link #sortActiveByNumber}.
   */
  private static String orderKeyword(SortDirection direction) {
    return switch (direction) {
      case ASC -> "ASC";
      case DESC -> "DESC";
    };
  }

  private @Nullable Long columnIdOf(long cardId) {
    return jdbc.queryForObject("SELECT column_id FROM card WHERE id = ?", Long.class, cardId);
  }

  /**
   * Stellt sicher, dass die Karte noch in der Spalte liegt, für die die Sperren genommen wurden.
   * Andernfalls deckt die Sperrmenge den tatsächlichen Umzug nicht ab — nachträglich erweitern
   * würde die Sortierordnung und damit die Deadlock-Freiheit brechen, also bricht der Aufruf ab.
   */
  private void requireStillIn(long cardId, long expectedColumnId) {
    if (!Long.valueOf(expectedColumnId).equals(columnIdOf(cardId))) {
      throw new CardMovedConcurrentlyException();
    }
  }

  private List<Long> activeCardIds(long columnId, long excludeCardId) {
    return jdbc.queryForList(
        "SELECT id FROM card WHERE column_id = ? AND id <> ? "
            + ACTIVE_NAMESPACE
            + "ORDER BY position_in_column",
        Long.class,
        columnId,
        excludeCardId);
  }

  private void assignPositions(List<Long> orderedIds) {
    for (int i = 0; i < orderedIds.size(); i++) {
      jdbc.update("UPDATE card SET position_in_column = ? WHERE id = ?", i, orderedIds.get(i));
    }
  }

  @Override
  @Transactional
  public void softDelete(long cardId, java.time.Instant when) {
    erfassung.beruehrt(cardId);
    jdbc.update(
        "UPDATE card SET deleted_at = ? WHERE id = ?", java.sql.Timestamp.from(when), cardId);
  }

  @Override
  @Transactional
  public void restoreFromTrash(long cardId, int newPosition) {
    erfassung.beruehrt(cardId);
    jdbc.update(
        "UPDATE card SET deleted_at = NULL, position_in_column = ? WHERE id = ?",
        newPosition,
        cardId);
  }

  @Override
  public void deleteById(long id) {
    jpa.deleteById(id);
  }

  private static CardEntity toEntity(Card c) {
    return new CardEntity(c);
  }

  private static Card toDomain(CardEntity e) {
    String status = e.getStatus();
    return new Card(
        e.getId(),
        pflichtfeld(e, e.getBoardId(), "board_id"),
        pflichtfeld(e, e.getColumnId(), "column_id"),
        pflichtfeld(e, e.getNumber(), "number"),
        e.getTitle(),
        e.getDescription(),
        e.getPositionInColumn(),
        e.isArchived(),
        e.getMovedToDoneAt(),
        e.getCreatedBy(),
        e.getCreatedAt(),
        e.getUpdatedAt(),
        CardType.valueOf(e.getType()),
        e.getParentId(),
        e.getShortcode(),
        e.getDueDate(),
        e.getProjectId(),
        e.getExternalKey(),
        e.getDerivedFromCardId(),
        e.getRequirementCardId(),
        status == null ? null : CardStatus.valueOf(status),
        e.getWegBelegGeaendertAm(),
        e.getExternUrl());
  }

  /**
   * Löst ein Feld auf, das die Karte immer trägt (Issue #1204), dessen Spalte aber erst Migration
   * V44 (#1205) als {@code NOT NULL} festschreibt. Bis dahin könnte eine Zeile aus der Zeit des
   * Ideen-Pools noch NULL enthalten — dann scheitert der Zugriff mit dem Spaltennamen und der
   * Karten-ID statt mit einer nackten NPE aus dem Unboxing.
   */
  private static <T> T pflichtfeld(CardEntity e, @Nullable T wert, String spalte) {
    if (wert == null) {
      throw new IllegalStateException(
          "Karte " + e.getId() + " hat kein " + spalte + " — board-loser Altbestand (Issue #1204)");
    }
    return wert;
  }
}
