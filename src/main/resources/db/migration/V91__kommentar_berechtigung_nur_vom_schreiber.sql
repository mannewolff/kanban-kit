-- ---------------------------------------------------------------------------
-- Neuer Kommentartext ohne Angabe der Berechtigung gilt als nicht berechtigt (Issue #2489)
--
-- V90 legt comment.verfasser_berechtigt an. Eine aeltere App-Version kennt die Spalte nicht: Sie
-- aendert den Text, auch ueber einen Zugang, und ein gespeichertes true bliebe stehen. Der fremde
-- Text gaelte dann als Antwort einer Person, die entscheiden darf.
--
-- Darum zaehlt true nach einer Textaenderung nur, wenn dieselbe Anweisung die Spalte selbst setzt.
-- Sonst wird sie false. Zwei Trigger, weil nur "UPDATE OF <Spalte>" erkennt, ob die Anweisung die
-- Spalte nennt, OLD und NEW sehen bei true -> true gleich aus:
--   1. trg_comment_berechtigung_1_genannt merkt sich je Zeile, dass die Spalte genannt ist.
--   2. trg_comment_berechtigung_2_pruefen verbraucht den Merker und setzt sonst false.
-- PostgreSQL feuert BEFORE-Trigger in der Reihenfolge ihrer Namen; die Ziffern halten sie fest. Der
-- Merker gilt nur in der laufenden Transaktion und wird je Zeile geleert, er deckt also keine
-- spaetere Aenderung.
--
-- Unveraendert bleibt der Wert, wenn der Text gleich bleibt (Hand-Marke, geleerter Autor nach dem
-- Loeschen eines Kontos). Die heutige App nennt die Spalte bei jeder Aenderung (CommentEntity ohne
-- @DynamicUpdate und ohne updatable = false); das muss so bleiben, sonst verliert ein berechtigter
-- Text seine Kennzeichnung.
--
-- Kein Backfill: Ob ein vorhandenes true schon von einer aelteren Version ueberschrieben wurde, ist
-- der Zeile nicht anzusehen.
--
-- Rueckweg (Flyway Community kennt kein Undo; von Hand, danach die Zeile von V91 aus
-- flyway_schema_history loeschen):
--   DROP TRIGGER trg_comment_berechtigung_2_pruefen ON comment;
--   DROP TRIGGER trg_comment_berechtigung_1_genannt ON comment;
--   DROP FUNCTION comment_berechtigung_pruefen();
--   DROP FUNCTION comment_berechtigung_genannt();
-- ---------------------------------------------------------------------------
CREATE FUNCTION comment_berechtigung_genannt() RETURNS trigger AS $$
BEGIN
    PERFORM set_config('manban.comment_berechtigung_genannt', 'ja', true);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION comment_berechtigung_pruefen() RETURNS trigger AS $$
BEGIN
    IF NEW.body IS DISTINCT FROM OLD.body
        AND current_setting('manban.comment_berechtigung_genannt', true) IS DISTINCT FROM 'ja' THEN
        NEW.verfasser_berechtigt := false;
    END IF;
    PERFORM set_config('manban.comment_berechtigung_genannt', '', true);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_comment_berechtigung_1_genannt
    BEFORE UPDATE OF verfasser_berechtigt ON comment
    FOR EACH ROW EXECUTE FUNCTION comment_berechtigung_genannt();

CREATE TRIGGER trg_comment_berechtigung_2_pruefen
    BEFORE UPDATE ON comment
    FOR EACH ROW EXECUTE FUNCTION comment_berechtigung_pruefen();
