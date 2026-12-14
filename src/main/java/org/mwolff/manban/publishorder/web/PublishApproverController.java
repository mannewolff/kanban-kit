package org.mwolff.manban.publishorder.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.publishorder.application.PublishApproverService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die Liste der Freigabeberechtigten eines Projekts an HTTP (Issue #2317, Plan #2310 E13, E20;
 * fachlich #2306 Kriterien 4 bis 6).
 *
 * <p>Alle drei Aufrufe gehen nur mit einer Anmeldung im Browser, mit keinem Zugang ({@code
 * ApiZugang}, E13). Ohne {@code @ApiVertrag}: ein Aufruf der Oberfläche, kein Vertrag mit einem
 * Werkzeug.
 */
@Tag(name = "Freigabeberechtigte")
@RestController
@RequestMapping("/api/projects/{projectId}/publish-approvers")
class PublishApproverController {

  private static final String PROJEKT_ID = "Interne ID des Projekts.";

  private final PublishApproverService service;

  PublishApproverController(PublishApproverService service) {
    this.service = service;
  }

  @Operation(
      summary = "Liste der Freigabeberechtigten lesen",
      description =
          "Liefert die Personen, deren Bestätigung eines Veröffentlichungsauftrags zählt, in der"
              + " Reihenfolge, in der sie auf die Liste kamen. Die Liste ist zu Beginn leer."
              + " Lesen darf jedes Mitglied des Projekts, auch Viewer und Kunde; nur mit Anmeldung"
              + " im Browser, mit keinem Zugang.")
  @ApiResponse(responseCode = "200", description = "Die Liste, gegebenenfalls leer.")
  @ApiResponse(
      responseCode = "403",
      description = "Der Aufruf kommt mit einem Zugang statt mit einer Anmeldung im Browser.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = "Das Projekt gibt es nicht, oder der Aufrufer ist kein Mitglied.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @GetMapping
  List<PublishApproverView> list(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = PROJEKT_ID, example = "1") @PathVariable long projectId) {
    return service.liste(userId, projectId).stream().map(PublishApproverView::of).toList();
  }

  @Operation(
      summary = "Person auf die Liste der Freigabeberechtigten setzen",
      description =
          "Setzt ein Mitglied des Projekts auf die Liste; steht es schon darauf, bleibt es dabei."
              + " Auf die Liste kommt jedes Mitglied außer der Rolle Viewer, auch ein Kunde."
              + " Ändern dürfen nur Owner und Admin mit ihrer eigenen Rolle im Projekt, nicht der"
              + " Plattform-Admin ohne eigene Rolle; nur mit Anmeldung im Browser, mit keinem"
              + " Zugang.")
  @ApiResponse(responseCode = "204", description = "Die Person steht auf der Liste.")
  @ApiResponse(
      responseCode = "400",
      description = "Die Person hat die Rolle Viewer, oder der Rumpf nennt keine Person.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufrufer ist weder Owner noch Admin des Projekts, oder der Aufruf kommt mit einem"
              + " Zugang.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Das Projekt gibt es nicht, der Aufrufer hat darin keine eigene Rolle, oder die Person"
              + " ist kein Mitglied.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void add(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = PROJEKT_ID, example = "1") @PathVariable long projectId,
      @Valid @RequestBody AddPublishApproverRequest request) {
    service.hinzufuegen(userId, projectId, request.userId());
  }

  @Operation(
      summary = "Person von der Liste der Freigabeberechtigten nehmen",
      description =
          "Nimmt die Person von der Liste; steht sie nicht darauf, geschieht nichts. Ändern dürfen"
              + " nur Owner und Admin mit ihrer eigenen Rolle im Projekt, nicht der Plattform-Admin"
              + " ohne eigene Rolle; nur mit Anmeldung im Browser, mit keinem Zugang.")
  @ApiResponse(responseCode = "204", description = "Die Person steht nicht auf der Liste.")
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufrufer ist weder Owner noch Admin des Projekts, oder der Aufruf kommt mit einem"
              + " Zugang.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = "Das Projekt gibt es nicht, oder der Aufrufer hat darin keine eigene Rolle.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @DeleteMapping("/{targetUserId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = PROJEKT_ID, example = "1") @PathVariable long projectId,
      @Parameter(description = "Interne ID der Person auf der Liste.", example = "5") @PathVariable
          long targetUserId) {
    service.entfernen(userId, projectId, targetUserId);
  }

  /** Die Person, die auf die Liste soll. */
  @Schema(description = "Die Person, die auf die Liste der Freigabeberechtigten soll.")
  record AddPublishApproverRequest(
      @Schema(
              description = "Interne ID der Person; sie muss Mitglied des Projekts sein.",
              example = "5")
          @NotNull
          Long userId) {}
}
