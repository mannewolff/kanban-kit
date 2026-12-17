package org.mwolff.manban.kanbancompat.application;

import static org.mwolff.manban.kanbancompat.application.KanbanBindung.requireBound;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardIngestService.BoardItemView;
import org.mwolff.manban.card.application.LabelService;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.comment.application.CommentService.CommentView;
import org.mwolff.manban.kanbancompat.application.KanbanCompatService.Comment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Karten im Backlog des gebundenen Boards mit Anlagezeit und allen Kommentaren in einem Abruf
 * (Issue #2460, Vertrag V1 aus claude-workflow-kit#3581). Der Taktgeber des Kits sieht damit je
 * Projekt mit einer Abfrage der Tafel, an welcher Karte Vorarbeit ansteht.
 *
 * <p>Ein eigener Dienst neben {@link KanbanCompatService}, wie {@link KanbanArchivService}: Die
 * Spaltenregel und die Sicht eines Kommentars kommen von dort, damit beide Abrufe dieselbe Wahrheit
 * über dieselbe Karte liefern.
 */
@Service
public class KanbanDialogService {

  private final KanbanCompatService compat;
  private final CardIngestService ingest;
  private final LabelService labelService;
  private final CommentService commentService;

  public KanbanDialogService(
      KanbanCompatService compat,
      CardIngestService ingest,
      LabelService labelService,
      CommentService commentService) {
    this.compat = compat;
    this.ingest = ingest;
    this.labelService = labelService;
    this.commentService = commentService;
  }

  /**
   * Die Karten, die {@link KanbanCompatService#items} unter {@link KanbanCompatService#BACKLOG}
   * liefert, in derselben Reihenfolge, je mit Anlagezeit und allen Kommentaren.
   *
   * <p>Labels und Kommentare kommen aus je einer Sammelabfrage über alle Karten, nicht aus einer
   * Abfrage je Karte. Die Kommentare folgen der Sicht von {@link KanbanCompatService#listComments}:
   * Ohne Recht auf Störungen fehlen nicht grüne Kartenprüfungen ({@link
   * CommentService#listJeKarte}).
   */
  @Transactional(readOnly = true)
  public List<DialogItem> dialogItems(KanbanPrincipal principal) {
    long boardId = requireBound(principal);
    // isBound() garantiert das Projekt; requireNonNull macht das fuer NullAway explizit.
    long projectId = Objects.requireNonNull(principal.projectId());
    Map<Long, String> nameByColumn = compat.nameByColumn(boardId);
    List<BoardItemView> backlog =
        ingest.listBoardItems(principal.userId(), boardId).stream()
            .filter(c -> KanbanCompatService.BACKLOG.equals(key(c, nameByColumn)))
            .toList();
    if (backlog.isEmpty()) {
      return List.of();
    }
    List<Long> ids = backlog.stream().map(BoardItemView::id).toList();
    Map<Long, List<String>> labelsByCard = labelService.namesByCard(boardId, ids);
    Map<Long, List<CommentView>> commentsByCard =
        commentService.listJeKarte(principal.userId(), projectId, ids);
    return backlog.stream()
        .map(
            c ->
                new DialogItem(
                    c.number(),
                    c.title(),
                    c.description(),
                    KanbanCompatService.BACKLOG,
                    labelsByCard.getOrDefault(c.id(), List.of()),
                    c.createdAt(),
                    commentsByCard.getOrDefault(c.id(), List.of()).stream()
                        .map(Comment::aus)
                        .toList()))
        .toList();
  }

  /** Dieselbe Spaltenregel wie {@link KanbanCompatService#items} (Issue #1495). */
  private static String key(BoardItemView card, Map<Long, String> nameByColumn) {
    return CardIngestService.kanbanSchluessel(card.status(), nameByColumn.get(card.columnId()));
  }

  /**
   * Eine Karte im Backlog mit Anlagezeit und Kommentaren. Titel, Text und Labels wie in {@link
   * KanbanCompatService.Item}, die Kommentare wie in {@code GET /api/kanban/items/{id}/comments}.
   */
  @Schema(description = "Eine Karte im Backlog mit Anlagezeit und allen Kommentaren.")
  public record DialogItem(
      @Schema(description = "Projektweite Nummer, wie sie als #N angezeigt wird.", example = "3537")
          int number,
      @Schema(description = "Titel.", example = "[Idea] Export als CSV") String title,
      @Schema(description = "Beschreibung in Markdown.", example = "## Kontext\nWarum …")
          @Nullable String body,
      @Schema(description = "Spaltenschlüssel; hier immer BACKLOG.", example = "BACKLOG")
          String column,
      @Schema(description = "Namen der gesetzten Labels.", example = "[\"kit:clarified\"]")
          List<String> labels,
      @Schema(description = "Zeitpunkt der Anlage.", example = "2026-12-15T08:00:00Z")
          Instant createdAt,
      @Schema(
              description =
                  "Alle Kommentare der Karte, den ältesten zuerst; leer, wenn sie keine hat.")
          List<Comment> comments) {}
}
