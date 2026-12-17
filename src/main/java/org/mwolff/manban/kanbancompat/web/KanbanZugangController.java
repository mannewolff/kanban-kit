package org.mwolff.manban.kanbancompat.web;

import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_BESCHREIBUNG;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.TAG_NAME;
import static org.mwolff.manban.kanbancompat.web.KanbanAuthentifizierung.principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.web.api.ApiVertrag;
import org.mwolff.manban.common.web.api.Stabilitaet;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Auskunft eines Zugangs über seine eigene Art (Issue #2313, Plan #2310, Vertrag V1). Daran erkennt
 * das Kit, ob es unter einer eigenen Anmeldung schreibt oder unter der einer Person.
 */
@Tag(name = TAG_NAME, description = TAG_BESCHREIBUNG)
@RestController
@RequestMapping("/api/kanban")
class KanbanZugangController {

  /** Art eines Zugangs, wie V1 sie nennt. */
  enum Zugangsart {
    /** Zugang des Kits; er gehört keinem Menschen. */
    KIT,
    /** Gewöhnlicher Zugang einer Person, an ein Board gebunden oder ungebunden. */
    STANDARD,
    /** Zugang der Desktop-App. */
    APP
  }

  /** Antwort von V1. */
  @Schema(description = "Die Art des aufrufenden Zugangs.")
  record ZugangAuskunft(
      @Schema(
              description =
                  "KIT für einen Zugang des Kits, STANDARD für einen gewöhnlichen Zugang (gebunden"
                      + " oder ungebunden), APP für den Zugang der Desktop-App.",
              example = "KIT")
          Zugangsart kind) {}

  @Operation(
      summary = "Art des eigenen Zugangs erfragen",
      description =
          "Nennt die Art des Zugangs, mit dem aufgerufen wird: KIT, STANDARD oder APP. Rein"
              + " lesend. Gilt für jeden Zugang, auch für einen ohne Bindung an ein Board; mit"
              + " einer Anmeldung im Browser ist der Aufruf wie jeder unter /api/kanban/**"
              + " gesperrt.")
  @ApiResponse(responseCode = "200", description = "Die Art des Zugangs.")
  @ApiVertrag(stabilitaet = Stabilitaet.VERLAESSLICH)
  @GetMapping("/access")
  ZugangAuskunft access(@Nullable Authentication authentication) {
    return new ZugangAuskunft(art(principal(authentication)));
  }

  /**
   * Die Art des Zugangs nach V1; dieselbe Auskunft trägt {@code GET /api/kanban/dialog-items} als
   * {@code access} (Issue #2460).
   */
  static Zugangsart art(KanbanPrincipal zugang) {
    if (zugang.kitZugang()) {
      return Zugangsart.KIT;
    }
    return zugang.appZugang() ? Zugangsart.APP : Zugangsart.STANDARD;
  }
}
