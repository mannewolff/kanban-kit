package org.mwolff.manban.publishorder.domain;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Die Angaben eines Veröffentlichungsauftrags aus Vertrag V2 (Issue #2319, Plan #2310 E9; fachlich
 * #2306 Kriterium 7). Alle Zeichenketten stehen wörtlich, wie das Kit sie geschickt hat:
 * Gespeichert, zurückgegeben und verglichen wird ohne Umrechnung, damit das Kit beim Abgleich genau
 * seinen Auftrag wiedersieht. Gleich sind zwei Angaben nur, wenn jedes Feld wörtlich gleich ist.
 *
 * @param runId Kennung des Laufs, je Board eindeutig
 * @param commit Auftrags-Commit, der Stand, Lauf und Zusatz deckt
 * @param mergeProduction ob der Zusatz für den Produktionszweig dazugehört
 * @param requestedOn Rechner des Auftrags
 * @param requestedAt Zeit des Auftrags, ISO-8601 mit Zeitzone
 * @param expiresAt Verfallszeitpunkt, ISO-8601 mit Zeitzone
 */
public record Auftragsangaben(
    String runId,
    String commit,
    boolean mergeProduction,
    String requestedOn,
    String requestedAt,
    String expiresAt) {

  /**
   * Der Verfallszeitpunkt als Zeitpunkt, wenn beide Zeiten ISO-8601 mit Zeitzone sind; sonst leer.
   */
  public Optional<Instant> verfall() {
    if (zeitpunkt(requestedAt).isEmpty()) {
      return Optional.empty();
    }
    return zeitpunkt(expiresAt);
  }

  /**
   * Liest einen Zeitpunkt in ISO-8601 mit Zeitzone ({@code Z}, Versatz oder Versatz mit Region);
   * ohne Zeitzone oder in anderer Form leer.
   */
  public static Optional<Instant> zeitpunkt(String text) {
    try {
      return Optional.of(ZonedDateTime.parse(text).toInstant());
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }
}
