package org.mwolff.manban.publishorder.application;

import java.time.Instant;
import java.util.List;
import org.mwolff.manban.publishorder.domain.Berechtigbarkeit;
import org.mwolff.manban.publishorder.domain.PublishApprover;

/**
 * Port der Liste der Freigabeberechtigten je Projekt (Issue #2317, Plan #2310 E7, E20). Die
 * Transaktion stellt der Dienst.
 */
public interface PublishApproverStore {

  /** Die Liste des Projekts, in der Reihenfolge, in der die Personen dazukamen. */
  List<PublishApprover> liste(long projectId);

  /**
   * Sperrt die Mitgliedschaftszeile der Person bis zum Ende der Transaktion und sagt, ob sie auf
   * die Liste darf (E20). Die Sperre hält einen gleichzeitigen Rollenwechsel an, bis die Liste
   * geschrieben ist; ein schon laufender Wechsel ist danach sichtbar.
   */
  Berechtigbarkeit sperreMitgliedschaft(long projectId, long userId);

  /** Setzt die Person auf die Liste; steht sie schon darauf, bleibt der Eintrag unverändert. */
  void fuegeHinzu(long projectId, long userId, Instant zeitpunkt);

  /** Nimmt die Person von der Liste; steht sie nicht darauf, geschieht nichts. */
  void entferne(long projectId, long userId);
}
