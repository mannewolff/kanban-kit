-- ---------------------------------------------------------------------------
-- Bestehende Karten [Intake] verlieren ihren Arbeitspaketstatus (Issue #2428, Nachzug zu #2387)
--
-- Seit Issue #2387 ist [Intake] eine Dokumentart und traegt keinen Status. Karten, die vorher
-- gespeichert wurden, trugen ihn weiter: Die Kanban-API waehlte wegen des Status den Weg ueber
-- setStatus, und der lehnt ein Dokument ab.
--
-- Die Umstellung hat dieselben Folgen wie ein Artwechsel durch Umbenennen
-- (KartenGrundlage.folgeArtwechsel, FlussErfassung):
--   * der offene Zustandsaufenthalt endet mit EXIT; schon beendete bleiben,
--   * status wird NULL, auch im Archiv und im Papierkorb,
--   * ueber Done entscheidet die Spalte (Name enthaelt "done"): Dort bleibt ein vorhandener
--     moved_to_done_at stehen, sonst gilt jetzt; in jeder anderen Spalte entfaellt er.
-- Der Praefixvergleich ist derselbe wie in V46. Ein zweiter Lauf aendert nichts.
--
-- Schema unveraendert: Eine aeltere App-Version laeuft dagegen; status ist dort schon nullbar.
--
-- Rueckweg (Flyway Community kennt kein Undo; von Hand, danach die Zeile von V87 aus
-- flyway_schema_history loeschen): status nach der Regel von V46 aus der Spalte setzen. Den
-- frueheren Zustand haelt card_flow_stay fest: die Zeile mit ended_by = 'EXIT' und left_at zum
-- Zeitpunkt dieser Migration; bei DONE nennt entered_at den frueheren Done-Eintritt.
-- ---------------------------------------------------------------------------

UPDATE card_flow_stay s
SET left_at  = now(),
    ended_by = 'EXIT'
FROM card c
WHERE c.id = s.card_id
  AND s.left_at IS NULL
  AND c.type = 'CARD'
  AND c.status IS NOT NULL
  AND c.title ~* '^\s*\[intake\]';

UPDATE card c
SET status           = NULL,
    moved_to_done_at = CASE WHEN lower(bc.name) LIKE '%done%'
                            THEN COALESCE(c.moved_to_done_at, now())
                       END
FROM board_column bc
WHERE bc.id = c.column_id
  AND c.type = 'CARD'
  AND c.status IS NOT NULL
  AND c.title ~* '^\s*\[intake\]';
