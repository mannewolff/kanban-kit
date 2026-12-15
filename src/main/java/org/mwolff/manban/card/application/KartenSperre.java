package org.mwolff.manban.card.application;

/**
 * Schmaler Port neben {@link CardRepository} für die Sperre einer einzelnen Karte (Issue #2425).
 * Eigener Port wie {@link CardBestandRepository}, weil {@link CardRepository} an der PMD-Grenze
 * {@code TooManyMethods} steht.
 */
@FunctionalInterface
public interface KartenSperre {

  /**
   * Sperrt eine Karte des Boards bis zum Transaktionsende gegen jeden Weg, der sie freigibt (Issue
   * #2425). Wer den Inhalt nur an einer nicht freigegebenen Karte ändern darf, nimmt die Sperre
   * <em>vor</em> dem ersten Lesen der Karte: Danach genommen, stammte die geprüfte Freigabe aus dem
   * Stand davor.
   *
   * <p>Die Freigabewege brauchen dafür keinen eigenen Aufruf, sie laufen in der Datenbank in
   * dieselbe Sperre:
   *
   * <ul>
   *   <li>Verschieben, Status und Umzug ändern die Kartenzeile;
   *   <li>eine neue Label-Zuordnung sperrt die Kartenzeile über den Fremdschlüssel von {@code
   *       card_label};
   *   <li>das Umbenennen eines Labels ändert die Labelzeile — darum sperrt diese Methode auch die
   *       Labels, die an der Karte hängen.
   * </ul>
   *
   * <p>Eine Karte eines anderen Boards bleibt ungesperrt; dass sie fehlt, meldet erst der Aufrufer.
   */
  void lockAgainstRelease(long cardId, long boardId);
}
