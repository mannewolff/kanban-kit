package org.mwolff.manban.publishorder.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Port der Veröffentlichungsaufträge (Issue #2319, Plan #2310 E8, E9; Issue #2320, E11, E14; Issue
 * #2321, V4; Issue #2350, Plan #2347 E3). Die Transaktion stellt der Dienst.
 */
public interface PublishOrderStore {

  /**
   * Legt den Auftrag im Zustand {@code open} an. Steht am Board schon ein Eintrag mit derselben
   * Kennung des Laufs, auch aus einem gleichzeitigen Anlegen, bleibt er unverändert, und das
   * Ergebnis ist leer; die Eindeutigkeit hält die Datenbank.
   *
   * @return die Kennung des neuen Eintrags, leer wenn es den Lauf am Board schon gab
   */
  OptionalLong legeAn(
      long projectId,
      long boardId,
      Auftragsangaben angaben,
      Instant verfall,
      AnlegenderZugang anleger,
      Instant zeitpunkt);

  /**
   * Der Eintrag des Laufs am Board, mit der Bestätigung und ihrer Berechtigung im Augenblick des
   * Lesens (E8): Person auf der Liste, echtes Mitglied ohne Rolle Viewer, Konto nicht gesperrt.
   */
  Optional<PublishOrder> finde(long boardId, String runId);

  /** Ob die Liste der Freigabeberechtigten des Projekts jemanden nennt (E8). */
  boolean listeNenntJemanden(long projectId);

  /**
   * Ob die Person im Projekt jetzt freigabeberechtigt ist, nach derselben Bedingung wie {@link
   * Bestaetigung#eligible()}: auf der Liste, echtes Mitglied ohne Rolle Viewer, Konto nicht
   * gesperrt. Eine eigene Anweisung; nach {@link #sperreZumBestaetigen} aufgerufen, sieht sie auch
   * einen Entzug, der während des Wartens festgeschrieben wurde (Plan #2347 E3).
   */
  boolean istFreigabeberechtigt(long projectId, long userId);

  /**
   * Der Eintrag mit dieser Kennung am Board, die Zeile gesperrt bis zum Ende der Transaktion (E11),
   * damit sich Meldung und Klick nicht überschreiben.
   */
  Optional<PublishOrder> sperre(long boardId, long id);

  /** Das Projekt des Eintrags mit dieser Kennung, ohne ihn zu sperren (V4). */
  OptionalLong projekt(long id);

  /**
   * Der Eintrag mit dieser Kennung, die Zeile gesperrt bis zum Ende der Transaktion (E11). Die
   * Bestätigung und ihre Berechtigung sind erst <em>nach</em> der Sperre gelesen: Wer auf einen
   * anderen Klick gewartet hat, sieht dessen Ergebnis und beurteilt es nach dem Stand von jetzt
   * (E8).
   */
  Optional<PublishOrder> sperreZumBestaetigen(long id);

  /**
   * Setzt oder ersetzt die Bestätigung und stellt den Eintrag auf {@code confirmed} (V4).
   *
   * @param typed ob durch Tippen der Phrase bestätigt wurde; auch {@code false} wird geschrieben,
   *     damit von der ersetzten Bestätigung nichts bleibt (Plan #2347 E5)
   */
  void bestaetige(long id, long userId, Instant zeitpunkt, Bestaetigung.Weg weg, boolean typed);

  /**
   * Schreibt Zustand, Grund und Satz einer Meldung (V5).
   *
   * @param bestaetigungLoeschen ob die Bestätigung vom Eintrag genommen wird
   */
  void melde(
      long id,
      Auftragszustand zustand,
      @Nullable Meldegrund grund,
      @Nullable String satz,
      boolean bestaetigungLoeschen);

  /**
   * Die jüngsten Einträge des Boards, jüngster zuerst; {@code kunde} sagt, ob {@code userId} echter
   * Kunde des Projekts ist (E12).
   */
  List<ListenEintrag> juengsteDesBoards(long userId, long boardId, int anzahl);

  /**
   * Die jüngsten Einträge aus allen Projekten, in denen {@code userId} eine Mitgliedschaft hat,
   * jüngster zuerst.
   */
  List<ListenEintrag> juengsteDerPerson(long userId, int anzahl);
}
