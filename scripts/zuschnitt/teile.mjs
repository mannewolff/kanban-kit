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
    // Issue #2532, Plan #2527, Schritt 2, E13, E18, E20.
    pfade: [
      // Regeln und Einstellungen
      'CLAUDE*.md', 'AGENTS.md', 'RELEASING.md', 'CONTRIBUTING.md', 'CODE_OF_CONDUCT.md', 'SECURITY.md',
      'deployment-spec.md', 'sonar-project.properties', 'renovate.json', '.claude/', '.githooks/', '.github/',
      // Berichte und Entwürfe
      '2026-09-*.md', 'praesentationen/', 'Bilder/', 'perf/', 'docs/ARCHITEKTUR-ANALYSE.md',
      'docs/befund-interaktive-sitzungen.md', 'docs/deployment-hostinger.md', 'docs/entwurf-*.html', 'docs/mockup-*.html',
      // Betrieb
      'docker-compose.prod.yml', 'docker-compose.bau.yml', 'docker-compose.backup-bau.yml',
      // Frontend: Mutationsprüfung und die Prüfung gegen CLAUDE-design.md
      'frontend/stryker/', 'frontend/stryker.config.mjs', 'frontend/mutation*', 'frontend/vitest.mutation.config*',
      'frontend/src/designQuelle.test.ts', 'frontend/src/lib/mutationsstufen.test.ts', 'frontend/src/lib/strykerUmfang.test.ts',
      // Backend
      'src/test/java/org/mwolff/manban/BefundInteraktiveSitzungenTest.java',
      // Veröffentlichte Abbilder, Bau-Overlays, Workflows und Projektserver (Issue #2533)
      'src/test/java/org/mwolff/manban/VeroeffentlichungsdateienTest.java',
      // Skripte: Die Liste nennt, was bleibt; ein neues Skript fällt damit von selbst weg.
      {
        pfad: 'scripts/',
        ausser: [
          'scripts/vapid-schluessel.mjs', 'scripts/vapid-schluessel.test.mjs', 'scripts/warte-auf-bereitschaft.sh',
          'scripts/dockerfile.test.mjs', 'scripts/sicherheitspruefung.mjs', 'scripts/sicherheitspruefung.test.mjs',
          'scripts/bezugspruefung.mjs', 'scripts/bezugspruefung.test.mjs', 'scripts/bausteine.json',
          'scripts/sicherheitsausnahmen.json', 'scripts/testdaten/sicherheit/',
        ],
      },
    ],
    // Die Kopie baut aus ihrem eigenen Quelltext; der Test dazu ersetzt den der Veröffentlichung (Issue #2533).
    ersatz: [{ von: 'QuelltextBauTest.java', nach: 'src/test/java/org/mwolff/manban/QuelltextBauTest.java' }],
    regeln: [
      { art: 'json', datei: 'frontend/package.json', stelle: ['scripts', 'test:mutation'] },
      { art: 'json', datei: 'frontend/package.json', stelle: ['scripts', 'lint'], durch: 'eslint src' },
      { art: 'json', datei: 'frontend/tsconfig.json', stelle: ['include'], eintrag: 'vitest.mutation.config.ts' },
      { art: 'json', datei: 'frontend/tsconfig.json', stelle: ['include'], eintrag: 'mutationTestUmfang.ts' },
      // Die Abbilder von kanban-kit: Die Kopie baut ihre eigenen (Issue #2533).
      {
        art: 'json', datei: 'scripts/bausteine.json', stelle: ['bausteine'], feld: 'bezugsstelle',
        eintrag: /^ghcr\.io\/mannewolff\/kanban-kit(?:-backup)?:/,
      },
    ],
  },
  {
    kennung: 'werkzeug',
    name: 'Zuschneide-Werkzeug',
    beschreibung: 'Dieses Werkzeug, seine Auswahlliste und seine eigenen Prüfungen.',
    abwaehlbar: false,
    pfade: ['scripts/zuschnitt.mjs', 'scripts/zuschnitt/', 'scripts/zuschnitt*.test.mjs'],
  },
];
