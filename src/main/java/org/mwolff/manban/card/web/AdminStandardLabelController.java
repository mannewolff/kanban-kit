package org.mwolff.manban.card.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.card.application.StandardLabelService;
import org.mwolff.manban.card.application.StandardLabelService.Bedeutung;
import org.mwolff.manban.card.application.StandardLabelService.Ergebnis;
import org.mwolff.manban.card.application.StandardLabelService.StandardLabel;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Plattform-Admin: den Standardsatz der Labels anzeigen und auf allen aktiven Boards anlegen (Issue
 * #1485). Session-Auth erforderlich (siehe {@code SecurityConfig}, {@code /api/admin/**}); die
 * Admin-Autorisierung selbst erledigt der {@link StandardLabelService}.
 */
@Tag(
    name = "Plattform-Verwaltung",
    description =
        "Einstellungen und Verwaltung der ganzen Installation. Alle Aufrufe verlangen einen"
            + " angemeldeten Plattform-Admin (PLATTFORM_ADMIN) und gehen nur mit Session-Cookie,"
            + " nicht mit einem Token.")
@RestController
class AdminStandardLabelController {

  private final StandardLabelService service;

  private static final String KEIN_ADMIN = "Der Aufrufer ist kein Plattform-Admin.";

  AdminStandardLabelController(StandardLabelService service) {
    this.service = service;
  }

  @Operation(
      summary = "Standard-Labels lesen",
      description =
          "Liefert den festen Satz an Labels, die das claude-workflow-kit, die Laufsteuerung und"
              + " die Stufenleiste auf jedem Board erwarten. Die Gruppe nennt, was das Label für"
              + " die Karte bedeutet; jede Bedeutung hat ihre eigene Farbe.")
  @ApiResponse(
      responseCode = "200",
      description = "Der Standardsatz in fester Reihenfolge, geordnet nach Bedeutung.")
  @ApiResponse(
      responseCode = "403",
      description = KEIN_ADMIN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(recht = "PLATTFORM_ADMIN")
  @GetMapping("/api/admin/standard-labels")
  List<StandardLabelView> list(@AuthenticationPrincipal Long userId) {
    return service.standardsatz(userId).stream().map(AdminStandardLabelController::view).toList();
  }

  @Operation(
      summary = "Standard-Labels auf allen Boards anlegen",
      description =
          "Legt jedes Label des Standardsatzes auf jedem nicht archivierten Board aller Projekte"
              + " an, dem es fehlt. Ohne Rumpf oder mit defaultfarben = false bleibt ein"
              + " vorhandenes Label mit Farbe und Zuordnungen unverändert und zählt als"
              + " übersprungen. Mit defaultfarben = true bekommt jedes vorhandene Label des Satzes"
              + " seine Standardfarbe, auch ein von Hand umgefärbtes; Zuordnungen zu Karten und"
              + " die Anzeige auf der Kachel eines Vorhabens bleiben. Labels außerhalb des Satzes"
              + " und Boards, die aus einem fremden System gespiegelt werden, bleiben unberührt."
              + " Der Aufruf ist idempotent: Jeder weitere gleiche Aufruf ändert nichts mehr.")
  @ApiResponse(
      responseCode = "200",
      description =
          "Zahl der Boards, der neu angelegten, der umgefärbten und der übersprungenen Labels.")
  @ApiResponse(
      responseCode = "400",
      description = "Der Rumpf ist kein gültiges JSON oder defaultfarben kein Wahrheitswert.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description = KEIN_ADMIN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(recht = "PLATTFORM_ADMIN")
  @PostMapping("/api/admin/standard-labels/anlegen")
  ErgebnisView anlegen(
      @AuthenticationPrincipal Long userId,
      @RequestBody(required = false) @Nullable AnlegenRequest request) {
    boolean defaultfarben = request != null && request.defaultfarben();
    Ergebnis e = service.aufAlleBoardsAnlegen(userId, defaultfarben);
    return new ErgebnisView(e.boards(), e.angelegt(), e.umgefaerbt(), e.uebersprungen());
  }

  private static StandardLabelView view(StandardLabel l) {
    return new StandardLabelView(l.name(), l.gruppe(), l.farbe());
  }

  @Schema(description = "Angaben zum Anlegen der Standard-Labels; der ganze Rumpf darf fehlen.")
  record AnlegenRequest(
      @Schema(
              description =
                  "true gibt auch jedem vorhandenen Label des Satzes seine Standardfarbe. Fehlt das"
                      + " Feld, gilt false.",
              example = "false",
              defaultValue = "false",
              requiredMode = Schema.RequiredMode.NOT_REQUIRED)
          boolean defaultfarben) {}

  @Schema(description = "Ein Label des Standardsatzes.")
  record StandardLabelView(
      @Schema(description = "Name des Labels.", example = "kit:night") String name,
      @Schema(
              description =
                  "Bedeutung des Labels: HINWEIS (so ist die Karte entstanden oder das passiert"
                      + " gerade), FEHLER (Fehler oder Störung), ERLEDIGT (erledigter Schritt),"
                      + " WARTET (wartet auf einen Menschen), FREIGABE (für den unbeaufsichtigten"
                      + " Lauf), EINSTELLUNG (des Laufs) oder SPERRE (der Automat fasst die Karte"
                      + " nicht an).",
              example = "FREIGABE")
          Bedeutung gruppe,
      @Schema(description = "Standardfarbe dieser Bedeutung.", example = "#6e49cb") String farbe) {}

  @Schema(description = "Ergebnis des Anlegens der Standard-Labels.")
  record ErgebnisView(
      @Schema(description = "Zahl der nicht archivierten Boards aller Projekte.", example = "4")
          int boards,
      @Schema(description = "Zahl der neu angelegten Labels über alle Boards.", example = "17")
          int angelegt,
      @Schema(
              description =
                  "Zahl der vorhandenen Labels, deren Farbe sich geändert hat; ohne defaultfarben"
                      + " immer 0.",
              example = "12")
          int umgefaerbt,
      @Schema(description = "Zahl der vorhandenen Labels, die unverändert blieben.", example = "51")
          int uebersprungen) {}
}
