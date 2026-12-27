-- ---------------------------------------------------------------------------
-- Herkunft einer Messung der Codeanalyse (Issue #2475; claude-workflow-kit Plan #4040 Vertrag V1)
--
-- Das Workflow-Kit loest SonarQube Cloud durch eine eigene Codeanalyse ab. Die Meldung einer
-- Messung traegt dafuer zwei freiwillige Felder:
--   analysis        'own' (eigene Analyse) oder 'mixed' (erstes Urteil und veroeffentlichter
--                   Stand stammen aus verschiedenen Analysen; kommt nicht zaehlend)
--   analysis_since  Tag des Wechsels
-- Fehlen beide, stammt die Messung aus SonarQube. Vorhandene Zeilen bleiben darum unveraendert
-- und gelten als SonarQube.
--
-- Rein additiv: Eine aeltere App-Version laeuft gegen dieses Schema unveraendert.
--
-- Rueckweg (Flyway Community kennt kein Undo; von Hand, danach die Zeile von V88 aus
-- flyway_schema_history loeschen):
--   ALTER TABLE code_analysis_measurement DROP CONSTRAINT ck_code_analysis_measurement_mixed_not_counting;
--   ALTER TABLE code_analysis_measurement DROP CONSTRAINT ck_code_analysis_measurement_analysis;
--   ALTER TABLE code_analysis_measurement DROP COLUMN analysis_since;
--   ALTER TABLE code_analysis_measurement DROP COLUMN analysis;
-- ---------------------------------------------------------------------------

ALTER TABLE code_analysis_measurement ADD COLUMN analysis varchar(10);
ALTER TABLE code_analysis_measurement ADD COLUMN analysis_since date;

ALTER TABLE code_analysis_measurement ADD CONSTRAINT ck_code_analysis_measurement_analysis
    CHECK (analysis IS NULL OR analysis IN ('own', 'mixed'));

-- Eine gemischte Messung zaehlt nie: Ihre beiden Zustaende sind nicht vergleichbar.
ALTER TABLE code_analysis_measurement ADD CONSTRAINT ck_code_analysis_measurement_mixed_not_counting
    CHECK (analysis IS DISTINCT FROM 'mixed' OR NOT counts);
