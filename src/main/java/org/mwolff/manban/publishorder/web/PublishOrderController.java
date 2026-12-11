package org.mwolff.manban.publishorder.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.publishorder.application.ListenEintrag;
import org.mwolff.manban.publishorder.application.PublishOrderListeService;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.mwolff.manban.publishorder.web.KanbanPublishOrderController.ConfirmationView;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die Veröffentlichungsaufträge zum Anzeigen (Issue #2320, Plan #2310 E12, E13, E14; fachlich #2306
 * Kriterium 10): je Board für die Platte im Board-Leitstand und über alle eigenen Projekte für die
 * mobile Läufe-Seite.
 *
 * <p>Beide Aufrufe gehen nur mit einer Anmeldung im Browser ({@code ApiZugang}, E13). Ein echter
 * Kunde bekommt den Rechner nicht, das Feld fehlt dann (E12). Ohne {@code @ApiVertrag}: Aufrufe der
 * Oberfläche, kein Vertrag mit einem Werkzeug.
 */
@Tag(name = "Veröffentlichungsauftrag")
@RestController
class PublishOrderController {

  /** Wer was sieht — für beide Aufrufe gleich. */
  private static final String SICHT =
      " Sehen darf jedes Mitglied des Projekts, auch Viewer und Kunde; ein Kunde bekommt den"
          + " Rechner nicht, requestedOn fehlt dann. Den Satz zeigt die Oberfläche als reinen"
          + " Text. Nur mit Anmeldung im Browser, mit keinem Zugang.";

  private final PublishOrderListeService service;

  PublishOrderController(PublishOrderListeService service) {
    this.service = service;
  }

  @Operation(
      summary = "Veröffentlichungsaufträge eines Boards lesen",
      description =
          "Liefert die 10 jüngsten Veröffentlichungsaufträge des Boards, jüngster zuerst, mit"
              + " Zustand, Grund, Satz, Bestätigung samt eligible und der Art des anlegenden"
              + " Zugangs."
              + SICHT)
  @ApiResponse(responseCode = "200", description = "Die Einträge, gegebenenfalls leer.")
  @ApiResponse(
      responseCode = "403",
      description = "Der Aufruf kommt mit einem Zugang statt mit einer Anmeldung im Browser.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Das Board gibt es nicht oder es ist archiviert, oder der Aufrufer ist kein Mitglied"
              + " des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @GetMapping("/api/boards/{boardId}/publish-orders")
  List<PublishOrderEntryView> jeBoard(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = "Kennung des Boards.", example = "12") @PathVariable long boardId) {
    return service.jeBoard(userId, boardId).stream().map(PublishOrderEntryView::of).toList();
  }

  @Operation(
      summary = "Veröffentlichungsaufträge für das Handy lesen",
      description =
          "Liefert die 10 jüngsten Veröffentlichungsaufträge aus allen Projekten, in denen der"
              + " Aufrufer Mitglied ist, jüngster zuerst, mit Projekt und Board."
              + SICHT)
  @ApiResponse(responseCode = "200", description = "Die Einträge, gegebenenfalls leer.")
  @ApiResponse(
      responseCode = "403",
      description = "Der Aufruf kommt mit einem Zugang statt mit einer Anmeldung im Browser.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @GetMapping("/api/mobil/publish-orders")
  List<PublishOrderEntryView> mobil(@AuthenticationPrincipal Long userId) {
    return service.mobil(userId).stream().map(PublishOrderEntryView::of).toList();
  }

  /** Ein Eintrag der Liste. */
  @Schema(description = "Ein Veröffentlichungsauftrag zum Anzeigen, mit Ort, Grund und Satz.")
  record PublishOrderEntryView(
      @Schema(description = "Kennung des Eintrags in Dezimaldarstellung.", example = "42")
          String id,
      @Schema(description = "Kennung des Laufs.", example = "2026-12-11T20-30-00Z-rechner")
          String runId,
      @Schema(description = "Auftrags-Commit.", example = "3f2c1a9e") String commit,
      @Schema(description = "Ob der Zusatz für den Produktionszweig dazugehört.", example = "false")
          boolean mergeProduction,
      @Schema(
              description = "Rechner des Auftrags; fehlt für einen Kunden des Projekts.",
              example = "rechner-1")
          @JsonInclude(JsonInclude.Include.NON_NULL)
          @Nullable String requestedOn,
      @Schema(description = "Zeit des Auftrags, wörtlich.", example = "2026-12-11T20:30:00Z")
          String requestedAt,
      @Schema(description = "Verfallszeitpunkt, wörtlich.", example = "2026-12-11T21:30:00Z")
          String expiresAt,
      @Schema(
              description = "Zustand des Eintrags.",
              allowableValues = {"open", "confirmed", "started", "rejected", "expired"},
              example = "open")
          String state,
      @Schema(
              description = "Zuletzt gemeldeter Grund; null ohne Grund.",
              allowableValues = {
                "confirmation-missing",
                "confirmation-mismatch",
                "confirmer-not-eligible",
                "no-approvers",
                "shared-login",
                "expired"
              },
              example = "confirmation-missing")
          @Nullable String reason,
      @Schema(
              description = "Zuletzt gemeldeter Satz, reiner Text; null ohne Satz.",
              example = "Bitte den Auftrag im Board bestätigen.")
          @Nullable String text,
      @Schema(description = "Die Bestätigung; null, solange keine steht.")
          @Nullable ConfirmationView confirmation,
      @Schema(
              description = "Art des Zugangs, der den Eintrag angelegt hat.",
              allowableValues = {"KIT", "STANDARD"},
              example = "KIT")
          String creatorAccess,
      @Schema(description = "Kennung des Projekts.", example = "1") long projectId,
      @Schema(description = "Name des Projekts.", example = "Leitstand") String projectName,
      @Schema(description = "Kennung des Boards.", example = "12") long boardId,
      @Schema(description = "Name des Boards.", example = "Produkt") String boardName) {

    static PublishOrderEntryView of(ListenEintrag eintrag) {
      PublishOrder auftrag = eintrag.auftrag();
      Auftragsangaben angaben = auftrag.angaben();
      Bestaetigung bestaetigung = auftrag.bestaetigung();
      Meldegrund grund = auftrag.grund();
      return new PublishOrderEntryView(
          Long.toString(auftrag.id()),
          angaben.runId(),
          angaben.commit(),
          angaben.mergeProduction(),
          eintrag.rechner(),
          angaben.requestedAt(),
          angaben.expiresAt(),
          auftrag.zustand().wert(),
          grund == null ? null : grund.wert(),
          auftrag.satz(),
          bestaetigung == null ? null : ConfirmationView.of(bestaetigung),
          auftrag.anleger().art().name(),
          auftrag.projectId(),
          eintrag.projectName(),
          auftrag.boardId(),
          eintrag.boardName());
    }
  }
}
