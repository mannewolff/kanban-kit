package org.mwolff.manban.kanbancompat.web;

import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.BESCHREIBUNG_ID;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.NICHT_GEBUNDEN;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_BESCHREIBUNG;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_NAME;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TOKEN_BINDUNG;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.SchemaProperty;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.attachment.application.AttachmentLimitsService.AttachmentLimits;
import org.mwolff.manban.attachment.application.AttachmentService.AttachmentView;
import org.mwolff.manban.attachment.application.AttachmentService.Download;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.mwolff.manban.common.web.api.Stabilitaet;
import org.mwolff.manban.kanbancompat.application.KanbanAnhangService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Anhänge einer Karte über das board-gebundene Projekt-Token lesen (Issue #1699, Plan #1694) und
 * mit dem Zugang der Desktop-App hochladen (Issue #2517, Plan #2513); die Grenzen dafür vorab
 * abfragen (Issue #2518).
 *
 * <p>Lesen und die Grenzen abfragen darf jedes gebundene Token, hochladen allein der Zugang der
 * Desktop-App. Löschen gibt es unter {@code /api/kanban} nicht, es bleibt dem angemeldeten Menschen
 * an {@code /api/attachments/**} vorbehalten. Alle Aufrufe sind {@code VERLAESSLICH}, weil Kit und
 * Desktop-App darauf bauen; der Vertragsschnappschuss in {@code OpenApiIT} macht jede Änderung
 * sichtbar.
 */
// PMD.ExcessiveImports: Rund die Hälfte der Importe beschreibt nur den Vertrag
// (OpenAPI-Annotationen)
// oder gehört zu Spring MVC; eine Aufteilung der vier Aufrufe wiederholte sie in beiden Klassen.
@SuppressWarnings("PMD.ExcessiveImports")
@Tag(name = TAG_NAME, description = TAG_BESCHREIBUNG)
@RestController
@RequestMapping("/api/kanban")
class KanbanAnhangController {

  private static final String BESCHREIBUNG_ANHANG_ID =
      "Interne ID des Anhangs (Feld id aus GET /api/kanban/items/{id}/attachments).";

  private static final String UNERREICHBAR =
      " Eine Karte oder ein Anhang außerhalb des gebundenen Boards, eine Karte im Papierkorb und"
          + " ein gelöschter Anhang ergeben dieselbe Antwort 404 wie ein Anhang, den es nicht"
          + " gibt: Das Token erfährt nicht, ob er existiert.";

  private static final String ANHANG_FEHLT =
      "Anhang nicht gefunden — einheitlich für eine unbekannte oder unerreichbare Karte und einen"
          + " unbekannten oder unerreichbaren Anhang.";

  /** Name des multipart-Teils mit der Datei. */
  private static final String TEIL_DATEI = "file";

  /** Name eines Anhangs, dessen Teil keinen Dateinamen nennt. */
  private static final String ERSATZNAME = "datei";

  private final KanbanAnhangService service;

  KanbanAnhangController(KanbanAnhangService service) {
    this.service = service;
  }

  @Operation(
      summary = "Anhänge einer Karte auflisten",
      description =
          "Liefert die Metadaten aller Anhänge einer Karte des gebundenen Boards, ohne Inhalt:"
              + " je Anhang id, cardId, filename, contentType, size und createdAt — dieselben"
              + " Angaben wie GET /api/cards/{cardId}/attachments für den angemeldeten Menschen."
              + " Eine eigene Erlaubnis braucht es nicht, jedes gültige board-gebundene Token darf"
              + " lesen."
              + UNERREICHBAR
              + " "
              + TOKEN_BINDUNG)
  @ApiResponse(responseCode = "200", description = "Die Anhänge der Karte.")
  @ApiResponse(
      responseCode = "404",
      description = ANHANG_FEHLT,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = NICHT_GEBUNDEN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping("/items/{id}/attachments")
  List<AttachmentView> list(
      @Nullable Authentication authentication,
      @Parameter(description = BESCHREIBUNG_ID, example = "4711") @PathVariable long id) {
    return service.list(principal(authentication), id);
  }

  @Operation(
      summary = "Anhang an eine Karte hochladen",
      description =
          "Lädt eine Datei als multipart/form-data im Feld file hoch und hängt sie an eine Karte"
              + " des gebundenen Boards. Erlaubt ist das nur dem Zugang der Desktop-App, mit den"
              + " Rechten seines Inhabers; jeder andere Zugang bekommt 403. Der Dateiname kommt aus"
              + " dem Feld; fehlt er oder ist er leer, heißt die Datei datei. Je Datei gelten"
              + " höchstens 10 MB (10.485.760 Byte), ganz ohne Angabe filename höchstens 2 MB;"
              + " eine größere ergibt 413. Dieselbe Datei zweimal hochgeladen"
              + " ergibt zwei Anhänge. Eine Karte außerhalb des gebundenen Boards, im Papierkorb"
              + " oder dem Inhaber verborgen ergibt dieselbe Antwort 404 wie eine unbekannte; an"
              + " eine archivierte Karte lässt sich hochladen. "
              + TOKEN_BINDUNG,
      // Ausdrücklich beschrieben: Der Parameter unten ist für Spring freiwillig, damit ein Teil
      // ohne filename nicht vorab scheitert; für den Aufrufer ist der Teil Pflicht.
      requestBody =
          @RequestBody(
              content =
                  @Content(
                      mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                      schema = @Schema(type = "object", requiredProperties = TEIL_DATEI),
                      schemaProperties =
                          @SchemaProperty(
                              name = TEIL_DATEI,
                              schema =
                                  @Schema(
                                      type = "string",
                                      format = "binary",
                                      description = "Die Datei; ihr Dateiname wird übernommen.")))))
  @ApiResponse(responseCode = "201", description = "Die Metadaten des angelegten Anhangs.")
  @ApiResponse(
      responseCode = "400",
      description = "Der Teil file fehlt in der Anfrage.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Zugang ist nicht der der Desktop-App, oder die Projekt-Rolle seines Inhabers"
              + " umfasst ATTACHMENT_CREATE nicht.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Karte nicht gefunden — einheitlich für eine unbekannte und eine unerreichbare Karte.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description =
          "Der Zugang ist an kein Board gebunden, die Karte hat schon die Höchstzahl an"
              + " Anhängen, oder das Board des Projekts liegt in einem fremden System (type"
              + " fremdes-board).",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "413",
      description = "Die Datei ist größer als 10 MB (10.485.760 Byte).",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH, recht = "ATTACHMENT_CREATE")
  @PostMapping(path = "/items/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  AttachmentView upload(
      @Nullable Authentication authentication,
      @Parameter(description = BESCHREIBUNG_ID, example = "4711") @PathVariable long id,
      @Parameter(hidden = true) @RequestParam(name = TEIL_DATEI, required = false)
          @Nullable MultipartFile file,
      HttpServletRequest request)
      throws IOException, ServletException {
    if (file != null) {
      return service.upload(
          principal(authentication), id, dateiname(file.getOriginalFilename()), file);
    }
    // Einen Teil ohne filename hält Spring für ein Formularfeld und baut kein MultipartFile; der
    // Inhalt liegt trotzdem als Teil der Anfrage vor (Issue #2521).
    Part teil = request.getPart(TEIL_DATEI);
    if (teil == null) {
      throw new MissingServletRequestPartException(TEIL_DATEI);
    }
    return service.upload(principal(authentication), id, ERSATZNAME, teil::getInputStream);
  }

  /** Der Name aus dem Teil; fehlt er oder ist er leer, der zugesagte Ersatzname. */
  private static String dateiname(@Nullable String angegeben) {
    return angegeben == null || angegeben.isBlank() ? ERSATZNAME : angegeben;
  }

  @Operation(
      summary = "Grenzen für Anhänge abfragen",
      description =
          "Nennt die größte erlaubte Datei in Byte (maxBytes) und die Höchstzahl der Anhänge je"
              + " Karte (maxPerCard), so wie sie beim Hochladen tatsächlich gelten. Damit kann die"
              + " Desktop-App vor einem vergeblichen Versuch warnen. Jedes gültige board-gebundene"
              + " Token darf fragen, ein Recht zum Hochladen braucht es nicht. Liegt das Board des"
              + " Projekts in einem fremden System, gibt es dort kein Hochladen, und die Antwort"
              + " ist 404 wie bei einer Tafel, die das Hochladen nicht kennt. "
              + TOKEN_BINDUNG)
  @ApiResponse(responseCode = "200", description = "Die geltenden Grenzen.")
  @ApiResponse(
      responseCode = "404",
      description =
          "Das Board des Projekts liegt in einem fremden System, oder der Inhaber des Zugangs ist"
              + " kein Mitglied des Projekts mehr.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = NICHT_GEBUNDEN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping("/attachments/limits")
  AttachmentLimits limits(@Nullable Authentication authentication) {
    return service.limits(principal(authentication));
  }

  /**
   * Download. Immer {@code Content-Disposition: attachment} wie in {@code
   * AttachmentController.download} (A7) — getarnte HTML/SVG werden heruntergeladen statt gerendert.
   */
  @Operation(
      summary = "Anhang einer Karte herunterladen",
      description =
          "Liefert den Inhalt eines Anhangs einer Karte des gebundenen Boards, Byte für Byte wie"
              + " hochgeladen. Der Medientyp der Antwort ist der beim Hochladen erkannte; die"
              + " Antwort trägt immer Content-Disposition: attachment mit dem gespeicherten"
              + " Dateinamen. Der Anhang muss zur genannten Karte gehören."
              + UNERREICHBAR
              + " "
              + TOKEN_BINDUNG)
  @ApiResponse(
      responseCode = "200",
      description = "Der Inhalt der Datei.",
      headers = {
        @Header(
            name = HttpHeaders.CONTENT_DISPOSITION,
            description = "Immer attachment, mit dem gespeicherten Dateinamen.",
            schema = @Schema(type = "string", example = "attachment; filename=\"skizze.png\"")),
        @Header(
            name = HttpHeaders.CONTENT_LENGTH,
            description = "Größe der Datei in Byte.",
            schema = @Schema(type = "integer", format = "int64", example = "48213"))
      },
      content =
          @Content(
              mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
              schema = @Schema(type = "string", format = "binary")))
  @ApiResponse(
      responseCode = "404",
      description = ANHANG_FEHLT,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = NICHT_GEBUNDEN,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping("/items/{id}/attachments/{attachmentId}")
  ResponseEntity<InputStreamResource> download(
      @Nullable Authentication authentication,
      @Parameter(description = BESCHREIBUNG_ID, example = "4711") @PathVariable long id,
      @Parameter(description = BESCHREIBUNG_ANHANG_ID, example = "91") @PathVariable
          long attachmentId) {
    Download download = service.download(principal(authentication), id, attachmentId);
    ContentDisposition disposition =
        ContentDisposition.attachment().filename(download.filename()).build();
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
        .contentType(MediaType.parseMediaType(download.contentType()))
        .contentLength(download.size())
        .body(new InputStreamResource(download.content()));
  }
}
