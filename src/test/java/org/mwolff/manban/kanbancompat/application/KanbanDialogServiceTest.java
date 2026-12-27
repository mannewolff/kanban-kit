package org.mwolff.manban.kanbancompat.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardIngestService.BoardItemView;
import org.mwolff.manban.card.application.LabelService;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.comment.application.CommentService.CommentView;
import org.mwolff.manban.kanbancompat.application.KanbanCompatService.Comment;
import org.mwolff.manban.kanbancompat.application.KanbanDialogService.DialogItem;

/** Unit-Tests der Karten im Backlog mit Kommentaren (Issue #2460). */
class KanbanDialogServiceTest {

  private static final long USER = 1L;
  private static final long PROJECT = 5L;
  private static final long BOARD = 10L;
  private static final String BACKLOG = "BACKLOG";
  private static final Instant ERSTE = Instant.parse("2026-12-15T08:00:00Z");
  private static final Instant ZWEITE = Instant.parse("2026-12-14T08:00:00Z");
  private static final Instant KOMMENTIERT = Instant.parse("2026-12-16T09:00:00Z");

  private KanbanCompatService compat;
  private CardIngestService ingest;
  private LabelService labelService;
  private CommentService commentService;
  private KanbanDialogService service;

  @BeforeEach
  void setUp() {
    compat = mock(KanbanCompatService.class);
    ingest = mock(CardIngestService.class);
    labelService = mock(LabelService.class);
    commentService = mock(CommentService.class);
    service = new KanbanDialogService(compat, ingest, labelService, commentService);
    Map<Long, String> spalten = new LinkedHashMap<>();
    spalten.put(100L, "Backlog");
    spalten.put(101L, "Ready");
    spalten.put(150L, "Anstehend");
    when(compat.nameByColumn(BOARD)).thenReturn(spalten);
  }

  private static KanbanPrincipal bound() {
    return new KanbanPrincipal(USER, 2L, PROJECT, BOARD, "Token");
  }

  private static BoardItemView karte(
      long id,
      int number,
      String title,
      long columnId,
      @Nullable String status,
      Instant createdAt) {
    return new BoardItemView(
        id, number, title, "Text " + id, columnId, 0, false, null, null, status, createdAt);
  }

  @Test
  @DisplayName("Nur die Karten unter BACKLOG, in Reihenfolge, mit Zeit, Labels und Kommentaren")
  void liefertBacklogMitAnlagezeitLabelsUndKommentaren() {
    // Given: eine Karte im Backlog, eine in Ready, ein Paket mit Status READY in der
    // Backlog-Spalte und eine Karte in einer eigenen Spalte, die als BACKLOG zählt.
    BoardItemView idee = karte(1L, 11, "[Idea] Eins", 100L, null, ERSTE);
    BoardItemView bereit = karte(3L, 13, "Bereit", 101L, null, ERSTE);
    BoardItemView paket = karte(4L, 14, "Paket", 100L, "READY", ERSTE);
    BoardItemView eigen = karte(2L, 12, "Eigen", 150L, null, ZWEITE);
    when(ingest.listBoardItems(USER, BOARD)).thenReturn(List.of(idee, bereit, paket, eigen));
    when(labelService.namesByCard(BOARD, List.of(1L, 2L)))
        .thenReturn(Map.of(1L, List.of("kit:clarified")));
    CommentView antwort =
        new CommentView(
            815L,
            1L,
            9L,
            "Manne",
            "## Antwort",
            KOMMENTIERT,
            KOMMENTIERT,
            "SESSION",
            null,
            null,
            null,
            false,
            false,
            true);
    when(commentService.listJeKarte(USER, PROJECT, List.of(1L, 2L)))
        .thenReturn(Map.of(1L, List.of(antwort)));

    // When
    List<DialogItem> result = service.dialogItems(bound());

    // Then
    assertThat(result)
        .containsExactly(
            new DialogItem(
                11,
                "[Idea] Eins",
                "Text 1",
                BACKLOG,
                List.of("kit:clarified"),
                ERSTE,
                List.of(
                    new Comment(
                        815L,
                        "Manne",
                        "## Antwort",
                        KOMMENTIERT,
                        "SESSION",
                        null,
                        null,
                        null,
                        false,
                        true))),
            new DialogItem(12, "Eigen", "Text 2", BACKLOG, List.of(), ZWEITE, List.of()));
    verify(commentService, never()).list(anyLong(), anyLong());
  }

  @Test
  void ohneKarteImBacklog_liefertLeereListeOhneKommentarabfrage() {
    // Given
    when(ingest.listBoardItems(USER, BOARD))
        .thenReturn(List.of(karte(3L, 13, "Bereit", 101L, null, ERSTE)));

    // When / Then
    assertThat(service.dialogItems(bound())).isEmpty();
    verifyNoInteractions(commentService, labelService);
  }

  @Test
  void ohneBindung_wirdAbgewiesen() {
    // Given
    KanbanPrincipal ungebunden = new KanbanPrincipal(USER, 2L, null, null, "Token");

    // When / Then
    assertThatThrownBy(() -> service.dialogItems(ungebunden))
        .isInstanceOf(TokenNotBoundException.class);
    verifyNoInteractions(ingest, commentService);
  }
}
