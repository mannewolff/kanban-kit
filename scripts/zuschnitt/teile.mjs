/**
 * teile.mjs — die Teile, die der Zuschnitt aus einer Kopie entfernt (Issue #2529, Plan #2527, E3).
 *
 * Je Teil:
 * - `kennung`      fester Name für Kommandos und Marker
 * - `name`, `beschreibung`   was Manfred in Auswahl und Übersicht liest
 * - `abwaehlbar`   `true`: bleibt oder fällt nach Wahl; `false`: fällt in jeder Kopie weg
 * - `pfade`        was ganz wegfällt (Form unten)
 * - `ersatz`       Dateien, die an seine Stelle treten (darf fehlen)
 * - `regeln`       Einträge und Zeilen, die aus gemeinsamen Dateien wegfallen (darf fehlen)
 *
 * Alle Pfade gelten von der Projektwurzel aus, mit `/` getrennt und nach Groß- und Kleinschreibung
 * genau. Was in einer gemeinsamen Datei zu einem Teil gehört, tragen sonst Marker in der Datei
 * selbst; ihre Form steht in `schnitt.mjs`. Jede Angabe muss etwas treffen, sonst hält der Schnitt an.
 *
 * `pfade`, je Eintrag:
 * - `'docs/seite.md'`        eine Datei
 * - `'perf/'`                ein Ordner mit allem darin, erkennbar am `/` am Ende
 * - `'docs/entwurf-*.html'`  ein Muster; `*` steht für beliebige Zeichen außer `/`
 * - `{ pfad: 'scripts/', ausser: ['scripts/bleibt.mjs', 'scripts/daten/'] }`   alles bis auf die
 *   Ausnahmen, die dieselben Formen haben
 *
 * `ersatz`, je Eintrag `{ von, nach }`: `von` liegt unter `scripts/zuschnitt/ersatz/`, `nach` ist der
 * Zielpfad. Er darf anders heißen als das Vorbild; gibt es ihn schon, wird er überschrieben.
 *
 * `regeln`, je Eintrag mit `art` und `datei`:
 * - `{ art: 'json', datei, stelle: ['scripts', 'lint'] }`   entfernt den Schlüssel am Ende von `stelle`
 * - `{ art: 'json', datei, stelle: ['include'], eintrag: 'x.ts' }`   entfernt aus der Liste an `stelle`
 *   jeden Eintrag mit diesem Wert
 * - `{ art: 'json', datei, stelle: ['bausteine'], feld: 'name', eintrag: 'Anwendung' }`   entfernt aus
 *   der Liste jeden Eintrag, dessen Feld `feld` diesen Wert hat
 *   `eintrag` ist ein genauer Wert oder ein regulärer Ausdruck für Texte. Mit `durch: <Wert>` ersetzt
 *   jede der drei Formen, statt zu entfernen.
 * - `{ art: 'zeilen', datei, muster: /…/ }`    entfernt jede Zeile, auf die das Muster passt; für
 *   Dateien, in denen Marker stören, etwa Markdown-Tabellen
 * - `{ art: 'verlauf', datei, muster: /…/ }`   wie `zeilen`, entfernt danach Abschnitte ohne
 *   verbleibende Zeile; als einzige Regel darf sie ohne Treffer bleiben
 */
export const TEILE = [
  {
    kennung: 'gitlab',
    name: 'GitLab-Anbindung',
    beschreibung: 'Boards, deren Karten in einem GitLab-Projekt liegen, samt Einstellungen und Hinweisen.',
    abwaehlbar: true,
    pfade: [],
  },
  {
    kennung: 'unterlagen',
    name: 'Arbeitsunterlagen',
    beschreibung: 'Regeln, Einstellungen, Prüfberichte und Präsentationen aus der Entwicklung von kanban-kit.',
    abwaehlbar: false,
    pfade: [],
  },
  {
    kennung: 'werkzeug',
    name: 'Zuschneide-Werkzeug',
    beschreibung: 'Dieses Werkzeug, seine Auswahlliste und seine eigenen Prüfungen.',
    abwaehlbar: false,
    pfade: ['scripts/zuschnitt.mjs', 'scripts/zuschnitt/', 'scripts/zuschnitt*.test.mjs'],
  },
];
