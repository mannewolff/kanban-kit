package org.mwolff.manban.publishorder.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;

/**
 * Port der dauerhaften Zustimmung (Issue #2480, Plan #2477 E1, E3 bis E5, E9) — Tabelle {@code
 * publish_standing_consent} aus {@code V89}. Ob eine Zustimmung zählt, rechnet jede lesende Abfrage
 * beim Lesen, nach derselben Bedingung wie bei den Aufträgen (E3). Die Transaktion stellt der
 * Dienst.
 */
public interface StandingConsentStore {

  /**
   * Projekt und Archivstand einer Tafel.
   *
   * @param projectId das Projekt der Tafel
   * @param archiviert ob die Tafel archiviert ist
   */
  record Tafel(long projectId, boolean archiviert) {}

  /**
   * Was das Zustimmen unter den Sperren aus {@link #sperreZumZustimmen} sieht (E4).
   *
   * @param archiviert ob die Tafel archiviert ist
   * @param berechtigt ob die Person jetzt freigabeberechtigt ist
   */
  record Zustimmbarkeit(boolean archiviert, boolean berechtigt) {}

  /** Die Tafel, auch eine archivierte, ohne sie zu sperren; leer, wenn es sie nicht gibt. */
  Optional<Tafel> tafel(long boardId);

  /** Jede Zustimmung der Tafel, offene und beendete, jüngste zuerst (E1). */
  List<DauerhafteZustimmung> verlauf(long boardId);

  /** Ob die Liste der Freigabeberechtigten des Projekts jemanden nennt. */
  boolean listeNenntJemanden(long projectId);

  /**
   * Ob die Person im Projekt jetzt freigabeberechtigt ist: auf der Liste, echtes Mitglied ohne
   * Rolle Viewer, Konto nicht gesperrt (E3).
   */
  boolean istFreigabeberechtigt(long projectId, long userId);

  /** Ob die Person auf der Liste der Freigabeberechtigten des Projekts steht (E6). */
  boolean stehtAufDerListe(long projectId, long userId);

  /**
   * Sperrt der Reihe nach die Zeile der Tafel, des Kontos und des Listeneintrags mit {@code FOR
   * SHARE} und prüft danach in einer zweiten Anweisung Archivstand und Berechtigung (E4). Ein
   * Entzug, der während des Wartens festgeschrieben wurde, wirkt so; einer, der danach kommt,
   * wartet auf das Ende der Transaktion, und sein Trigger beendet die neue Zustimmung. Eine Tafel,
   * die es inzwischen nicht mehr gibt, gilt als archiviert.
   */
  Zustimmbarkeit sperreZumZustimmen(long projectId, long boardId, long userId);

  /**
   * Die offene Zustimmung der Tafel, ihre Zeile gesperrt bis zum Ende der Transaktion (E5). Ob sie
   * zählt, ist erst nach der Sperre gelesen.
   */
  Optional<DauerhafteZustimmung> sperreOffene(long boardId);

  /** Die offene Zustimmung der Tafel, ohne Sperre, aus einer eigenen Anweisung (E5). */
  Optional<DauerhafteZustimmung> offene(long boardId);

  /**
   * Fügt eine offene Zustimmung ein. Steht an der Tafel schon eine offene, auch aus einem
   * gleichzeitigen Zustimmen, bleibt sie, und nichts wird eingefügt; das hält der Teilindex (E5).
   * Welche Zeile danach offen ist, sagt {@link #offene}.
   */
  void fuegeEin(long projectId, long boardId, long userId, Instant zeitpunkt, Bestaetigung.Weg weg);

  /**
   * Beendet die Zustimmung, frühestens zu ihrem Beginn.
   *
   * @param userId die widerrufende Person, {@code null} bei einem Ende ohne Person
   * @param weg der Weg des Widerrufs, {@code null} bei einem Ende ohne Person
   */
  void beende(
      long id,
      Instant zeitpunkt,
      @Nullable Long userId,
      Bestaetigung.@Nullable Weg weg,
      DauerhafteZustimmung.Endgrund grund);
}
