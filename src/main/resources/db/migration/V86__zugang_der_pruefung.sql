-- ---------------------------------------------------------------------------
-- Zugang der vollen Pruefung im Build-Dienst
-- (Issue #2364, Plan #2363 E8; Fachliche Quelle #2344)
--
-- kanban_access_token kennt die Art PRUEFUNG; ein Zugang dieser Art ist immer an ein Board
-- gebunden. Was er darf, begrenzt die Filterkette (PruefZugangFilter), nicht das Schema.
-- Bestehende Zugaenge behalten ihre Art; die Migration aendert keine Zeile.
--
-- Rein additiv: Eine aeltere App-Version laeuft gegen dieses Schema unveraendert, solange keine
-- Zeile mit art = 'PRUEFUNG' besteht.
--
-- Rueckweg (Flyway Community kennt kein Undo; von Hand, in dieser Reihenfolge, danach die Zeile
-- von V86 aus flyway_schema_history loeschen). Er scheitert, solange ein Zugang der Art PRUEFUNG
-- besteht; solche Zugaenge sind vorher zu loeschen:
--   ALTER TABLE kanban_access_token DROP CONSTRAINT ck_kanban_access_token_pruefung_board;
--   ALTER TABLE kanban_access_token DROP CONSTRAINT ck_kanban_access_token_art;
--   ALTER TABLE kanban_access_token
--       ADD CONSTRAINT ck_kanban_access_token_art CHECK (art IN ('STANDARD', 'APP', 'KIT'));
-- ---------------------------------------------------------------------------

ALTER TABLE kanban_access_token
    DROP CONSTRAINT ck_kanban_access_token_art;

ALTER TABLE kanban_access_token
    ADD CONSTRAINT ck_kanban_access_token_art
        CHECK (art IN ('STANDARD', 'APP', 'KIT', 'PRUEFUNG')),
    ADD CONSTRAINT ck_kanban_access_token_pruefung_board
        CHECK (art <> 'PRUEFUNG' OR board_id IS NOT NULL);
