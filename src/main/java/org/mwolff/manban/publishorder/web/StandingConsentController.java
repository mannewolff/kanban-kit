package org.mwolff.manban.publishorder.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.common.web.api.ApiSchemas;
import org.mwolff.manban.publishorder.application.StandingConsentService;
import org.mwolff.manban.publishorder.application.ZustimmungsStand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die dauerhafte Zustimmung zum Veröffentlichen im Browser (Issue #2481, Plan #2477 E5 bis E7, E10,
 * E13, E16; fachlich #2476 Kriterien 1, 3 bis 8): lesen, zustimmen und widerrufen an der Platte
 * „Veröffentlichung“ im Leitstand der Tafel.
 *
 * <p>Alle drei Aufrufe gehen nur mit einer Anmeldung im Browser, mit keinem Zugang ({@code
 * ApiZugang}, E7); der Weg ist darum immer {@code SESSION}. Wer was darf, entscheidet {@link
 * StandingConsentService}; die Antwort nennt es in {@code mayConsent} und {@code mayRevoke}, damit
 * die Regel nur im Server steht. Ohne {@code @ApiVertrag}: Aufrufe der Oberfläche, kein Vertrag mit
 * einem Werkzeug.
 */
@Tag(name = "Dauerhafte Zustimmung")
@RestController
@RequestMapping("/api/boards/{boardId}/publish-standing-consent")
class StandingConsentController {

  private static final String BOARD_ID = "Kennung des Boards.";

  /** Für alle drei Aufrufe gleich. */
  private static final String NUR_ANMELDUNG = " Nur mit Anmeldung im Browser, mit keinem Zugang.";

  private static final String ZUGANG_403 =
      "Der Aufruf kommt mit einem Zugang statt mit einer Anmeldung im Browser.";

  private final StandingConsentService service;

  StandingConsentController(StandingConsentService service) {
    this.service = service;
  }

  @Operation(
      summary = "Dauerhafte Zustimmung eines Boards lesen",
      description =
          "Liefert, ob die Liste der Freigabeberechtigten jemanden nennt, die Zustimmung mit"
              + " Person, Zeitpunkt, Weg und ob sie zählt, ob am Board zugestimmt werden kann"
              + " (available, falsch bei fremdem Board und archiviertem Board), ob der Aufrufer"
              + " zustimmen oder widerrufen darf, und den ganzen Verlauf, jüngster Eintrag zuerst."
              + " Lesen darf jedes Mitglied des Projekts, auch Viewer und Kunde, dazu der"
              + " Plattform-Admin."
              + NUR_ANMELDUNG)
  @ApiResponse(responseCode = "200", description = "Stand und Verlauf der Zustimmung.")
  @ApiResponse(
      responseCode = "403",
      description = ZUGANG_403,
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @ApiResponse(
      responseCode = "404",
      description = "Das Board gibt es nicht, oder der Aufrufer ist kein Mitglied des Projekts.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @GetMapping
  StandingConsentView lesen(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = BOARD_ID, example = "12") @PathVariable long boardId) {
    return StandingConsentView.of(service.lesen(userId, boardId));
  }

  @Operation(
      summary = "Dem Veröffentlichen eines Boards auf Dauer zustimmen",
      description =
          "Hält fest, dass die angemeldete Person dem Veröffentlichen fertiger Karten dieses"
              + " Boards auf Dauer zustimmt, mit Zeit und Weg SESSION; nie für die Produktion."
              + " Zustimmen kann nur, wer jetzt auf der Liste der Freigabeberechtigten steht."
              + " Steht schon eine Zustimmung, die zählt, bleibt sie stehen, und der Verlauf"
              + " ändert sich nicht; eine, die nicht mehr zählt, wird ersetzt. Ohne Rumpf; die"
              + " Antwort ist der Stand wie beim Lesen."
              + NUR_ANMELDUNG)
  @ApiResponse(responseCode = "200", description = "Der Stand nach dem Zustimmen.")
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufrufer steht nicht auf der Liste der Freigabeberechtigten, oder der Aufruf kommt"
              + " mit einem Zugang.",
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
  @ApiResponse(
      responseCode = "409",
      description = "Das Board des Projekts liegt in einem fremden System.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @PostMapping
  StandingConsentView zustimmen(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = BOARD_ID, example = "12") @PathVariable long boardId) {
    service.zustimmen(userId, boardId, Bestaetigung.Weg.SESSION);
    return StandingConsentView.of(service.lesen(userId, boardId));
  }

  @Operation(
      summary = "Dauerhafte Zustimmung eines Boards widerrufen",
      description =
          "Beendet die Zustimmung des Boards, gleich wer sie gegeben hat, mit Zeit, Person und Weg"
              + " SESSION; sie zählt ab sofort nicht mehr. Ein schon laufender Lauf hält dadurch"
              + " nicht an. Widerrufen darf, wer auf der Liste der Freigabeberechtigten steht, dazu"
              + " Owner und Admin mit eigener Rolle im Projekt, nicht der Plattform-Admin ohne"
              + " eigene Rolle. Ohne offene Zustimmung geschieht nichts. Ohne Rumpf."
              + NUR_ANMELDUNG)
  @ApiResponse(responseCode = "204", description = "Am Board besteht keine offene Zustimmung.")
  @ApiResponse(
      responseCode = "403",
      description =
          "Der Aufrufer steht nicht auf der Liste und ist weder Owner noch Admin des Projekts,"
              + " oder der Aufruf kommt mit einem Zugang.",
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
  @ApiResponse(
      responseCode = "409",
      description = "Das Board des Projekts liegt in einem fremden System.",
      content =
          @Content(
              mediaType = ApiSchemas.PROBLEM_JSON,
              schema = @Schema(ref = ApiSchemas.PROBLEM_DETAIL_REF)))
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void widerrufen(
      @AuthenticationPrincipal Long userId,
      @Parameter(description = BOARD_ID, example = "12") @PathVariable long boardId) {
    service.widerrufen(userId, boardId, Bestaetigung.Weg.SESSION);
  }

  /** Stand, Rechte und Verlauf der Zustimmung, wie die lesende Person sie sieht. */
  @Schema(description = "Die dauerhafte Zustimmung eines Boards mit Rechten und Verlauf.")
  record StandingConsentView(
      @Schema(
              description = "Ob die Liste der Freigabeberechtigten des Projekts jemanden nennt.",
              example = "true")
          boolean approversDefined,
      @Schema(description = "Die Zustimmung des Boards; null, solange keine besteht.")
          @Nullable ConsentView consent,
      @Schema(
              description =
                  "Ob am Board zugestimmt und widerrufen werden kann; falsch, wenn das Board in"
                      + " einem fremden System liegt oder archiviert ist.",
              example = "true")
          boolean available,
      @Schema(description = "Ob der Aufrufer jetzt zustimmen darf.", example = "true")
          boolean mayConsent,
      @Schema(description = "Ob der Aufrufer widerrufen darf.", example = "true") boolean mayRevoke,
      @Schema(description = "Jede Zustimmung des Boards, jüngste zuerst.")
          List<HistoryEntryView> history) {

    static StandingConsentView of(ZustimmungsStand stand) {
      DauerhafteZustimmung consent = stand.consent();
      return new StandingConsentView(
          stand.approversDefined(),
          consent == null ? null : ConsentView.of(consent),
          stand.available(),
          stand.mayConsent(),
          stand.mayRevoke(),
          stand.verlauf().stream().map(HistoryEntryView::of).toList());
    }
  }

  /** Die Zustimmung des Boards. */
  @Schema(description = "Die Zustimmung des Boards mit Person, Zeitpunkt, Weg und ob sie zählt.")
  record ConsentView(
      @Schema(
              description = "Interne ID der zustimmenden Person; null bei gelöschtem Konto.",
              example = "5")
          @Nullable Long userId,
      @Schema(
              description = "Anzeigename der Person; null bei gelöschtem Konto.",
              example = "Erika Muster")
          @Nullable String name,
      @Schema(description = "Zeitpunkt der Zustimmung, ISO-8601 in UTC.") Instant at,
      @Schema(
              description = "Weg der Zustimmung: Anmeldung im Browser oder Desktop-App.",
              allowableValues = {"SESSION", "APP"},
              example = "SESSION")
          String access,
      @Schema(
              description =
                  "Ob die Zustimmung jetzt zählt: Die Person ist freigabeberechtigt und war es"
                      + " seit der Zustimmung ohne Unterbrechung.",
              example = "true")
          boolean eligible) {

    static ConsentView of(DauerhafteZustimmung zustimmung) {
      return new ConsentView(
          zustimmung.userId(),
          zustimmung.name(),
          zustimmung.at(),
          zustimmung.weg().name(),
          zustimmung.eligible());
    }
  }

  /** Ein Eintrag des Verlaufs: Beginn und, wenn sie beendet ist, Ende einer Zustimmung. */
  @Schema(description = "Eine Zustimmung des Verlaufs mit Beginn und Ende.")
  record HistoryEntryView(
      @Schema(
              description = "Interne ID der zustimmenden Person; null bei gelöschtem Konto.",
              example = "5")
          @Nullable Long userId,
      @Schema(
              description = "Anzeigename der Person; null bei gelöschtem Konto.",
              example = "Erika Muster")
          @Nullable String name,
      @Schema(description = "Zeitpunkt der Zustimmung, ISO-8601 in UTC.") Instant at,
      @Schema(
              description = "Weg der Zustimmung: Anmeldung im Browser oder Desktop-App.",
              allowableValues = {"SESSION", "APP"},
              example = "SESSION")
          String access,
      @Schema(description = "Das Ende; null, solange die Zustimmung besteht.")
          @Nullable EndView end) {

    static HistoryEntryView of(DauerhafteZustimmung zustimmung) {
      DauerhafteZustimmung.Ende ende = zustimmung.ende();
      return new HistoryEntryView(
          zustimmung.userId(),
          zustimmung.name(),
          zustimmung.at(),
          zustimmung.weg().name(),
          ende == null ? null : EndView.of(ende));
    }
  }

  /** Das Ende einer Zustimmung. */
  @Schema(
      description = "Das Ende einer Zustimmung mit Zeitpunkt, Grund und, beim Widerruf, Person.")
  record EndView(
      @Schema(
              description =
                  "Interne ID der widerrufenden Person; null bei einem Ende ohne Widerruf oder"
                      + " gelöschtem Konto.",
              example = "9")
          @Nullable Long userId,
      @Schema(
              description = "Anzeigename der widerrufenden Person; null wie userId.",
              example = "Max Muster")
          @Nullable String name,
      @Schema(description = "Zeitpunkt des Endes, ISO-8601 in UTC.") Instant at,
      @Schema(
              description = "Weg des Widerrufs; null bei einem Ende ohne Widerruf.",
              allowableValues = {"SESSION", "APP"},
              example = "SESSION")
          @Nullable String access,
      @Schema(
              description =
                  "Grund des Endes: widerrufen, Berechtigung verloren oder Board archiviert.",
              allowableValues = {"revoked", "eligibility-lost", "board-archived"},
              example = "revoked")
          String reason) {

    static EndView of(DauerhafteZustimmung.Ende ende) {
      Bestaetigung.Weg weg = ende.weg();
      return new EndView(
          ende.userId(),
          ende.name(),
          ende.at(),
          weg == null ? null : weg.name(),
          ende.grund().wert());
    }
  }
}
