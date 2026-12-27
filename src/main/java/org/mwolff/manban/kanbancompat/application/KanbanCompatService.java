package org.mwolff.manban.kanbancompat.application;

import static org.mwolff.manban.kanbancompat.application.KanbanBindung.requireBound;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.ColumnView;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardIngestService.BoardItemView;
import org.mwolff.manban.card.application.CardMoveService;
import org.mwolff.manban.card.application.CardService;
import org.mwolff.manban.card.application.EpicService;
import org.mwolff.manban.card.application.LabelService;
import org.mwolff.manban.comment.application.CommentNotFoundException;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.common.KitNamen;
import org.mwolff.manban.common.KitNamen.Sache;
import org.mwolff.manban.common.KitNamen.Schutz;
import org.mwolff.manban.project.application.BoardQuelle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compat-Schicht für die Toolbox-Kanban-API (tbx.mjs / board.mjs). Bildet das feste
 * 5-Spalten-Protokoll (BACKLOG/READY/IN_PROGRESS/IN_REVIEW/DONE) auf ein manban-Board ab und
 * operiert ausschließlich auf dem an das Token gebundenen Board (#44). Rechte laufen über die
 * bestehenden Services (CardService/CardIngestService/CardMoveService/EpicService/CommentService →
 * PermissionChecker).
 *
 * <p>Spalten-Mapping ausschließlich per Namensabgleich (Backlog/Ready/In Progress/In Review/Done).
 * Eine Spalte ohne kanonischen Namen trägt <em>keinen</em> Kanban-Key: Ihre Karten gelten als
 * „nicht bereit, nicht fertig" und werden unter BACKLOG gemeldet. Sonst würde eine eigene Spalte
 * allein durch ihre Position einen Zustand behaupten, den ihr niemand gegeben hat — eine Karte in
 * „Anstehend" wäre für die Automatisierung freigegeben, eine in „Zurückgestellt" erledigt (#697).
 *
 * <p>Schreibsperre bei fremdem Board (Issue #2164, Plan #2152 A10): Jeder schreibende Aufruf lehnt
 * mit {@link org.mwolff.manban.project.application.FremdesBoardException} (409) ab, wenn das Board
 * des Projekts in einem fremden System liegt — auch für den Zugang der Desktop-App, die dann dort
 * antwortet. Geprüft wird nach der Board-Grenze, damit eine Karte außerhalb des gebundenen Boards
 * weiter 404 ergibt, und vor dem Idempotenz-Schlüssel, damit eine Ablehnung nichts festhält.
 * Durchläufe und Kosten ({@code /api/kanban/night-runs}) liegen in einem anderen Modul und bleiben
 * offen.
 */
// PMD.CouplingBetweenObjects: Übersetzungsschicht einer fremden API auf vier Fach-Fassaden (Board,
// Karte, Label, Kommentar) samt deren View-Typen und den Response-Records des Protokolls. Seit
// Issue #1001 kommt der Idempotenz-Guard dazu. Eine Aufteilung zerrisse ein festes Protokoll über
// mehrere Services, ohne dass eine einzige Übersetzung einfacher würde.
@SuppressWarnings("PMD.CouplingBetweenObjects")
@Service
public class KanbanCompatService {

  /** Kanban-Key der Backlog-Spalte. */
  public static final String BACKLOG = "BACKLOG";

  /** Kanban-Key der Done-Spalte; beim Ingest ausgeschlossen (#569, E8b). */
  private static final String DONE = "DONE";

  /** Feste Reihenfolge der Kanban-Spalten-Keys (spiegelt das tbx.mjs-Protokoll). */
  public static final List<String> COLUMNS =
      List.of(BACKLOG, "READY", "IN_PROGRESS", "IN_REVIEW", DONE);

  /**
   * Titelanfänge der Karten, die die Prüfung im Build-Dienst anlegt; dieselben Texte wie {@code
   * titelPraefix} in {@code scripts/mutationskarten.mjs}.
   */
  private static final List<String> PRUEFKARTEN_TITEL =
      List.of("Mutations-Überlebende in ", "Abdeckungslücken in ");

  private final BoardService boardService;
  private final CardService cardService;
  private final CardIngestService ingest;
  private final CardMoveService moveService;
  private final EpicService epicService;
  private final LabelService labelService;
  private final CommentService commentService;
  private final IdempotencyGuard idempotency;
  private final BoardQuelle boardQuelle;

  public KanbanCompatService(
      BoardService boardService,
      CardService cardService,
      CardIngestService ingest,
      CardMoveService moveService,
      EpicService epicService,
      LabelService labelService,
      CommentService commentService,
      IdempotencyGuard idempotency,
      BoardQuelle boardQuelle) {
    this.boardService = boardService;
    this.cardService = cardService;
    this.ingest = ingest;
    this.moveService = moveService;
    this.epicService = epicService;
    this.labelService = labelService;
    this.commentService = commentService;
    this.idempotency = idempotency;
    this.boardQuelle = boardQuelle;
  }

  /**
   * Lehnt ab, wenn das Projekt des gebundenen Boards ein fremdes Board hat (Issue #2164).
   *
   * @return die Projekt-ID des gebundenen Boards
   */
  private long pruefeSchreibbar(long boardId) {
    long projectId = boardService.requireProjectId(boardId);
    boardQuelle.pruefeSchreibbar(projectId);
    return projectId;
  }

  /**
   * Nach Kanban-Spalte gruppierte, nicht-archivierte Items des gebundenen Boards (inkl. Vorhaben).
   *
   * <p>Ein Arbeitspaket steht unter seinem Status, jede übrige Karte unter dem Kanban-Key ihrer
   * Spalte (Plan #1294, E12) — siehe {@link #key}.
   *
   * <p>Karten im Ideen-Speicher bleiben ausgeschlossen (#434): Sie tragen weiterhin Board und
   * Spalte, sind in der Oberfläche aber ausgeblendet. Ohne diesen Filter meldete die Schnittstelle
   * sie als reguläre Karten ihrer Spalte — Kit und Nacht-Runner sahen dann Aufgaben, die für
   * Menschen auf dem Board nicht existieren.
   */
  @Transactional(readOnly = true)
  public Map<String, List<Item>> items(KanbanPrincipal principal) {
    long boardId = requireBound(principal);
    // listBoardItems prueft Board-Existenz und Projekt-Mitgliedschaft und filtert archivierte
    // sowie im Ideen-Speicher liegende Karten bereits im card-Modul heraus.
    List<BoardItemView> visible = ingest.listBoardItems(principal.userId(), boardId);

    Map<Long, String> nameByColumn = nameByColumn(boardId);
    Map<String, List<Item>> grouped = new LinkedHashMap<>();
    for (String key : COLUMNS) {
      grouped.put(key, new ArrayList<>());
    }

    Map<Long, List<String>> labelsByCard =
        labelService.namesByCard(boardId, visible.stream().map(BoardItemView::id).toList());

    for (BoardItemView c : visible) {
      String key = key(c, nameByColumn);
      // grouped ist mit allen COLUMNS-Keys vorbelegt und key stammt aus COLUMNS;
      // requireNonNull macht das fuer NullAway explizit (Map.get liefert @Nullable).
      Objects.requireNonNull(grouped.get(key))
          .add(
              new Item(
                  c.id(),
                  c.number(),
                  c.title(),
                  c.description(),
                  key,
                  c.positionInColumn(),
                  // Protokoll, nicht Vokabular: Der Typ-Wert unten ist Teil der
                  // kanbancompat-Schnittstelle. Der Board-Adapter board.mjs des
                  // claude-workflow-kit filtert darauf und liest /api/kanban/epics; die
                  // Umbenennung auf "Vorhaben" betrifft nur die Oberflaeche, nie den Draht.
                  c.epic() ? "epic" : "card",
                  labelsByCard.getOrDefault(c.id(), List.of()),
                  c.externalKey(),
                  c.derivedFrom()));
    }
    return grouped;
  }

  /**
   * Nimmt einen kanbancompat-Ingest entgegen und legt ihn als Karte auf dem Board an, an das der
   * Zugang gebunden ist (Issue #1203, E8). Zurückgegeben werden {@code id} und die projektweite
   * {@code number} der Karte (#402), damit CLI/Adapter direkt {@code #N} zeigen können.
   *
   * <p><strong>Die Leitplanke gegen autonomes Abarbeiten bleibt, nur an anderer Stelle:</strong>
   * Ein Ingest ohne {@code direct} landet in der ersten Spalte des gebundenen Boards, nicht in
   * <em>Ready</em>. Der Nachtlauf zieht aus Ready, arbeitet also weiterhin nur ab, was ein Mensch
   * dorthin gestellt hat. Vorher lag eine solche Karte board-los im Ideen-Pool; mit dem Pool
   * entfällt dieser Weg (Plan #1199).
   *
   * <p>{@code direct} entscheidet nur noch, wie streng ein angegebenes {@code column} aufgelöst
   * wird — siehe {@link #zielSpalteId}. {@code ideaStored} bleibt im Request zulässig, hat aber
   * keine Wirkung mehr; die Begründung steht am Anfrage-DTO des Controllers.
   *
   * <p><strong>Idempotenz (Issue #1001, E7/E8):</strong> Mit einem {@code idempotencyKey} tritt die
   * Anlage je Projekt und Schlüssel genau einmal ein; jede Wiederholung bekommt dieselbe Antwort.
   * Ist ein {@code externalKey} gesetzt, greift der Idempotenz-Schlüssel gar nicht erst — der
   * fachliche Schlüssel mit unbegrenzter Lebensdauer hat Vorrang vor dem technischen mit kurzer.
   */
  @Transactional
  public Created create(
      KanbanPrincipal principal,
      String title,
      @Nullable String body,
      @Nullable String column,
      @Nullable String externalKey,
      boolean direct,
      @Nullable Integer number,
      @Nullable Integer derivedFrom,
      @Nullable String idempotencyKey) {
    long boardId = requireBound(principal);
    long projectId = pruefeSchreibbar(boardId);
    String key = normalizeExternalKey(externalKey);
    NeueKarte neu = new NeueKarte(title, body, column, key, direct, number, derivedFrom);
    String idempotent = key == null ? normalizeIdempotencyKey(idempotencyKey) : null;
    if (idempotent == null) {
      return createNow(principal, boardId, neu);
    }
    return idempotency.execute(
        projectId,
        idempotent,
        "POST /items",
        Created.class,
        () -> createNow(principal, boardId, neu));
  }

  /** Die Werte einer neuen Karte, die gemeinsam vom Request bis zur Anlage reisen. */
  private record NeueKarte(
      String title,
      @Nullable String body,
      @Nullable String column,
      @Nullable String key,
      boolean direct,
      @Nullable Integer number,
      @Nullable Integer derivedFrom) {}

  /** Die eigentliche Anlage, mit oder ohne Idempotenz-Schlüssel davor. */
  private Created createNow(KanbanPrincipal principal, long boardId, NeueKarte neu) {
    requireImportPreconditions(neu.number(), neu.key());
    // Die Spalte wird VOR dem Duplikat-Check in createDirect aufgelöst. Damit meldet ein
    // ungültiges `column` denselben Fehler, egal ob der Schlüssel schon eine Karte trifft —
    // sonst hinge die Fehlermeldung davon ab, ob zufällig schon eine existiert.
    long columnId = zielSpalteId(boardId, neu.column(), neu.direct());
    CardIngestService.CardCreation result =
        ingest.createDirect(
            principal.userId(),
            boardId,
            columnId,
            new CardIngestService.DirectCard(
                neu.title(), neu.body(), neu.key(), neu.number(), neu.derivedFrom()));
    // Jede board-gebundene Karte trägt eine Nummer; requireNonNull macht das fuer NullAway
    // explizit (CardView.number() ist bis zum Pool-Rückbau noch @Nullable).
    return new Created(
        result.view().id(), Objects.requireNonNull(result.view().number()), result.created());
  }

  /**
   * Ersetzt die Abhängigkeiten einer Karte des gebundenen Projekts (Issue #566) — der Weg, auf dem
   * ein Migrations-Script die {@code Issue #N}-Verweise eines fremden Trackers überträgt.
   *
   * <p>Der Guard prüft das <em>Projekt</em> des gebundenen Boards, nicht das Board selbst: Ein
   * Migrations-Script verknüpft Karten, die es über mehrere Boards eines Projekts verteilt hat, und
   * der board-bezogene Guard von {@link #move} und {@link #comment} antwortete für die Karten der
   * übrigen Boards mit 404.
   *
   * <p>Ersetzen-Semantik: Die übergebene Liste tritt an die Stelle der vorhandenen Verweise. Damit
   * ist ein wiederholter Aufruf mit derselben Liste folgenlos, ohne dass es eine Sonderbehandlung
   * für Dubletten bräuchte.
   */
  @Transactional
  public void replaceDependencies(
      KanbanPrincipal principal, long cardId, @Nullable List<Integer> dependsOn) {
    long boardId = requireBound(principal);
    long projectId = boardService.requireProjectId(boardId);
    boardQuelle.pruefeSchreibbar(projectId);
    ingest.replaceDependenciesFromIngest(principal.userId(), cardId, projectId, dependsOn);
  }

  /**
   * Zielspalte des Ingests (#569, seit #1203 für jeden Ingest).
   *
   * <p>Fehlt {@code column} (oder ist es JSON-{@code null}), bleibt es bei der ersten Spalte — das
   * ist das Verhalten seit #535, und bestehende Aufrufer wie der Sonar-Sync senden keines.
   *
   * <p><strong>{@code direct} entscheidet nur noch die Strenge (E8a).</strong> Mit {@code
   * direct=true} bleibt ein nicht auflösbarer Schlüssel — unbekannter Key, leerer String, oder ein
   * Key ohne passende Spalte auf diesem Board — ein Requestfehler, wie seit #569. Ohne {@code
   * direct} greift stattdessen die erste Spalte: {@code .claude/kit/board.mjs} sendet {@code
   * column: "BACKLOG"} bedingungslos und lässt für eine Idee nur {@code direct} weg. Ein 400 träfe
   * damit genau die ältere Kit-Version, der die Zusage gilt, weiter anlegen zu können — auf einem
   * Board ohne Backlog-Spalte, an dem der Aufrufer nichts ändern kann.
   *
   * <p><strong>DONE ist ausgeschlossen</strong>, auf beiden Wegen: Ein Werkzeug von außen legt
   * nichts an, was bereits erledigt ist — dass eine Karte fertig ist, stellt ein Mensch auf dem
   * Board fest. Das ist eine fachliche Regel und kein Auflösungsfehler, deshalb führt sie auch ohne
   * {@code direct} zur Ablehnung statt zum Rückfall auf die erste Spalte (E8b).
   */
  private long zielSpalteId(long boardId, @Nullable String column, boolean direct) {
    if (column == null) {
      return boardService.firstColumn(boardId).id();
    }
    if (DONE.equals(normalizeColumnKey(column))) {
      throw InvalidKanbanColumnException.doneNichtAnlegbar();
    }
    if (direct) {
      return columnIdForKey(boardId, column);
    }
    return findColumnIdForKey(boardId, column)
        .orElseGet(() -> boardService.firstColumn(boardId).id());
  }

  /**
   * Die Pflicht, die an einer vorgegebenen Nummer hängt (#565).
   *
   * <p>Der {@code externalKey} ist Pflicht, weil die Import-Vorbedingung („keine Karte ohne
   * Schlüssel") sich sonst selbst aushebelt: Der erste Aufruf ohne Schlüssel legt eine
   * schlüssellose Karte an, und ab dem zweiten lehnt die Vorbedingung denselben Import ab.
   *
   * <p>Die frühere zweite Pflicht ({@code direct=true}) ist mit dem Ideen-Pool entfallen (#1203,
   * E8): Es gibt keinen Anlegeweg mehr, der eine Nummer nicht vergeben könnte.
   *
   * <p>Es ist ein Requestfehler (400), kein Zustandskonflikt — derselbe Aufruf ist zu keinem
   * Zeitpunkt und gegen kein Projekt gültig.
   */
  private static void requireImportPreconditions(
      @Nullable Integer number, @Nullable String normalizedKey) {
    if (number == null) {
      return;
    }
    if (normalizedKey == null) {
      throw new InvalidNumberedIngestException();
    }
  }

  /** Leer oder nur Leerzeichen gilt als „kein Schlüssel", sonst getrimmt — wie beim externalKey. */
  private static @Nullable String normalizeIdempotencyKey(@Nullable String idempotencyKey) {
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      return null;
    }
    return idempotencyKey.trim();
  }

  /**
   * Normalisiert den Idempotenz-Schlüssel (#534): getrimmt, auf die Spaltenlänge (100) gekappt,
   * leer wird zu {@code null} (kein Schlüssel).
   */
  private static @Nullable String normalizeExternalKey(@Nullable String externalKey) {
    if (externalKey == null || externalKey.isBlank()) {
      return null;
    }
    String trimmed = externalKey.trim();
    // Ohne Grenz-Verzweigung (substring(0, length) liefert this): eine <=-Bedingung wäre an der
    // exakten Grenze ein äquivalenter, untötbarer PIT-Mutant.
    return trimmed.substring(0, Math.min(trimmed.length(), 100));
  }

  /**
   * Setzt bei einem Arbeitspaket den Status, sonst verschiebt es das Item des gebundenen Boards in
   * die Ziel-Spalte an die Ziel-Position (Plan #1294, E11).
   *
   * <p>Ein Arbeitspaket wandert über {@link CardMoveService#setStatus} ans Ende der Prozessspalte
   * des Status, wenn das Board eine hat, sonst bleibt es liegen (Korrektur #787, Issue #1326);
   * {@code position} hat dabei keine Wirkung, und das Board braucht keine Spalte für den Schlüssel.
   * Vorhaben und die Dokumentarten tragen keinen Status und werden wie bisher verschoben. Pfad und
   * Antwortform bleiben für beide Fälle gleich, damit jeder bestehende Aufrufer lauffähig bleibt.
   */
  @Transactional
  public void move(KanbanPrincipal principal, long cardId, String column, int position) {
    long boardId = requireBound(principal);
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    if (cardService.getCard(principal.userId(), cardId).status() != null) {
      // Die Kanban-Keys sind zugleich die Statusnamen der card-Fassade (E24).
      moveService.setStatus(principal.userId(), cardId, requireKanbanKey(column));
      return;
    }
    long columnId = columnIdForKey(boardId, column);
    moveService.move(principal.userId(), cardId, columnId, position);
  }

  /**
   * Ersetzt Titel und Rumpf eines Items des gebundenen Boards (#571) — der Schreibweg, über den das
   * claude-workflow-kit den geschärften Issue-Text zurückschreibt.
   *
   * <p>Geht bewusst über {@link CardIngestService#updateContent} statt über das Voll-Update: Sonst
   * verlören Karten bei jedem Body-Update ihre Vorhaben-Zuordnung und ihr Fälligkeitsdatum und
   * Vorhaben ihr Kürzel, weil dieser Aufrufer diese Felder gar nicht kennt.
   *
   * <p>Reichweite wie bei {@link #move} und {@link #comment}: nur Karten und Vorhaben des
   * gebundenen Boards. Karten anderer Boards sind über {@code requireOnBoard} ausgeschlossen und
   * antworten mit 404.
   *
   * <p>Der Zugang der Prüfung darf nur ergänzen (Issue #2366, Plan #2363 E8), und das nur an nicht
   * freigegebenen Prüfkarten im Backlog (Issue #2382) — siehe {@link #pruefeNurErgaenzt}. Für ihn
   * steht die Kartensperre vor dem ersten Lesen: Eine gleichzeitige Freigabe ist damit entweder
   * schon sichtbar und weist ihn ab, oder sie wartet, bis sein Text feststeht (Issue #2425).
   *
   * @throws PruefZugangRegelException der Zugang der Prüfung schreibt mehr als die Beschreibung
   *     einer nicht freigegebenen Prüfkarte (403)
   */
  @Transactional
  public Item update(KanbanPrincipal principal, long cardId, String title, @Nullable String body) {
    long boardId = requireBound(principal);
    if (principal.pruefZugang()) {
      ingest.sperreGegenFreigabe(cardId, boardId);
    }
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    if (principal.pruefZugang()) {
      pruefeNurErgaenzt(
          boardId, ingest.itemOnBoard(principal.userId(), cardId, boardId), title, body);
    }
    return item(boardId, ingest.updateContent(principal.userId(), cardId, title, body));
  }

  /**
   * Die Grenze des Zugangs der Prüfung beim Schreiben: Titel wie im Bestand, Text in {@code body},
   * kein Vorhaben. Sie steht hier und nicht im Controller, weil sie den Bestand braucht und in der
   * Transaktion des Schreibens laufen muss.
   *
   * <p>Die Beschreibung einer Karte ist der Auftrag, den ein Sprachmodell nach der Freigabe
   * ausführt. Darum erreicht dieser Zugang nur Karten, die er mit demselben Inhalt auch selbst
   * anlegen könnte: eine Prüfkarte im Backlog ohne Freigabe-Label (Issue #2382).
   */
  private void pruefeNurErgaenzt(
      long boardId, BoardItemView bestand, String title, @Nullable String body) {
    if (bestand.epic()
        || !bestand.title().equals(title)
        || body == null
        || body.isBlank()
        || PRUEFKARTEN_TITEL.stream().noneMatch(title::startsWith)
        || istFreigegeben(boardId, bestand)) {
      throw PruefZugangRegelException.ergaenzen();
    }
  }

  /**
   * Ob ein Mensch die Karte schon freigegeben hat: Sie liegt nicht mehr im Backlog, oder sie trägt
   * ein Label, das nur ein Mensch setzt, weil es Arbeit freigibt ({@link Schutz#NUR_MENSCH_SETZT}).
   */
  private boolean istFreigegeben(long boardId, BoardItemView karte) {
    return !BACKLOG.equals(key(karte, nameByColumn(boardId)))
        || labelService
            .namesByCard(boardId, List.of(karte.id()))
            .getOrDefault(karte.id(), List.of())
            .stream()
            .flatMap(name -> KitNamen.STANDARD.sache(name).stream())
            .map(Sache::schutz)
            .anyMatch(Schutz.NUR_MENSCH_SETZT::equals);
  }

  /**
   * Ergänzt an einem Item des gebundenen Boards genau ein Label (#574) — der Weg, auf dem das
   * claude-workflow-kit seine Labels setzt. Die Richtung der Freigabe-Labels erzwingt {@code
   * LabelService} (Issue #1421).
   *
   * <p>Reichweite wie bei {@link #move} und {@link #comment}: Der Board-Guard der card-Fassade
   * schließt Karten anderer Boards mit 404 aus. Das gilt auch innerhalb desselben Projekts, wo die
   * Projektberechtigung allein nicht schützt.
   *
   * <p>Alle übrigen Labels der Karte bleiben unverändert; ein bereits gesetztes Label erneut zu
   * setzen ist Erfolg (Einzelheiten in {@code LabelService.addToCard}).
   */
  @Transactional
  public void addLabel(KanbanPrincipal principal, long cardId, String name) {
    long boardId = requireBound(principal);
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    labelService.addToCard(principal.userId(), cardId, name);
  }

  /** Gegenstück zu {@link #addLabel}: entfernt genau ein Label, alle übrigen bleiben stehen. */
  @Transactional
  public void removeLabel(KanbanPrincipal principal, long cardId, String name) {
    long boardId = requireBound(principal);
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    labelService.removeFromCard(principal.userId(), cardId, name);
  }

  /**
   * Kommentiert ein Item des gebundenen Boards. Mit einem {@code idempotencyKey} entsteht der
   * Kommentar je Projekt und Schlüssel genau einmal (Issue #1001); zwei verschiedene Schlüssel mit
   * gleichem Text ergeben bewusst zwei Kommentare.
   *
   * <p>Die Laufkennung geht an das Anlegen (Issue #1428). Eine Wiederholung mit demselben Schlüssel
   * fasst den Kommentar nicht an; er behält die Kennung des ersten Anlegens.
   *
   * @return die ID des Kommentars, bei einer Wiederholung die des ursprünglichen (Issue #2503);
   *     leer nur, wenn der Schlüssel aus einer Fassung stammt, die sie noch nicht ablegte
   */
  @Transactional
  public Optional<CommentCreated> comment(
      KanbanPrincipal principal,
      long cardId,
      String body,
      @Nullable String idempotencyKey,
      @Nullable Instant laufStart) {
    long boardId = requireBound(principal);
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    String idempotent = normalizeIdempotencyKey(idempotencyKey);
    Supplier<CommentCreated> action =
        () ->
            new CommentCreated(
                commentService.create(principal.userId(), cardId, body, laufStart).id());
    if (idempotent == null) {
      return Optional.of(action.get());
    }
    return idempotency.executeOrEmpty(
        boardService.requireProjectId(boardId),
        idempotent,
        "POST /items/" + cardId + "/comments",
        CommentCreated.class,
        action);
  }

  /**
   * Kommentare eines Items des gebundenen Boards in chronologischer Reihenfolge (#448).
   *
   * <p>Gegenstück zu {@link #comment}: Ohne diesen Lesepfad waren über die Schnittstelle
   * geschriebene Kommentare (Abschlussberichte, Review-Befunde) für jedes Werkzeug unsichtbar, das
   * ausschließlich über kanbancompat liest. Die Zugriffskontrolle läuft wie bei den übrigen
   * Endpoints über den Lese-Guard der card-Fassade und die Mitgliedschaftsprüfung der
   * Kommentar-Fassade — ein Nichtmitglied bekommt dadurch 404 statt 403. Der Lese-Guard lässt
   * archivierte Karten durch und sperrt Karten im Papierkorb (Issue #1623).
   */
  @Transactional(readOnly = true)
  public List<Comment> listComments(KanbanPrincipal principal, long cardId) {
    long boardId = requireBound(principal);
    ingest.requireReadableOnBoard(principal.userId(), cardId, boardId);
    return commentService.list(principal.userId(), cardId).stream().map(Comment::aus).toList();
  }

  /**
   * Ersetzt den Text eines Kommentars an einem Item des gebundenen Boards (Issue #1339) — der Weg,
   * auf dem das claude-workflow-kit seinen Abschlussbericht und den Kommentar {@code ## Laufstand}
   * an Ort und Stelle erneuert, statt jedes Mal einen neuen anzuhängen.
   *
   * <p>Reichweite wie bei {@link #comment}: Der Board-Guard der card-Fassade schließt Karten
   * anderer Boards mit 404 aus. Der Kommentar muss zur adressierten Karte gehören, sonst 404 — ohne
   * diese Prüfung erreichte ein Aufruf über eine Karte des eigenen Boards jeden Kommentar eines
   * anderen. Die Rechteregel ist die von {@link CommentService#update}: nur der Autor selbst. Die
   * Laufkennung ersetzt die bisherige, auch mit {@code null} (Issue #1428, E3).
   */
  @Transactional
  public void updateComment(
      KanbanPrincipal principal,
      long cardId,
      long commentId,
      String body,
      @Nullable Instant laufStart) {
    long boardId = requireBound(principal);
    ingest.requireOnBoard(principal.userId(), cardId, boardId);
    pruefeSchreibbar(boardId);
    boolean onCard =
        commentService.list(principal.userId(), cardId).stream().anyMatch(c -> c.id() == commentId);
    if (!onCard) {
      throw new CommentNotFoundException();
    }
    commentService.update(principal.userId(), commentId, body, laufStart);
  }

  /**
   * Aktivitätsverlauf eines Items des gebundenen Boards in chronologischer Reihenfolge (#876).
   *
   * <p>Dieselbe Auskunft wie {@code GET /api/cards/{id}/activity}, nur innerhalb der Board-Grenze:
   * Werkzeuge, die ausschließlich über ein board-gebundenes Token arbeiten (Abdeckungs-Gate des
   * Nacht-Runners), brauchen den Verlauf als Quelle des Anlagedatums.
   *
   * <p>Der Weg über die Fassade {@link CardService#listActivityViews} ist die einzige zulässige
   * Kante: Die Domänenschicht des card-Moduls ist modulintern (ArchUnit-Regel), dieses Modul darf
   * ihre Typen nicht importieren. Die Zugriffskontrolle läuft wie bei {@link #listComments} über
   * den Lese-Guard der card-Fassade und deren Mitgliedschaftsprüfung — ein Nichtmitglied bekommt
   * dadurch 404 statt 403, eine Karte im Papierkorb ebenso (Issue #1623).
   */
  @Transactional(readOnly = true)
  public List<Activity> listActivity(KanbanPrincipal principal, long cardId) {
    long boardId = requireBound(principal);
    ingest.requireReadableOnBoard(principal.userId(), cardId, boardId);
    return cardService.listActivityViews(principal.userId(), cardId).stream()
        .map(
            a ->
                new Activity(
                    a.id(),
                    a.actorUserId(),
                    a.type(),
                    a.detail(),
                    a.createdAt(),
                    a.origin(),
                    a.tokenName(),
                    a.agent(),
                    a.columnKey(),
                    a.actorName(),
                    a.kitZugang()))
        .toList();
  }

  /** Vorhaben des gebundenen Boards inkl. Fortschritt. */
  @Transactional(readOnly = true)
  public List<Epic> epics(KanbanPrincipal principal) {
    long boardId = requireBound(principal);
    return epicService.listEpics(principal.userId(), boardId).stream()
        .map(e -> new Epic(e.number(), e.title(), e.shortcode(), new Progress(e.total(), e.done())))
        .toList();
  }

  /**
   * Labels des gebundenen Boards mit Name und Farbe, nach Name sortiert (Issue #1855). Die
   * Compat-API spricht Labels über den Namen an; interne IDs braucht ein Projekt-Token nicht.
   */
  @Transactional(readOnly = true)
  public List<KanbanLabel> labels(KanbanPrincipal principal) {
    long boardId = requireBound(principal);
    return labelService.listNamesAndColors(principal.userId(), boardId).stream()
        .map(l -> new KanbanLabel(l.name(), l.color()))
        .sorted(Comparator.comparing(KanbanLabel::name))
        .toList();
  }

  // --- interne Helfer -------------------------------------------------------

  /**
   * Baut die Item-Form aus einer aktualisierten Karte — dieselben Felder wie in {@link #items},
   * damit Schreib- und Leseantwort nicht auseinanderlaufen. Paketintern auch für den Einzelabruf
   * des {@link KanbanArchivService} (Plan #1574, E19).
   */
  Item item(long boardId, BoardItemView card) {
    return new Item(
        card.id(),
        card.number(),
        card.title(),
        card.description(),
        key(card, nameByColumn(boardId)),
        card.positionInColumn(),
        // Protokoll, nicht Vokabular — siehe die Erlaeuterung an der Board-Liste oben.
        card.epic() ? "epic" : "card",
        labelService.namesByCard(boardId, List.of(card.id())).getOrDefault(card.id(), List.of()),
        card.externalKey(),
        card.derivedFrom());
  }

  /**
   * Kanban-Key eines Items nach {@link CardIngestService#kanbanSchluessel}: bei einem Arbeitspaket
   * sein Status, sonst der Key seiner Spalte bzw. BACKLOG für eine eigene Spalte. Ein und dieselbe
   * Regel für Lese- und Schreibantwort und für die Übersicht „Heute Nacht“ (Issue #1495).
   */
  private static String key(BoardItemView card, Map<Long, String> nameByColumn) {
    return CardIngestService.kanbanSchluessel(card.status(), nameByColumn.get(card.columnId()));
  }

  /** Bildet die Spalten-IDs des Boards auf ihren Namen ab. */
  Map<Long, String> nameByColumn(long boardId) {
    Map<Long, String> map = new LinkedHashMap<>();
    for (ColumnView c : boardService.listColumns(boardId)) {
      map.put(c.id(), c.name());
    }
    return map;
  }

  /** Bildet Board-Spalten mit kanonischem Namen auf ihren Kanban-Key ab. */
  Map<Long, String> keyByColumn(long boardId) {
    Map<Long, String> map = new LinkedHashMap<>();
    for (ColumnView c : boardService.listColumns(boardId)) {
      canonicalKey(c.name()).ifPresent(key -> map.put(c.id(), key));
    }
    return map;
  }

  /** Strenge Auflösung: jeder nicht auflösbare Schlüssel ist ein Requestfehler. */
  private long columnIdForKey(long boardId, @Nullable String key) {
    String wanted = requireKanbanKey(key);
    return columnWithKey(boardId, wanted)
        .orElseThrow(() -> InvalidKanbanColumnException.fehltAufBoard(boardId, wanted));
  }

  /**
   * Nachsichtige Auflösung für den Ingest ohne {@code direct} (E8a): leer, wenn der Schlüssel
   * unbekannt ist <em>oder</em> das Board keine Spalte dafür hat. Der Aufrufer entscheidet, was
   * dann gilt — hier ist es die erste Spalte, siehe {@link #zielSpalteId}.
   *
   * <p>Ohne eigene Prüfung gegen {@link #COLUMNS} (Issue #1220): Die Schlüssel in {@link
   * #keyByColumn} stammen ausschließlich aus {@link #canonicalKey} und liegen damit immer in {@code
   * COLUMNS} — ein unbekannter Schlüssel findet dort ohnehin keine Spalte. Eine vorgeschaltete
   * Prüfung wäre reine Verdopplung ohne Wirkung und hielt einen Mutanten am Leben, den kein Test
   * töten kann. Die strenge Auflösung {@link #columnIdForKey} braucht sie weiterhin, weil sie den
   * unbekannten Schlüssel von der fehlenden Spalte unterscheidet.
   */
  private Optional<Long> findColumnIdForKey(long boardId, String key) {
    return columnWithKey(boardId, normalizeColumnKey(key));
  }

  /** Die erste Spalte des Boards, die diesen Kanban-Key trägt. */
  private Optional<Long> columnWithKey(long boardId, String wanted) {
    return keyByColumn(boardId).entrySet().stream()
        .filter(e -> e.getValue().equals(wanted))
        .map(Map.Entry::getKey)
        .findFirst();
  }

  /**
   * Normalisierter Kanban-Key; ein Schlüssel außerhalb von {@link #COLUMNS} ist ein Requestfehler.
   */
  private static String requireKanbanKey(@Nullable String key) {
    String wanted = normalizeColumnKey(key);
    if (!COLUMNS.contains(wanted)) {
      throw InvalidKanbanColumnException.unbekannt(key);
    }
    return wanted;
  }

  /** Normalisiert einen eingehenden Spalten-Schlüssel; {@code null} und leer werden zu "". */
  private static String normalizeColumnKey(@Nullable String key) {
    return key == null ? "" : key.trim().toUpperCase(Locale.ROOT);
  }

  /**
   * Normalisierter Namensabgleich auf einen Kanban-Key; leer, wenn kein Treffer. Die Regel steht im
   * {@code card}-Modul ({@link CardIngestService#spaltenSchluessel}, Issue #1495).
   */
  static Optional<String> canonicalKey(@Nullable String columnName) {
    return CardIngestService.spaltenSchluessel(columnName);
  }

  // --- Response-Formen (spiegeln das tbx.mjs-Protokoll) ---------------------

  /**
   * Board-Item; {@code column} ist der Kanban-Key — bei einem Arbeitspaket sein Status, sonst der
   * Key seiner Spalte (Plan #1294, E12) —, {@code type} ist "card" oder "epic" — das
   * Protokoll-Literal bleibt auch nach der Umbenennung auf „Vorhaben" unverändert. {@code labels}
   * enthält die zugeordneten Label-Namen in Board-Definitionsreihenfolge (leer, wenn keine).
   *
   * <p>Die {@code @Schema}-Angaben an diesen Records beschreiben die Antworten der
   * Kanban-kompatiblen Strecke in der API-Beschreibung (Issue #1403).
   */
  @Schema(description = "Eine Karte oder ein Vorhaben des gebundenen Boards.")
  public record Item(
      @Schema(
              description = "Interne ID; adressiert die Aufrufe unter /items/{id}.",
              example = "4711")
          Long id,
      @Schema(description = "Projektweite Nummer, wie sie als #N angezeigt wird.", example = "1403")
          int number,
      @Schema(description = "Titel.", example = "Export als CSV") String title,
      @Schema(description = "Beschreibung in Markdown.", example = "## Kontext\nWarum …")
          @Nullable String body,
      @Schema(
              description =
                  "Spaltenschlüssel: bei einem Arbeitspaket sein Status, sonst der Schlüssel"
                      + " seiner Spalte; eine Spalte ohne festen Schlüssel zählt als BACKLOG.",
              example = "READY")
          String column,
      @Schema(description = "Position in der Spalte ab 0.", example = "0") int position,
      @Schema(description = "card für eine Karte, epic für ein Vorhaben.", example = "card")
          String type,
      @Schema(description = "Namen der gesetzten Labels.", example = "[\"kit:nightrun\"]")
          List<String> labels,
      @Schema(description = "Fachlicher Schlüssel aus der Anlage.", example = "sonar:AY1x")
          @Nullable String externalKey,
      @Schema(
              description =
                  "Herkunft: projektweite Nummer der Karte, aus der diese abgeleitet ist.",
              example = "1400")
          @Nullable Integer derivedFrom) {}

  /**
   * Kommentar eines Items; {@code id} ist dieselbe wie in {@code GET /api/cards/{id}/comments} und
   * adressiert das Ersetzen (Issue #1339), {@code author} ist der Anzeigename des Autors zur
   * Schreibzeit.
   */
  @Schema(description = "Ein Kommentar an einer Karte.")
  public record Comment(
      @Schema(description = "ID; adressiert das Ersetzen.", example = "815") Long id,
      @Schema(description = "Anzeigename des Autors zur Schreibzeit.", example = "Manne")
          String author,
      @Schema(description = "Text in Markdown.", example = "## Laufstand\nUmsetzung läuft.")
          String body,
      @Schema(description = "Zeitpunkt der Anlage.", example = "2026-10-05T13:17:38Z")
          Instant createdAt,
      @Schema(
              description =
                  "Herkunft des Kommentars: SESSION (Oberfläche) oder TOKEN (Projekt-Zugang);"
                      + " null heißt Herkunft unbekannt.",
              example = "TOKEN")
          @Nullable String origin,
      @Schema(
              description = "Name des Projekt-Zugangs bei Herkunft TOKEN; sonst null.",
              example = "kit-nacht")
          @Nullable String tokenName,
      @Schema(
              description =
                  "Vom Werkzeug gemeldetes Modell (Header X-Agent-Model); null ohne Angabe.",
              example = "claude-opus-5-5")
          @Nullable String agent,
      @Schema(
              description =
                  "Art des Zugangs beim Anlegen: STANDARD (gewöhnlicher Projekt-Zugang) oder APP"
                      + " (Zugang der Desktop-App); null bei der Oberfläche und älteren"
                      + " Kommentaren.",
              example = "STANDARD")
          @Nullable String zugangArt,
      @Schema(
              description =
                  "Ob der Kommentar ein Beitrag der KI ist: angelegt über einen STANDARD-Zugang,"
                      + " dessen Inhaber dabei Owner oder Admin des Projekts war.",
              example = "false")
          boolean vonKi,
      @Schema(
              description =
                  "Ob der Verfasser entscheiden darf: true, wenn er den Text angemeldet im"
                      + " Browser geschrieben hat und dabei mit eigener Rolle Kunde, Admin oder"
                      + " Owner des Projekts war. Nach einer Änderung gilt der Wert dem letzten"
                      + " Schreiber; ein späterer Verlust der Rolle ändert ihn nicht. Kommentare"
                      + " über einen Zugang, auch den der Desktop-App, und ältere Kommentare"
                      + " tragen false.",
              example = "true")
          boolean verfasserBerechtigt) {

    /** Ein Kommentar ohne Zugangsart, nicht von der KI — die bisherige Parameterliste (#2208). */
    public Comment(
        Long id,
        String author,
        String body,
        Instant createdAt,
        @Nullable String origin,
        @Nullable String tokenName,
        @Nullable String agent) {
      this(id, author, body, createdAt, origin, tokenName, agent, null, false, false);
    }

    /** Die Sicht der Kanban-Strecke auf einen Kommentar der Kommentar-Fassade (Issue #2208). */
    static Comment aus(CommentService.CommentView c) {
      return new Comment(
          c.id(),
          c.authorName(),
          c.body(),
          c.createdAt(),
          c.origin(),
          c.tokenName(),
          c.agent(),
          c.zugangArt(),
          c.vonKi(),
          c.verfasserBerechtigt());
    }
  }

  /**
   * Ein Eintrag des Aktivitätsverlaufs eines Items (#876). Feldgleich mit der Antwort von {@code
   * GET /api/cards/{id}/activity} — der Endpunkt ist deren Ersatz innerhalb der Board-Grenze, und
   * eine abweichende Form wäre für jeden Aufrufer eine zweite Wahrheit über dieselbe Auskunft.
   */
  @Schema(description = "Ein Eintrag im Aktivitätsverlauf einer Karte.")
  public record Activity(
      @Schema(description = "ID des Eintrags.", example = "9001") @Nullable Long id,
      @Schema(description = "ID der Person, die die Änderung auslöste.", example = "7")
          @Nullable Long actorUserId,
      @Schema(description = "Art der Änderung, etwa CREATED oder MOVED.", example = "MOVED")
          String type,
      @Schema(description = "Lesbare Einzelheiten der Änderung.", example = "Ready → In progress")
          String detail,
      @Schema(description = "Zeitpunkt der Änderung.", example = "2026-10-05T13:17:37Z")
          Instant createdAt,
      @Schema(
              description =
                  "Herkunft der Änderung: SESSION (Oberfläche) oder TOKEN; null heißt Herkunft"
                      + " unbekannt.",
              example = "TOKEN")
          @Nullable String origin,
      @Schema(description = "Name des Tokens bei Herkunft TOKEN.", example = "Nachtlauf")
          @Nullable String tokenName,
      @Schema(description = "Vom Aufrufer gemeldetes Agenten-Modell.", example = "claude-opus-5-5")
          @Nullable String agent,
      @Schema(
              description =
                  "Spaltenschlüssel der Zielspalte (BACKLOG, READY, …), nur bei MOVED und ohne"
                      + " Rückfall auf BACKLOG: Eine Zielspalte ohne Schlüssel und ein älterer"
                      + " Eintrag mit eigenem Spaltennamen tragen keinen.",
              example = "READY")
          @Nullable String columnKey,
      @Schema(
              description =
                  "Anzeigename der auslösenden Person; bei Herkunft TOKEN der Besitzer des"
                      + " Tokens, die Herkunft selbst steht in tokenName.",
              example = "Manne")
          @Nullable String actorName,
      @Schema(
              description =
                  "Ob ein Zugang des Kits die Änderung schrieb, vom Leitstand geprüft; der Name"
                      + " des Zugangs steht dann in tokenName.",
              example = "false")
          boolean kitZugang) {}

  /**
   * Ergebnis des Ingests: {@code created=false}, wenn ein {@code externalKey} auf eine bereits
   * existierende Karte traf und nichts angelegt wurde (#534) — {@code id}/{@code number} zeigen
   * dann die bestehende Karte.
   */
  @Schema(description = "Ergebnis einer Anlage.")
  public record Created(
      @Schema(description = "Interne ID der Karte.", example = "4711") long id,
      @Schema(description = "Projektweite Nummer der Karte.", example = "1403") int number,
      @Schema(
              description =
                  "false, wenn der externalKey eine vorhandene Karte traf und nichts angelegt"
                      + " wurde; id und number zeigen dann diese.",
              example = "true")
          boolean created) {}

  /**
   * Antwort auf einen neuen Kommentar (Issue #2503). Bewusst nur die ID: Einen Verfasser wertet das
   * claude-workflow-kit in dieser Antwort anders aus.
   */
  @Schema(description = "Der angelegte Kommentar.")
  public record CommentCreated(
      @Schema(description = "ID; dieselbe wie beim Lesen der Kommentare.", example = "815")
          long id) {}

  @Schema(description = "Ein Vorhaben: Klammer um zusammengehörige Karten.")
  public record Epic(
      @Schema(description = "Projektweite Nummer.", example = "1400") int number,
      @Schema(description = "Titel.", example = "API-Übersicht") String title,
      @Schema(description = "Kürzel des Vorhabens.", example = "API") @Nullable String shortcode,
      @Schema(description = "Fortschritt über die zugeordneten Karten.") Progress progress) {}

  @Schema(description = "Fortschritt eines Vorhabens.")
  public record Progress(
      @Schema(description = "Zahl der zugeordneten Karten.", example = "10") int total,
      @Schema(description = "Davon erledigt.", example = "3") int done) {}

  @Schema(description = "Ein Label des Boards; Karten sprechen es über den Namen an.")
  public record KanbanLabel(
      @Schema(description = "Name, boardweit eindeutig.", example = "Bug") String name,
      @Schema(description = "Farbe als Hex-Wert.", example = "#c62828") String color) {}
}
