package org.mwolff.manban.project.application;

/**
 * Anwendungs-Event: ein Mitglied hat im Projekt jetzt die Rolle Viewer, gleich welche Rolle es
 * vorher hatte (Issue #2318, Plan #2310 E7). Wird in der Transaktion des Rollenwechsels publiziert
 * — von {@code changeRole} und von der erneuten Einladung einer bestehenden Mitgliedschaft —, damit
 * andere Module reagieren können, ohne dass {@code project} sie kennen muss.
 *
 * <p>Bewusst getrennt von {@link MitgliedRolleVerlorenEvent}: Jenes bleibt bei Mitglied → Viewer
 * aus und kommt bei Admin → Mitglied.
 *
 * @param projectId das betroffene Projekt
 * @param userId das Mitglied, das Viewer geworden ist
 */
public record MitgliedWirdViewerEvent(long projectId, long userId) {}
