/**
 * teile.mjs — die Teile, die der Zuschnitt aus einer Kopie entfernt (Issue #2529, Plan #2527, E3).
 *
 * Je Teil:
 * - `kennung`      fester Name für Kommandos und Marker
 * - `name`, `beschreibung`   was Manfred in Auswahl und Übersicht liest
 * - `abwaehlbar`   `true`: bleibt oder fällt nach Wahl; `false`: fällt in jeder Kopie weg
 * - `pfade`        was dazugehört, von der Projektwurzel aus: Datei, Ordner (mit `/` am Ende) oder
 *                  Muster mit `*`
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
