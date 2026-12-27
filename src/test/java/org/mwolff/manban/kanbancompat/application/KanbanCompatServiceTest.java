package org.mwolff.manban.kanbancompat.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.ColumnView;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardIngestService.BoardItemView;
import org.mwolff.manban.card.application.CardMoveService;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.card.application.CardService;
import org.mwolff.manban.card.application.CardView;
import org.mwolff.manban.card.application.EpicService;
import org.mwolff.manban.card.application.LabelService;
import org.mwolff.manban.card.domain.CardType;
import org.mwolff.manban.comment.application.CommentNotFoundException;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.comment.application.CommentService.CommentView;
import org.mwolff.manban.kanbancompat.application.IdempotencyRecordStore.IdempotencyKey;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.FremdesBoardException;

/** Unit-Tests der Kanban-Compat-Schicht (Spaltennamen-Normalisierung + Verhalten an den Ports). */
// PMD.TooManyMethods: methodenreiche Testsuite — viele kleine @Test-Methoden je Erfolgs- und
// Fehlerpfad sind hier gewollt, kein Refactoring-Signal.
// PMD.CyclomaticComplexity: die Summe über lauter Methoden der Komplexität 1 — sie zählt hier nur
// die Tests, nicht verschachtelte Logik.
// PMD.CouplingBetweenObjects: die Schicht spricht alle card-Fassaden samt ihren Sichten an; mit der
// Labelliste (Issue #1855) kommt LabelNameColor dazu.
// PMD.ExcessiveImports: Mit der Schreibsperre (Issue #2164) kommen Port, Ausnahme und die
// Parameterquelle der Sperrfälle dazu; die Imports folgen der Kopplung darüber.
@SuppressWarnings({
  "PMD.TooManyMethods",
  "PMD.CyclomaticComplexity",
  "PMD.CouplingBetweenObjects",
  "PMD.ExcessiveImports"
})
class KanbanCompatServiceTest {

  private static final long BOARD = 10L;
  private static final long PROJECT = 5L;
  private static final Instant LAUF = Instant.parse("2026-10-05T08:58:22.123Z");
  private static final Instant ANLAGE = Instant.parse("2026-12-15T08:00:00Z");
  private static final String BACKLOG_KEY = "BACKLOG";
  private static final String PRUEFKARTE = "Mutations-Überlebende in src/A.java";

  private BoardService boardService;
  private CardService cardService;
  private CardIngestService ingest;
  private CardMoveService moveService;
  private EpicService epics;
  private LabelService labelService;
  private CommentService commentService;
  private BoardQuelle boardQuelle;
  private KanbanCompatService service;
  private InMemoryIdempotencyRecordStore idempotencyStore;

  private static KanbanPrincipal bound() {
    return new KanbanPrincipal(1L, 2L, 5L, BOARD, "Token");
  }

  private static List<ColumnView> standardColumns() {
    return List.of(
        new ColumnView(100L, "Backlog", 0, null),
        new ColumnView(101L, "Ready", 1, null),
        new ColumnView(102L, "In Progress", 2, null),
        new ColumnView(103L, "In Review", 3, null),
        new ColumnView(104L, "Done", 4, null));
  }

  private static BoardItemView item(long id, long columnId, int number) {
    return new BoardItemView(id, number, "T", "body", columnId, 0, false, null, null, null, ANLAGE);
  }

  /** Ein Arbeitspaket: Es trägt einen eigenen Status (Plan #1294, E2). */
  private static BoardItemView paket(long id, long columnId, int number, String status) {
    return new BoardItemView(
        id, number, "T", "body", columnId, 0, false, null, null, status, ANLAGE);
  }

  /** Die Karte, wie {@code getCard} sie liefert — mit oder ohne eigenen Status. */
  private static CardView karte(@Nullable String status) {
    return new CardView(
        1L,
        BOARD,
        100L,
        7,
        "Titel",
        "Body",
        null,
        0,
        false,
        null,
        List.of(),
        CardType.CARD,
        null,
        null,
        List.of(),
        null,
        List.of(),
        null,
        status,
        true,
        null);
  }

  /** Die angelegte Karte, wie sie seit Issue #1203 zurückkommt: mit Board, Spalte und Nummer. */
  private static CardView angelegt(long id) {
    return new CardView(
        id,
        BOARD,
        100L,
        7,
        "Titel",
        "Body",
        null,
        0,
        false,
        null,
        List.of(),
        CardType.CARD,
        null,
        null,
        List.of(),
        null,
        List.of(),
        null,
        null,
        false,
        null);
  }

  @BeforeEach
  void setUp() {
    boardService = mock(BoardService.class);
    cardService = mock(CardService.class);
    ingest = mock(CardIngestService.class);
    moveService = mock(CardMoveService.class);
    epics = mock(EpicService.class);
    labelService = mock(LabelService.class);
    commentService = mock(CommentService.class);
    boardQuelle = mock(BoardQuelle.class);
    idempotencyStore = new InMemoryIdempotencyRecordStore();
    service =
        new KanbanCompatService(
            boardService,
            cardService,
            ingest,
            moveService,
            epics,
            labelService,
            commentService,
            new IdempotencyGuard(idempotencyStore, Clock.systemUTC()),
            boardQuelle);
    // Vorgabe: eine Karte ohne eigenen Status ([Plan]-Karte, Vorhaben). Die Tests des
    // Arbeitspakets überschreiben das; die übrigen move-Tests prüfen das Verschieben.
    when(cardService.getCard(anyLong(), anyLong())).thenReturn(karte(null));
    when(commentService.create(anyLong(), anyLong(), anyString(), any()))
        .thenReturn(kommentar(815L), kommentar(816L));
  }

  private static CommentView kommentar(long id) {
    return new CommentView(
        id, 1L, 1L, "Manne", "Hallo", ANLAGE, ANLAGE, "TOKEN", "kit", null, "STANDARD", false);
  }

