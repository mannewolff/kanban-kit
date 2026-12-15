package org.mwolff.manban.publishorder.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.mwolff.manban.common.web.api.Stabilitaet;
import org.mwolff.manban.publishorder.application.GelesenerAuftrag;
import org.mwolff.manban.publishorder.application.PublishOrderConfirmDeniedException;
import org.mwolff.manban.publishorder.application.PublishOrderCreateDeniedException;
import org.mwolff.manban.publishorder.application.PublishOrderReportDeniedException;
import org.mwolff.manban.publishorder.application.PublishOrderService;
import org.mwolff.manban.publishorder.application.TokenNotBoundForPublishOrderException;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.Meldung;
import org.mwolff.manban.publishorder.domain.PublishOrder;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Den Veröffentlichungsauftrag anlegen, lesen, seinen Stand melden und ihn über den Zugang der
 * Desktop-App bestätigen (Issues #2319, #2320 und #2322, Plan #2310 E8 bis E12, E14, E19; Verträge
 * V2 bis V5; fachlich #2306 Kriterien 3 und 7 bis 12), auch durch das Tippen der Phrase (Issue
 * #2350, Plan #2347 E2 bis E4, E10, E14).
 *
 * <p>Der Weg ohne Menschen über die {@code /api/kanban/**}-Strecke: Projekt und Board kommen aus
 * der Bindung des Zugangs, nicht aus dem Aufruf. Anlegen und melden dürfen der Zugang des Kits und
 * ein gewöhnlicher gebundener Zugang, lesen zusätzlich der Zugang der Desktop-App; ein Zugang ohne
 * Bindung wird mit {@code 409} abgewiesen. Bestätigen darf allein der Zugang der Desktop-App, jeder
 * andere bekommt {@code 403}, auch der ohne Bindung. {@link KanbanPrincipal} bleibt in {@code web};
 * der Helfer {@code principal} ist eine bewusste kleine Kopie (E15).
 */
@Tag(
    name = "Veröffentlichungsauftrag",
    description =
        """
        Veröffentlichungsaufträge des Workflow-Kits anlegen, lesen, ihren Stand melden und \
        sie mit dem Zugang der Desktop-App bestätigen. Das \
        Kit legt den Eintrag an, wenn ein Mensch eine Veröffentlichung ohne Aufsicht in Auftrag \
        gibt; eine freigabeberechtigte Person bestätigt ihn im Board, das Kit liest beim Start, \
        ob die Bestätigung zählt, und meldet, ob der Auftrag wartet, gestartet, abgelehnt oder \
        verfallen ist.""")
@RestController
@RequestMapping("/api/kanban/publish-orders")
class KanbanPublishOrderController {

  /** Längengrenze der Kennung des Laufs — die Spalte {@code run_id} aus {@code V84} (E9). */
  static final int RUN_ID_MAX = 100;

  /** Längengrenze des Auftrags-Commits — die Spalte {@code commit_sha} aus {@code V84} (E9). */
  static final int COMMIT_MAX = 100;

  /** Längengrenze des Rechners — die Spalte {@code requested_on} aus {@code V84} (E9). */
  static final int REQUESTED_ON_MAX = 200;

  /**
   * Die Kennung des Laufs ohne {@code /}, {@code \}, {@code ;} und Leerraum (E9). Ohne Schalter für
   * Unicode, damit das Muster in der API-Beschreibung auch außerhalb von Java gilt.
   */
  static final String RUN_ID_MUSTER = "[^/\\\\;\\s]*";

  /** Längengrenze des Satzes einer Meldung — {@code ck_publish_order_text} aus {@code V84}. */
  static final int SATZ_MAX = 500;

  /** Die Zustände, die das Kit melden darf; „confirmed“ setzt nur das Board (V5). */
  static final String ZUSTAND_MUSTER = "open|started|rejected|expired";

  /** Die Gründe aus V5. */
  static final String GRUND_MUSTER =
      "confirmation-missing|confirmation-mismatch|confirmer-not-eligible|no-approvers"
          + "|shared-login|expired";

  private static final String NICHT_GEBUNDEN =
      "Der Zugang ist an kein Board gebunden; nichts wird gespeichert.";

  private final PublishOrderService service;

  KanbanPublishOrderController(PublishOrderService service) {
    this.service = service;
  }

  @Operation(
      summary = "Veröffentlichungsauftrag anlegen",
      description =
          """
          Legt den Veröffentlichungsauftrag an dem Board an, an das der Zugang gebunden ist \
          (Header X-Kanban-Token); der Eintrag gehört zum Projekt dieses Boards und steht danach \
          im Zustand open. Anlegen dürfen der Zugang des Kits und ein gewöhnlicher gebundener \
          Zugang, nicht der Zugang der Desktop-App.

          Die Angaben werden wörtlich gespeichert, zurückgegeben und verglichen. requestedAt und \
          expiresAt sind Zeitpunkte in ISO-8601 mit Zeitzone; ein expiresAt in der Vergangenheit \
          wird angenommen. runId hat höchstens 100 Zeichen ohne /, \\, ; und Leerraum, commit \
          höchstens 100, requestedOn höchstens 200.

          Der Eintrag ist unveränderlich. runId ist je Board eindeutig: Ein zweites Anlegen mit \
          wörtlich gleichen Angaben antwortet mit 201 und derselben id, eines mit abweichenden \
          Angaben mit 409.""")
  @ApiResponse(
      responseCode = "201",
      description = "Der Eintrag ist angelegt, oder er stand mit denselben Angaben schon da.")
  @ApiResponse(
      responseCode = "400",
      description =
          "Ein Feld fehlt oder verletzt seine Grenzen (Details in fieldErrors), oder requestedAt"
              + " oder expiresAt ist kein Zeitpunkt in ISO-8601 mit Zeitzone.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Zugang der Desktop-App legt nichts an, oder die Person hinter dem Zugang darf im"
              + " Projekt keine Karten anlegen.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = "Die Person hinter dem Zugang ist kein Mitglied des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description =
          "Der Lauf steht am Board schon mit anderen Angaben, der Zugang ist an kein Board"
              + " gebunden, oder das Board des Projekts liegt in einem fremden System; nichts wird"
              + " gespeichert.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  PublishOrderCreated anlegen(
      @Nullable Authentication authentication, @Valid @RequestBody PublishOrderRequest request) {
    KanbanPrincipal zugang = principal(authentication);
    if (zugang.appZugang()) {
      throw new PublishOrderCreateDeniedException();
    }
    long id =
        service.anlegen(
            zugang.userId(),
            projektId(zugang),
            boardId(zugang),
            new Auftragsangaben(
                request.runId(),
                request.commit(),
                request.mergeProduction(),
                request.requestedOn(),
                request.requestedAt(),
                request.expiresAt()),
            new AnlegenderZugang(
                zugang.kitZugang() ? AnlegenderZugang.Art.KIT : AnlegenderZugang.Art.STANDARD,
                zugang.tokenName()));
    return new PublishOrderCreated(Long.toString(id));
  }

  @Operation(
      summary = "Veröffentlichungsauftrag lesen",
      description =
          """
          Liest den Eintrag des Laufs an dem Board, an das der Zugang gebunden ist. Lesen dürfen \
          der Zugang des Kits, ein gewöhnlicher gebundener Zugang und der Zugang der Desktop-App. \
          Die Angaben kommen wörtlich zurück, wie sie angelegt wurden; requestedOn ist leer, \
          wenn der Inhaber des Zugangs Kunde des Projekts ist.

          confirmation.eligible sagt, ob die Person, die bestätigt hat, im Augenblick des Lesens \
          freigabeberechtigt ist: auf der Liste der Freigabeberechtigten, Mitglied ohne Rolle \
          Viewer und nicht gesperrt. approversDefined sagt, ob die Liste jemanden nennt, \
          approversUrl, wo sie steht.""")
  @ApiResponse(responseCode = "200", description = "Der Eintrag.")
  @ApiResponse(
      responseCode = "404",
      description =
          "Am Board des Zugangs steht kein Eintrag mit dieser runId, oder die Person hinter dem"
              + " Zugang ist kein Mitglied des Projekts.",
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
  @GetMapping("/{runId}")
  PublishOrderView lesen(
      @Nullable Authentication authentication,
      @Parameter(description = "Kennung des Laufs, wie beim Anlegen.", example = "lauf-1")
          @PathVariable
          String runId) {
    KanbanPrincipal zugang = principal(authentication);
    GelesenerAuftrag gelesen =
        service.lesen(zugang.userId(), projektId(zugang), boardId(zugang), runId);
    return PublishOrderView.of(gelesen);
  }

  @Operation(
      summary = "Stand eines Veröffentlichungsauftrags melden",
      description =
          """
          Meldet an den Eintrag mit der id aus V2 am Board des Zugangs, ob der Auftrag offen, \
          gestartet, abgelehnt oder verfallen ist, dazu einen Grund und einen Satz; das Board \
          zeigt beides am Eintrag, den Satz als reinen Text. Melden dürfen der Zugang des Kits \
          und ein gewöhnlicher gebundener Zugang, nicht der Zugang der Desktop-App.

          open mit Grund nimmt die Bestätigung vom Eintrag und setzt ihn auf offen; open ohne \
          Grund ändert nur Grund und Satz, ein bestätigter Eintrag bleibt bestätigt. started, \
          rejected und expired sind endgültig und behalten die Bestätigung. confirmed setzt nur \
          das Board beim Klick.

          Jede angenommene Meldung antwortet 204 ohne Rumpf, auch die wortgleich wiederholte \
          Endmeldung. Eine abweichende Meldung an einem beendeten Eintrag antwortet 409.""")
  @ApiResponse(responseCode = "204", description = "Die Meldung ist angenommen.")
  @ApiResponse(
      responseCode = "400",
      description =
          "Zustand oder Grund ist unbekannt, der Zustand ist confirmed, oder der Satz hat mehr"
              + " als 500 Zeichen (Details in fieldErrors).",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Zugang der Desktop-App meldet nicht, oder die Person hinter dem Zugang darf im"
              + " Projekt keine Karten anlegen.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Am Board des Zugangs steht kein Eintrag mit dieser id, oder die Person hinter dem"
              + " Zugang ist kein Mitglied des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description =
          "Der Auftrag ist gestartet, abgelehnt oder verfallen, und die Meldung weicht von seinem"
              + " Stand ab, der Zugang ist an kein Board gebunden, oder das Board des Projekts"
              + " liegt in einem fremden System; nichts wird gespeichert.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @PostMapping("/{id}/state")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void melden(
      @Nullable Authentication authentication,
      @Parameter(description = "Kennung des Eintrags aus V2.", example = "42") @PathVariable
          long id,
      @Valid @RequestBody PublishOrderStateRequest request) {
    KanbanPrincipal zugang = principal(authentication);
    if (zugang.appZugang()) {
      throw new PublishOrderReportDeniedException();
    }
    String grund = request.reason();
    service.melden(
        zugang.userId(),
        projektId(zugang),
        boardId(zugang),
        id,
        new Meldung(
            Auftragszustand.ausWert(request.state()),
            grund == null ? null : Meldegrund.ausWert(grund),
            request.text()));
  }

  @Operation(
      summary = "Veröffentlichungsauftrag über die Desktop-App bestätigen",
      description =
          """
          Bestätigt den Eintrag mit der id aus V2 am Board des Zugangs für dessen Inhaber. \
          Bestätigen darf allein der Zugang der Desktop-App; der Zugang des Kits und ein \
          gewöhnlicher Zugang, auch ohne Bindung an ein Board, werden mit 403 abgewiesen. Nach \
          Anmeldung im Browser führt POST /api/publish-orders/{id}/confirmation zum selben \
          Ergebnis.

          Ob die Bestätigung zählt, sagt die Liste der Freigabeberechtigten beim Lesen \
          (confirmation.eligible). Steht schon eine Bestätigung, die jetzt zählt, bleibt sie \
          stehen; jede andere wird ersetzt. Ohne Rumpf.""")
  @ApiResponse(
      responseCode = "204",
      description = "Der Auftrag ist bestätigt, durch diesen Aufruf oder schon vorher.")
  @ApiResponse(
      responseCode = "403",
      description = "Der Aufruf kommt nicht mit dem Zugang der Desktop-App.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Am Board des Zugangs steht kein Eintrag mit dieser id, oder die Person hinter dem"
              + " Zugang ist kein Mitglied des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description =
          "Der Auftrag ist gestartet, abgelehnt oder verfallen, sein Verfallszeitpunkt ist"
              + " vorbei, oder das Board des Projekts liegt in einem fremden System.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @PostMapping("/{id}/confirmation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void bestaetigen(
      @Nullable Authentication authentication,
      @Parameter(description = "Kennung des Eintrags aus V2.", example = "42") @PathVariable
          long id) {
    KanbanPrincipal zugang = appZugang(authentication);
    service.bestaetigenMitApp(zugang.userId(), projektId(zugang), boardId(zugang), id);
  }

  @Operation(
      summary = "Veröffentlichungsauftrag durch Tippen der Phrase bestätigen",
      description =
          """
          Meldet, dass der Inhaber des Zugangs die Phrase zum Veröffentlichen ohne Aufsicht selbst \
          getippt hat, und bestätigt damit den Eintrag mit der id aus V2 am Board des Zugangs. \
          Aufrufen darf allein der Zugang der Desktop-App; jeder andere, auch einer ohne Bindung \
          an ein Board, wird mit 403 abgewiesen. Ob wirklich ein Mensch getippt hat, kann das \
          Board nicht prüfen; dafür steht die aufrufende App ein.

          mergeProduction sagt, ob der Mensch den Zusatz für den Produktionszweig getippt hat, \
          und muss mit dem Eintrag übereinstimmen. Anders als beim Klick bestätigt nur, wer im \
          Augenblick des Aufrufs freigabeberechtigt ist: auf der Liste der Freigabeberechtigten, \
          Mitglied ohne Rolle Viewer und nicht gesperrt.

          Steht schon eine Bestätigung, die jetzt zählt, bleibt sie stehen; jede andere wird \
          ersetzt. Bei 400, 403, 404 und 409 hat der Aufruf nichts bestätigt, und eine vorhandene \
          Bestätigung bleibt stehen.""")
  @ApiResponse(
      responseCode = "204",
      description = "Der Auftrag ist bestätigt, durch diesen Aufruf oder schon vorher.")
  @ApiResponse(
      responseCode = "400",
      description = "mergeProduction fehlt (Details in fieldErrors); nichts ist bestätigt.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufruf kommt nicht mit dem Zugang der Desktop-App, oder die Person ist nicht"
              + " freigabeberechtigt; nichts ist bestätigt.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description =
          "Am Board des Zugangs steht kein Eintrag mit dieser id, oder die Person hinter dem"
              + " Zugang ist kein Mitglied des Projekts; nichts ist bestätigt.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description =
          "mergeProduction weicht vom Eintrag ab, der Auftrag ist gestartet, abgelehnt oder"
              + " verfallen, sein Verfallszeitpunkt ist vorbei, oder das Board des Projekts liegt"
              + " in einem fremden System; nichts ist bestätigt.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @PostMapping("/{id}/phrase-confirmation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void bestaetigenDurchTippen(
      @Nullable Authentication authentication,
      @Parameter(description = "Kennung des Eintrags aus V2.", example = "42") @PathVariable
          long id,
      @Valid @RequestBody PhraseConfirmationRequest request) {
    KanbanPrincipal zugang = appZugang(authentication);
    service.bestaetigenDurchTippen(
        zugang.userId(), projektId(zugang), boardId(zugang), id, request.mergeProduction());
  }

  /** Erlaubt ist genau eine Art Zugang; jede andere, auch eine künftige, bestätigt nicht. */
  private static KanbanPrincipal appZugang(@Nullable Authentication authentication) {
    KanbanPrincipal zugang = principal(authentication);
    if (!zugang.appZugang()) {
      throw new PublishOrderConfirmDeniedException();
    }
    return zugang;
  }

  private static KanbanPrincipal principal(@Nullable Authentication authentication) {
    if (authentication != null && authentication.getDetails() instanceof KanbanPrincipal p) {
      return p;
    }
    throw new TokenNotBoundForPublishOrderException();
  }

  private static long projektId(KanbanPrincipal zugang) {
    Long projectId = zugang.projectId();
    if (projectId == null) {
      throw new TokenNotBoundForPublishOrderException();
    }
    return projectId;
  }

  private static long boardId(KanbanPrincipal zugang) {
    Long boardId = zugang.boardId();
    if (boardId == null) {
      throw new TokenNotBoundForPublishOrderException();
    }
    return boardId;
  }

  /** Die Angaben eines Auftrags (Vertrag V2). */
  @Schema(description = "Die Angaben eines Veröffentlichungsauftrags; sie gelten wörtlich.")
  record PublishOrderRequest(
      @Schema(
              description =
                  "Kennung des Laufs, je Board eindeutig; höchstens 100 Zeichen ohne /, \\, ; und"
                      + " Leerraum.",
              example = "2026-12-11T20-30-00Z-rechner")
          @NotNull
          @Size(min = 1, max = RUN_ID_MAX)
          @Pattern(regexp = RUN_ID_MUSTER)
          String runId,
      @Schema(
              description =
                  "Auftrags-Commit, der Stand, Lauf und Zusatz deckt; höchstens 100 Zeichen.",
              example = "3f2c1a9e")
          @NotNull
          @Size(min = 1, max = COMMIT_MAX)
          String commit,
      @Schema(description = "Ob der Zusatz für den Produktionszweig dazugehört.", example = "false")
          @NotNull
          Boolean mergeProduction,
      @Schema(description = "Rechner des Auftrags; höchstens 200 Zeichen.", example = "rechner-1")
          @NotNull
          @Size(max = REQUESTED_ON_MAX)
          String requestedOn,
      @Schema(
              description = "Zeit des Auftrags, ISO-8601 mit Zeitzone.",
              example = "2026-12-11T20:30:00Z")
          @NotNull
          String requestedAt,
      @Schema(
              description = "Verfallszeitpunkt, ISO-8601 mit Zeitzone; auch in der Vergangenheit.",
              example = "2026-12-11T21:30:00Z")
          @NotNull
          String expiresAt) {}

  /** Die Meldung des Kits (Vertrag V5). */
  @Schema(description = "Stand, Grund und Satz, die das Kit an den Eintrag meldet.")
  record PublishOrderStateRequest(
      @Schema(
              description = "Gemeldeter Zustand; confirmed setzt nur das Board.",
              allowableValues = {"open", "started", "rejected", "expired"},
              example = "expired")
          @NotNull
          @Pattern(regexp = ZUSTAND_MUSTER)
          String state,
      @Schema(
              description = "Grund; null, wenn das Kit keinen nennt.",
              allowableValues = {
                "confirmation-missing",
                "confirmation-mismatch",
                "confirmer-not-eligible",
                "no-approvers",
                "shared-login",
                "expired"
              },
              example = "expired")
          @Nullable
          @Pattern(regexp = GRUND_MUSTER)
          String reason,
      @Schema(
              description = "Satz für den Menschen, als reiner Text; höchstens 500 Zeichen.",
              example = "Der Auftrag ist verfallen; bitte neu in Auftrag geben.")
          @Nullable
          @Size(max = SATZ_MAX)
          String text) {}

  /** Das Tippen der Phrase (Issue #2350, Plan #2347 E4). */
  @Schema(description = "Was der Mensch getippt hat.")
  record PhraseConfirmationRequest(
      @Schema(
              description =
                  "Ob der Mensch den Zusatz für den Produktionszweig getippt hat; muss mit dem"
                      + " Eintrag übereinstimmen.",
              example = "false")
          @NotNull
          Boolean mergeProduction) {}

  /** Antwort von V2. */
  @Schema(description = "Die Kennung des Eintrags.")
  record PublishOrderCreated(
      @Schema(description = "Kennung des Eintrags in Dezimaldarstellung.", example = "42")
          String id) {}

  /** Antwort von V3. */
  @Schema(description = "Ein Veröffentlichungsauftrag mit Bestätigung und Auskunft zur Liste.")
  record PublishOrderView(
      @Schema(description = "Kennung des Eintrags in Dezimaldarstellung.", example = "42")
          String id,
      @Schema(
              description = "Kennung des Laufs, wörtlich.",
              example = "2026-12-11T20-30-00Z-rechner")
          String runId,
      @Schema(description = "Auftrags-Commit, wörtlich.", example = "3f2c1a9e") String commit,
      @Schema(description = "Ob der Zusatz für den Produktionszweig dazugehört.", example = "false")
          boolean mergeProduction,
      @Schema(
              description = "Rechner des Auftrags, wörtlich; leer für einen Kunden des Projekts.",
              example = "rechner-1")
          String requestedOn,
      @Schema(description = "Zeit des Auftrags, wörtlich.", example = "2026-12-11T20:30:00Z")
          String requestedAt,
      @Schema(description = "Verfallszeitpunkt, wörtlich.", example = "2026-12-11T21:30:00Z")
          String expiresAt,
      @Schema(
              description = "Zustand des Eintrags.",
              allowableValues = {"open", "confirmed", "started", "rejected", "expired"},
              example = "open")
          String state,
      @Schema(description = "Die Bestätigung; null, solange keine steht.")
          @Nullable ConfirmationView confirmation,
      @Schema(
              description = "Ob die Liste der Freigabeberechtigten jemanden nennt.",
              example = "true")
          boolean approversDefined,
      @Schema(
              description = "Adresse der Seite mit der Liste der Freigabeberechtigten.",
              example = "https://board.example.org/projects/1/publish-approvers")
          String approversUrl) {

    static PublishOrderView of(GelesenerAuftrag gelesen) {
      PublishOrder auftrag = gelesen.auftrag();
      Auftragsangaben angaben = auftrag.angaben();
      Bestaetigung bestaetigung = auftrag.bestaetigung();
      return new PublishOrderView(
          Long.toString(auftrag.id()),
          angaben.runId(),
          angaben.commit(),
          angaben.mergeProduction(),
          gelesen.requestedOn(),
          angaben.requestedAt(),
          angaben.expiresAt(),
          auftrag.zustand().wert(),
          bestaetigung == null ? null : ConfirmationView.of(bestaetigung),
          gelesen.approversDefined(),
          gelesen.approversUrl());
    }
  }

  /** Die Bestätigung in V3 (E19). */
  @Schema(
      description =
          "Wer bestätigt hat, wann, auf welchem Weg, ob es jetzt zählt und ob getippt wurde.")
  record ConfirmationView(
      @Schema(description = "Interne ID der Person, die bestätigt hat.", example = "5") long userId,
      @Schema(description = "Anzeigename der Person.", example = "Erika Muster") String name,
      @Schema(description = "Zeitpunkt der Bestätigung, ISO-8601 in UTC.") Instant at,
      @Schema(
              description = "Weg der Bestätigung: Anmeldung im Browser oder Desktop-App.",
              allowableValues = {"SESSION", "APP"},
              example = "SESSION")
          String access,
      @Schema(
              description = "Ob die Person im Augenblick des Lesens freigabeberechtigt ist.",
              example = "true")
          boolean eligible,
      @Schema(
              description =
                  "Ob durch Tippen der Phrase zum Veröffentlichen bestätigt wurde; false bei einem"
                      + " Klick. Getippt wird nur über die Desktop-App, access ist dann APP.",
              example = "false")
          boolean typed) {

    static ConfirmationView of(Bestaetigung bestaetigung) {
      return new ConfirmationView(
          bestaetigung.userId(),
          bestaetigung.name(),
          bestaetigung.at(),
          bestaetigung.weg().name(),
          bestaetigung.eligible(),
          bestaetigung.typed());
    }
  }
}
