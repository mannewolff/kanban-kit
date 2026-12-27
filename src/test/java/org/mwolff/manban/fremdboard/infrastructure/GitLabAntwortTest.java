package org.mwolff.manban.fremdboard.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Die Lesestelle einer Notiz schützt sich selbst gegen interne Notizen (Issue #2249): {@link
 * GitLabQuelle} sortiert sie zwar vorher aus, doch {@link GitLabAntwort#notiz} darf sich darauf
 * nicht verlassen — sonst sähe jedes Mitglied eine interne Notiz als gewöhnlichen Kommentar, sobald
 * ein zweiter Aufrufer die Vorprüfung vergisst.
 */
class GitLabAntwortTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  @ParameterizedTest
  @ValueSource(strings = {"\"internal\":true", "\"confidential\":true"})
  void notiz_intern_istLeerAuchOhneVorpruefung(String kennzeichen) throws Exception {
    // Given: keine Systemnotiz, aber intern gekennzeichnet.
    JsonNode eintrag = notiz("\"system\":false," + kennzeichen);

    // When / Then
    assertThat(GitLabAntwort.notiz(eintrag, 7)).isEmpty();
  }

  @Test
  void notiz_systemnotiz_istLeer() throws Exception {
    // Given
    JsonNode eintrag = notiz("\"system\":true");

    // When / Then
    assertThat(GitLabAntwort.notiz(eintrag, 7)).isEmpty();
  }

  @Test
  void notiz_oeffentlich_wirdGelesen() throws Exception {
    // Given
    JsonNode eintrag = notiz("\"system\":false,\"internal\":false");

    // When / Then
    assertThat(GitLabAntwort.notiz(eintrag, 7))
        .hasValueSatisfying(
            notiz -> {
              assertThat(notiz.kennung()).isEqualTo("801");
              assertThat(notiz.text()).isEqualTo("Hallo");
            });
  }

  /** Eine unerwartete Form ergibt keinen Eintrag, keinen Fehler (Issue #2499). */
  @ParameterizedTest
  @ValueSource(strings = {"{}", "[]", "null", "5"})
  void ereignis_mitUnerwarteterForm_istLeer(String wert) throws Exception {
    // Given
    JsonNode eintrag =
        JSON.readTree(
            "{\"id\":1,\"state\":%s,\"action\":%s,\"label\":{\"name\":\"x\"}}"
                .formatted(wert, wert));

    // When / Then
    assertThat(GitLabAntwort.statusEreignis(eintrag, 7)).isEmpty();
    assertThat(GitLabAntwort.labelEreignis(eintrag, 7)).isEmpty();
  }

  /** Eine Kennung außerhalb des Zahlenbereichs ist nicht lesbar, statt still umzulaufen (#2499). */
  @Test
  void zahl_ausserhalbVonLong_istNichtLesbar() {
    // Given
    JsonNode eintrag = JSON.readTree("{\"id\":99999999999999999999}");

    // When / Then
    assertThatThrownBy(() -> GitLabAntwort.zahl(eintrag, "id"))
        .isInstanceOf(GitLabAbrufException.class)
        .hasMessage(GitLabAbruf.NICHT_LESBAR);
  }

  private static JsonNode notiz(String kennzeichen) throws Exception {
    return JSON.readTree(
        "{\"id\":801,\"body\":\"Hallo\",\"author\":{\"username\":\"anna\"},"
            + kennzeichen
            + ",\"created_at\":\"2026-11-02T10:00:00Z\",\"updated_at\":\"2026-11-02T10:00:00Z\"}");
  }
}
