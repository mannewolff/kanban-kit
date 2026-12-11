package org.mwolff.manban.publishorder.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Die Angaben aus V2 und ihre Zeitpunkte (Issue #2319, Plan #2310 E9). */
class AuftragsangabenTest {

  private static Auftragsangaben angaben(String requestedAt, String expiresAt) {
    return new Auftragsangaben("lauf", "3f2c", false, "rechner", requestedAt, expiresAt);
  }

  @Test
  void einZeitpunktMitZoneWirdGelesen() {
    assertThat(Auftragsangaben.zeitpunkt("2026-12-11T21:30:00+01:00"))
        .contains(Instant.parse("2026-12-11T20:30:00Z"));
    assertThat(Auftragsangaben.zeitpunkt("2026-12-11T20:30:00.500Z"))
        .contains(Instant.parse("2026-12-11T20:30:00.500Z"));
    assertThat(Auftragsangaben.zeitpunkt("2026-12-11T21:30:00+01:00[Europe/Berlin]"))
        .contains(Instant.parse("2026-12-11T20:30:00Z"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-12-11T20:30:00", "2026-12-11", "morgen", ""})
  void einZeitpunktOhneZoneIstUngueltig(String text) {
    assertThat(Auftragsangaben.zeitpunkt(text)).isEmpty();
  }

  @Test
  void verfallUndAuftragszeitSindGueltigWennBeideEineZoneTragen() {
    assertThat(angaben("2026-12-11T10:00:00Z", "2026-12-11T11:00:00Z").verfall())
        .contains(Instant.parse("2026-12-11T11:00:00Z"));
    assertThat(angaben("2026-12-11T10:00:00", "2026-12-11T11:00:00Z").verfall()).isEmpty();
    assertThat(angaben("2026-12-11T10:00:00Z", "2026-12-11T11:00:00").verfall()).isEmpty();
  }

  @Test
  void angabenWerdenWoertlichVerglichen() {
    Auftragsangaben a = angaben("2026-12-11T10:00:00Z", "2026-12-11T11:00:00Z");

    assertThat(a).isEqualTo(angaben("2026-12-11T10:00:00Z", "2026-12-11T11:00:00Z"));
    assertThat(a).isNotEqualTo(angaben("2026-12-11T10:00:00.000Z", "2026-12-11T11:00:00Z"));
  }

  @Test
  void derZustandNenntSeinenWertAusV3() {
    assertThat(Auftragszustand.OPEN.wert()).isEqualTo("open");
    assertThat(Auftragszustand.ausWert("confirmed")).isEqualTo(Auftragszustand.CONFIRMED);
    assertThat(Auftragszustand.ausWert("started")).isEqualTo(Auftragszustand.STARTED);
    assertThat(Auftragszustand.ausWert("rejected")).isEqualTo(Auftragszustand.REJECTED);
    assertThat(Auftragszustand.ausWert("expired")).isEqualTo(Auftragszustand.EXPIRED);
    assertThatThrownBy(() -> Auftragszustand.ausWert("paused"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
