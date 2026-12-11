package org.mwolff.manban.publishorder.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.mwolff.manban.publishorder.domain.PublishApprover;

/** Eine Person auf der Liste der Freigabeberechtigten (Issue #2317). */
@Schema(description = "Eine Person auf der Liste der Freigabeberechtigten eines Projekts.")
record PublishApproverView(
    @Schema(description = "Interne ID der Person.", example = "5") long userId,
    @Schema(description = "Anzeigename der Person.", example = "Erika Muster") String displayName,
    @Schema(
            description = "Zeitpunkt, zu dem die Person auf die Liste kam.",
            example = "2026-12-11T10:00:00Z")
        Instant addedAt) {

  static PublishApproverView of(PublishApprover eintrag) {
    return new PublishApproverView(eintrag.userId(), eintrag.displayName(), eintrag.addedAt());
  }
}
