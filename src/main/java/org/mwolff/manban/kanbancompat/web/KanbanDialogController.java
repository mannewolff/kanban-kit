package org.mwolff.manban.kanbancompat.web;

import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.NICHT_GEBUNDEN;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_BESCHREIBUNG;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_NAME;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TOKEN_BINDUNG;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.mwolff.manban.common.web.api.Stabilitaet;
import org.mwolff.manban.kanbancompat.application.KanbanDialogService;
import org.mwolff.manban.kanbancompat.application.KanbanDialogService.DialogItem;
import org.mwolff.manban.kanbancompat.web.KanbanZugangController.Zugangsart;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die Karten im Backlog mit Anlagezeit und Kommentaren in einem Abruf (Issue #2460, Vertrag V1 aus
 * claude-workflow-kit#3581). Der Pfad liegt bewusst neben {@code /items}: Unter {@code /items/…}
 * passte er auf {@code PUT /items/{id}}, und eine ältere Tafel antwortete mit 405 statt 404 — am
 * 404 erkennt das Kit, dass eine Tafel den Aufruf noch nicht kennt.
 */
@Tag(name = TAG_NAME, description = TAG_BESCHREIBUNG)
@RestController
@RequestMapping("/api/kanban")
class KanbanDialogController {

  private final KanbanDialogService service;

  KanbanDialogController(KanbanDialogService service) {
    this.service = service;
  }

  /** Antwort von V1: die Art des Zugangs und die Karten im Backlog. */
  @Schema(description = "Die Karten im Backlog mit Kommentaren und die Art des Zugangs.")
  record DialogItems(
      @Schema(
              description =
                  "Art des aufrufenden Zugangs wie kind in GET /api/kanban/access: KIT, STANDARD"
                      + " oder APP.",
              example = "KIT")
          Zugangsart access,
      @Schema(description = "Die Karten im Backlog in der Reihenfolge von GET /api/kanban/items.")
          List<DialogItem> items) {}

  @Operation(
      summary = "Karten im Backlog mit Kommentaren lesen",
      description =
          "Liefert die Karten, die GET /api/kanban/items unter BACKLOG liefert, in derselben"
              + " Reihenfolge und mit denselben Titeln, Texten und Labels, dazu je Karte ihre"
              + " Anlagezeit und alle Kommentare in Zeitfolge mit denselben Werten wie GET"
              + " /api/kanban/items/{id}/comments; eine Karte ohne Kommentare trägt eine leere"
              + " Liste. Archivierte Karten fehlen. access nennt die Art des aufrufenden Zugangs"
              + " wie kind in GET /api/kanban/access: KIT, STANDARD oder APP. Rein lesend; der"
              + " Zugang der Prüfung im Build-Dienst bekommt den Aufruf nicht (403). "
              + TOKEN_BINDUNG)
  @ApiResponse(responseCode = "200", description = "Die Karten im Backlog mit ihren Kommentaren.")
  @ApiResponse(
      responseCode = "409",
      description = NICHT_GEBUNDEN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping("/dialog-items")
  DialogItems dialogItems(@Nullable Authentication authentication) {
    KanbanPrincipal zugang = principal(authentication);
    List<DialogItem> items = service.dialogItems(zugang);
    return new DialogItems(KanbanZugangController.art(zugang), items);
  }
}
