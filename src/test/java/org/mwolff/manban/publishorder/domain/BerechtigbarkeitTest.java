package org.mwolff.manban.publishorder.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Wer auf die Liste der Freigabeberechtigten darf (Issue #2317, Plan #2310 E20). */
class BerechtigbarkeitTest {

  @Test
  void ohneMitgliedschaftKeinMitglied() {
    assertThat(Berechtigbarkeit.ausRolle(null)).isEqualTo(Berechtigbarkeit.KEIN_MITGLIED);
  }

  @Test
  void dieRolleViewerIstNichtBerechtigbar() {
    assertThat(Berechtigbarkeit.ausRolle("VIEWER")).isEqualTo(Berechtigbarkeit.VIEWER);
  }

  @ParameterizedTest
  @ValueSource(strings = {"OWNER", "ADMIN", "MEMBER", "CUSTOMER"})
  void jedeAndereRolleIstBerechtigbar(String rolle) {
    assertThat(Berechtigbarkeit.ausRolle(rolle)).isEqualTo(Berechtigbarkeit.BERECHTIGBAR);
  }
}
