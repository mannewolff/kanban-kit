package org.mwolff.manban.publishorder.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.mwolff.manban.common.web.api.Stabilitaet;
import org.mwolff.manban.publishorder.application.StandingConsentAccessDeniedException;
import org.mwolff.manban.publishorder.application.StandingConsentService;
import org.mwolff.manban.publishorder.application.ZustimmungsStand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die dauerhafte Zustimmung zum Veröffentlichen über die Zugänge (Issue #2483, Plan #2477 E8, E9,
 * E10, E15, E16; fachlich #2476 Kriterien 3 und 9): Das Kit fragt den Stand ab, die Desktop-App
 * stimmt für ihren Inhaber zu und widerruft.
 *
 * <p>Der Weg ohne Menschen über die {@code /api/kanban/**}-Strecke: Das Board kommt aus der Bindung
 * des Zugangs, nicht aus dem Aufruf. Lesen dürfen der Zugang des Kits, ein gewöhnlicher gebundener
 * Zugang und der Zugang der Desktop-App; ein Zugang ohne Bindung bekommt {@code 409}. Zustimmen und
 * widerrufen darf allein der Zugang der Desktop-App, jeder andere bekommt {@code 403}, auch der
 * ohne Bindung — das Kit gibt sich die Zustimmung nie selbst. Den Zugang der Prüfung weist schon
 * der {@code PruefZugangFilter} ab. Wer was darf, entscheidet danach {@link
 * StandingConsentService}.
 */
@Tag(
    name = "Dauerhafte Zustimmung über Zugänge",
    description =
        """
        Den Stand der dauerhaften Zustimmung zum Veröffentlichen am Board des Zugangs abfragen, \
        und mit dem Zugang der Desktop-App für dessen Inhaber zustimmen und widerrufen. Die \
        Zustimmung erlaubt das Veröffentlichen fertiger Karten dieses Boards ohne Bestätigung je \
        Auftrag; ein Auftrag mit dem Zusatz für den Produktionszweig braucht weiter seine eigene \
        Bestätigung.""")
@RestController
@RequestMapping("/api/kanban/publish-standing-consent")
class KanbanStandingConsentController {

  private static final String NICHT_DA =
      "Das Board ist archiviert, oder die Person hinter dem Zugang ist kein Mitglied des"
          + " Projekts; nichts hat sich geändert.";

  private static final String FREMD =
      "Das Board des Projekts liegt in einem fremden System; nichts hat sich geändert.";

  private final StandingConsentService service;

  KanbanStandingConsentController(StandingConsentService service) {
    this.service = service;
  }

  @Operation(
      summary = "Dauerhafte Zustimmung des Boards abfragen",
      description =
          """
          Liefert für das Board, an das der Zugang gebunden ist (Header X-Kanban-Token), ob die \
          Liste der Freigabeberechtigten jemanden nennt, und die Zustimmung mit Person, Zeitpunkt, \
          Weg und ob sie jetzt zählt. Lesen dürfen der Zugang des Kits, ein gewöhnlicher \
          gebundener Zugang und der Zugang der Desktop-App.

          consent ist null, wenn keine Zustimmung besteht, sie widerrufen ist, das Konto der \
          zustimmenden Person gelöscht ist, das Board archiviert ist oder in einem fremden System \
          liegt. Endete sie, weil die Person ihre Berechtigung verlor oder das Board archiviert \
          und wiederhergestellt wurde, steht sie mit eligible false. Sie zählt nur, wenn die \
          Person beim Lesen freigabeberechtigt ist und es seit der Zustimmung ohne Unterbrechung \
          war. access ist SESSION oder APP; ein anderer Wert, etwa KIT, ist als ungültig zu \
          behandeln.""")
  @ApiResponse(responseCode = "200", description = "Der Stand der Zustimmung.")
  @ApiResponse(
      responseCode = "404",
      description = "Die Person hinter dem Zugang ist kein Mitglied des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = "Der Zugang ist an kein Board gebunden.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping
  KanbanStandingConsentView lesen(@Nullable Authentication authentication) {
    KanbanPrincipal zugang = GebundenerZugang.principal(authentication);
    return KanbanStandingConsentView.of(
        service.lesen(zugang.userId(), GebundenerZugang.boardId(zugang)));
  }

  @Operation(
      summary = "Über die Desktop-App auf Dauer zustimmen",
      description =
          """
          Hält fest, dass der Inhaber des Zugangs dem Veröffentlichen fertiger Karten des Boards \
          des Zugangs auf Dauer zustimmt, mit Zeit und Weg APP; nie für den Produktionszweig. \
          Zustimmen darf allein der Zugang der Desktop-App; der Zugang des Kits und ein \
          gewöhnlicher Zugang, auch ohne Bindung an ein Board, werden mit 403 abgewiesen. \
          Zustimmen kann nur, wer jetzt auf der Liste der Freigabeberechtigten steht.

          Steht schon eine Zustimmung, die zählt, bleibt sie stehen; eine, die nicht mehr zählt, \
          wird ersetzt. Ohne Rumpf; die Antwort ist der Stand wie beim Abfragen.""")
  @ApiResponse(responseCode = "200", description = "Der Stand nach dem Zustimmen.")
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufruf kommt nicht mit dem Zugang der Desktop-App, oder der Inhaber steht nicht"
              + " auf der Liste der Freigabeberechtigten; nichts hat sich geändert.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = NICHT_DA,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = FREMD,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @PostMapping
  KanbanStandingConsentView zustimmen(@Nullable Authentication authentication) {
    KanbanPrincipal zugang =
        GebundenerZugang.appZugang(authentication, StandingConsentAccessDeniedException::new);
    long boardId = GebundenerZugang.boardId(zugang);
    service.zustimmen(zugang.userId(), boardId, Bestaetigung.Weg.APP);
    return KanbanStandingConsentView.of(service.lesen(zugang.userId(), boardId));
  }

  @Operation(
      summary = "Über die Desktop-App die dauerhafte Zustimmung widerrufen",
      description =
          """
          Beendet die Zustimmung des Boards des Zugangs, gleich wer sie gegeben hat, mit Zeit, \
          dem Inhaber des Zugangs und Weg APP; sie zählt ab sofort nicht mehr. Ein schon \
          laufender Lauf hält dadurch nicht an. Widerrufen darf allein der Zugang der \
          Desktop-App; der Zugang des Kits und ein gewöhnlicher Zugang, auch ohne Bindung an ein \
          Board, werden mit 403 abgewiesen. Der Inhaber muss auf der Liste der \
          Freigabeberechtigten stehen oder Owner oder Admin des Projekts sein. Ohne offene \
          Zustimmung geschieht nichts. Ohne Rumpf.""")
  @ApiResponse(responseCode = "204", description = "Am Board besteht keine offene Zustimmung.")
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufruf kommt nicht mit dem Zugang der Desktop-App, oder der Inhaber steht nicht"
              + " auf der Liste und ist weder Owner noch Admin des Projekts; nichts hat sich"
              + " geändert.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = NICHT_DA,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "409",
      description = FREMD,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void widerrufen(@Nullable Authentication authentication) {
    KanbanPrincipal zugang =
        GebundenerZugang.appZugang(authentication, StandingConsentAccessDeniedException::new);
    service.widerrufen(zugang.userId(), GebundenerZugang.boardId(zugang), Bestaetigung.Weg.APP);
  }

  /** Die Auskunft an Kit und Desktop-App (Vertrag der fachlichen Quelle #2476, Kriterium 9). */
  @Schema(description = "Ob die Liste jemanden nennt, und die Zustimmung des Boards.")
  record KanbanStandingConsentView(
      @Schema(
              description = "Ob die Liste der Freigabeberechtigten des Projekts jemanden nennt.",
              example = "true")
          boolean approversDefined,
      @Schema(description = "Die Zustimmung des Boards; null, solange keine besteht.")
          @Nullable KanbanConsentView consent) {

    static KanbanStandingConsentView of(ZustimmungsStand stand) {
      DauerhafteZustimmung consent = stand.consent();
      return new KanbanStandingConsentView(
          stand.approversDefined(), consent == null ? null : KanbanConsentView.of(consent));
    }
  }

  /** Die Zustimmung des Boards für Kit und Desktop-App. */
  @Schema(description = "Die Zustimmung mit Person, Zeitpunkt, Weg und ob sie jetzt zählt.")
  record KanbanConsentView(
      @Schema(description = "Interne ID der zustimmenden Person.", example = "5") long userId,
      @Schema(description = "Anzeigename der Person.", example = "Erika Muster") String name,
      @Schema(description = "Zeitpunkt der Zustimmung, ISO-8601 in UTC.") Instant at,
      @Schema(
              description =
                  "Weg der Zustimmung: Anmeldung im Browser oder Desktop-App. KIT liefert das"
                      + " Board nie; ein anderer Wert als SESSION oder APP ist ungültig.",
              allowableValues = {"SESSION", "APP", "KIT"},
              example = "SESSION")
          String access,
      @Schema(
              description =
                  "Ob die Zustimmung jetzt zählt: Die Person ist freigabeberechtigt und war es"
                      + " seit der Zustimmung ohne Unterbrechung.",
              example = "true")
          boolean eligible) {

    /** Eine Zustimmung ohne Person oder Namen nennt die Auskunft nicht (E9). */
    static @Nullable KanbanConsentView of(DauerhafteZustimmung zustimmung) {
      Long userId = zustimmung.userId();
      String name = zustimmung.name();
      if (userId == null || name == null) {
        return null;
      }
      return new KanbanConsentView(
          userId, name, zustimmung.at(), zustimmung.weg().name(), zustimmung.eligible());
    }
  }
}