  @ParameterizedTest
  @CsvSource({
    "Backlog, BACKLOG",
    "Ready, READY",
    "In Progress, IN_PROGRESS",
    "In Review, IN_REVIEW",
    "Done, DONE",
    "'  done  ', DONE",
    "In-Progress, IN_PROGRESS"
  })
  void canonicalKey_mapsKnownColumnName_toKey(String columnName, String expectedKey) {
    // When / Then: bekannter Spaltenname liefert den Kanban-Key
    assertThat(KanbanCompatService.canonicalKey(columnName)).contains(expectedKey);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "Unbekannt", "Todo", "123"})
  void canonicalKey_returnsEmpty_whenNoMatch(String columnName) {
    // When / Then: kein Treffer -> leeres Optional (nicht null)
    assertThat(KanbanCompatService.canonicalKey(columnName)).isEmpty();
  }

  @Test
  void items_groupsCardsByKanbanColumn() {
    // Given
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 100L, 1)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then
    assertThat(grouped.get("BACKLOG"))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(1);
  }

  @Test
  void items_marksEpicItemsAsEpicType() {
    // Given: ein Epic auf dem Board
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD))
        .thenReturn(
            List.of(
                new BoardItemView(3L, 3, "E", "body", 100L, 0, true, null, null, null, ANLAGE)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then
    assertThat(grouped.get("BACKLOG"))
        .singleElement()
        .extracting(KanbanCompatService.Item::type)
        .isEqualTo("epic");
  }

  @Test
  void items_marksRegularCardsAsCardType() {
    // Given: eine gewöhnliche Karte (kein Epic)
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 100L, 1)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: der Typ ist „card" (nicht „epic")
    assertThat(grouped.get("BACKLOG"))
        .singleElement()
        .extracting(KanbanCompatService.Item::type)
        .isEqualTo("card");
  }

  @Test
  void items_delegatesVisibilityFilterToCardFacade() {
    // Der Ausschluss archivierter und im Ideen-Speicher liegender Karten (#434) liegt seit #458 im
    // card-Modul; die Compat-Schicht reicht die bereits gefilterte Liste unveraendert durch. Fiele
    // der Aufruf auf eine andere Quelle zurueck, waere hier nichts zu sehen.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of());

    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    verify(ingest).listBoardItems(1L, BOARD);
    assertThat(grouped.get("BACKLOG")).isEmpty();
  }

  @Test
  void items_groupsCardsInNonCanonicalColumnsUnderBacklog_whenBoardHasMoreColumnsThanKeys() {
    // Given: sechs Spalten ohne kanonische Namen. Der Aufbau haelt die Spur zur frueheren
    // Positions-Deckelung fest: Damals bekam die sechste Spalte (Index 5) ueber
    // Math.min(i, size-1) den Key „DONE" — eine bloss eigene Spalte meldete „fertig".
    // Seither traegt eine Spalte ohne kanonischen Namen gar keinen Key mehr.
    List<ColumnView> sixColumns =
        List.of(
            new ColumnView(100L, "Alpha", 0, null),
            new ColumnView(101L, "Beta", 1, null),
            new ColumnView(102L, "Gamma", 2, null),
            new ColumnView(103L, "Delta", 3, null),
            new ColumnView(104L, "Epsilon", 4, null),
            new ColumnView(105L, "Zeta", 5, null));
    when(boardService.listColumns(BOARD)).thenReturn(sixColumns);
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 105L, 1)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: die Karte in der sechsten Spalte landet unter „BACKLOG", nicht unter „DONE"
    assertThat(grouped.get(BACKLOG_KEY))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(1);
    assertThat(grouped.get("DONE")).isEmpty();
  }

  @Test
  void items_groupsCardInOwnColumnBetweenBacklogAndReady_underBacklog() {
    // Given: eine eigene Spalte „Anstehend" zwischen Backlog und Ready. Positionsbasiert waere
    // sie READY gewesen — wer dort eine Karte parkt, haette sie fuer die Automatisierung
    // freigegeben.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Anstehend", 1, null),
                new ColumnView(102L, "Ready", 2, null)));
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 101L, 1)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then
    assertThat(grouped.get(BACKLOG_KEY))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(1);
    assertThat(grouped.get("READY")).isEmpty();
  }

  @Test
  void items_groupsWorkPackageByItsStatus_evenInOwnColumn() {
    // Given: ein Arbeitspaket liegt in „Anstehend", sein Status ist READY (Plan #1294, E12). Nach
    // der Spalte gruppiert sähe der Nacht-Runner es nie auf Ready, obwohl die Oberfläche es zeigt.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Anstehend", 1, null),
                new ColumnView(102L, "Ready", 2, null)));
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(paket(1L, 101L, 1, "READY")));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: unter READY, und column trägt den Status
    assertThat(grouped.get("READY"))
        .singleElement()
        .extracting(KanbanCompatService.Item::column)
        .isEqualTo("READY");
    assertThat(grouped.get(BACKLOG_KEY)).isEmpty();
  }

  @Test
  void items_groupsWorkPackageByItsStatus_evenInAnotherProcessColumn() {
    // Given: Status IN_REVIEW, Karte liegt in der Prozessspalte Backlog. Der Status gewinnt auch
    // dort, wo die Spalte selbst einen Kanban-Key trüge.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD))
        .thenReturn(List.of(paket(1L, 100L, 1, "IN_REVIEW"), item(2L, 100L, 2)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: das Paket unter IN_REVIEW, die Karte ohne Status weiter nach ihrer Spalte
    assertThat(grouped.get("IN_REVIEW"))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(1);
    assertThat(grouped.get(BACKLOG_KEY))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(2);
  }

  @Test
  void items_groupsCardInOwnColumnAfterDone_underBacklog() {
    // Given: eine eigene Spalte „Zurueckgestellt" hinter Done. Positionsbasiert meldete sie
    // (gedeckelt) DONE — der Nacht-Runner haette die Karte als erfuellte Voraussetzung gelesen.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Ready", 1, null),
                new ColumnView(102L, "In Progress", 2, null),
                new ColumnView(103L, "In Review", 3, null),
                new ColumnView(104L, "Done", 4, null),
                new ColumnView(105L, "Zurückgestellt", 5, null)));
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 105L, 1)));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then
    assertThat(grouped.get(BACKLOG_KEY))
        .extracting(KanbanCompatService.Item::number)
        .containsExactly(1);
    assertThat(grouped.get("DONE")).isEmpty();
  }

  @Test
  void items_throwsTokenNotBound_whenPrincipalUnbound() {
    // Given
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.items(unbound)).isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void items_throwsTokenNotBound_whenPrincipalNull() {
    // When / Then
    assertThatThrownBy(() -> service.items(null)).isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void create_withoutDirect_createsInTheFirstColumnOfTheBoundBoard() {
    // Given: seit Issue #1203 legt jeder Ingest board-gebunden an — ohne column in der ersten
    // Spalte. Die Leitplanke bleibt: das ist nicht Ready, also arbeitet der Nachtlauf nichts
    // autonom ab, was ein Mensch nicht dorthin gestellt hat.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    // When
    KanbanCompatService.Created created =
        service.create(bound(), "Titel", "Body", null, null, false, null, null, null);

    // Then: zurück kommt id samt projektweiter Nummer (#402), damit der Adapter sofort #N zeigt.
    verify(ingest)
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
    assertThat(created.id()).isEqualTo(42L);
    assertThat(created.number()).isEqualTo(7);
  }

  @Test
  void create_withoutDirect_resolvesTheRequestedColumn() {
    // Ein bekannter Schlüssel gilt auf beiden Wegen — der Aufrufer bekommt die genannte Spalte.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.createDirect(
            1L, BOARD, 101L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", "READY", null, false, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 101L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
    verify(boardService, never()).firstColumn(anyLong());
  }

  @Test
  void create_withoutDirect_fallsBackToFirstColumn_whenBoardHasNoSuchColumn() {
    // E8a: `.claude/kit/board.mjs` sendet column: "BACKLOG" bedingungslos. Auf einem Board ohne
    // Backlog-Spalte waere ein 400 der Bruch der Zusage, dass aeltere Kit-Versionen anlegen
    // koennen.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD))
        .thenReturn(List.of(new ColumnView(200L, "Eingang", 0, null)));
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(200L, "Eingang", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 200L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", BACKLOG_KEY, null, false, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 200L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"FOO", "   "})
  void create_withoutDirect_fallsBackToFirstColumn_whenKeyIsNoKanbanColumn(String column) {
    // Auch ein Schlüssel, den das Protokoll gar nicht kennt, und der leere String fuehren ohne
    // direct zur ersten Spalte statt zu einem Fehler: Ohne direct steuert der Aufrufer ihn nicht.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", column, null, false, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  /**
   * Derselbe Fall an einem Board mit vollständigen Kanban-Spalten (Issue #1220): Auch dann trifft
   * ein protokollfremder Schlüssel keine Spalte, und der Rückfall auf die erste Spalte greift. Das
   * hält fest, was {@code findColumnIdForKey} ohne eigene {@code COLUMNS}-Prüfung leistet.
   */
  @Test
  void create_withoutDirect_fallsBackToFirstColumn_whenBoardHasAllKanbanColumns() {
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", "FOO", null, false, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  @Test
  void create_normalizesExternalKey_andReportsCreatedFlag() {
    // Given: Schlüssel mit Rand-Whitespace; der Service traf ein Duplikat (created=false).
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), false));

    // When
    KanbanCompatService.Created created =
        service.create(bound(), "Titel", "Body", null, "  sonar:abc  ", false, null, null, null);

    // Then: getrimmt durchgereicht, Duplikat als created=false gemeldet.
    verify(ingest)
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null));
    assertThat(created.created()).isFalse();
    assertThat(created.id()).isEqualTo(42L);
  }

  @Test
  void create_capsExternalKeyAt100Chars_andTreatsBlankAsMissing() {
    // Given
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(anyLong(), anyLong(), anyLong(), any()))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    // When: überlanger Schlüssel und blanker Schlüssel
    service.create(bound(), "Titel", "Body", null, "x".repeat(150), false, null, null, null);
    service.create(bound(), "Titel", "Body", null, "   ", false, null, null, null);

    // Then: gekappt auf 100 bzw. null (kein Schlüssel)
    verify(ingest)
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "x".repeat(100), null, null));
    verify(ingest)
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  @Test
  void replaceDependencies_delegatesWithProjectOfBoundBoard() {
    // #566: Der Guard ist projekt- und nicht boardbezogen, damit auch board-lose Pool-Ideen
    // erreichbar sind. Die Projekt-ID stammt aus dem gebundenen Board und wird durchgereicht.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    service.replaceDependencies(bound(), 42L, List.of(7, 8));

    verify(ingest).replaceDependenciesFromIngest(1L, 42L, 5L, List.of(7, 8));
  }

  @Test
  void replaceDependencies_passesNullThrough() {
    // null loescht die Verweise — der Service reicht es unveraendert weiter statt es zu ersetzen.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    service.replaceDependencies(bound(), 42L, null);

    verify(ingest).replaceDependenciesFromIngest(1L, 42L, 5L, null);
  }

  @Test
  void replaceDependencies_requiresBoundToken() {
    // Ohne Board-Bindung gibt es kein Projekt — der Aufruf darf das card-Modul nicht erreichen.
    assertThatThrownBy(
            () ->
                service.replaceDependencies(
                    new KanbanPrincipal(1L, 2L, 5L, null, "Token"), 42L, List.of(7)))
        .isInstanceOf(TokenNotBoundException.class);
    verify(ingest, org.mockito.Mockito.never())
        .replaceDependenciesFromIngest(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withDirectAndColumn_resolvesTheRequestedColumn() {
    // #569: Der direct-Zweig respektiert die angeforderte Spalte, statt immer die erste zu nehmen.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.createDirect(
            1L, BOARD, 101L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", "READY", null, true, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 101L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
    verify(boardService, never()).firstColumn(anyLong());
  }

  @Test
  void create_withDirectAndNullColumn_usesFirstColumn() {
    // Fehlendes column bleibt beim heutigen Verhalten — der Sonar-Sync sendet keines.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", null, null, true, null, null, null);

    verify(ingest)
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  @Test
  void create_withDirectAndBlankColumn_isRejected() {
    // Ein leerer String ist ein angegebener, ungueltiger Key — nicht dasselbe wie „fehlt".
    // Gegenprobe zum nachsichtigen Weg ohne direct, der hier auf die erste Spalte fiele.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", "   ", null, true, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withDirectAndUnknownColumnKey_isRejected() {
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", "FOO", null, true, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withDirectAndKnownKeyButNoSuchColumn_isRejected() {
    // Die Gegenprobe zu E8a: derselbe Fall, der ohne direct auf die erste Spalte faellt, bleibt
    // mit direct ein Requestfehler.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD))
        .thenReturn(List.of(new ColumnView(200L, "Eingang", 0, null)));

    assertThatThrownBy(
            () ->
                service.create(bound(), "Titel", "Body", BACKLOG_KEY, null, true, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withDirectAndDoneColumn_isRejected() {
    // E8b: Ein Werkzeug von aussen legt nichts an, was bereits erledigt ist.
    //
    // Das Board hat hier ausdruecklich eine Done-Spalte. Ohne sie wuerde schon columnIdForKey
    // dieselbe Exception werfen, und der Test koennte nicht unterscheiden, ob die Ablehnung von
    // dieser Regel kommt oder blosser Nebeneffekt eines Boards ohne Done ist.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", "DONE", null, true, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withDirectAndLowercaseDone_isRejected() {
    // Die Ablehnung haengt am normalisierten Key, nicht an der Schreibweise des Aufrufers.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", " done ", null, true, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
  }

  @Test
  void create_withoutDirectAndDoneColumn_isRejectedAsWell() {
    // Der Done-Ausschluss ist eine fachliche Regel, kein Auflösungsfehler — er faellt deshalb
    // auch ohne direct nicht auf die erste Spalte zurueck (E8b).
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", "DONE", null, false, null, null, null))
        .isInstanceOf(InvalidKanbanColumnException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withNumber_passesItThroughToTheCreatePath() {
    // #565: Die vorgegebene Nummer erreicht den Anlage-Pfad unveraendert.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "github#278", 278, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    service.create(bound(), "Titel", "Body", null, "github#278", true, 278, null, null);

    verify(ingest)
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "github#278", 278, null));
  }

  @Test
  void create_withNumberWithoutDirect_isAccepted() {
    // Seit Issue #1203 (E8) entfaellt die Vorbedingung „vorgegebene Nummer verlangt direct=true":
    // Es gibt keinen Anlegeweg mehr, der eine Nummer nicht vergeben koennte.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "github#278", 278, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    KanbanCompatService.Created created =
        service.create(bound(), "Titel", "Body", null, "github#278", false, 278, null, null);

    verify(ingest)
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "github#278", 278, null));
    assertThat(created.id()).isEqualTo(42L);
  }

  @Test
  void create_withNumberWithoutExternalKey_isRejected() {
    // Ohne Schluessel legte der erste Aufruf eine schluessellose Karte an — und die
    // Import-Vorbedingung lehnte ab dem zweiten Aufruf denselben Import ab.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", null, null, true, 278, null, null))
        .isInstanceOf(InvalidNumberedIngestException.class);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
  }

  @Test
  void create_withNumberAndBlankExternalKey_isRejected() {
    // Ein leerer Schluessel normalisiert zu null und zaehlt damit als fehlend.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);

    assertThatThrownBy(
            () -> service.create(bound(), "Titel", "Body", null, "   ", true, 278, null, null))
        .isInstanceOf(InvalidNumberedIngestException.class);
  }

  @Test
  void create_withoutNumber_skipsImportPreconditions() {
    // Ohne Nummer ist der externalKey keine Pflicht.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    KanbanCompatService.Created created =
        service.create(bound(), "Titel", "Body", null, null, false, null, null, null);

    assertThat(created.id()).isEqualTo(42L);
  }

  @Test
  void create_withDirect_routesToFirstColumnOfTokenBoard() {
    // Given (#535): direct=true legt in der ersten Spalte des Token-Boards an.
    when(boardService.requireProjectId(BOARD)).thenReturn(5L);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(42L), true));

    // When
    KanbanCompatService.Created created =
        service.create(bound(), "Titel", "Body", null, "sonar:abc", true, null, null, null);

    // Then: created durchgereicht.
    verify(ingest)
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null));
    assertThat(created.id()).isEqualTo(42L);
    assertThat(created.created()).isTrue();
  }

  @Test
  void create_throwsBoardNotFound_whenBoardMissing() {
    // Given: der Token ist gebunden, aber das Board existiert nicht (mehr)
    when(boardService.requireProjectId(BOARD)).thenThrow(new BoardNotFoundException());

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(
            () -> service.create(principal, "Titel", "Body", null, null, false, null, null, null))
        .isInstanceOf(BoardNotFoundException.class);
  }

  @Test
  void move_throwsInvalidKanbanColumn_whenBoardHasNoColumnForKey() {
    // Given: gültiger Kanban-Key, aber das Board hat keine passende Spalte. Beim Verschieben ist
    // das immer ein Fehler — anders als beim Ingest ohne direct, wo die erste Spalte greift (E8a):
    // Ein Schreibauftrag auf eine bestimmte Spalte darf nicht still in einer anderen landen.
    when(boardService.listColumns(BOARD))
        .thenReturn(List.of(new ColumnView(100L, "Backlog", 0, null)));

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.move(principal, 1L, "DONE", 0))
        .isInstanceOf(InvalidKanbanColumnException.class);
  }

  @Test
  void move_throwsInvalidKanbanColumn_whenBoardHasOnlyNonCanonicalColumns() {
    // Given: mehrere Spalten, keine mit kanonischem Namen. Frueher bekam ein solches Board ueber
    // den Positions-Fallback fuer jeden Key eine Spalte zugewiesen; der Schreibauftrag loeste
    // still in eine falsche Spalte auf. Genau das ist jetzt eine Ausnahme (Gegenprobe zum
    // einspaltigen Bestandstest oben, der schon vorher warf).
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Alpha", 0, null),
                new ColumnView(101L, "Beta", 1, null),
                new ColumnView(102L, "Gamma", 2, null)));

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.move(principal, 1L, "READY", 0))
        .isInstanceOf(InvalidKanbanColumnException.class);
  }

  @Test
  void move_resolvesToLeftmostColumn_whenTwoColumnsCarryTheSameName() {
    // Given: zwei Spalten heissen „Ready". Die Map wird in Board-Reihenfolge gefuellt, der
    // Lookup nimmt den ersten Treffer — die weiter links stehende Spalte gewinnt.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Ready", 1, null),
                new ColumnView(102L, "Ready", 2, null)));

    // When
    service.move(bound(), 1L, "READY", 0);

    // Then
    verify(moveService).move(1L, 1L, 101L, 0);
  }

  @Test
  void move_delegatesToCardService() {
    // Given
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());

    // When
    service.move(bound(), 1L, "DONE", 2);

    // Then
    verify(moveService).move(1L, 1L, 104L, 2);
  }

  @Test
  void move_setsStatus_forWorkPackage_andLeavesItInItsColumn() {
    // Given: ein Arbeitspaket; das Board hat gar keine Ready-Spalte, nur „Anstehend". Der Status
    // hängt an keiner Spalte, also braucht sein Setzen auch keine (Plan #1294, E11).
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Anstehend", 1, null)));
    when(cardService.getCard(1L, 1L)).thenReturn(karte("BACKLOG"));

    // When: kleingeschrieben und mit Position — die Position bleibt ohne Wirkung
    service.move(bound(), 1L, " ready ", 3);

    // Then
    verify(moveService).setStatus(1L, 1L, "READY");
    verify(moveService, never()).move(anyLong(), anyLong(), anyLong(), anyInt());
  }

  @Test
  void move_rejectsUnknownKey_forWorkPackage() {
    // Given: ein Arbeitspaket und ein Schlüssel außerhalb der fünf Zustände
    when(cardService.getCard(1L, 1L)).thenReturn(karte("BACKLOG"));

    // When / Then: dieselbe Meldung wie beim Verschieben, kein Statusaufruf
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.move(principal, 1L, "ANSTEHEND", 0))
        .isInstanceOf(InvalidKanbanColumnException.class)
        .hasMessageContaining("Unbekannte Kanban-Spalte");
    verify(moveService, never()).setStatus(anyLong(), anyLong(), anyString());
  }

  @Test
  void move_movesAsBefore_whenCardHasNoStatus() {
    // Given: [Plan]-Karte oder Vorhaben — kein eigener Status, die Spalte zählt
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(cardService.getCard(1L, 1L)).thenReturn(karte(null));

    // When
    service.move(bound(), 1L, "READY", 1);

    // Then
    verify(moveService).move(1L, 1L, 101L, 1);
    verify(moveService, never()).setStatus(anyLong(), anyLong(), anyString());
  }

  @Test
  void update_writesContentAndReturnsItemInBoardForm() {
    // Given: die Karte liegt auf dem Board; die Fassade meldet den neuen Stand zurueck.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.updateContent(1L, 7L, "Neuer Titel", "Neuer Rumpf"))
        .thenReturn(
            new BoardItemView(
                7L,
                42,
                "Neuer Titel",
                "Neuer Rumpf",
                102L,
                3,
                false,
                "github#7",
                null,
                null,
                ANLAGE));
    when(labelService.namesByCard(BOARD, List.of(7L))).thenReturn(Map.of(7L, List.of("bug")));

    // When
    KanbanCompatService.Item updated = service.update(bound(), 7L, "Neuer Titel", "Neuer Rumpf");

    // Then: Item traegt den neuen Inhalt und die Board-Einordnung der Karte.
    assertThat(updated)
        .extracting(
            KanbanCompatService.Item::id,
            KanbanCompatService.Item::number,
            KanbanCompatService.Item::title,
            KanbanCompatService.Item::body,
            KanbanCompatService.Item::column,
            KanbanCompatService.Item::position,
            KanbanCompatService.Item::type,
            KanbanCompatService.Item::labels)
        .containsExactly(
            7L, 42, "Neuer Titel", "Neuer Rumpf", "IN_PROGRESS", 3, "card", List.of("bug"));
  }

  @Test
  void update_marksEpicsAsEpic_andFallsBackToBacklog_whenColumnUnknown() {
    // Given: Epic ohne bekannte Spalte (columnId trifft keine Board-Spalte) und ohne Labels.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.updateContent(1L, 8L, "Epic", null))
        .thenReturn(
            new BoardItemView(8L, 43, "Epic", null, 999L, 0, true, null, null, null, ANLAGE));
    when(labelService.namesByCard(BOARD, List.of(8L))).thenReturn(Map.of());

    // When
    KanbanCompatService.Item updated = service.update(bound(), 8L, "Epic", null);

    // Then: type spiegelt das Epic, die unbekannte Spalte faellt auf BACKLOG zurueck.
    assertThat(updated.type()).isEqualTo("epic");
    assertThat(updated.column()).isEqualTo(BACKLOG_KEY);
    assertThat(updated.body()).isNull();
    assertThat(updated.labels()).isEmpty();
  }

  @Test
  void update_reportsBacklog_whenCardSitsInNonCanonicalColumn() {
    // Given: die Karte liegt in einer existierenden, aber eigenen Spalte „Anstehend". Deckt den
    // zweiten Leser der Map ab: item(...) baut die Schreibantwort von updateContent, und sein
    // getOrDefault(..., BACKLOG) ist erst seit dieser Aenderung semantisch erreichbar — vorher
    // trug jede Spalte einen Key.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Anstehend", 1, null),
                new ColumnView(102L, "Ready", 2, null)));
    when(ingest.updateContent(1L, 7L, "Neuer Titel", "Neuer Rumpf"))
        .thenReturn(
            new BoardItemView(
                7L, 42, "Neuer Titel", "Neuer Rumpf", 101L, 0, false, null, null, null, ANLAGE));
    when(labelService.namesByCard(BOARD, List.of(7L))).thenReturn(Map.of());

    // When
    KanbanCompatService.Item updated = service.update(bound(), 7L, "Neuer Titel", "Neuer Rumpf");

    // Then: die Antwort meldet BACKLOG — nicht READY, wie es die Position hergegeben haette.
    assertThat(updated.column()).isEqualTo(BACKLOG_KEY);
  }

  @Test
  void update_reportsStatusAsColumn_forWorkPackage() {
    // Given: das Arbeitspaket liegt in „Anstehend" mit Status IN_PROGRESS. Schreib- und
    // Leseantwort dürfen nicht auseinanderlaufen — auch item(...) meldet den Status.
    when(boardService.listColumns(BOARD))
        .thenReturn(
            List.of(
                new ColumnView(100L, "Backlog", 0, null),
                new ColumnView(101L, "Anstehend", 1, null)));
    when(ingest.updateContent(1L, 7L, "Neu", "Rumpf"))
        .thenReturn(
            new BoardItemView(
                7L, 42, "Neu", "Rumpf", 101L, 0, false, null, null, "IN_PROGRESS", ANLAGE));
    when(labelService.namesByCard(BOARD, List.of(7L))).thenReturn(Map.of());

    // When
    KanbanCompatService.Item updated = service.update(bound(), 7L, "Neu", "Rumpf");

    // Then
    assertThat(updated.column()).isEqualTo("IN_PROGRESS");
  }

  @Test
  void update_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Board-Guard schlaegt an. Faellt der requireOnBoard-Aufruf weg (Mutant), wuerde
    // eine fremde oder im Ideen-Speicher liegende Karte ueberschrieben.
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 9L, BOARD);

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.update(principal, 9L, "Neu", "Neu"))
        .isInstanceOf(CardNotFoundException.class);
    verify(ingest, never()).updateContent(anyLong(), anyLong(), any(), any());
  }

  private static KanbanPrincipal pruefung() {
    return new KanbanPrincipal(1L, 3L, 5L, BOARD, "Build-Dienst", false, false, true);
  }

  private static BoardItemView bestandskarte(String titel, long columnId, @Nullable String status) {
    return new BoardItemView(7L, 42, titel, "body", columnId, 0, false, null, null, status, ANLAGE);
  }

  private void erwarteAbgewiesen(String titel, @Nullable String body) {
    KanbanPrincipal principal = pruefung();
    assertThatThrownBy(() -> service.update(principal, 7L, titel, body))
        .isInstanceOf(PruefZugangRegelException.class)
        .extracting(e -> ((PruefZugangRegelException) e).schluessel())
        .isEqualTo("kanbancompat.pruefzugang.ergaenzen");
    verify(ingest, never()).updateContent(anyLong(), anyLong(), any(), any());
  }

  /** Issue #2366: Ergänzen heißt, die Beschreibung zu ersetzen und den Titel zu lassen. */
  @ParameterizedTest
  @ValueSource(strings = {PRUEFKARTE, "Abdeckungslücken in src/A.java"})
  void update_mitPruefZugang_ersetztDieBeschreibungEinerPruefkarteImBacklog(String titel) {
    BoardItemView bestand = bestandskarte(titel, 100L, BACKLOG_KEY);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(labelService.namesByCard(BOARD, List.of(7L)))
        .thenReturn(Map.of(7L, List.of("bug", "kit:repair")));
    when(ingest.itemOnBoard(1L, 7L, BOARD)).thenReturn(bestand);
    when(ingest.updateContent(1L, 7L, titel, "neu")).thenReturn(bestand);

    KanbanCompatService.Item updated = service.update(pruefung(), 7L, titel, "neu");

    assertThat(updated.id()).isEqualTo(7L);
    verify(ingest).updateContent(1L, 7L, titel, "neu");
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "Mutations-Überlebende in src/B.java,neu",
        "'Mutations-Überlebende in src/A.java ',neu",
        "Mutations-Überlebende in src/A.java,NULL",
        "Mutations-Überlebende in src/A.java,''",
        "Mutations-Überlebende in src/A.java,'  '"
      },
      nullValues = "NULL")
  void update_mitPruefZugang_weistAbweichungAb(String title, @Nullable String body) {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.itemOnBoard(1L, 7L, BOARD))
        .thenReturn(bestandskarte(PRUEFKARTE, 100L, BACKLOG_KEY));

    erwarteAbgewiesen(title, body);
  }

  /**
   * Issue #2382: Der Angriff mit einem kompromittierten Zugang der Prüfung — den Auftrag einer
   * schon freigegebenen Karte ersetzen. Spalte oder Status außerhalb von Backlog sperrt, auch an
   * einer Karte der Prüfung selbst.
   */
  @ParameterizedTest
  @CsvSource(
      value = {
        "101,READY",
        "100,READY",
        "101,NULL",
        "102,IN_PROGRESS",
        "103,IN_REVIEW",
        "104,DONE"
      },
      nullValues = "NULL")
  void update_mitPruefZugang_laesstFreigegebeneArbeitUnveraendert(
      long columnId, @Nullable String status) {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.itemOnBoard(1L, 7L, BOARD)).thenReturn(bestandskarte(PRUEFKARTE, columnId, status));

    erwarteAbgewiesen(PRUEFKARTE, "Fremder Auftrag");
  }

  /** Issue #2382: Das Freigabe-Label gibt Arbeit schon im Backlog frei. */
  @ParameterizedTest
  @ValueSource(strings = {"kit:night", "kit:nightrun"})
  void update_mitPruefZugang_laesstKarteMitFreigabeLabelUnveraendert(String label) {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(labelService.namesByCard(BOARD, List.of(7L)))
        .thenReturn(Map.of(7L, List.of("bug", label)));
    when(ingest.itemOnBoard(1L, 7L, BOARD))
        .thenReturn(bestandskarte(PRUEFKARTE, 100L, BACKLOG_KEY));

    erwarteAbgewiesen(PRUEFKARTE, "Fremder Auftrag");
  }

  /** Issue #2382: Was die Prüfung nicht selbst anlegt, gehört ihr auch im Backlog nicht. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "[Plan] Export als CSV",
        "Export als CSV",
        "Zu Mutations-Überlebende in src/A.java",
        "[Task] Abdeckungslücken in src/A.java"
      })
  void update_mitPruefZugang_laesstKarteOhnePrueftitelUnveraendert(String titel) {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.itemOnBoard(1L, 7L, BOARD)).thenReturn(bestandskarte(titel, 100L, BACKLOG_KEY));

    erwarteAbgewiesen(titel, "Fremder Auftrag");
  }

  @Test
  void update_mitPruefZugang_weistEinVorhabenAb() {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.itemOnBoard(1L, 7L, BOARD))
        .thenReturn(
            new BoardItemView(7L, 43, PRUEFKARTE, "body", 100L, 0, true, null, null, null, ANLAGE));

    erwarteAbgewiesen(PRUEFKARTE, "neu");
  }

  /** Gegenprobe zu #2382: Das gewöhnliche gebundene Token schreibt weiterhin an jeder Karte. */
  @Test
  void update_mitGewoehnlichemToken_schreibtAuchInReady() {
    BoardItemView ready = paket(7L, 101L, 42, "READY");
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.updateContent(1L, 7L, "T", "neu")).thenReturn(ready);

    assertThat(service.update(bound(), 7L, "T", "neu").column()).isEqualTo("READY");
  }

  /**
   * Issue #2425: Die Kartensperre steht vor dem ersten Lesen. Danach genommen, prüfte die Regel den
   * Stand von vor einer gleichzeitigen Freigabe.
   */
  @Test
  void update_mitPruefZugang_sperrtDieKarteVorDemLesen() {
    BoardItemView bestand = bestandskarte(PRUEFKARTE, 100L, BACKLOG_KEY);
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.itemOnBoard(1L, 7L, BOARD)).thenReturn(bestand);
    when(ingest.updateContent(1L, 7L, PRUEFKARTE, "neu")).thenReturn(bestand);

    service.update(pruefung(), 7L, PRUEFKARTE, "neu");

    InOrder reihenfolge = inOrder(ingest);
    reihenfolge.verify(ingest).sperreGegenFreigabe(7L, BOARD);
    reihenfolge.verify(ingest).requireOnBoard(1L, 7L, BOARD);
    reihenfolge.verify(ingest).itemOnBoard(1L, 7L, BOARD);
    reihenfolge.verify(ingest).updateContent(1L, 7L, PRUEFKARTE, "neu");
  }

  /** Issue #2425: Das gewöhnliche Token misst nicht an der Freigabe und braucht keine Sperre. */
  @Test
  void update_mitGewoehnlichemToken_sperrtNicht() {
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.updateContent(1L, 7L, "T", "neu")).thenReturn(item(7L, 100L, 42));

    service.update(bound(), 7L, "T", "neu");

    verify(ingest, never()).sperreGegenFreigabe(anyLong(), anyLong());
  }

  /** Eine fremde Karte endet mit 404, bevor die Regel etwas über sie verrät. */
  @Test
  void update_mitPruefZugang_meldetFremdeKarteAlsFehlend() {
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 9L, BOARD);
    KanbanPrincipal principal = pruefung();

    assertThatThrownBy(() -> service.update(principal, 9L, "Anders", null))
        .isInstanceOf(CardNotFoundException.class);
    verify(ingest, never()).itemOnBoard(anyLong(), anyLong(), anyLong());
  }

  @Test
  void move_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Board-Guard der card-Fassade schlaegt an (fremdes Board oder Ideen-Speicher).
    // Fällt der requireOnBoard-Aufruf weg (Mutant), würde die Karte fälschlich verschoben.
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 1L, BOARD);

    // When / Then
    assertThatThrownBy(() -> service.move(bound(), 1L, "DONE", 0))
        .isInstanceOf(CardNotFoundException.class);
    // Der Guard läuft vor dem Lesen der Karte: Eine fremde Karte verrät nicht einmal ihren Status.
    verify(cardService, never()).getCard(anyLong(), anyLong());
    verify(moveService, never()).setStatus(anyLong(), anyLong(), anyString());
  }

  @Test
  void move_throwsInvalidKanbanColumn_whenColumnNull() {
    // Given: Karte liegt auf dem Board, aber die Ziel-Spalte ist null

    // When / Then: die Meldung muss aus dem COLUMNS-Guard stammen ("Unbekannte Kanban-Spalte"),
    // nicht aus dem späteren Board-Lookup — sonst bliebe ein Umgehen des Guards unentdeckt.
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.move(principal, 1L, null, 0))
        .isInstanceOf(InvalidKanbanColumnException.class)
        .hasMessageContaining("Unbekannte Kanban-Spalte");
  }

  @Test
  void comment_delegatesToCommentService() {
    // When
    var created = service.comment(bound(), 1L, "Hallo", null, null);

    // Then: die Antwort nennt die ID des angelegten Kommentars (Issue #2503).
    assertThat(created).contains(new KanbanCompatService.CommentCreated(815L));
    verify(commentService).create(1L, 1L, "Hallo", null);
  }

  @Test
  void comment_reichtDieLaufkennungAnDenCommentServiceDurch() {
    // Issue #1428: die Kennung aus X-Night-Run geht unverändert an das Anlegen.
    service.comment(bound(), 1L, "Hallo", null, LAUF);

    verify(commentService).create(1L, 1L, "Hallo", LAUF);
  }

  @Test
  void comment_reichtDieLaufkennungAuchAufDemIdempotenzPfadDurch() {
    // Given
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);

    // When: die Wiederholung legt nichts neu an, die Kennung bleibt die des ersten Anlegens.
    service.comment(bound(), 1L, "Hallo", "k-1", LAUF);
    service.comment(bound(), 1L, "Hallo", "k-1", Instant.parse("2026-10-05T10:00:00Z"));

    // Then
    verify(commentService, times(1)).create(1L, 1L, "Hallo", LAUF);
    verify(commentService, times(1)).create(anyLong(), anyLong(), anyString(), any());
  }

  @Test
  void comment_withIdempotencyKey_createsTheCommentOnce() {
    // Given: dieselbe Wiederholung zweimal (Issue #1001).
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);

    // When
    var first = service.comment(bound(), 1L, "Hallo", "k-1", null);
    var again = service.comment(bound(), 1L, "Hallo", "k-1", null);

    // Then
    assertThat(first).contains(new KanbanCompatService.CommentCreated(815L));
    assertThat(again).isEqualTo(first);
    verify(commentService, times(1)).create(1L, 1L, "Hallo", null);
    assertThat(idempotencyStore.size()).isEqualTo(1);
  }

  @Test
  void comment_withDifferentIdempotencyKeys_createsTwoComments() {
    // Given: der ausdrücklich erlaubte Fall — bewusst zweimal derselbe Text.
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);

    // When
    service.comment(bound(), 1L, "Hallo", "k-1", null);
    service.comment(bound(), 1L, "Hallo", "k-2", null);

    // Then
    verify(commentService, times(2)).create(1L, 1L, "Hallo", null);
    assertThat(idempotencyStore.size()).isEqualTo(2);
  }

  @Test
  void comment_withBlankIdempotencyKey_behavesAsWithout() {
    service.comment(bound(), 1L, "Hallo", "   ", null);
    service.comment(bound(), 1L, "Hallo", "   ", null);

    verify(commentService, times(2)).create(1L, 1L, "Hallo", null);
    assertThat(idempotencyStore.size()).isZero();
  }

  @Test
  void comment_withIdempotencyKey_stillChecksTheBoardFirst() {
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 1L, BOARD);

    assertThatThrownBy(() -> service.comment(bound(), 1L, "Hallo", "k-1", null))
        .isInstanceOf(CardNotFoundException.class);
    assertThat(idempotencyStore.size()).isZero();
  }

  @Test
  void create_withIdempotencyKey_createsOnce_andAnswersTheSame() {
    // Given
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(55L), true));

    // When
    KanbanCompatService.Created first =
        service.create(bound(), "Titel", "Body", null, null, false, null, null, " k-1 ");
    KanbanCompatService.Created again =
        service.create(bound(), "Titel", "Body", null, null, false, null, null, "k-1");

    // Then: der Schlüssel wird wie der externalKey getrimmt; die Wirkung entsteht einmal.
    assertThat(first.id()).isEqualTo(55L);
    assertThat(again).isEqualTo(first);
    verify(ingest, times(1))
        .createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null));
  }

  @Test
  void create_withIdempotencyKey_bindetDenSchluesselAnDasProjektDesBoards() {
    // Given: Issue #2172 — pruefeSchreibbar liefert die Projekt-ID, unter der der Schlüssel liegt.
    // Lieferte sie 0 (Mutant), läge der Datensatz unter einem fremden Projekt.
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L, BOARD, 100L, new CardIngestService.DirectCard("Titel", "Body", null, null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(55L), true));

    // When
    service.create(bound(), "Titel", "Body", null, null, false, null, null, "k-1");

    // Then
    assertThat(idempotencyStore.status(new IdempotencyKey(PROJECT, "k-1"))).isEqualTo(201);
  }

  @Test
  void create_withExternalKey_ignoresTheIdempotencyKey() {
    // Given: E8 — der fachliche Schlüssel hat Vorrang, der technische greift gar nicht erst.
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    when(boardService.firstColumn(BOARD)).thenReturn(new ColumnView(100L, "Backlog", 0, null));
    when(ingest.createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null)))
        .thenReturn(new CardIngestService.CardCreation(angelegt(55L), true));

    // When
    service.create(bound(), "Titel", "Body", null, "sonar:abc", false, null, null, "k-1");
    service.create(bound(), "Titel", "Body", null, "sonar:abc", false, null, null, "k-1");

    // Then: beide Aufrufe erreichen die card-Fassade, deren externalKey-Abgleich entscheidet.
    verify(ingest, times(2))
        .createDirect(
            1L,
            BOARD,
            100L,
            new CardIngestService.DirectCard("Titel", "Body", "sonar:abc", null, null));
    assertThat(idempotencyStore.size()).isZero();
  }

  @Test
  void comment_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Board-Guard der card-Fassade schlaegt an. Fällt der requireOnBoard-Aufruf weg
    // (Mutant), würde der Kommentar fälschlich angelegt.
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 1L, BOARD);

    // When / Then
    assertThatThrownBy(() -> service.comment(bound(), 1L, "Hallo", null, null))
        .isInstanceOf(CardNotFoundException.class);
  }

  @Test
  void addLabel_delegatesToLabelService() {
    // When
    service.addLabel(bound(), 1L, "kit:nightrun");

    // Then
    verify(labelService).addToCard(1L, 1L, "kit:nightrun");
  }

  @Test
  void addLabel_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Board-Guard der card-Fassade schlaegt an. Fällt der requireOnBoard-Aufruf weg
    // (Mutant), bekäme eine Karte eines fremden Boards das Label.
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 1L, BOARD);

    // When / Then
    assertThatThrownBy(() -> service.addLabel(bound(), 1L, "kit:nightrun"))
        .isInstanceOf(CardNotFoundException.class);
    verify(labelService, never()).addToCard(anyLong(), anyLong(), anyString());
  }

  @Test
  void addLabel_throwsTokenNotBound_whenPrincipalUnbound() {
    // Given
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.addLabel(unbound, 1L, "kit:nightrun"))
        .isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void removeLabel_delegatesToLabelService() {
    // When
    service.removeLabel(bound(), 1L, "kit:nightrun");

    // Then
    verify(labelService).removeFromCard(1L, 1L, "kit:nightrun");
  }

  @Test
  void removeLabel_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: wie beim Hinzufuegen — ohne den Guard verlöre eine fremde Karte ihr Label.
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 1L, BOARD);

    // When / Then
    assertThatThrownBy(() -> service.removeLabel(bound(), 1L, "kit:nightrun"))
        .isInstanceOf(CardNotFoundException.class);
    verify(labelService, never()).removeFromCard(anyLong(), anyLong(), anyString());
  }

  @Test
  void removeLabel_throwsTokenNotBound_whenPrincipalUnbound() {
    // Given
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.removeLabel(unbound, 1L, "kit:nightrun"))
        .isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void listComments_mapsIdAuthorBodyAndCreatedAt_inServiceOrder() {
    // Given: die Kommentar-Fassade liefert bereits chronologisch sortiert
    Instant first = Instant.parse("2026-01-01T10:00:00Z");
    Instant second = Instant.parse("2026-01-01T11:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    9L,
                    42L,
                    3L,
                    "Anna",
                    "Erster",
                    first,
                    first,
                    "TOKEN",
                    "kit-nacht",
                    "claude-opus-5-5"),
                new CommentService.CommentView(
                    10L, 42L, 4L, "Bert", "Zweiter", second, second, null, null, null)));

    // When
    List<KanbanCompatService.Comment> result = service.listComments(bound(), 42L);

    // Then: Reihenfolge und Feldabbildung samt Herkunft bleiben erhalten (Issue #1623)
    assertThat(result)
        .extracting(
            KanbanCompatService.Comment::id,
            KanbanCompatService.Comment::author,
            KanbanCompatService.Comment::body,
            KanbanCompatService.Comment::createdAt,
            KanbanCompatService.Comment::origin,
            KanbanCompatService.Comment::tokenName,
            KanbanCompatService.Comment::agent)
        .containsExactly(
            tuple(9L, "Anna", "Erster", first, "TOKEN", "kit-nacht", "claude-opus-5-5"),
            tuple(10L, "Bert", "Zweiter", second, null, null, null));
  }

  @Test
  void listComments_reichtZugangsartUndKiDurch() {
    // Given (Issue #2208, Plan #2206 E6): das Kit liest den Absender über /api/kanban/*
    Instant at = Instant.parse("2026-01-01T10:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    9L,
                    42L,
                    3L,
                    "RZ",
                    "## Gespräch",
                    at,
                    at,
                    "TOKEN",
                    "anbieter",
                    null,
                    "STANDARD",
                    true),
                new CommentService.CommentView(
                    10L,
                    42L,
                    4L,
                    "Kunde",
                    "## Antwort",
                    at,
                    at,
                    "TOKEN",
                    "desktop",
                    null,
                    "APP",
                    false),
                new CommentService.CommentView(
                    11L, 42L, 4L, "Kunde", "Hallo", at, at, "SESSION", null, null, null, false)));

    // When
    List<KanbanCompatService.Comment> result = service.listComments(bound(), 42L);

    // Then
    assertThat(result)
        .extracting(KanbanCompatService.Comment::zugangArt, KanbanCompatService.Comment::vonKi)
        .containsExactly(tuple("STANDARD", true), tuple("APP", false), tuple(null, false));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void listComments_reichtVerfasserBerechtigtDurch(boolean berechtigt) {
    // Given (Issue #2487): das Kit liest, ob der Verfasser entscheiden darf
    Instant at = Instant.parse("2026-01-01T10:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    9L,
                    42L,
                    3L,
                    "Ada",
                    "x",
                    at,
                    at,
                    "SESSION",
                    null,
                    null,
                    null,
                    false,
                    false,
                    berechtigt)));

    // When
    List<KanbanCompatService.Comment> result = service.listComments(bound(), 42L);

    // Then
    assertThat(result)
        .extracting(KanbanCompatService.Comment::verfasserBerechtigt)
        .containsExactly(berechtigt);
  }

  @Test
  void updateComment_delegatesToCommentService_whenCommentBelongsToCard() {
    // Given: der Kommentar 9 haengt an der Karte 42
    Instant at = Instant.parse("2026-01-01T10:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    9L, 42L, 1L, "Anna", "Alt", at, at, null, null, null)));

    // When
    service.updateComment(bound(), 42L, 9L, "Neu", null);

    // Then
    verify(commentService).update(1L, 9L, "Neu", null);
  }

  @Test
  void updateComment_reichtDieLaufkennungAnDenCommentServiceDurch() {
    // Given: der Kommentar 9 haengt an der Karte 42 (Issue #1428)
    Instant at = Instant.parse("2026-01-01T10:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    9L, 42L, 1L, "Anna", "Alt", at, at, null, null, null)));

    // When
    service.updateComment(bound(), 42L, 9L, "Neu", LAUF);

    // Then
    verify(commentService).update(1L, 9L, "Neu", LAUF);
  }

  @Test
  void updateComment_throwsCommentNotFound_whenCommentBelongsToAnotherCard() {
    // Given: an der Karte 42 haengt nur der Kommentar 10. Ohne die Zugehoerigkeitspruefung
    // (Mutant) ersetzte ein Aufruf ueber eine Karte des Boards einen Kommentar einer fremden.
    Instant at = Instant.parse("2026-01-01T10:00:00Z");
    when(commentService.list(1L, 42L))
        .thenReturn(
            List.of(
                new CommentService.CommentView(
                    10L, 42L, 1L, "Anna", "Alt", at, at, null, null, null)));

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.updateComment(principal, 42L, 9L, "Neu", null))
        .isInstanceOf(CommentNotFoundException.class);
    verify(commentService, never()).update(anyLong(), anyLong(), anyString());
  }

  @Test
  void updateComment_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Board-Guard der card-Fassade schlaegt an
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 42L, BOARD);

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.updateComment(principal, 42L, 9L, "Neu", null))
        .isInstanceOf(CardNotFoundException.class);
    verify(commentService, never()).update(anyLong(), anyLong(), anyString());
  }

  @Test
  void updateComment_throwsTokenNotBound_whenPrincipalUnbound() {
    // Given
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.updateComment(unbound, 42L, 9L, "Neu", null))
        .isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void listComments_returnsEmptyList_whenItemHasNoComments() {
    // Given: keine Kommentare am Item

    // When / Then: leere Liste statt null
    assertThat(service.listComments(bound(), 42L)).isEmpty();
  }

  @Test
  void listComments_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Lese-Guard der card-Fassade schlaegt an (fremdes Board oder Papierkorb, Issue
    // #1623). Fällt der Aufruf weg (Mutant), würden Kommentare fremder Karten lesbar.
    doThrow(new CardNotFoundException()).when(ingest).requireReadableOnBoard(1L, 42L, BOARD);

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.listComments(principal, 42L))
        .isInstanceOf(CardNotFoundException.class);
  }

  @Test
  void listActivity_mapsAllFields_inServiceOrder() {
    // Given: die card-Fassade liefert bereits chronologisch sortiert
    Instant first = Instant.parse("2026-01-01T10:00:00Z");
    Instant second = Instant.parse("2026-01-01T11:00:00Z");
    when(cardService.listActivityViews(1L, 42L))
        .thenReturn(
            List.of(
                new CardService.ActivityView(
                    9L,
                    3L,
                    "CREATED",
                    "Angelegt",
                    first,
                    "TOKEN",
                    "Nachtlauf",
                    "claude-opus-5",
                    null,
                    "Manne",
                    true),
                new CardService.ActivityView(
                    10L, null, "MOVED", "Verschoben", second, null, null, null, "READY", null)));

    // When
    List<KanbanCompatService.Activity> result = service.listActivity(bound(), 42L);

    // Then: Reihenfolge und Feldabbildung bleiben erhalten
    assertThat(result)
        .extracting(
            KanbanCompatService.Activity::id,
            KanbanCompatService.Activity::actorUserId,
            KanbanCompatService.Activity::type,
            KanbanCompatService.Activity::detail,
            KanbanCompatService.Activity::createdAt,
            KanbanCompatService.Activity::origin,
            KanbanCompatService.Activity::tokenName,
            KanbanCompatService.Activity::agent,
            KanbanCompatService.Activity::columnKey,
            KanbanCompatService.Activity::actorName,
            KanbanCompatService.Activity::kitZugang)
        .containsExactly(
            tuple(
                9L,
                3L,
                "CREATED",
                "Angelegt",
                first,
                "TOKEN",
                "Nachtlauf",
                "claude-opus-5",
                null,
                "Manne",
                true),
            tuple(
                10L, null, "MOVED", "Verschoben", second, null, null, null, "READY", null, false));
  }

  @Test
  void listActivity_returnsEmptyList_whenItemHasNoActivity() {
    // Given: kein Verlaufseintrag am Item

    // When / Then: leere Liste statt null
    assertThat(service.listActivity(bound(), 42L)).isEmpty();
  }

  @Test
  void listActivity_throwsCardNotFound_whenCardNotOnBoard() {
    // Given: der Lese-Guard der card-Fassade schlaegt an (fremdes Board oder Papierkorb, Issue
    // #1623). Fällt der Aufruf weg (Mutant), würde der Verlauf fremder Karten lesbar.
    doThrow(new CardNotFoundException()).when(ingest).requireReadableOnBoard(1L, 42L, BOARD);

    // When / Then
    KanbanPrincipal principal = bound();
    assertThatThrownBy(() -> service.listActivity(principal, 42L))
        .isInstanceOf(CardNotFoundException.class);
  }

  @Test
  void listActivity_throwsTokenNotBound_whenPrincipalUnbound() {
    // Given
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.listActivity(unbound, 42L))
        .isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void epics_mapsProgressFromCardService() {
    // Given
    when(epics.listEpics(1L, BOARD))
        .thenReturn(
            List.of(
                new EpicService.EpicView(
                    5L, 3, "Epic", "desc", "E", 2, 4, List.of(1, 2, 3, 4), List.of(1), 1)));

    // When
    List<KanbanCompatService.Epic> result = service.epics(bound());

    // Then
    assertThat(result)
        .singleElement()
        .extracting(e -> e.progress().total(), e -> e.progress().done())
        .containsExactly(4, 2);
  }

  @Test
  void labels_liestDieLabelsDesGebundenenBoardsNachNameSortiert() {
    // Given: nur das gebundene Board wird abgefragt; Labels anderer Boards kommen nie an.
    when(labelService.listNamesAndColors(1L, BOARD))
        .thenReturn(
            List.of(
                new LabelService.LabelNameColor("Ux", "#1565c0"),
                new LabelService.LabelNameColor("Bug", "#c62828")));

    // When
    List<KanbanCompatService.KanbanLabel> result = service.labels(bound());

    // Then
    assertThat(result)
        .containsExactly(
            new KanbanCompatService.KanbanLabel("Bug", "#c62828"),
            new KanbanCompatService.KanbanLabel("Ux", "#1565c0"));
    verify(labelService).listNamesAndColors(1L, BOARD);
  }

  @Test
  void labels_boardOhneLabels_liefertLeereListe() {
    when(labelService.listNamesAndColors(1L, BOARD)).thenReturn(List.of());

    assertThat(service.labels(bound())).isEmpty();
  }

  @Test
  void labels_throwsTokenNotBound_whenPrincipalUnbound() {
    KanbanPrincipal unbound = new KanbanPrincipal(1L, 2L, null, null, "Token");

    assertThatThrownBy(() -> service.labels(unbound)).isInstanceOf(TokenNotBoundException.class);
  }

  @Test
  void items_exposesLabelNamesPerCard() {
    // Given: die Label-Namen kommen als Batch aus der card-Fassade, abgefragt fuer genau die
    // sichtbaren Karten-IDs.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 100L, 1)));
    when(labelService.namesByCard(BOARD, List.of(1L))).thenReturn(Map.of(1L, List.of("Bug", "Ux")));

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: pro Karte die Label-Namen (nicht IDs)
    assertThat(grouped.get("BACKLOG"))
        .singleElement()
        .extracting(KanbanCompatService.Item::labels)
        .isEqualTo(List.of("Bug", "Ux"));
  }

  @Test
  void items_returnsEmptyLabels_forCardMissingInLabelBatch() {
    // Given: die Batch-Antwort kennt die Karte nicht — die Ausgabe muss dennoch eine leere Liste
    // tragen (nicht null), damit der Adapter kein Sonderfall-Handling braucht.
    when(boardService.listColumns(BOARD)).thenReturn(standardColumns());
    when(ingest.listBoardItems(1L, BOARD)).thenReturn(List.of(item(1L, 100L, 1)));
    when(labelService.namesByCard(BOARD, List.of(1L))).thenReturn(Map.of());

    // When
    Map<String, List<KanbanCompatService.Item>> grouped = service.items(bound());

    // Then: leere Liste, nicht null
    assertThat(grouped.get("BACKLOG"))
        .singleElement()
        .extracting(KanbanCompatService.Item::labels)
        .isEqualTo(List.of());
  }

  /** Ein schreibender Aufruf der Schicht, benannt für die Ausgabe des parametrisierten Tests. */
  @FunctionalInterface
  interface Schreibaufruf {
    void ausfuehren(KanbanCompatService service, KanbanPrincipal principal);
  }

  /** Alle schreibenden Aufrufe der Schicht (Issue #2164, Plan #2152 A10). */
  static Stream<Arguments> schreibaufrufe() {
    return Stream.of(
        Arguments.of(
            "create",
            (Schreibaufruf)
                (s, p) ->
                    s.create(p, "Titel", "Body", null, null, false, null, null, "schluessel")),
        Arguments.of(
            "replaceDependencies",
            (Schreibaufruf) (s, p) -> s.replaceDependencies(p, 42L, List.of(7))),
        Arguments.of("move", (Schreibaufruf) (s, p) -> s.move(p, 42L, "READY", 0)),
        Arguments.of("update", (Schreibaufruf) (s, p) -> s.update(p, 42L, "Titel", "Body")),
        Arguments.of("addLabel", (Schreibaufruf) (s, p) -> s.addLabel(p, 42L, "kit:night")),
        Arguments.of("removeLabel", (Schreibaufruf) (s, p) -> s.removeLabel(p, 42L, "kit:night")),
        Arguments.of(
            "comment", (Schreibaufruf) (s, p) -> s.comment(p, 42L, "Text", "schluessel", LAUF)),
        Arguments.of(
            "updateComment", (Schreibaufruf) (s, p) -> s.updateComment(p, 42L, 3L, "Text", LAUF)));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("schreibaufrufe")
  void schreibenWirdBeiFremdemBoardAbgewiesen(String name, Schreibaufruf aufruf) {
    // Given
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);

    // When / Then
    assertThatThrownBy(() -> aufruf.ausfuehren(service, bound()))
        .isInstanceOf(FremdesBoardException.class);
    verifyNoInteractions(moveService, labelService, commentService, epics);
    verify(ingest, never()).createDirect(anyLong(), anyLong(), anyLong(), any());
    verify(ingest, never()).replaceDependenciesFromIngest(anyLong(), anyLong(), anyLong(), any());
    verify(ingest, never()).updateContent(anyLong(), anyLong(), anyString(), any());
    assertThat(idempotencyStore.size()).isZero();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("schreibaufrufe")
  void eineKarteAusserhalbDesBoardsBleibtBeiFremdemBoard404(String name, Schreibaufruf aufruf) {
    // Given: Die Board-Grenze geht vor; wer außerhalb fragt, erfährt nichts über das Projekt.
    // Anlegen und Abhängigkeiten adressieren das Projekt selbst und haben keine Kartengrenze.
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);
    doThrow(new CardNotFoundException()).when(ingest).requireOnBoard(1L, 42L, BOARD);

    // When / Then
    if ("create".equals(name) || "replaceDependencies".equals(name)) {
      assertThatThrownBy(() -> aufruf.ausfuehren(service, bound()))
          .isInstanceOf(FremdesBoardException.class);
    } else {
      assertThatThrownBy(() -> aufruf.ausfuehren(service, bound()))
          .isInstanceOf(CardNotFoundException.class);
    }
  }

  @Test
  @DisplayName("Zugang der App wird bei fremdem Board abgewiesen")
  void zugangDerAppWirdBeiFremdemBoardAbgewiesen() {
    // Given: Die Desktop-App (#2097) schreibt über dieselbe Schicht; geantwortet wird in GitLab.
    KanbanPrincipal app = new KanbanPrincipal(1L, 2L, PROJECT, BOARD, "Desktop-App", true);
    when(boardService.requireProjectId(BOARD)).thenReturn(PROJECT);
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);

    // When / Then
    assertThatThrownBy(() -> service.comment(app, 42L, "Antwort", null, null))
        .isInstanceOf(FremdesBoardException.class);
    verifyNoInteractions(commentService);
  }

  @Test
  void lesenBleibtBeiFremdemBoardMoeglich() {
    // Given: Die Sperre trifft nur das Schreiben.
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(anyLong());
    when(commentService.list(1L, 42L)).thenReturn(List.of());

    // When / Then
    assertThat(service.listComments(bound(), 42L)).isEmpty();
  }
}
