// Tests von ci-ergebnisse.mjs (Issue #2371, Plan #2363, E12): Ergebnisse der vollen Prüfung aus dem
// Build-Dienst in die lokalen Dateien und in den Abschlussbericht von `push main`.
//
// GitHub und das Board fragen sie nie. `pruefergebnis.json` und die Datei der Abdeckungsprüfung
// schreiben die Treiber selbst, damit die Testdaten nicht von deren Form abweichen.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

import { laufen as abdeckungLaufen } from './abdeckungspruefung.mjs';
import { ERGEBNIS_PFAD, GEDAECHTNIS_PFAD, JOBS, ergebnisSchreiben, jobPruefungen } from './ci-pruefung.mjs';
import { PRUEFUNGEN, laufen } from './ci-ergebnisse.mjs';

const SKRIPT = fileURLToPath(new URL('./ci-ergebnisse.mjs', import.meta.url));
const CONFIG = JSON.parse(readFileSync(new URL('../.claude/workflow.config.json', import.meta.url), 'utf-8'));
const KOMMANDOS = CONFIG.buildChecks.map((e) => e.cmd);

const STAND = 'a'.repeat(40);
const ANDERER = 'b'.repeat(40);
const MUTATION = '.claude/mutationsdurchlass.json';
const ABDECKUNG = '.claude/abdeckungsdurchlass.json';
const KOPF = 'Für den Abschlussbericht von push main:';
const JAVA = 'src/main/java/org/mwolff/manban/card/Card.java';
const TSX = 'frontend/src/lib/a.ts';

const STELLE = { datei: JAVA, zeile: 7, mutator: 'MathMutator', ersetzung: 'minus statt plus' };
const eintrag = (zusatz = {}) => ({
  stand: STAND,
  datum: '2026-12-13T12:00:00.000Z',
  quote: 85,
  sperrschwelle: 80,
  stellen: [STELLE],
  karten: [{ pfad: JAVA, art: 'neu', nummer: 101, neueStellen: 1 }],
  ...zusatz,
});
const FRONTEND_EINTRAG = eintrag({
  quote: 90.5,
  stellen: [{ datei: TSX, zeile: 2, mutator: 'BooleanLiteral', ersetzung: 'true' }],
  karten: [{ pfad: TSX, art: 'ergaenzt', nummer: 55, neueStellen: 2 }],
});
const ABDECKUNG_EINTRAG = {
  stand: STAND,
  datum: '2026-12-13T12:00:00.000Z',
  gesamt: { zeilen: 99.5, zweige: 99 },
  geaendert: 95,
  zaehlung: {
    zeilen: { gedeckt: 199, gesamt: 200 },
    zweige: { gedeckt: 99, gesamt: 100 },
    geaendert: { gedeckt: 19, gesamt: 20 },
  },
  stellen: 3,
  karten: [{ pfad: JAVA, art: 'neu', nummer: 100, neueStellen: 3 }],
};
const GEDAECHTNIS = { stand: STAND, datum: '2026-12-13T12:00:00.000Z', dauerMs: 1, umfang: [], quote: 85, mutanten: [] };

function schreiben(wurzel, pfad, inhalt) {
  mkdirSync(dirname(join(wurzel, pfad)), { recursive: true });
  writeFileSync(join(wurzel, pfad), typeof inhalt === 'string' ? inhalt : JSON.stringify(inhalt));
}

const lesen = (wurzel, pfad) => (existsSync(join(wurzel, pfad)) ? JSON.parse(readFileSync(join(wurzel, pfad), 'utf-8')) : null);

/**
 * Fährt das Skript über vier Artefakte, wie `gh run download` sie ablegt; das des Jobs `board` fasst
 * die Urteile zusammen (Issue #2384). `dateien` legt je Job weitere Dateien hinein, `rot` nennt rote
 * Kommandos, `vorher(ordner, wurzel)` verändert den Aufbau.
 */
