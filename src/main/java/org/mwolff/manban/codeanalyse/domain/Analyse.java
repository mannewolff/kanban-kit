package org.mwolff.manban.codeanalyse.domain;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Aus welcher Codeanalyse eine Messung stammt (Issue #2475; claude-workflow-kit Plan #4040 Vertrag
 * V1). Das Kit meldet {@code "own"} oder {@code "mixed"}; ohne Angabe stammt die Messung aus
 * SonarQube, so auch jede Messung, die vor dem Wechsel gespeichert wurde.
 */
public enum Analyse {

  /** SonarQube Cloud; die Meldung trägt kein Feld {@code analysis}. */
  SONARQUBE(null),

  /** Die eigene Codeanalyse des Kits. */
  EIGENE("own"),

  /**
   * Erstes Urteil und veröffentlichter Stand stammen aus verschiedenen Analysen; eine solche
   * Messung zählt nie.
   */
  GEMISCHT("mixed");

  private final @Nullable String wert;

  Analyse(@Nullable String kennung) {
    this.wert = kennung;
  }

  /** Die Kennung aus der Meldung und der Spalte {@code analysis}; {@code null} bei SonarQube. */
  public @Nullable String kennung() {
    return wert;
  }

  /**
   * Die Analyse zu einer Kennung; ohne Kennung SonarQube, eine unbekannte Kennung ist leer.
   *
   * @param kennung die gemeldete oder gespeicherte Kennung
   */
  public static Optional<Analyse> ausKennung(@Nullable String kennung) {
    if (kennung == null) {
      return Optional.of(SONARQUBE);
    }
    return Arrays.stream(values()).filter(a -> kennung.equals(a.wert)).findFirst();
  }
}
