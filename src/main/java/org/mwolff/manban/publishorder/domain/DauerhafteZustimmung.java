package org.mwolff.manban.publishorder.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Eine Zeile der dauerhaften Zustimmung zum Veröffentlichen einer Tafel (Issue #2480, Plan #2477
 * E1, E3, E9, E14; fachlich #2476 Kriterien 5, 6, 8 und 9): Beginn mit Person, Zeit und Weg, dazu
 * das Ende, wenn sie beendet ist.
 *
 * @param id Kennung der Zeile
 * @param userId Kennung der zustimmenden Person; {@code null}, wenn ihr Konto gelöscht ist (E14)
 * @param name Anzeigename der zustimmenden Person; {@code null} wie {@code userId}
 * @param at Zeitpunkt der Zustimmung
 * @param weg auf welchem Weg zugestimmt wurde
 * @param eligible ob die Zustimmung jetzt zählt: Die Zeile ist offen, und die Person ist im
 *     Augenblick des Lesens freigabeberechtigt (E3)
 * @param ende das Ende, {@code null} solange die Zustimmung offen ist
 */
public record DauerhafteZustimmung(
    long id,
    @Nullable Long userId,
    @Nullable String name,
    Instant at,
    Bestaetigung.Weg weg,
    boolean eligible,
    @Nullable Ende ende) {

  /**
   * Ob die Zeile als Stand der Tafel gilt, wenn sie die jüngste ist (E9): Eine widerrufene
   * Zustimmung gilt nicht mehr, ebenso keine, deren Konto gelöscht ist. Eine, die durch Verlust der
   * Berechtigung oder durch das Archivieren endete, steht weiter, zählt aber nicht.
   */
  public boolean giltAlsStand() {
    return userId != null && (ende == null || ende.grund() != Endgrund.REVOKED);
  }

  /**
   * Das Ende einer Zustimmung (E1).
   *
   * @param at Zeitpunkt des Endes
   * @param userId Kennung der widerrufenden Person; {@code null} bei einem Ende ohne Person oder
   *     wenn ihr Konto gelöscht ist
   * @param name Anzeigename der widerrufenden Person; {@code null} wie {@code userId}
   * @param weg auf welchem Weg widerrufen wurde; {@code null} bei einem Ende ohne Widerruf
   * @param grund warum die Zustimmung endete
   */
  public record Ende(
      Instant at,
      @Nullable Long userId,
      @Nullable String name,
      Bestaetigung.@Nullable Weg weg,
      Endgrund grund) {}

  /** Warum eine Zustimmung endete, mit den Werten der Spalte {@code end_reason} (E1, E16). */
  public enum Endgrund {
    /** Widerrufen von einer Person. */
    REVOKED("revoked"),
    /** Die zustimmende Person ist nicht mehr freigabeberechtigt. */
    ELIGIBILITY_LOST("eligibility-lost"),
    /** Die Tafel wurde archiviert. */
    BOARD_ARCHIVED("board-archived");

    private final String spaltenwert;

    Endgrund(String spaltenwert) {
      this.spaltenwert = spaltenwert;
    }

    /** Der Wert der Spalte {@code end_reason}. */
    public String wert() {
      return spaltenwert;
    }

    /**
     * Der Grund zum Wert der Spalte.
     *
     * @throws IllegalArgumentException wenn der Wert keinen Grund nennt
     */
    public static Endgrund ausWert(String wert) {
      for (Endgrund grund : values()) {
        if (grund.spaltenwert.equals(wert)) {
          return grund;
        }
      }
      throw new IllegalArgumentException("Unbekannter Grund: " + wert);
    }
  }
}