function fahren(t, { dateien = {}, rot = [], vorher = () => {}, commit = STAND } = {}) {
  const basis = mkdtempSync(join(tmpdir(), 'ci-ergebnisse-'));
  t.after(() => rmSync(basis, { recursive: true, force: true }));
  const ordner = join(basis, 'artefakte');
  const wurzel = join(basis, 'projekt');
  mkdirSync(wurzel);
  for (const job of ['backend', 'mutation-backend', 'mutation-frontend', 'board']) {
    const artefakt = join(ordner, `pruefergebnis-${job}`);
    const pruefungen = (job === 'board' ? PRUEFUNGEN.map((p) => p.kommando) : jobPruefungen(job, KOMMANDOS))
      .map((kommando) => ({ kommando, urteil: rot.includes(kommando) ? 'rot' : 'gruen' }));
    ergebnisSchreiben(artefakt, { job, stand: STAND, pruefungen });
    for (const [pfad, inhalt] of Object.entries(dateien[job] ?? {})) schreiben(artefakt, pfad, inhalt);
  }
  vorher(ordner, wurzel);
  let text = '';
  const exit = laufen([ordner, commit], { wurzel, ausgabe: (stueck) => { text += stueck; } });
  const block = text.includes(KOPF) ? text.slice(text.indexOf(KOPF)).trimEnd().split('\n') : null;
  return { exit, text, block, wurzel, geschrieben: existsSync(join(wurzel, '.claude')) ? readdirSync(join(wurzel, '.claude')).sort() : [] };
}

const ALLES = {
  board: {
    [ABDECKUNG]: ABDECKUNG_EINTRAG,
    [MUTATION]: {
      'aenderung backend': eintrag({ quote: 100 / 3 + 60 }), 'vollauf backend': eintrag(), 'aenderung frontend': FRONTEND_EINTRAG,
    },
  },
  'mutation-backend': { [GEDAECHTNIS_PFAD]: GEDAECHTNIS },
};

/** Exit 1, jeder Grund benannt, keine Quote und keine geschriebene Datei. */
function abgewiesen({ exit, text, block, geschrieben }, ...gruende) {
  assert.equal(exit, 1);
  for (const grund of gruende) assert.match(text, grund);
  assert.equal(block, null);
  assert.doesNotMatch(text, /Quote|\d ?%/);
  assert.deepEqual(geschrieben, []);
}

// --- Übernahme ----------------------------------------------------------------------------------

test('der Block nennt Quoten, durchgelassene Stellen und Karten im Wortlaut der Treiber', (t) => {
  const { exit, text, block } = fahren(t, { dateien: ALLES });
  assert.equal(exit, 0, text);
  assert.deepEqual(block, [
    KOPF,
    '- Gesamtstand: Zeilen 99,50 % (199 von 200), Zweige 99,00 % (99 von 100) (Ziel 100 %, Sperrschwelle 99 %)',
    '- Geänderte Zeilen: 95,00 % (19 von 20) (Sperrschwelle 90 %)',
    '- Durchgelassene Stellen: 3',
    `- Karte neu: #100 Abdeckungslücken in ${JAVA} (Stellen: 3)`,
    '- Änderungsprüfung backend: Quote 93,33 % (Ziel 100 %, Sperrschwelle 80 %), 1 überlebende Stelle durchgelassen',
    `- durchgelassen: ${JAVA}:7 — MathMutator: minus statt plus`,
    `- Karte neu: #101 Mutations-Überlebende in ${JAVA} (1 Stelle)`,
    '- Vollauf backend: Quote 85,00 % (Ziel 100 %, Sperrschwelle 80 %), 1 überlebende Stelle durchgelassen',
    `- durchgelassen: ${JAVA}:7 — MathMutator: minus statt plus`,
    `- Karte neu: #101 Mutations-Überlebende in ${JAVA} (1 Stelle)`,
    '- Änderungsprüfung frontend: Quote 90,50 % (Ziel 100 %, Sperrschwelle 80 %), 1 überlebende Stelle durchgelassen',
    `- durchgelassen: ${TSX}:2 — BooleanLiteral: true`,
    `- Karte ergänzt: #55 Mutations-Überlebende in ${TSX} (2 neue Stellen)`,
  ]);
});

