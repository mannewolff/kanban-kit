-- ---------------------------------------------------------------------------
-- Bestaetigung eines Veroeffentlichungsauftrags durch Tippen der Phrase
-- (Issue #2348, Plan #2347 E5; Fachliche Quelle #2345)
--
-- publish_order.confirmed_typed haelt, ob die Bestaetigung durch Tippen der Phrase in der
-- Desktop-App entstand statt durch einen Klick. Bestehende Bestaetigungen waren alle ein Klick und
-- bekommen false.
--
-- Bewusst keine Pruefbedingung zusammen mit confirmed_via: Eine aeltere App-Version auf denselben
-- Daten (nach „rollback production“) setzt die Spalte beim Klick nicht zurueck und liefe sonst gegen
-- die Bedingung. Darum gilt der Wert beim Lesen nur zusammen mit confirmed_via = 'APP'.
--
-- Rein additiv: Eine aeltere App-Version laeuft gegen dieses Schema unveraendert.
--
-- Rueckweg (Flyway Community kennt kein Undo; von Hand, danach die Zeile von V85 aus
-- flyway_schema_history loeschen). Verloren geht nur, welche Bestaetigung getippt war:
--   ALTER TABLE publish_order DROP COLUMN confirmed_typed;
-- ---------------------------------------------------------------------------

ALTER TABLE publish_order
    ADD COLUMN confirmed_typed boolean NOT NULL DEFAULT false;
