package org.mwolff.manban.publishorder.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Die Meldung des Kits an einen Veröffentlichungsauftrag (Issue #2320, Plan #2310 E11; Vertrag V5;
 * fachlich #2306 Kriterien 10 und 11).
 */
class MeldungTest {

  private static final Auftragsangaben ANGABEN =
      new Auftragsangaben("lauf-1", "3f2c", false, "r", "2026-12-11T10:00:00Z", "2026-12-11T11Z");
  private static final AnlegenderZugang KIT =
      new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner");

  private static PublishOrder auftrag(Auftragszustand zustand, Meldegrund grund, String satz) {
    return new PublishOrder(1L, 2L, 3L, ANGABEN, KIT, zustand, null, grund, satz);
  }

  // --- Meldegrund ------------------------------------------------------------

  @ParameterizedTest
  @CsvSource({
    "confirmation-missing, CONFIRMATION_MISSING",
    "confirmation-mismatch, CONFIRMATION_MISMATCH",
    "confirmer-not-eligible, CONFIRMER_NOT_ELIGIBLE",
    "no-approvers, NO_APPROVERS",
    "shared-login, SHARED_LOGIN",
    "expired, EXPIRED"
  })
  void jederGrundAusV5HatSeinenWert(String wert, Meldegrund grund) {
    assertThat(grund.wert()).isEqualTo(wert);
    assertThat(Meldegrund.ausWert(wert)).isEqualTo(grund);
  }

  @Test
  void einUnbekannterGrundIstKeiner() {
    assertThatThrownBy(() -> Meldegrund.ausWert("CONFIRMATION_MISSING"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // --- Auftragszustand -------------------------------------------------------

  @ParameterizedTest
  @CsvSource({
    "OPEN, false",
    "CONFIRMED, false",
    "STARTED, true",
    "REJECTED, true",
    "EXPIRED, true"
  })
  void gestartetAbgelehntUndVerfallenSindEndgueltig(Auftragszustand zustand, boolean endgueltig) {
    assertThat(zustand.endgueltig()).isEqualTo(endgueltig);
  }

  // --- Meldung ---------------------------------------------------------------

  @Test
  void bestaetigtMeldetNurDasBoard() {
    assertThatThrownBy(() -> new Meldung(Auftragszustand.CONFIRMED, null, "x"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Auftragszustand.class,
      names = {"OPEN", "CONFIRMED"})
  void offenMitGrundSetztOffenUndNimmtDieBestaetigung(Auftragszustand vorher) {
    Meldung meldung = new Meldung(Auftragszustand.OPEN, Meldegrund.CONFIRMATION_MISMATCH, "neu");

    assertThat(meldung.zustandNach(vorher)).isEqualTo(Auftragszustand.OPEN);
    assertThat(meldung.nimmtBestaetigung()).isTrue();
  }

  @ParameterizedTest
  @EnumSource(
      value = Auftragszustand.class,
      names = {"OPEN", "CONFIRMED"})
  void offenOhneGrundLaesstZustandUndBestaetigung(Auftragszustand vorher) {
    Meldung meldung = new Meldung(Auftragszustand.OPEN, null, "wartet");

    assertThat(meldung.zustandNach(vorher)).isEqualTo(vorher);
    assertThat(meldung.nimmtBestaetigung()).isFalse();
  }

  @ParameterizedTest
  @EnumSource(
      value = Auftragszustand.class,
      names = {"STARTED", "REJECTED", "EXPIRED"})
  void eineEndmeldungSetztIhrenZustandUndBehaeltDieBestaetigung(Auftragszustand zustand) {
    Meldung meldung = new Meldung(zustand, Meldegrund.EXPIRED, "Ende");

    assertThat(meldung.zustandNach(Auftragszustand.CONFIRMED)).isEqualTo(zustand);
    assertThat(meldung.zustandNach(Auftragszustand.OPEN)).isEqualTo(zustand);
    assertThat(meldung.nimmtBestaetigung()).isFalse();
  }

  @Test
  void eineWortgleicheEndmeldungWiederholtDenStand() {
    PublishOrder beendet =
        auftrag(Auftragszustand.EXPIRED, Meldegrund.EXPIRED, "Der Auftrag ist verfallen.");

    assertThat(
            new Meldung(Auftragszustand.EXPIRED, Meldegrund.EXPIRED, "Der Auftrag ist verfallen.")
                .wiederholt(beendet))
        .isTrue();
  }

  @Test
  void eineAbweichendeMeldungWiederholtNicht() {
    PublishOrder beendet = auftrag(Auftragszustand.STARTED, null, "gestartet");

    assertThat(new Meldung(Auftragszustand.REJECTED, null, "gestartet").wiederholt(beendet))
        .isFalse();
    assertThat(
            new Meldung(Auftragszustand.STARTED, Meldegrund.SHARED_LOGIN, "gestartet")
                .wiederholt(beendet))
        .isFalse();
    assertThat(new Meldung(Auftragszustand.STARTED, null, "anders").wiederholt(beendet)).isFalse();
    assertThat(new Meldung(Auftragszustand.STARTED, null, null).wiederholt(beendet)).isFalse();
    assertThat(new Meldung(Auftragszustand.STARTED, null, "gestartet").wiederholt(beendet))
        .isTrue();
  }
}