test('die Einträge kommen zu den lokalen dazu, andere Schlüssel bleiben', (t) => {
  const { wurzel, geschrieben } = fahren(t, {
    dateien: ALLES,
    vorher: (_, projekt) => schreiben(projekt, MUTATION, { 'vollauf frontend': { stand: 'alt' }, 'aenderung backend': { stand: 'alt' } }),
  });
  assert.deepEqual(lesen(wurzel, MUTATION), {
    'vollauf frontend': { stand: 'alt' },
    ...ALLES.board[MUTATION],
  });
  assert.deepEqual(lesen(wurzel, ABDECKUNG), ABDECKUNG_EINTRAG);
  assert.deepEqual(lesen(wurzel, GEDAECHTNIS_PFAD), GEDAECHTNIS);
  assert.deepEqual(geschrieben, ['abdeckungsdurchlass.json', 'mutationsdurchlass.json', 'mutationsvollauf-backend.json']);
});

test('fehlt eine Durchlassdatei, heißt das „nichts durchgelassen“', (t) => {
  const { exit, block, geschrieben } = fahren(t);
  assert.equal(exit, 0);
  assert.deepEqual(block, [
    KOPF,
    '- Abdeckungsprüfung backend: nichts durchgelassen',
    '- Änderungsprüfung backend: nichts durchgelassen',
    '- Vollauf backend: nichts durchgelassen',
    '- Änderungsprüfung frontend: nichts durchgelassen',
  ]);
  assert.deepEqual(geschrieben, []);
});

test('eine rote Prüfung erscheint nicht als „nichts durchgelassen“', (t) => {
  const { exit, block } = fahren(t, { rot: ['node scripts/mutationspruefung.mjs vollauf backend'] });
  assert.equal(exit, 0);
  assert.ok(block.includes('- Vollauf backend: rot im Build-Dienst, kein Durchlass'), block.join('\n'));
});

// --- Stand --------------------------------------------------------------------------------------

test('Szenario: Eine Karte wird während der Prüfung fertig', (t) => {
  // Der geprüfte Stand ist STAND, mit der weiteren Karte steht der Hauptzweig auf ANDERER.
  const geprueft = fahren(t, { dateien: ALLES });
  assert.equal(geprueft.exit, 0);
  assert.equal(lesen(geprueft.wurzel, ABDECKUNG).stand, STAND);

  abgewiesen(
    fahren(t, { dateien: ALLES, commit: ANDERER }),
    new RegExp(`pruefergebnis-board.*${STAND}.*${ANDERER}`),
  );
});

test('ein Eintrag aus einem früheren Lauf wird ausgelassen und genannt', (t) => {
  const { exit, text, block, wurzel, geschrieben } = fahren(t, {
    dateien: {
      board: {
        [ABDECKUNG]: { ...ABDECKUNG_EINTRAG, stand: ANDERER },
        [MUTATION]: { 'aenderung backend': eintrag(), 'vollauf backend': eintrag({ stand: null }) },
      },
      'mutation-backend': { [GEDAECHTNIS_PFAD]: { ...GEDAECHTNIS, stand: ANDERER } },
    },
  });
  assert.equal(exit, 0);
  assert.match(text, new RegExp(`Ausgelassen: Abdeckungsprüfung backend .*${ANDERER}`));
  assert.match(text, /Ausgelassen: Vollauf backend .*ohne Stand/);
  assert.match(text, new RegExp(`Ausgelassen: Gedächtnis des Vollaufs .*${ANDERER}`));
  assert.ok(block.includes('- Abdeckungsprüfung backend: nichts durchgelassen'));
  assert.ok(block.includes('- Vollauf backend: nichts durchgelassen'));
  assert.deepEqual(Object.keys(lesen(wurzel, MUTATION)), ['aenderung backend']);
  assert.deepEqual(geschrieben, ['mutationsdurchlass.json']);
});

test('fehlt das Gedächtnis des Vollaufs, bleibt das lokale und die Ausgabe sagt es', (t) => {
  const { exit, text, wurzel } = fahren(t, { vorher: (_, projekt) => schreiben(projekt, GEDAECHTNIS_PFAD, { stand: 'alt' }) });
  assert.equal(exit, 0);
  assert.match(text, /Gedächtnis des Vollaufs.*fehlt/);
  assert.deepEqual(lesen(wurzel, GEDAECHTNIS_PFAD), { stand: 'alt' });
});

