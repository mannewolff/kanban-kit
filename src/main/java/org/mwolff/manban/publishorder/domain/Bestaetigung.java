package org.mwolff.manban.publishorder.domain;

import java.time.Instant;

/**
 * Die Bestätigung eines Veröffentlichungsauftrags, wie Vertrag V3 sie nennt (Issue #2319, Plan
 * #2310 E8, E19; fachlich #2306 Kriterien 8 und 9), mit ihrem Anlass (Issue #2348, Plan #2347 E6).
 *
 * @param userId Kennung der Person, die bestätigt hat
 * @param name Anzeigename der Person
 * @param at Zeitpunkt der Bestätigung
 * @param weg auf welchem Weg bestätigt wurde
 * @param eligible ob die Person im Augenblick des Lesens freigabeberechtigt ist (E8)
 * @param typed ob durch Tippen der Phrase bestätigt wurde statt durch einen Klick
 */
public record Bestaetigung(
    long userId, String name, Instant at, Weg weg, boolean eligible, boolean typed) {

  /** Die beiden Wege einer Bestätigung (Kriterium 8). */
  public enum Weg {
    /** Klick nach Anmeldung im Browser. */
    SESSION,
    /** Über den Zugang der Desktop-App. */
    APP
  }
}
