package org.mwolff.manban.publishorder.infrastructure.persistence;

/**
 * Wann eine Person freigabeberechtigt ist, als Bedingung für die Abfragen der Aufträge und der
 * dauerhaften Zustimmung (Plan #2310 E8, Plan #2477 E3): Sie steht auf der Liste, ist echtes
 * Mitglied ohne Rolle Viewer, und ihr Konto ist nicht gesperrt. Die Bedingung steht nur hier.
 */
final class Freigabeberechtigung {

  /**
   * Der Anfang der Bedingung. Wer sie verwendet, hängt das Paar aus Projekt und Person und die
   * schließende Klammer an, etwa {@code BERECHTIGT + "(o.project_id, o.confirmed_by))"}.
   */
  static final String BERECHTIGT =
      "EXISTS (SELECT 1 FROM project_publish_approver a"
          + " JOIN project_membership am ON am.project_id = a.project_id"
          + " AND am.user_id = a.user_id"
          + " JOIN app_user au ON au.id = a.user_id"
          + " WHERE am.role <> 'VIEWER' AND au.disabled_at IS NULL"
          + " AND (a.project_id, a.user_id) = ";

  private Freigabeberechtigung() {}
}