// --- Abgewiesen ---------------------------------------------------------------------------------

test('ohne das Artefakt des Jobs board wird nichts übernommen', (t) => {
  abgewiesen(
    fahren(t, { dateien: ALLES, vorher: (ordner) => rmSync(join(ordner, 'pruefergebnis-board'), { recursive: true }) }),
    /pruefergebnis-board fehlt/,
  );
});

test('eine fehlende oder unlesbare pruefergebnis.json sperrt, und alle Mängel werden genannt', (t) => {
  abgewiesen(
    fahren(t, { dateien: ALLES, vorher: (ordner) => rmSync(join(ordner, 'pruefergebnis-board', ERGEBNIS_PFAD)) }),
    /pruefergebnis-board\/pruefergebnis\/pruefergebnis\.json fehlt/,
  );
  abgewiesen(
    fahren(t, {
      dateien: ALLES,
      vorher: (ordner) => {
        writeFileSync(join(ordner, 'pruefergebnis-board', ERGEBNIS_PFAD), '{"job":');
        writeFileSync(join(ordner, 'pruefergebnis-mutation-backend', GEDAECHTNIS_PFAD), 'x');
      },
    }),
    /pruefergebnis-board\/pruefergebnis\/pruefergebnis\.json ist nicht lesbar/,
    /pruefergebnis-mutation-backend\/.*mutationsvollauf-backend\.json ist nicht lesbar/,
  );
});

test('eine Verknüpfung im Artefakt wird nicht verfolgt, und ihr Ziel steht in keiner Meldung', (t) => {
  const ergebnis = fahren(t, {
    dateien: ALLES,
    vorher: (ordner, wurzel) => {
      writeFileSync(join(wurzel, 'geheim'), 'TBX_TOKEN=streng-geheim');
      const pfad = join(ordner, 'pruefergebnis-board', ABDECKUNG);
      rmSync(pfad);
      symlinkSync(join(wurzel, 'geheim'), pfad);
    },
  });
  abgewiesen(ergebnis, /abdeckungsdurchlass\.json ist nicht lesbar: eine Verknüpfung/);
  assert.doesNotMatch(ergebnis.text, /TBX|geheim/);
});

test('eine pruefergebnis.json unerwarteter Form sperrt', async (t) => {
  const faelle = {
    'kein Objekt': null,
    'anderer Job': { job: 'backend', stand: STAND, pruefungen: PRUEFUNGEN.map((p) => ({ kommando: p.kommando, urteil: 'gruen' })) },
    'ohne Prüfungen': { job: 'board', stand: STAND },
    'Prüfung fehlt': { job: 'board', stand: STAND, pruefungen: [] },
    'unbekanntes Urteil': { job: 'board', stand: STAND, pruefungen: PRUEFUNGEN.map((p) => ({ kommando: p.kommando, urteil: 'gelb' })) },
  };
  for (const [name, inhalt] of Object.entries(faelle)) {
    await t.test(name, (u) => abgewiesen(
      fahren(u, { dateien: { ...ALLES, board: { [ERGEBNIS_PFAD]: inhalt } } }),
      /pruefergebnis-board\/pruefergebnis\/pruefergebnis\.json/,
    ));
  }
});

test('eine unlesbare Durchlassdatei oder ein unlesbares Gedächtnis sperrt', async (t) => {
  const faelle = {
    'Mutation kaputt': ['board', MUTATION, '{'],
    'Mutation kein Objekt': ['board', MUTATION, []],
    'Mutation ohne Stellen': ['board', MUTATION, { 'vollauf backend': eintrag({ stellen: undefined }) }],
    'Mutation ohne Zahl': ['board', MUTATION, { 'vollauf backend': eintrag({ quote: '85' }) }],
    'Abdeckung kaputt': ['board', ABDECKUNG, ''],
    'Abdeckung ohne Zählung': ['board', ABDECKUNG, { ...ABDECKUNG_EINTRAG, zaehlung: undefined }],
    'Abdeckung ohne Karten': ['board', ABDECKUNG, { ...ABDECKUNG_EINTRAG, karten: null }],
    'Gedächtnis kaputt': ['mutation-backend', GEDAECHTNIS_PFAD, 'x'],
    'Gedächtnis ohne Mutanten': ['mutation-backend', GEDAECHTNIS_PFAD, { ...GEDAECHTNIS, mutanten: undefined }],
  };
  for (const [name, [job, pfad, inhalt]] of Object.entries(faelle)) {
    await t.test(name, (u) => abgewiesen(
      fahren(u, { dateien: { ...ALLES, [job]: { ...ALLES[job], [pfad]: inhalt } } }),
      new RegExp(`pruefergebnis-${job}/${pfad.replaceAll('.', '\\.')}`),
    ));
  }
});

test('ist ein Ziel nicht schreibbar, ist der Exit-Code 1 und es gibt keinen Block', (t) => {
  const { exit, text, block } = fahren(t, {
    dateien: ALLES,
    vorher: (_, projekt) => mkdirSync(join(projekt, ABDECKUNG), { recursive: true }),
  });
  assert.equal(exit, 1);
  assert.match(text, /nicht schreiben/);
  assert.equal(block, null);
});

// --- Aufruf und Form ----------------------------------------------------------------------------

test('ohne Angaben oder mit gekürztem Commit: Exit 1 und der richtige Aufruf', () => {
  for (const argv of [[], ['ordner'], ['ordner', 'abc1234'], ['ordner', STAND, 'zuviel']]) {
    const { status, stdout } = spawnSync(process.execPath, [SKRIPT, ...argv], { encoding: 'utf-8' });
    assert.equal(status, 1);
    assert.match(stdout, /node scripts\/ci-ergebnisse\.mjs <ordner> <commit>/);
  }
});

test('jede Prüfung, die Lücken durchlassen kann, gehört zu einem Job, der sein Ergebnis übergibt', () => {
  const uebergebende = Object.keys(JOBS).filter((job) => JOBS[job].ergebnis);
  assert.deepEqual(uebergebende, ['backend', 'mutation-backend', 'mutation-frontend']);
  assert.deepEqual([...new Set(PRUEFUNGEN.map((p) => p.job))], uebergebende);
  for (const { job, kommando } of PRUEFUNGEN) assert.ok(jobPruefungen(job, KOMMANDOS).includes(kommando), kommando);
});

test('die Datei, die die Abdeckungsprüfung schreibt, ergibt denselben Block wie dort', (t) => {
  const quelle = mkdtempSync(join(tmpdir(), 'ci-ergebnisse-abdeckung-'));
  t.after(() => rmSync(quelle, { recursive: true, force: true }));
  mkdirSync(join(quelle, '.claude'));
  const xml = '<report name="x"><sessioninfo id="s" start="1700000100000" dump="1700000200000"/>'
    + '<package name="org/mwolff/manban/card"><sourcefile name="Card.java"><line nr="7" mi="1" ci="0" mb="0" cb="0"/>'
    + '</sourcefile></package><counter type="LINE" missed="1" covered="199"/></report>';
  let text = '';
  const code = abdeckungLaufen([], {
    cwd: quelle,
    env: {},
    ausgabe: (stueck) => { text += stueck; },
    liesDatei: (pfad) => (pfad.endsWith('.xml') ? xml : null),
    git: (kommando) => ({ status: 0, stdout: { 'rev-parse': `${STAND}\n`, log: '1700000000\n', 'merge-base': `${ANDERER}\n` }[kommando] ?? '' }),
    karten: ({ auftrag }) => (auftrag === 'liegezeit' ? { ueberfaellig: [] } : { karten: [{ pfad: JAVA, art: 'neu', nummer: 9, neueStellen: 1 }] }),
  });
  assert.equal(code, 0, text);
  const dort = text.slice(text.indexOf(KOPF)).split('\n').filter((z) => z.startsWith('- '));

  const { exit, block } = fahren(t, { dateien: { board: { [ABDECKUNG]: readFileSync(join(quelle, ABDECKUNG), 'utf-8') } } });
  assert.equal(exit, 0);
  assert.deepEqual(block.slice(1, 1 + dort.length), dort);
  assert.match(block[1], /Zeilen 99,50 % \(199 von 200\), Zweige keine/);
});
