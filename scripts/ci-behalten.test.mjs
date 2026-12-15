// Tests des Moduls, das entscheidet, welche grünen Ergebnisse des vorigen Laufs gelten, und sie in die
// Prüfjobs übernimmt (Issue #2417, Issue #2418, Issue #2419, Plan #2414, E1, E3, E4, E5, E6, E9, E10, E11, E12).
// Die Abläufe über mehrere Läufe fahren den Treiber ci-pruefung.mjs und den Job board selbst.
//
// Kein Test braucht das Netz oder das installierte Kit: GitHub, Git und das Kit sind eingespeist. Das
// Doppel des Kits spricht die Form der Dateien unter testdaten/kit-grundlage/, die das Kit am festen
// Commit selbst geschrieben hat.
//
// Nennt KIT_PRUEFFASSUNG einen Ordner mit dem Kit am festen Commit (`node scripts/ci-behalten.mjs
// kit-holen <ordner>`), laufen die ABLAEUFE zusätzlich gegen dessen kit/checks.mjs. Das unter .claude/kit
// installierte Kit nimmt der Test nie: Dessen Fassung hängt vom Rechner ab.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { EventEmitter } from 'node:events';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, posix } from 'node:path';
import { fileURLToPath } from 'node:url';

import { BERICHT_PFAD, laufen as abdeckungLaufen } from './abdeckungspruefung.mjs';
import {
  ABLAGE, GRUNDLAGE_PFAD, KIT_QUELLE, WERKZEUGE, dauerZeile, entscheiden, gedaechtnisUebernehmen, grundlageSchreiben, kitUmgebung, laufen, uebernehmen, werkzeugeVon,
} from './ci-behalten.mjs';
import { laufen as boardLaufen } from './ci-board.mjs';
import { ABDECKUNG_PFAD, MUTATION_PFAD, laufen as abholen } from './ci-ergebnisse.mjs';
import { BERICHT_KOPF, ERGEBNIS_PFAD, GEDAECHTNIS_PFAD, JOBS as JOB_TABELLE, jobPruefungen, laufen as treiber } from './ci-pruefung.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const lies = (pfad) => readFileSync(join(WURZEL, pfad), 'utf-8');
const testdaten = (name) => JSON.parse(lies(`scripts/testdaten/kit-grundlage/${name}.json`));
const CONFIG = JSON.parse(lies('.claude/workflow.config.json'));
const KOMMANDOS = CONFIG.buildChecks.map((e) => e.cmd);
const JOBS = Object.fromEntries(Object.keys(JOB_TABELLE).map((job) => [job, jobPruefungen(job, KOMMANDOS)]));
const MUSTER = testdaten('zeilen');

const VERIFY = 'mvn verify';
const ABDECKUNG = 'node scripts/abdeckungspruefung.mjs';
const VOLLAUF = 'node scripts/mutationspruefung.mjs vollauf backend';
const AENDERUNG = 'node scripts/mutationspruefung.mjs aenderung backend';
const LINT = 'npm --prefix frontend run lint';
/** Liest Dateien aus dem ganzen Repository und läuft darum nach jeder Änderung neu (Issue #2432). */
const SKRIPTTESTS = 'node --test scripts/*.test.mjs';
const FRONTEND = [
  'npm --prefix frontend run build', LINT, 'npm --prefix frontend run test:coverage',
  'node scripts/mutationspruefung.mjs zuordnung frontend', 'node scripts/mutationspruefung.mjs aenderung frontend',
];

const HEAD = 'b'.repeat(40);
const GEMESSEN = 'a'.repeat(40);
const ZEIT = 1_765_700_000;
const LAUF = '1001';
/** Die Abdrücke der Dateien, die schon im vorigen Lauf vom Hauptzweig abwichen. */
const VORHER = { 'frontend/src/App.tsx': 'alt', 'scripts/ci-board.mjs': 'alt' };

const schreiben = (pfad, inhalt) => {
  mkdirSync(dirname(pfad), { recursive: true });
  writeFileSync(pfad, typeof inhalt === 'string' ? inhalt : JSON.stringify(inhalt));
};
const jsonVon = (pfad) => JSON.parse(readFileSync(pfad, 'utf-8'));
const ok = (stdout = '') => ({ status: 0, stdout, stderr: '' });
const gescheitert = (stderr) => ({ status: 1, stdout: '', stderr });

// --- Voriger Lauf ---------------------------------------------------------------------------------

/** Die Artefakte eines Laufs: je Job die Dateien. `rot` nennt die roten Prüfungen. */
function artefakteVon({ rot = [LINT], dauerMs = 60_000 } = {}) {
  const geruest = testdaten('geruest');
  const stand = { ...geruest.laeufe[LAUF], hashes: VORHER };
  const artefakte = Object.fromEntries(Object.entries(JOBS).map(([job, kommandos]) => {
    const urteil = (k) => (rot.includes(k) ? 'rot' : 'gruen');
    return [job, {
      [ERGEBNIS_PFAD]: {
        job,
        stand: GEMESSEN,
        pruefungen: kommandos.map((kommando) => ({
          kommando, urteil: urteil(kommando), lauf: LAUF, commit: GEMESSEN, commitZeit: ZEIT, dauerMs,
        })),
      },
      [GRUNDLAGE_PFAD]: {
        ...geruest,
        laufen: kommandos.map((cmd) => ({ cmd, ergebnis: urteil(cmd), dauerMs, lauf: LAUF })),
        laeufe: { [LAUF]: stand },
      },
    }];
  }));
  artefakte.backend[BERICHT_PFAD] = '<?xml version="1.0"?><report name="kanban-kit"></report>\n';
  artefakte.backend[ABDECKUNG_PFAD] = { stand: GEMESSEN, karten: [], luecken: [{}] };
  artefakte['mutation-backend'][MUTATION_PFAD] = { 'vollauf backend': { stand: GEMESSEN, karten: [] } };
  artefakte['mutation-backend'][GEDAECHTNIS_PFAD] = { stand: GEMESSEN, mutanten: [] };
  artefakte.board = {
    [MUTATION_PFAD]: { 'vollauf backend': { stand: GEMESSEN, quote: 98.5, karten: [{ nummer: 7 }] } },
    [ABDECKUNG_PFAD]: { stand: GEMESSEN, stellen: 1, karten: [{ nummer: 8 }] },
  };
  return artefakte;
}

const laufVon = (felder = {}) => ({
  databaseId: Number(LAUF), number: 11, status: 'completed', conclusion: 'failure', headBranch: 'kit-pruefung-manne', event: 'push', ...felder,
});

// --- Doppel des Kits ------------------------------------------------------------------------------

const alsRegExp = (muster) => new RegExp(`^${muster.replaceAll(/[.+]/g, String.raw`\$&`).replaceAll('**', '§').replaceAll('*', '[^/]*').replaceAll('§', '.*')}$`);
const bereicheVon = (datei) => Object.entries(CONFIG.checkAreas)
  .filter(([, muster]) => muster.some((m) => alsRegExp(m).test(datei))).map(([name]) => name);

/** Die Regel des Kits im Kleinen: ob eine Prüfung auf dem Stand `hashes` behalten wird. */
function urteilVon({ areas }, eintrag, laeufe, hashes) {
  if (!eintrag) return [false, 'kein Ergebnis in der Grundlage'];
  if (eintrag.ergebnis !== 'gruen') return [false, `kein gruenes Ergebnis (${eintrag.ergebnis})`];
  const frueher = laeufe[eintrag.lauf]?.hashes ?? {};
  const geaendert = Object.keys({ ...frueher, ...hashes }).filter((d) => frueher[d] !== hashes[d]);
  if (geaendert.length === 0) return [true, `unveraendert seit dem Lauf ${eintrag.lauf}`];
  const ohne = geaendert.find((d) => bereicheVon(d).length === 0);
  if (ohne) return [false, `voller Umfang: '${ohne}' trifft kein Muster`];
  if (!areas) return [false, `nicht zugeordnet seit dem Lauf ${eintrag.lauf}`];
  const beruehrt = geaendert.some((d) => bereicheVon(d).some((b) => areas.includes(b)));
  return [!beruehrt, `Bereich ${areas.join(', ')} ${beruehrt ? '' : 'un'}beruehrt seit dem Lauf ${eintrag.lauf}`];
}

function grundlageLesen(ordner) {
  const teile = readdirSync(ordner).map((name) => {
    try {
      return JSON.parse(readFileSync(join(ordner, name), 'utf-8'));
    } catch {
      throw new Error(`Grundlage ${join(ordner, name)} unlesbar\n(kein JSON)`);
    }
  });
  return zusammenfuehren(teile);
}

/** Wie das Kit die Grundlagen der Jobs zusammenführt: Eine doppelte Prüfung oder ein zweiter Stand desselben Laufs wirft. */
function zusammenfuehren(teile) {
  const laufen = teile.flatMap((g) => g.laufen);
  const laeufe = {};
  if (new Set(laufen.map((e) => e.cmd)).size !== laufen.length) throw new Error('Grundlagen uneinheitlich (Prüfung doppelt)');
  for (const [lauf, stand] of teile.flatMap((g) => Object.entries(g.laeufe))) {
    if (JSON.stringify(laeufe[lauf] ?? stand) !== JSON.stringify(stand)) throw new Error(`Grundlagen uneinheitlich (${lauf})`);
    laeufe[lauf] = stand;
  }
  return { laufen, laeufe };
}

/** Ein Kit, das Gerüst und Entscheidung schreibt, wie `checks.mjs run` am festen Commit es tut. */
function kitDoppel({
  geaendert = [], antwort = (a) => a, geruest = (g) => g, commit = HEAD,
  hashes = { ...VORHER, ...Object.fromEntries(geaendert.map((d) => [d, 'neu'])) },
} = {}) {
  return (_ordner, args) => {
    const wert = (schalter) => args[args.indexOf(schalter) + 1];
    assert.deepEqual(args.slice(0, 5), ['run', '--stage', 'push', '--since', 'basis']);
    if (args.includes('--baseline-out')) {
      assert.equal(wert('--part'), '99/100');
      const inhalt = geruest(testdaten('geruest'));
      if (inhalt !== null) schreiben(wert('--baseline-out'), inhalt);
      return ok('Behalten: Ausgabe des Kits — Lauf 1\n');
    }
    const vorlage = { ...testdaten('entscheidung'), commit, stand: { hashes, einstellungen: 'x' } };
    const alles = (grund) => ({
      ...vorlage, alles: grund, laeufe: {}, pruefungen: KOMMANDOS.map((cmd) => ({ cmd, behalten: false, grund, dauerMs: null })),
    });
    let ergebnis;
    try {
      const g = grundlageLesen(wert('--baseline'));
      if (!args.includes('--baseline-not-green') && g.laufen.every((e) => e.ergebnis === 'gruen')) throw new Error('Grundlage ganz gruen');
      const pruefungen = CONFIG.buildChecks.map((check) => {
        const eintrag = g.laufen.find((e) => e.cmd === check.cmd);
        const [behalten, grund] = urteilVon(check, eintrag, g.laeufe, hashes);
        return { cmd: check.cmd, behalten, grund, ...(behalten ? { lauf: eintrag.lauf } : {}), dauerMs: eintrag?.dauerMs ?? null };
      });
      ergebnis = { ...vorlage, pruefungen, laeufe: g.laeufe };
    } catch (err) {
      ergebnis = alles(err.message);
    }
    schreiben(wert('--decide-only'), antwort(ergebnis));
    return ok('Läuft neu: Ausgabe des Kits — x — Dauer noch unbekannt\n');
  };
}

// --- Aufbau ---------------------------------------------------------------------------------------

const ENV = { GITHUB_REPOSITORY: 'wem/auch-immer', GITHUB_REF_NAME: 'kit-pruefung-manne', GITHUB_RUN_NUMBER: '12' };

/** Git mit HEAD und Vergleichsstand; `checkout` legt das Kit ab, außer mit `ohneKit`. */
const gitDoppel = ({ ohneKit = null } = {}) => (...args) => {
  if (args[0] === 'rev-parse') return ok(`${HEAD}\n`);
  if (args[0] === 'merge-base') return ok('basis\n');
  if (args[2] === 'fetch' && ohneKit) return ohneKit;
  if (args[2] === 'checkout') schreiben(join(args[1], 'kit/checks.mjs'), '');
  return ok();
};

/** GitHub mit diesen Läufen und den Artefakten des vorigen; `artefakte: null` lässt den Download scheitern. */
const githubDoppel = (laeufe, artefakte, aufrufe = []) => (...args) => {
  aufrufe.push(args);
  if (args[1] === 'list') return ok(JSON.stringify(laeufe));
  if (artefakte === null) return gescheitert('no valid artifacts found to download\nmehr');
  for (const [job, dateien] of Object.entries(artefakte)) {
    for (const [pfad, inhalt] of Object.entries(dateien)) schreiben(join(args.at(-1), `pruefergebnis-${job}`, pfad), inhalt);
  }
  return ok();
};

function leererOrdner(t) {
  const ordner = mkdtempSync(join(tmpdir(), 'ci-behalten-'));
  t.after(() => rmSync(ordner, { recursive: true, force: true }));
  return ordner;
}

/** Entscheidet in einem leeren Ordner. */
function fahren(t, { laeufe = [laufVon()], artefakte = artefakteVon(), git = gitDoppel(), kit, env = {}, gh, ...regeln } = {}) {
  const temp = leererOrdner(t);
  const aufrufe = [];
  const { entscheidung, zeilen } = entscheiden({
    jobs: JOBS, wurzel: temp, gh: gh ?? githubDoppel(laeufe, artefakte, aufrufe), git, kit: kit ?? kitDoppel(regeln), env: { ...ENV, RUNNER_TEMP: temp, ...env },
  });
  const ablage = join(temp, ABLAGE);
  return {
    entscheidung,
    zeilen,
    aufrufe,
    temp,
    ablage,
    reste: readdirSync(temp).filter((name) => name !== ABLAGE),
    abgelegt: (pfad) => (existsSync(join(ablage, pfad)) ? readFileSync(join(ablage, pfad), 'utf-8') : null),
    neu: entscheidung.pruefungen.filter((p) => !p.behalten).map((p) => p.kommando).sort(),
    grund: (kommando) => entscheidung.pruefungen.find((p) => p.kommando === kommando).grund,
  };
}

/** Alle vierzehn laufen neu, jede nennt den Grund, und der Lauf sagt es. */
function vollerLauf({ entscheidung, zeilen, neu }, grund, fall = '') {
  assert.equal(neu.length, 14, fall);
  for (const p of entscheidung.pruefungen) assert.match(p.grund, grund, fall);
  assert.equal(zeilen.filter((z) => z.startsWith('Läuft neu: ')).length, 14, fall);
  assert.ok(!zeilen.some((z) => z.startsWith('Behalten: ')), fall);
}

/** Liest die Zeilen wie das Kit; jede muss eine seiner Formen haben oder die Dauer als unbekannt nennen. */
function wieDasKit(zeilen) {
  const gelesen = { behalten: [], neu: [], wiederholung: null, dauer: null };
  for (const zeile of zeilen) {
    if (zeile === MUSTER.dauerUnbekannt) continue;
    const treffer = new RegExp(MUSTER.zeile).exec(zeile);
    assert.ok(treffer, `das Kit liest die Zeile nicht: ${zeile}`);
    const teile = treffer[2].split(MUSTER.trenner);
    if (treffer[1] === 'Behalten') {
      gelesen.behalten.push({ cmd: teile[0], lauf: new RegExp(MUSTER.behaltenLauf).exec(teile.at(-1))[1] });
    } else if (treffer[1] === 'Läuft neu') {
      assert.ok(teile.length >= 3, zeile);
      const dauer = new RegExp(MUSTER.neuDauer).exec(teile.at(-1))?.[1] ?? null;
      if (dauer === null) assert.equal(teile.at(-1), MUSTER.dauerUnbekannt);
      else assert.match(dauer, new RegExp(MUSTER.dauerSekunden));
      gelesen.neu.push({ cmd: teile[0], dauer });
    } else if (treffer[1] === 'Wiederholung') gelesen.wiederholung = treffer[2];
    else gelesen.dauer = treffer[2];
  }
  return gelesen;
}

// --- Entscheidung ------------------------------------------------------------------------------------

test('nach einem roten Lauf läuft neu, was rot war oder berührt ist', (t) => {
  const { entscheidung, zeilen, neu, abgelegt, aufrufe, reste } = fahren(t, { geaendert: ['frontend/src/App.tsx'] });
  assert.deepEqual(neu, [...FRONTEND, VOLLAUF, SKRIPTTESTS].sort());

  const gelesen = wieDasKit(zeilen);
  assert.deepEqual(gelesen.neu.map((n) => n.cmd).sort(), neu);
  assert.equal(gelesen.behalten.length, 7);
  assert.ok(gelesen.behalten.every((b) => b.lauf === LAUF && !neu.includes(b.cmd)));
  assert.equal(gelesen.dauer, '3 min', 'der Job frontend ist der längste');

  assert.deepEqual(JSON.parse(abgelegt('entscheidung.json')), entscheidung);
  assert.equal(entscheidung.commit, HEAD);
  const verify = entscheidung.pruefungen.find((p) => p.kommando === VERIFY);
  assert.deepEqual({ ...verify, grund: '' }, {
    kommando: VERIFY, behalten: true, grund: '', lauf: LAUF, commit: GEMESSEN, commitZeit: ZEIT, dauerMs: 60_000,
  });
  assert.deepEqual(entscheidung.laeufe[LAUF].hashes, VORHER, 'der Stand des Herkunftslaufs reist mit');
  assert.deepEqual(JSON.parse(abgelegt('geruest.json')), testdaten('geruest'));
  assert.deepEqual(reste, [], 'der Arbeitsordner ist wieder weg');

  const [liste, download] = aufrufe.map((a) => a.join(' '));
  for (const teil of ['run list', '--repo wem/auch-immer', '--workflow pruefung.yml', '--branch kit-pruefung-manne', '--event push']) {
    assert.ok(liste.includes(teil), `${teil} fehlt in: ${liste}`);
  }
  assert.ok(download.startsWith(`run download ${LAUF} --repo wem/auch-immer --pattern pruefergebnis-* --dir `), download);
});

test('eine Datei ohne Bereich führt zum vollen Lauf mit ihrem Namen im Grund', (t) => {
  const ergebnis = fahren(t, { geaendert: ['.github/workflows/ci.yml', 'frontend/src/App.tsx'] });
  assert.equal(ergebnis.neu.length, 14);
  assert.match(ergebnis.grund(VERIFY), /'\.github\/workflows\/ci\.yml' trifft kein Muster/);
  assert.equal(wieDasKit(ergebnis.zeilen).neu.length, 14);
  assert.ok(ergebnis.entscheidung.pruefungen.every((p) => p.grund !== ''));
});

test('ohne brauchbaren vorigen Lauf läuft alles, mit Grund', (t) => {
  vollerLauf(fahren(t, { laeufe: [] }), /kein voriger Lauf/);

  const gruen = fahren(t, { laeufe: [laufVon({ conclusion: 'success' })], artefakte: artefakteVon({ rot: [] }) });
  vollerLauf(gruen, /ganz gruen/);
  assert.equal(wieDasKit(gruen.zeilen).dauer, '5 min', 'auch nach einem grünen Lauf ist die Dauer bekannt');

  vollerLauf(fahren(t, { laeufe: [laufVon({ status: 'in_progress', conclusion: null })] }), /läuft noch/);
});

test('fehlende oder unlesbare Ergebnisse des vorigen Laufs kosten nur das Behalten', (t) => {
  const ohne = fahren(t, { artefakte: null });
  vollerLauf(ohne, /nicht abrufbar.*no valid artifacts found to download$/);
  assert.equal(ohne.zeilen.at(-1), 'Dauer noch unbekannt');

  const unlesbar = artefakteVon();
  unlesbar.paket[GRUNDLAGE_PFAD] = '{ halb';
  vollerLauf(fahren(t, { artefakte: unlesbar }), /^Grundlage grundlagen\/paket\.json unlesbar \(kein JSON\)$/);

  const { backend, ...uebrige } = artefakteVon();
  assert.ok(backend);
  const einer = fahren(t, { artefakte: uebrige });
  assert.deepEqual(einer.neu, [LINT, VERIFY, ABDECKUNG].sort());
  assert.match(einer.grund(VERIFY), /kein Ergebnis/);
});

test('was der Job board im vorigen Lauf rot urteilte, läuft neu, obwohl der Prüfjob es grün nannte', (t) => {
  const artefakte = artefakteVon({ rot: [] });
  artefakte.board[ERGEBNIS_PFAD] = { job: 'board', stand: GEMESSEN, pruefungen: [{ kommando: ABDECKUNG, urteil: 'rot' }, { kommando: VOLLAUF, urteil: 'gruen' }] };
  const { neu, grund } = fahren(t, { artefakte });
  assert.deepEqual(neu, [ABDECKUNG]);
  assert.equal(grund(ABDECKUNG), 'im vorigen Lauf rot im Job board (Karten)');
});

// --- Voriger Lauf (E11) ---------------------------------------------------------------------------

test('voriger Lauf ist nur der jüngste frühere Push auf demselben Zweig', (t) => {
  const fremde = [
    laufVon({ databaseId: 1, headBranch: 'kit-pruefung' }),
    laufVon({ databaseId: 2, event: 'pull_request' }),
    laufVon({ databaseId: 3, number: 12 }),
    laufVon({ databaseId: 4, number: 13 }),
  ];
  vollerLauf(fahren(t, { laeufe: fremde }), /kein voriger Lauf/);

  const { aufrufe } = fahren(t, { laeufe: [laufVon({ databaseId: 5, number: 9 }), ...fremde, laufVon()] });
  assert.equal(aufrufe[1][2], LAUF);

  // Weiter zurück wird nicht gesucht, auch wenn dort ein beendeter läge.
  vollerLauf(fahren(t, { laeufe: [laufVon({ databaseId: 5, number: 9 }), laufVon({ status: 'queued' })] }), /läuft noch/);
});

test('ein abgebrochener Lauf zählt als nicht grün, seine fertigen Prüfungen bleiben', (t) => {
  const { neu } = fahren(t, { laeufe: [laufVon({ conclusion: 'cancelled' })], artefakte: artefakteVon({ rot: [] }) });
  assert.deepEqual(neu, []);
});

test('ein Lauf ohne jede Grundlage führt zum vollen Lauf mit Grund', (t) => {
  const artefakte = artefakteVon();
  for (const dateien of Object.values(artefakte)) delete dateien[GRUNDLAGE_PFAD];
  vollerLauf(fahren(t, { artefakte }), /Lauf 1001 hat keine Grundlage/);
});

// --- Verschärfung (E4, E5) ------------------------------------------------------------------------

/** Antwort des Kits, die alles behält, obwohl `datei` sich geändert hat. */
const behaeltTrotz = (datei) => ({
  antwort: (a) => ({ ...a, stand: { ...a.stand, hashes: { ...VORHER, [datei]: 'neu' } } }),
  artefakte: artefakteVon({ rot: [] }),
});

test('je Datei aus WERKZEUGE läuft genau die zugehörige Prüfung neu, und der Grund nennt die Datei', (t) => {
  const dateien = new Set(WERKZEUGE.flatMap((w) => w.dateien));
  assert.equal(dateien.size, 10);
  for (const datei of dateien) {
    const { neu, grund } = fahren(t, behaeltTrotz(datei));
    assert.deepEqual(neu, KOMMANDOS.filter((k) => werkzeugeVon(k).includes(datei) || k === SKRIPTTESTS).sort(), datei);
    assert.ok(neu.length > 0, datei);
    for (const kommando of neu) assert.ok(grund(kommando).includes(datei), grund(kommando));
  }
});

test('ändert sich nur eine Datei außerhalb von scripts/, die ein Skripttest liest, laufen die Skripttests neu (Issue #2432)', (t) => {
  // scripts/ci-ausloeser.test.mjs liest docs/deployment-hostinger.md; deren Bereich ist doku, nicht scripts.
  assert.match(lies('scripts/ci-ausloeser.test.mjs'), /ausWurzel\('docs\/deployment-hostinger\.md'\)/);
  const { neu, grund } = fahren(t, behaeltTrotz('docs/deployment-hostinger.md'));
  assert.deepEqual(neu, [SKRIPTTESTS]);
  assert.match(grund(SKRIPTTESTS), /docs\/deployment-hostinger\.md geändert seit dem Lauf 1001/);
});

test('mit der Regel des Kits: nach einer reinen Doku-Korrektur behält der Lauf die Skripttests nicht (Issue #2432)', (t) => {
  const { neu, grund } = fahren(t, { geaendert: ['docs/deployment-hostinger.md'] });
  assert.ok(neu.includes(SKRIPTTESTS), neu.join(', '));
  assert.match(grund(SKRIPTTESTS), /docs\/deployment-hostinger\.md/);
  assert.ok(!neu.includes('node --test cli/tbx.test.mjs'), 'die übrigen Bereiche bleiben behalten');
});

test('die Skripttests lesen Dateien aus dem ganzen Repository: jede geänderte Datei lässt sie neu laufen (Issue #2432)', (t) => {
  for (const datei of ['renovate.json', 'src/main/java/X.java', 'frontend/src/neu.ts', '.github/workflows/ci.yml', 'README.md']) {
    const { neu, grund } = fahren(t, behaeltTrotz(datei));
    assert.deepEqual(neu, [SKRIPTTESTS], datei);
    assert.ok(grund(SKRIPTTESTS).includes(datei), grund(SKRIPTTESTS));
  }
  const { neu } = fahren(t, {
    artefakte: artefakteVon({ rot: [] }),
    antwort: (a) => ({ ...a, laeufe: { [LAUF]: { hashes: { ...VORHER, 'docs/betrieb.md': 'alt' } } } }),
  });
  assert.deepEqual(neu, [SKRIPTTESTS], 'eine Datei, die nur im früheren Stand abwich, zählt ebenso');
  assert.deepEqual(fahren(t, { artefakte: artefakteVon({ rot: [] }), antwort: (a) => a }).neu, [], 'unverändert bleibt alles behalten');
});

test('eine Datei, die nur im früheren Stand abwich, gilt als geändert', (t) => {
  const { neu } = fahren(t, {
    artefakte: artefakteVon({ rot: [] }),
    antwort: (a) => ({ ...a, laeufe: { [LAUF]: { hashes: { ...VORHER, 'scripts/ci-pruefung.mjs': 'alt' } } } }),
  });
  assert.equal(neu.length, 14);
});

test('Gegenprobe: was das Kit wiederholt, behält die Verschärfung nie', (t) => {
  for (const kommando of KOMMANDOS) {
    const { neu, grund } = fahren(t, {
      artefakte: artefakteVon({ rot: [] }),
      antwort: (a) => ({ ...a, pruefungen: a.pruefungen.map((p) => (p.cmd === kommando ? { ...p, behalten: false, grund: 'sagt das Kit' } : p)) }),
    });
    assert.deepEqual(neu, [kommando]);
    assert.equal(grund(kommando), 'sagt das Kit');
  }
});

/** Die Projektmodule, die `start` direkt oder mittelbar importiert. */
function importeVon(start, gesehen = new Set()) {
  for (const [, ziel] of lies(start).matchAll(/(?:\bfrom\s+|\bimport\s*\(?\s*)['"](\.{1,2}\/[^'"]+)['"]/g)) {
    const datei = posix.join(posix.dirname(start), ziel);
    if (gesehen.has(datei)) continue;
    gesehen.add(datei);
    importeVon(datei, gesehen);
  }
  return gesehen;
}

test('WERKZEUGE nennt jedes direkt oder mittelbar importierte Modul der Treiber', () => {
  assert.deepEqual([...importeVon('scripts/abdeckungspruefung.mjs')].sort(), [
    'cli/tbx.mjs', 'frontend/mutationsbereich.mjs', 'scripts/mutationskarten.mjs', 'scripts/mutationspruefung.mjs',
  ], 'die Suche folgt den Importen auch mittelbar');
  for (const kommando of KOMMANDOS) {
    const werkzeuge = werkzeugeVon(kommando);
    const skript = /^node (scripts\/\w+\.mjs)/.exec(kommando)?.[1];
    const erwartet = ['scripts/ci-pruefung.mjs', ...(skript ? [skript] : [])].flatMap((s) => [s, ...importeVon(s)]);
    assert.deepEqual(erwartet.filter((datei) => !werkzeuge.includes(datei)), [], kommando);
    for (const datei of werkzeuge) assert.ok(existsSync(join(WURZEL, datei)), datei);
  }
  for (const datei of ['scripts/mutationszuordnung.json', 'frontend/mutationsstufen.json', '.claude/workflow.config.json']) {
    assert.ok(werkzeugeVon(VOLLAUF).includes(datei) && werkzeugeVon(ABDECKUNG).includes(datei), datei);
  }
});

test('ohne lesbaren JaCoCo-Bericht laufen mvn verify und die Abdeckungsprüfung neu', (t) => {
  const faelle = { fehlt: undefined, leer: '', abgeschnitten: '<?xml version="1.0"?><report name="x">' };
  for (const [fall, bericht] of Object.entries(faelle)) {
    const artefakte = artefakteVon({ rot: [] });
    delete artefakte.backend[BERICHT_PFAD];
    if (bericht !== undefined) artefakte.backend[BERICHT_PFAD] = bericht;
    const { neu, grund } = fahren(t, { artefakte });
    assert.deepEqual(neu, [VERIFY, ABDECKUNG].sort(), fall);
    assert.match(grund(VERIFY), /JaCoCo-Bericht/, fall);
  }
});

test('fehlt zur Messung Lauf, Commit oder Commit-Zeit, läuft die Prüfung neu', (t) => {
  const faelle = [
    { lauf: undefined }, { lauf: '999' }, { commit: undefined }, { commit: 'abc' }, { commitZeit: undefined }, { commitZeit: '2026-12-14' }, { urteil: 'rot' },
  ];
  for (const felder of faelle) {
    const artefakte = artefakteVon({ rot: [] });
    Object.assign(artefakte.paket[ERGEBNIS_PFAD].pruefungen[1], felder);
    const { neu, grund } = fahren(t, { artefakte });
    assert.deepEqual(neu, [JOBS.paket[1]], JSON.stringify(felder));
    assert.match(grund(neu[0]), /Messung/);
  }
});

test('Commit und Zeit der Messung überdauern einen Lauf, der das Ergebnis selbst nur behalten hat', (t) => {
  const artefakte = artefakteVon({ rot: [] });
  const [messung] = artefakte.paket[ERGEBNIS_PFAD].pruefungen;
  Object.assign(messung, { lauf: '900', commit: 'c'.repeat(40), commitZeit: 5, behalten: true });
  const grundlage = artefakte.paket[GRUNDLAGE_PFAD];
  grundlage.laufen[0].lauf = '900';
  grundlage.laeufe['900'] = { hashes: VORHER };
  const { entscheidung } = fahren(t, { artefakte });
  const { lauf, commit, commitZeit, behalten } = entscheidung.pruefungen.find((p) => p.kommando === messung.kommando);
  assert.deepEqual({ lauf, commit, commitZeit, behalten }, { lauf: '900', commit: 'c'.repeat(40), commitZeit: 5, behalten: true });
  assert.deepEqual(Object.keys(entscheidung.laeufe).sort(), [LAUF, '900'].sort());
});

// --- Jeder Fehler führt zum vollen Lauf -----------------------------------------------------------

test('jeder Fehler auf dem Weg führt zum vollen Lauf mit Grund, nie zu einem Abbruch', (t) => {
  const schreibtNichts = (_ordner, args) => (args.includes('--baseline-out') ? kitDoppel()(_ordner, args) : ok());
  const faelle = [
    ['Kit nicht ladbar', { git: gitDoppel({ ohneKit: gescheitert('fatal: unable to access\nzweite Zeile') }) }, /^Das Kit ist nicht ladbar: .*unable to access$/],
    ['Gerüst nicht leer', { geruest: (g) => ({ ...g, laufen: [{ cmd: VERIFY }] }) }, /Gerüst/],
    ['Gerüst fehlt', { geruest: () => null }, /Gerüst/],
    ['Gerüst unlesbar', { geruest: () => '{ halb' }, /Gerüst/],
    ['Gerüst in anderer Form', { geruest: (g) => ({ ...g, fassung: 2 }) }, /Gerüst/],
    ['Kit scheitert', { kit: () => gescheitert('\nUnbekannter Schalter\nmehr') }, /Das Kit scheitert: Unbekannter Schalter$/],
    ['Kit stürzt ab', { kit: () => gescheitert('file:///kit/checks.mjs:3\n  x\n\nTypeError: x ist leer\n    at y') }, /Das Kit scheitert: TypeError: x ist leer$/],
    ['Kit startet nicht', { kit: () => ({ status: null, stdout: null, stderr: null, error: new Error('ETIMEDOUT') }) }, /ETIMEDOUT/],
    ['keine Antwort', { kit: schreibtNichts }, /Entscheidung des Kits/],
    ['Antwort in anderer Fassung', { antwort: (a) => ({ ...a, fassung: 4 }) }, /Entscheidung des Kits/],
    ['Antwort für einen anderen Commit', { antwort: (a) => ({ ...a, commit: GEMESSEN }) }, /anderen Commit/],
    ['verlangter voller Lauf', { antwort: (a) => ({ ...a, voll: true }) }, /voller Prüflauf verlangt/],
    ['GitHub antwortet nicht', { gh: () => gescheitert('HTTP 502') }, /GitHub antwortet nicht: HTTP 502/],
    ['GitHub antwortet unlesbar', { gh: () => ok('<html>') }, /JSON/],
    ['keine Laufnummer', { env: { GITHUB_RUN_NUMBER: undefined } }, /GITHUB_RUN_NUMBER/],
    ['kein Zweig', { env: { GITHUB_REF_NAME: '' } }, /GITHUB_REF_NAME/],
    ['kein Ablageort', { env: { RUNNER_TEMP: undefined } }, /RUNNER_TEMP/],
    ['Git scheitert', { git: () => gescheitert('fatal: kein Repository') }, /kein Repository/],
  ];
  for (const [fall, umgebung, grund] of faelle) {
    const ergebnis = fahren(t, umgebung);
    vollerLauf(ergebnis, grund, fall);
    wieDasKit(ergebnis.zeilen);
  }
});

test('das Gerüst für den nächsten Lauf entsteht auch ohne vorigen Lauf, ein ungültiges nie', (t) => {
  assert.notEqual(fahren(t, { laeufe: [] }).abgelegt('geruest.json'), null);
  assert.equal(fahren(t, { geruest: (g) => ({ ...g, laufen: [{ cmd: VERIFY }] }) }).abgelegt('geruest.json'), null);
});

test('lässt sich die Entscheidung nicht ablegen, sagt der Lauf nichts als behalten an', (t) => {
  const artefakte = artefakteVon();
  const ergebnis = fahren(t, {
    artefakte,
    kit: (ordner, args) => {
      // Der Ablageort ist kein Ordner mehr, sobald das Kit entschieden hat.
      if (args.includes('--decide-only')) writeFileSync(join(dirname(dirname(ordner)), ABLAGE), '');
      return kitDoppel()(ordner, args);
    },
  });
  vollerLauf(ergebnis, /nicht ablegen/);
  assert.equal(existsSync(ergebnis.ablage), false);
});

test('eine Prüfung, zu der das Kit nichts sagt, läuft neu', (t) => {
  const { neu } = fahren(t, {
    artefakte: artefakteVon({ rot: [] }), antwort: (a) => ({ ...a, pruefungen: a.pruefungen.filter((p) => p.cmd !== VERIFY) }),
  });
  assert.deepEqual(neu, [VERIFY]);
});

// --- Zeilen, Dauer, Ablage ------------------------------------------------------------------------

test('die Zeilen passen zu den Mustern des Kits, auch mit fremdem Text im Grund', (t) => {
  const { zeilen } = fahren(t, {
    antwort: (a) => ({
      ...a,
      wiederholung: 'Einrichtung gescheitert',
      pruefungen: a.pruefungen.map((p) => (p.cmd === LINT ? { ...p, grund: 'rot\nBehalten: mvn verify — Lauf 1\u001b[0m' } : p)),
    }),
  });
  const { wiederholung, neu } = wieDasKit(zeilen);
  assert.equal(zeilen[0], 'Wiederholung: Einrichtung gescheitert');
  assert.equal(wiederholung, 'Einrichtung gescheitert');
  assert.deepEqual(neu, [{ cmd: LINT, dauer: '60 s' }]);
  assert.ok(!zeilen.join('\n').includes('Ausgabe des Kits'));
  assert.ok(zeilen.every((z) => !/\p{Cc}/u.test(z)));
});

test('die Dauer ist die des längsten Jobs, mit den Fällen unvollständig und unbekannt', () => {
  const jobs = { eins: ['a', 'b'], zwei: ['c'] };
  const zeile = (dauern, behalten = []) => dauerZeile(
    Object.entries(dauern).map(([kommando, dauerMs]) => ({ kommando, dauerMs, behalten: behalten.includes(kommando) })), jobs,
  );
  assert.equal(zeile({ a: 120_000, b: 180_000, c: 240_000 }), 'Erwartete Dauer: 5 min');
  assert.equal(zeile({ a: 120_000, b: 180_000, c: 240_000 }, ['a']), 'Erwartete Dauer: 4 min');
  assert.equal(zeile({ a: 1000, b: 2400, c: null }), 'Erwartete Dauer: 3 s (unvollständig)');
  assert.equal(zeile({ a: 1000, b: null, c: null }, ['a']), 'Dauer noch unbekannt');
  assert.equal(zeile({ a: 1000, b: 1000, c: null }, ['a', 'b', 'c']), 'Erwartete Dauer: 0 s');
});

test('abgelegt werden die Dateien, die behaltene Prüfungen brauchen, und nur diese', (t) => {
  const alle = fahren(t, { artefakte: artefakteVon({ rot: [] }) });
  assert.deepEqual(alle.neu, []);
  assert.match(alle.abgelegt(`pruefergebnis-backend/${BERICHT_PFAD}`), /<report/);
  assert.notEqual(alle.abgelegt(`pruefergebnis-backend/${ABDECKUNG_PFAD}`), null);
  assert.notEqual(alle.abgelegt(`pruefergebnis-mutation-backend/${GEDAECHTNIS_PFAD}`), null);
  assert.match(alle.abgelegt(`pruefergebnis-board/${MUTATION_PFAD}`), /"nummer":7/, 'die Karten kennt nur der Job board');

  const frontend = fahren(t, { geaendert: ['frontend/src/App.tsx'] });
  assert.equal(frontend.abgelegt(`pruefergebnis-mutation-backend/${GEDAECHTNIS_PFAD}`), null);
  const backend = fahren(t, { geaendert: ['src/main/java/A.java'] });
  assert.equal(backend.abgelegt(`pruefergebnis-backend/${BERICHT_PFAD}`), null);
});

test('Angriff: eine Verknüpfung im Artefakt wird nicht verfolgt', (t) => {
  const fremd = mkdtempSync(join(tmpdir(), 'ci-behalten-fremd-'));
  t.after(() => rmSync(fremd, { recursive: true, force: true }));
  writeFileSync(join(fremd, 'geheim'), '<report></report>');
  const artefakte = artefakteVon({ rot: [] });
  delete artefakte.backend[BERICHT_PFAD];
  const ergebnis = fahren(t, {
    gh: (...args) => {
      if (args[1] === 'list') return ok(JSON.stringify([laufVon()]));
      for (const [job, dateien] of Object.entries(artefakte)) {
        for (const [pfad, inhalt] of Object.entries(dateien)) schreiben(join(args.at(-1), `pruefergebnis-${job}`, pfad), inhalt);
      }
      const ziel = join(args.at(-1), 'pruefergebnis-backend', BERICHT_PFAD);
      mkdirSync(dirname(ziel), { recursive: true });
      symlinkSync(join(fremd, 'geheim'), ziel);
      return ok();
    },
  });
  assert.deepEqual(ergebnis.neu, [VERIFY, ABDECKUNG].sort());
  assert.equal(ergebnis.abgelegt(`pruefergebnis-backend/${BERICHT_PFAD}`), null);
});

test('Angriff: das Kit bekommt kein Token aus der Umgebung', () => {
  const umgebung = kitUmgebung({ PATH: '/bin', GITHUB_RUN_ID: '5', GITHUB_TOKEN: 'x', GH_TOKEN: 'x', TBX_TOKEN: 'x' });
  assert.deepEqual(umgebung, { PATH: '/bin', GITHUB_RUN_ID: '5' });
});

// --- kit-holen (E1) -------------------------------------------------------------------------------

/** Fährt die Kommandozeile und sammelt die Ausgabe. */
function kommando(argv, umgebung = {}) {
  let text = '';
  const exit = laufen(argv, { ausgabe: (stueck) => { text += stueck; }, ...umgebung });
  return { exit, text };
}

test('kit-holen holt genau den festen Commit aus dem öffentlichen Repository', (t) => {
  assert.deepEqual(KIT_QUELLE, {
    adresse: 'https://github.com/mannewolff/ki-workflow-kit.git', commit: '20be9e603dd63a7cd76ee359236e030213a87b5e',
  });
  const aufrufe = [];
  const ordner = leererOrdner(t);
  const { exit, text } = kommando(['kit-holen', ordner], {
    git: (...args) => {
      aufrufe.push(args.slice(2).join(' '));
      return gitDoppel()(...args);
    },
  });
  assert.equal(exit, 0, text);
  assert.ok(aufrufe.includes(`fetch --quiet --depth 1 ${KIT_QUELLE.adresse} ${KIT_QUELLE.commit}`), aufrufe.join('\n'));
  assert.ok(aufrufe.at(-1).endsWith(KIT_QUELLE.commit));
});

test('kit-holen legt den Baum des Commits mit echtem Git ab', (t) => {
  const quelle = leererOrdner(t);
  const git = (...args) => {
    const { status, stdout, stderr } = spawnSync('git', ['-C', quelle, '-c', 'user.name=Test', '-c', 'user.email=test@example.org', ...args], { encoding: 'utf-8' });
    assert.equal(status, 0, stderr);
    return stdout.trim();
  };
  git('init', '--quiet');
  schreiben(join(quelle, 'kit/checks.mjs'), '// Kit\n');
  git('add', '.');
  git('-c', 'commit.gpgsign=false', 'commit', '--quiet', '--no-verify', '-m', 'Kit');
  const ordner = join(leererOrdner(t), 'neu');
  const { exit, text } = kommando(['kit-holen', ordner], { quelle: { adresse: quelle, commit: git('rev-parse', 'HEAD') } });
  assert.equal(exit, 0, text);
  assert.equal(readFileSync(join(ordner, 'kit/checks.mjs'), 'utf-8'), '// Kit\n');
});

test('kit-holen endet bei jedem Fehler mit Exit 1 und Grund', (t) => {
  const belegt = leererOrdner(t);
  writeFileSync(join(belegt, 'da'), '');
  const faelle = [
    [['kit-holen', leererOrdner(t)], { git: gitDoppel({ ohneKit: gescheitert('fatal: kein Netz') }) }, /kein Netz/],
    [['kit-holen', leererOrdner(t)], { git: () => ({ status: null, stderr: '', error: new Error('spawnSync git ETIMEDOUT') }) }, /ETIMEDOUT/],
    [['kit-holen', leererOrdner(t)], { git: () => ok() }, /kit\/checks\.mjs fehlt/],
    [['kit-holen', belegt], { git: gitDoppel() }, /nicht leer/],
    [['kit-holen'], {}, /Aufruf/],
    [['sonstwas', belegt], {}, /Aufruf/],
    [[], {}, /Aufruf/],
  ];
  for (const [argv, umgebung, grund] of faelle) {
    const { exit, text } = kommando(argv, umgebung);
    assert.equal(exit, 1, argv.join(' '));
    assert.match(text, grund);
  }
});

// --- Prüfjob: übernehmen (E5, E9) -----------------------------------------------------------------

const JACOCO_TEXT = '<?xml version="1.0"?><report name="kanban-kit"></report>\n';
const jobVon = (kommando) => Object.keys(JOBS).find((job) => JOBS[job].includes(kommando));

/** Übernimmt im Job von `kommando`, was `fahren` abgelegt hat, in ein leeres Projekt. */
function imJob(t, kommando, { temp }, { stand = HEAD, wurzel = leererOrdner(t), env = { RUNNER_TEMP: temp } } = {}) {
  const job = jobVon(kommando);
  const auftrag = uebernehmen({ job, kommandos: JOBS[job], stand, wurzel, env });
  return {
    job,
    auftrag,
    wurzel,
    env,
    da: (pfad) => existsSync(join(wurzel, pfad)),
    json: (pfad) => jsonVon(join(wurzel, pfad)),
    pruefung: (k = kommando) => auftrag.pruefungen.find((p) => p.kommando === k),
  };
}

/** Eine Entscheidung, die alles behält. */
const allesBehalten = (t, artefakte = artefakteVon({ rot: [] })) => fahren(t, { artefakte });

function ersetzen(pfad, aendern) {
  schreiben(pfad, aendern(jsonVon(pfad)));
}

test('ein Job übernimmt Herkunft, Grund und Dateien der behaltenen Prüfungen', (t) => {
  const { pruefung, auftrag, wurzel, json } = imJob(t, VERIFY, allesBehalten(t));
  assert.deepEqual(auftrag.pruefungen.map((p) => p.kommando), JOBS.backend);
  assert.deepEqual(pruefung(), {
    kommando: VERIFY, behalten: true, grund: pruefung().grund, lauf: LAUF, commit: GEMESSEN, commitZeit: ZEIT, dauerMs: 60_000,
  });
  assert.match(pruefung().grund, /1001/);
  assert.equal(readFileSync(join(wurzel, BERICHT_PFAD), 'utf-8'), JACOCO_TEXT);
  assert.deepEqual(json(ABDECKUNG_PFAD), { stand: GEMESSEN, stellen: 1, karten: [{ nummer: 8 }] }, 'mit den Karten, die nur der Job board kennt');
});

test('was neu läuft, bringt keine Datei mit', (t) => {
  const { pruefung, da } = imJob(t, VERIFY, fahren(t, { geaendert: ['src/main/java/A.java'] }));
  for (const kommando of JOBS.backend) assert.equal(pruefung(kommando).behalten, false);
  assert.match(pruefung().grund, /Bereich backend, doku beruehrt/);
  assert.equal(pruefung().dauerMs, 60_000, 'die erwartete Dauer bleibt bekannt');
  assert.ok(!da(BERICHT_PFAD) && !da(ABDECKUNG_PFAD));
});

test('eine Übernahme lässt die Einträge anderer Prüfungen stehen', (t) => {
  const wurzel = leererOrdner(t);
  const andere = { stand: HEAD, quote: 88, karten: [{ nummer: 3 }] };
  schreiben(join(wurzel, MUTATION_PFAD), { 'aenderung backend': andere });
  const { json } = imJob(t, VOLLAUF, allesBehalten(t), { wurzel });
  assert.deepEqual(json(MUTATION_PFAD), {
    'aenderung backend': andere, 'vollauf backend': { stand: GEMESSEN, quote: 98.5, karten: [{ nummer: 7 }] },
  });
});

test('ein schon einmal übernommener Eintrag trägt seine Karten selbst und braucht den Job board nicht', (t) => {
  const artefakte = artefakteVon({ rot: [] });
  artefakte.backend[ABDECKUNG_PFAD] = artefakte.board[ABDECKUNG_PFAD];
  delete artefakte.board;
  const { pruefung, json } = imJob(t, ABDECKUNG, allesBehalten(t, artefakte));
  assert.equal(pruefung().behalten, true);
  assert.deepEqual(json(ABDECKUNG_PFAD), artefakte.backend[ABDECKUNG_PFAD]);
});

test('ohne Eintrag im vorigen Lauf entsteht keiner', (t) => {
  const artefakte = artefakteVon({ rot: [] });
  delete artefakte.board;
  delete artefakte.backend[ABDECKUNG_PFAD];
  artefakte['mutation-backend'][MUTATION_PFAD] = { 'sonstige pruefung': {} };
  const ablage = allesBehalten(t, artefakte);
  for (const kommando of [ABDECKUNG, AENDERUNG, VOLLAUF]) {
    const { pruefung, da } = imJob(t, kommando, ablage);
    assert.equal(pruefung().behalten, true, kommando);
    assert.ok(!da(ABDECKUNG_PFAD) && !da(MUTATION_PFAD), kommando);
  }
});

test('ohne gültige Entscheidung laufen alle Prüfungen des Jobs, mit Grund', (t) => {
  const datei = ({ ablage }) => join(ablage, 'entscheidung.json');
  const faelle = [
    ['fehlt', (e) => rmSync(datei(e)), {}, /Entscheidung fehlt/],
    ['unlesbar', (e) => writeFileSync(datei(e), '{ halb\nmehr'), {}, /Entscheidung.* nicht lesbar/],
    ['fremde Form', (e) => writeFileSync(datei(e), '[]'), {}, /Entscheidung.* nicht lesbar/],
    ['anderer Commit', () => {}, { stand: GEMESSEN }, /anderen Commit/],
    ['kein Ablageort', () => {}, { env: {} }, /RUNNER_TEMP/],
  ];
  for (const [fall, stoeren, umgebung, grund] of faelle) {
    const ergebnis = allesBehalten(t);
    stoeren(ergebnis);
    for (const job of Object.keys(JOBS)) {
      const { auftrag, wurzel } = imJob(t, JOBS[job][0], ergebnis, umgebung);
      assert.deepEqual(auftrag.pruefungen.map((p) => p.kommando), JOBS[job], fall);
      for (const p of auftrag.pruefungen) {
        assert.equal(p.behalten, false, fall);
        assert.match(p.grund, grund, fall);
        assert.doesNotMatch(p.grund, /\p{Cc}/u, fall);
      }
      assert.deepEqual(readdirSync(wurzel), [], fall);
      // Das Gerüst gilt nur zusammen mit der Entscheidung: Allein nennt es seinen Commit nicht.
      assert.match(grundlageSchreiben(auftrag, [], { wurzel }), grund, fall);
    }
  }
});

test('eine Prüfung ohne gültige Angabe in der Entscheidung läuft neu, die übrigen bleiben', (t) => {
  const faelle = [
    ['fehlt', (e) => ({ ...e, pruefungen: e.pruefungen.filter((p) => p.kommando !== VERIFY) }), /nennt sie nicht/],
    ...[{ lauf: 1001 }, { lauf: '../1' }, { commit: 'abc' }, { commitZeit: null }].map((felder) => [
      JSON.stringify(felder),
      (e) => ({ ...e, pruefungen: e.pruefungen.map((p) => (p.kommando === VERIFY ? { ...p, ...felder } : p)) }),
      /Herkunft/,
    ]),
  ];
  for (const [fall, aendern, grund] of faelle) {
    const ergebnis = allesBehalten(t);
    ersetzen(join(ergebnis.ablage, 'entscheidung.json'), aendern);
    const { pruefung, da } = imJob(t, VERIFY, ergebnis);
    assert.equal(pruefung().behalten, false, fall);
    assert.match(pruefung().grund, grund, fall);
    assert.equal(da(BERICHT_PFAD), false, fall);
    assert.equal(pruefung(ABDECKUNG).behalten, true, fall);
  }
  const ohneStand = allesBehalten(t);
  ersetzen(join(ohneStand.ablage, 'entscheidung.json'), (e) => ({ ...e, laeufe: {} }));
  assert.match(imJob(t, VERIFY, ohneStand).pruefung().grund, /Herkunft/);
});

test('eine gescheiterte Übernahme lässt nur die betroffene Prüfung neu laufen', (t) => {
  const abgelegt = (job, pfad) => ({ ablage }) => join(ablage, `pruefergebnis-${job}`, pfad);
  const bericht = abgelegt('backend', BERICHT_PFAD);
  const abdeckung = abgelegt('board', ABDECKUNG_PFAD);
  const mutation = abgelegt('board', MUTATION_PFAD);
  const gedaechtnis = abgelegt('mutation-backend', GEDAECHTNIS_PFAD);
  const faelle = [
    ['Bericht fehlt', VERIFY, (e) => rmSync(bericht(e)), /jacoco\.xml/],
    ['Bericht halb', VERIFY, (e) => writeFileSync(bericht(e), '<report>'), /jacoco\.xml/],
    ['Ziel belegt', VERIFY, (_e, wurzel) => writeFileSync(join(wurzel, 'target'), ''), /./],
    ['Eintrag unlesbar', ABDECKUNG, (e) => writeFileSync(abdeckung(e), '{ halb'), /abdeckungsdurchlass\.json/],
    ['Eintrag kein Objekt', ABDECKUNG, (e) => writeFileSync(abdeckung(e), '7'), /abdeckungsdurchlass\.json/],
    ['Eintrag zu anderem Stand', ABDECKUNG, (e) => ersetzen(abdeckung(e), (d) => ({ ...d, stand: HEAD })), /Commit der Messung/],
    ['Eintrag ohne Form', VOLLAUF, (e) => writeFileSync(mutation(e), '{"vollauf backend": null}'), /Commit der Messung/],
    // Ohne Karten hat der Job board sie nie angelegt; behalten gingen die Mängel verloren.
    ['Karten nie angelegt', ABDECKUNG, (e) => rmSync(abdeckung(e)), /Karten/],
    ['lokale Datei unlesbar', VOLLAUF, (_e, wurzel) => schreiben(join(wurzel, MUTATION_PFAD), '{ halb'), /mutationsdurchlass\.json/],
    ['Gedächtnis fehlt', VOLLAUF, (e) => rmSync(gedaechtnis(e)), /mutationsvollauf-backend\.json/],
    ['Gedächtnis zu anderem Stand', VOLLAUF, (e) => ersetzen(gedaechtnis(e), (d) => ({ ...d, stand: HEAD })), /Commit der Messung/],
  ];
  for (const [fall, kommando, stoeren, grund] of faelle) {
    const ergebnis = allesBehalten(t);
    const wurzel = leererOrdner(t);
    stoeren(ergebnis, wurzel);
    const { auftrag, pruefung } = imJob(t, kommando, ergebnis, { wurzel });
    assert.deepEqual(auftrag.pruefungen.filter((p) => !p.behalten).map((p) => p.kommando), [kommando], fall);
    assert.match(pruefung().grund, /^Übernahme aus dem Lauf 1001 gescheitert: /, fall);
    assert.match(pruefung().grund, grund, fall);
  }
});

test('Angriff: eine Verknüpfung in der Ablage wird nicht verfolgt', (t) => {
  const fremd = join(leererOrdner(t), 'geheim');
  writeFileSync(fremd, '<report></report>');
  const ergebnis = allesBehalten(t);
  const ziel = join(ergebnis.ablage, 'pruefergebnis-backend', BERICHT_PFAD);
  rmSync(ziel);
  symlinkSync(fremd, ziel);
  const { pruefung, da } = imJob(t, VERIFY, ergebnis);
  assert.equal(pruefung().behalten, false);
  assert.equal(da(BERICHT_PFAD), false);
});

test('das Gedächtnis eines behaltenen Vollaufs ersetzt das geladene erst auf eigenen Aufruf', (t) => {
  const wurzel = leererOrdner(t);
  const geladen = { stand: 'c'.repeat(40), mutanten: [{ alt: true }] };
  schreiben(join(wurzel, GEDAECHTNIS_PFAD), geladen);
  const ergebnis = allesBehalten(t);
  const { pruefung, job, env, json } = imJob(t, VOLLAUF, ergebnis, { wurzel });
  assert.equal(pruefung().behalten, true);
  assert.deepEqual(json(GEDAECHTNIS_PFAD), geladen, 'die Änderungsprüfung liest noch das geladene');

  assert.equal(gedaechtnisUebernehmen(pruefung(), { job, wurzel, env }), null);
  assert.deepEqual(json(GEDAECHTNIS_PFAD), { stand: GEMESSEN, mutanten: [] });

  rmSync(join(ergebnis.ablage, 'pruefergebnis-mutation-backend', GEDAECHTNIS_PFAD));
  assert.match(gedaechtnisUebernehmen(pruefung(), { job, wurzel, env }), /^Übernahme aus dem Lauf 1001 gescheitert: .*fehlt/);
});

// --- Prüfjob: Grundlage (E3, E6) ------------------------------------------------------------------

const EIGENER_LAUF = testdaten('geruest').lauf;

test('die Grundlage nennt je Prüfung ihre Messung, bei roter Frist den jetzigen Lauf', (t) => {
  const artefakte = artefakteVon({ rot: [] });
  const frueher = { hashes: { 'README.md': 'frueher' }, ohneBlobs: {}, rest: 'r' };
  for (const p of artefakte.backend[ERGEBNIS_PFAD].pruefungen) p.lauf = '900';
  for (const e of artefakte.backend[GRUNDLAGE_PFAD].laufen) e.lauf = '900';
  artefakte.backend[GRUNDLAGE_PFAD].laeufe['900'] = frueher;
  const ergebnis = fahren(t, { artefakte, antwort: (a) => ({ ...a, pruefungen: a.pruefungen.map((p) => ({ ...p, behalten: true, lauf: p.lauf ?? '900' })) }) });
  const { auftrag, wurzel, json } = imJob(t, VERIFY, ergebnis);
  const mitUrteil = (urteile) => auftrag.pruefungen.map((p, nr) => ({ ...p, urteil: urteile[nr] }));

  assert.equal(grundlageSchreiben(auftrag, mitUrteil(['gruen', 'rot']), { wurzel }), null);
  const { laufen, laeufe, ...rest } = json(GRUNDLAGE_PFAD);
  assert.deepEqual(laufen, [
    { cmd: VERIFY, ergebnis: 'gruen', dauerMs: 60_000, lauf: '900' },
    { cmd: ABDECKUNG, ergebnis: 'rot', dauerMs: 60_000, lauf: EIGENER_LAUF },
  ]);
  const { laufen: leer, laeufe: eigener, ...geruest } = testdaten('geruest');
  assert.deepEqual(leer, []);
  assert.deepEqual(laeufe, { ...eigener, 900: frueher });
  assert.deepEqual(rest, geruest, 'alles Übrige kommt unverändert aus dem Gerüst');

  // Ohne Urteil, etwa nach einem Abbruch, fehlt die Prüfung.
  assert.equal(grundlageSchreiben(auftrag, [{ kommando: VERIFY, behalten: false, dauerMs: 5 }, { ...mitUrteil(['', 'gruen'])[1], behalten: false }], { wurzel }), null);
  assert.deepEqual(json(GRUNDLAGE_PFAD).laufen, [{ cmd: ABDECKUNG, ergebnis: 'gruen', dauerMs: 60_000, lauf: EIGENER_LAUF }]);
  assert.deepEqual(json(GRUNDLAGE_PFAD).laeufe, eigener);
});

test('ohne Gerüst entsteht keine Grundlage, der Aufrufer erfährt den Grund, und behalten wird trotzdem', (t) => {
  const faelle = {
    fehlt: (pfad) => rmSync(pfad),
    unlesbar: (pfad) => writeFileSync(pfad, '{ halb'),
    'fremde Form': (pfad) => ersetzen(pfad, (g) => ({ ...g, fassung: 2 })),
    'ohne eigenen Stand': (pfad) => ersetzen(pfad, (g) => ({ ...g, laeufe: {} })),
  };
  for (const [fall, stoeren] of Object.entries(faelle)) {
    const ergebnis = allesBehalten(t);
    stoeren(join(ergebnis.ablage, 'geruest.json'));
    const wurzel = leererOrdner(t);
    schreiben(join(wurzel, GRUNDLAGE_PFAD), 'von früher');
    const { auftrag, pruefung, da } = imJob(t, VERIFY, ergebnis, { wurzel });
    assert.equal(pruefung().behalten, true, fall);
    assert.match(grundlageSchreiben(auftrag, [{ ...pruefung(), urteil: 'gruen' }], { wurzel }), /Gerüst/, fall);
    assert.equal(da(GRUNDLAGE_PFAD), false, fall);
  }
});

test('lässt sich die Grundlage nicht schreiben, kommt der Grund zurück statt eines Abbruchs', (t) => {
  const { auftrag, wurzel } = imJob(t, VERIFY, allesBehalten(t));
  writeFileSync(join(wurzel, 'pruefergebnis'), '');
  assert.match(grundlageSchreiben(auftrag, [], { wurzel }), /\S/);
});

// --- Abläufe über mehrere Läufe, mit dem Doppel und dem echten Kit ---------------------------------
//
// Eine Welt liefert `festschreiben(dateien)` (neuer Commit mit diesen Änderungen, liefert `commit` und
// `zeit`), `git` und `kit(lauf)`. Entscheidung, Prüfjobs und `board` fahren die Skripte selbst; eingespeist
// sind nur GitHub, das Board und die Kommandos der Prüfungen. Die Abdeckungsprüfung urteilt wirklich.

function doppelWelt() {
  const hashes = { ...VORHER };
  let stand = { commit: '0'.repeat(40), zeit: ZEIT };
  let nummer = 0;
  return {
    festschreiben(dateien) {
      nummer += 1;
      for (const datei of dateien) hashes[datei] = `stand-${nummer}`;
      stand = { commit: String(nummer).repeat(40), zeit: ZEIT + nummer * 60 };
      return stand;
    },
    git: (...args) => {
      if (args[0] === 'rev-parse') return ok(`${stand.commit}\n`);
      return args[0] === 'log' ? ok(`${stand.zeit}\n`) : gitDoppel()(...args);
    },
    kit: (lauf) => kitDoppel({
      commit: stand.commit,
      hashes: { ...hashes },
      geruest: (g) => ({ ...g, lauf, laeufe: { [lauf]: { ...g.laeufe[LAUF], hashes: { ...hashes } } } }),
    }),
  };
}

const ohneVariablen = (muster) => Object.fromEntries(Object.entries(process.env).filter(([name]) => !muster.test(name)));

/** Ein Wegwerf-Repository mit der Einstellung dieses Projekts und das Kit aus `ordner`. */
function echteWelt(t, ordner) {
  const kit = join(ordner, 'kit');
  assert.ok(existsSync(join(kit, 'checks.mjs')), `KIT_PRUEFFASSUNG nennt ${ordner}, dort fehlt kit/checks.mjs`);
  const repo = leererOrdner(t);
  let zeit = ZEIT;
  // Ein Git-Hook, der die Tests startet, setzt GIT_DIR und GIT_INDEX_FILE auf das Projekt.
  const git = (...args) => spawnSync('git', [
    '-c', 'user.name=Test', '-c', 'user.email=test@example.org', '-c', 'commit.gpgsign=false', '-c', 'core.hooksPath=/dev/null', ...args,
  ], { cwd: repo, encoding: 'utf-8', env: { ...ohneVariablen(/^GIT_/), GIT_AUTHOR_DATE: `${zeit} +0000`, GIT_COMMITTER_DATE: `${zeit} +0000` } });
  const sicher = (...args) => {
    const { status, stdout, stderr } = git(...args);
    assert.equal(status, 0, stderr);
    return stdout.trim();
  };
  const festschreiben = (dateien) => {
    zeit += 60;
    for (const datei of dateien) schreiben(join(repo, datei), `Stand ${zeit}\n`);
    sicher('add', '--all');
    sicher('commit', '--quiet', '--allow-empty', '-m', 'Stand');
    return { commit: sicher('rev-parse', 'HEAD'), zeit: Number(sicher('log', '-1', '--format=%ct')) };
  };
  sicher('init', '--quiet', '--initial-branch', 'main');
  schreiben(join(repo, '.claude/workflow.config.json'), lies('.claude/workflow.config.json'));
  schreiben(join(repo, '.gitignore'), lies('.gitignore'));
  festschreiben([]);
  sicher('update-ref', 'refs/remotes/origin/main', 'HEAD');
  return {
    festschreiben,
    git: (...args) => {
      if (args[0] !== '-C') return git(...args);
      if (args[2] === 'checkout') symlinkSync(kit, join(args[1], 'kit'));
      return ok();
    },
    kit: (lauf) => (geholt, args) => spawnSync(process.execPath, [join(geholt, 'kit/checks.mjs'), ...args], {
      cwd: repo, encoding: 'utf-8', env: { ...kitUmgebung(ohneVariablen(/^(?:GIT_|KIT_|CI_)/)), GITHUB_RUN_ID: lauf },
    }),
  };
}

const JAVA = 'src/main/java/org/mwolff/manban/card/Card.java';
const ABGELEGT = [ERGEBNIS_PFAD, GRUNDLAGE_PFAD, MUTATION_PFAD, ABDECKUNG_PFAD, GEDAECHTNIS_PFAD, BERICHT_PFAD];
/** Das Gedächtnis vom Hauptzweig, das der Job vor seinen Prüfungen lädt. */
const GELADEN = { stand: 'c'.repeat(40), mutanten: [] };

/** Ein JaCoCo-Bericht mit einer Lücke in JAVA, gemessen kurz nach dem Commit. */
const jacocoVon = ({ commit, zeit }) => `<report name="${commit}"><sessioninfo id="s" start="${zeit * 1000 + 500}" dump="${zeit * 1000 + 900}"/>`
  + '<package name="org/mwolff/manban/card"><sourcefile name="Card.java"><line nr="7" mi="1" ci="0" mb="0" cb="0"/></sourcefile></package>'
  + '<counter type="LINE" missed="1" covered="199"/></report>\n';

/** Schreibt, was eine grüne Prüfung im Betrieb hinterlässt, und liefert ihren Exit-Code; Karten kennt der Job nicht. */
function messen(kommando, { wurzel, env, empfange, stand, git }) {
  if (kommando === VERIFY) schreiben(join(wurzel, BERICHT_PFAD), jacocoVon(stand));
  if (kommando === ABDECKUNG) {
    return abdeckungLaufen([], { cwd: wurzel, env, git, ausgabe: (text) => empfange('stdout', text), karten: () => assert.fail('kein Auftrag ans Board') });
  }
  if ([AENDERUNG, VOLLAUF].includes(kommando)) {
    const pfad = join(wurzel, MUTATION_PFAD);
    schreiben(pfad, {
      ...(existsSync(pfad) ? jsonVon(pfad) : {}),
      [kommando.split(' ').slice(2).join(' ')]: {
        stand: stand.commit, datum: '2026-12-14T12:00:00.000Z', quote: 97.5, sperrschwelle: 80,
        stellen: [{ datei: JAVA, zeile: 3, mutator: 'MathMutator', ersetzung: 'minus' }], karten: [],
      },
    });
  }
  if (kommando === VOLLAUF) schreiben(join(wurzel, GEDAECHTNIS_PFAD), { stand: stand.commit, mutanten: [] });
  return 0;
}

function projekt(t) {
  const wurzel = leererOrdner(t);
  schreiben(join(wurzel, '.claude/workflow.config.json'), lies('.claude/workflow.config.json'));
  return wurzel;
}

const artefaktAus = (wurzel) => Object.fromEntries(ABGELEGT.filter((pfad) => existsSync(join(wurzel, pfad)))
  .map((pfad) => [pfad, readFileSync(join(wurzel, pfad), 'utf-8')]));

const blockAus = (text) => text.slice(text.lastIndexOf(`${BERICHT_KOPF}\n`)).split('\n').slice(1).filter(Boolean);

/** Fährt einen Prüfjob mit dem Treiber; `gestartet` nennt je gefahrener Prüfung ihre Umgebung und das Gedächtnis, das sie vorfand. `abbruchBei` nennt die Prüfung, während der GitHub den Lauf abbricht. */
async function jobFahren(t, job, { env, rot, stand, git, abbruchBei }) {
  const wurzel = projekt(t);
  if (job === 'mutation-backend') schreiben(join(wurzel, GEDAECHTNIS_PFAD), GELADEN);
  const gestartet = [];
  const signale = new EventEmitter();
  let uhr = 0;
  let text = '';
  const exit = await treiber([job], {
    wurzel,
    env: { ...env, PRUEFUNG_BOARD_UEBERGABE: '1', GITHUB_ACTIONS: 'true', GITHUB_EVENT_NAME: 'push' },
    git,
    signale,
    jetzt: () => { uhr += 60_000; return uhr; },
    ausgabe: (stueck) => { text += stueck; },
    starte: async (kommando, { env: umgebung, empfange }) => {
      gestartet.push({ kommando, env: umgebung, gedaechtnis: existsSync(join(wurzel, GEDAECHTNIS_PFAD)) ? jsonVon(join(wurzel, GEDAECHTNIS_PFAD)) : null });
      if (kommando === abbruchBei) signale.emit('SIGTERM');
      const code = rot.includes(kommando) ? 1 : messen(kommando, { wurzel, env: umgebung, empfange, stand, git });
      return { code, signal: null, fehler: null };
    },
  });
  return { exit, text, block: blockAus(text), gestartet, artefakt: artefaktAus(wurzel), wurzel };
}

/** Fährt den Job `board` über die Artefakte der Prüfjobs. */
function boardFahren(t, artefakte, { env, git, lauf, ueberfaellig }) {
  const ordner = leererOrdner(t);
  const wurzel = projekt(t);
  artefakteAblegen(ordner, artefakte);
  const auftraege = [];
  let text = '';
  const exit = boardLaufen([ordner], {
    wurzel,
    env,
    git: (...args) => (args[0] === 'ls-files' ? ok(`${JAVA}\0`) : git(...args)),
    ausgabe: (stueck) => { text += stueck; },
    karten: (auftrag) => {
      auftraege.push(auftrag);
      if (auftrag.auftrag === 'liegezeit') return { ueberfaellig };
      return { karten: [{ pfad: JAVA, art: 'neu', nummer: Number(lauf), neueStellen: 1 }] };
    },
  });
  return { exit, text, block: blockAus(text), auftraege, artefakt: artefaktAus(wurzel) };
}

function artefakteAblegen(ordner, artefakte) {
  for (const [job, dateien] of Object.entries(artefakte)) {
    for (const [pfad, inhalt] of Object.entries(dateien)) schreiben(join(ordner, `pruefergebnis-${job}`, pfad), inhalt);
  }
}

/** Je Job die Prüfungen, die er startet, gegen die Entscheidung und gegen die Grundlagen, die entstehen. */
function jobsPruefen(jobs, { entscheidung }) {
  const neu = entscheidung.pruefungen.filter((p) => !p.behalten).map((p) => p.kommando).sort();
  assert.deepEqual(Object.values(jobs).flatMap((j) => j.gestartet.map((g) => g.kommando)).sort(), neu, 'die Jobs starten, was angesagt war');
  const { laufen, laeufe } = zusammenfuehren(Object.values(jobs).map((j) => JSON.parse(j.artefakt[GRUNDLAGE_PFAD])));
  assert.deepEqual(laufen.map((e) => e.cmd).sort(), [...KOMMANDOS].sort(), 'jede Prüfung steht in genau einer Grundlage');
  assert.ok(laufen.every((e) => laeufe[e.lauf]), 'zu jeder Messung steht ihr Stand dabei');
}

/**
 * Fährt Läufe nacheinander auf demselben Zweig. Je Lauf: `aendern` (Dateien der Korrektur), `rot` (rote
 * Prüfungen), `ueberfaellig` (Karten über der Frist), `ohneAblage` (das Artefakt `entscheidung` fehlt) und,
 * für den Blick auf den vorigen, `status` und `vorherige` (verändert seine Artefakte).
 */
function ablauf(t, welt) {
  const laeufe = [];
  let vorige = null;
  return async ({ aendern = [], rot = [], ueberfaellig = [], ohneAblage = false, status = 'completed', vorherige = (a) => a } = {}) => {
    const stand = welt.festschreiben(aendern);
    const lauf = String(1001 + laeufe.length);
    const temp = leererOrdner(t);
    const env = { ...ENV, GITHUB_RUN_NUMBER: String(11 + laeufe.length), GITHUB_RUN_ID: lauf, RUNNER_TEMP: temp };
    const liste = laeufe.map((l, nr) => (nr === laeufe.length - 1 ? { ...l, status } : l));
    let text = '';
    assert.equal(await treiber(['entscheidung'], {
      wurzel: projekt(t), gh: githubDoppel(liste, vorige && vorherige(vorige)), git: welt.git, kit: welt.kit(lauf), env, ausgabe: (stueck) => { text += stueck; },
    }), 0);
    const entscheidung = jsonVon(join(temp, ABLAGE, 'entscheidung.json'));
    if (ohneAblage) rmSync(join(temp, ABLAGE), { recursive: true });

    const job = (name, zusatz = {}) => jobFahren(t, name, { env, rot, stand, git: welt.git, ...zusatz });
    const jobs = {};
    for (const name of Object.keys(JOBS)) jobs[name] = await job(name);
    if (!ohneAblage) jobsPruefen(jobs, { entscheidung });
    const artefakte = Object.fromEntries(Object.entries(jobs).map(([name, j]) => [name, j.artefakt]));
    const board = boardFahren(t, artefakte, { env, git: welt.git, lauf, ueberfaellig });
    artefakte.board = board.artefakt;
    vorige = artefakte;
    const exits = [...Object.values(jobs), board].map((j) => j.exit);
    laeufe.push(laufVon({ databaseId: Number(lauf), number: 11 + laeufe.length, conclusion: exits.every((e) => e === 0) ? 'success' : 'failure' }));

    const json = (name, pfad) => JSON.parse(artefakte[name][pfad]);
    const gefahren = Object.keys(JOBS).flatMap((name) => json(name, ERGEBNIS_PFAD).pruefungen);
    return {
      stand, lauf, entscheidung, zeilen: text.trimEnd().split('\n'), jobs, board, artefakte, json, job,
      neu: gefahren.filter((p) => !p.behalten).map((p) => p.kommando).sort(),
      pruefung: (kommando) => gefahren.find((p) => p.kommando === kommando),
      gestartet: (kommando) => Object.values(jobs).flatMap((j) => j.gestartet).find((g) => g.kommando === kommando),
    };
  };
}

/** Der Block für den Abschlussbericht aus den Artefakten eines Laufs. */
function berichtVon(t, { artefakte, stand }) {
  const ordner = leererOrdner(t);
  artefakteAblegen(ordner, artefakte);
  let text = '';
  const exit = abholen([ordner, stand.commit], { wurzel: projekt(t), ausgabe: (stueck) => { text += stueck; } });
  assert.equal(exit, 0, text);
  return text;
}

const APP = 'frontend/src/App.tsx';

/** Jeder Ablauf läuft gegen das Doppel und, mit KIT_PRUEFFASSUNG, gegen das echte Kit. */
const ABLAEUFE = {
  'Szenario: Korrektur nach einem roten Lauf': async (fahre, t) => {
    await fahre({ aendern: [APP, 'src/main/java/A.java'], rot: [LINT] });
    const { neu, zeilen } = await fahre({ aendern: [APP] });
    assert.deepEqual(neu, [...FRONTEND, VOLLAUF, SKRIPTTESTS].sort());
    const gelesen = wieDasKit(zeilen);
    assert.deepEqual(gelesen.neu.map((n) => n.cmd).sort(), neu);
    assert.equal(gelesen.behalten.length, 7);
  },
  'Szenario: Korrektur berührt etwas ohne Bereich': async (fahre, t) => {
    await fahre({ aendern: [APP], rot: [LINT] });
    const { neu, pruefung } = await fahre({ aendern: [APP, '.github/workflows/ci.yml'] });
    assert.equal(neu.length, 14);
    assert.match(pruefung(VERIFY).grund, /'\.github\/workflows\/ci\.yml' trifft kein Muster/);
  },
  'Szenario: Kein voriger Lauf, auf den sich der neue stützen kann': async (fahre, t) => {
    vollerLauf(await fahre({ aendern: [APP] }), /kein voriger Lauf/);
    vollerLauf(await fahre({ aendern: [APP], rot: [LINT] }), /ganz gruen/);
    vollerLauf(await fahre({ aendern: [APP], status: 'in_progress' }), /läuft noch/);
  },
  'Szenario: Ergebnisse des vorigen Laufs fehlen': async (fahre, t) => {
    await fahre({ aendern: [APP], rot: [LINT] });
    vollerLauf(await fahre({ rot: [LINT], vorherige: () => null }), /nicht abrufbar/);
    vollerLauf(await fahre({ rot: [LINT], vorherige: (a) => ({ ...a, paket: { ...a.paket, [GRUNDLAGE_PFAD]: '{ halb' } }) }), /unlesbar/);
    const { neu, pruefung } = await fahre({ vorherige: ({ backend, ...uebrige }) => uebrige });
    assert.deepEqual(neu, [LINT, VERIFY, ABDECKUNG].sort());
    assert.match(pruefung(VERIFY).grund, /kein Ergebnis/);
  },
  'Szenario: Nur die Testabdeckung war rot': async (fahre, t) => {
    const erster = await fahre({ aendern: [APP, JAVA], rot: [ABDECKUNG] });
    const zweiter = await fahre();
    assert.deepEqual(zweiter.neu, [ABDECKUNG]);
    const { wurzel, block, exit } = zweiter.jobs.backend;
    assert.deepEqual(block, [`behalten: ${VERIFY} → gruen aus Lauf ${erster.lauf}`, `gelaufen: ${ABDECKUNG} → gruen`]);
    assert.equal(exit, 0);
    assert.equal(zweiter.artefakte.backend[BERICHT_PFAD], jacocoVon(erster.stand), 'der Bericht kommt aus dem ersten Lauf');
    const { env } = zweiter.gestartet(ABDECKUNG);
    assert.equal(env.ABDECKUNG_BERICHT_ZEIT, String(erster.stand.zeit));
    assert.equal(erster.gestartet(ABDECKUNG).env.ABDECKUNG_BERICHT_ZEIT, undefined, 'lief mvn verify selbst, gilt HEAD');
    // Gegenprobe: Ohne den übergebenen Zeitpunkt ist derselbe Bericht zu alt.
    let text = '';
    const git = (...args) => (args[0] === 'log' ? ok(`${zweiter.stand.zeit}\n`) : ok());
    assert.equal(abdeckungLaufen([], { cwd: wurzel, env: { ...env, ABDECKUNG_BERICHT_ZEIT: undefined }, git, ausgabe: (s) => { text += s; } }), 1);
    assert.match(text, /älter als der geprüfte Stand/);

    const bericht = berichtVon(t, zweiter);
    assert.match(bericht, /- Behalten: mvn verify — Lauf 1001 — /);
    assert.match(bericht, /- Neu gelaufen: node scripts\/abdeckungspruefung\.mjs — .*rot/);
    assert.match(bericht, /Vollauf backend: Quote 97,50 % .* — behalten, gemessen in Lauf 1001/);
  },
  'Szenario: Karte wird zwischen zwei Läufen überfällig': async (fahre) => {
    await fahre({ aendern: [APP, JAVA], rot: [LINT] });
    const { board, json, lauf, stand, pruefung } = await fahre({ aendern: [APP], ueberfaellig: [{ nummer: 77, titel: 'alt', angelegt: '2026-12-01T00:00:00Z' }] });
    assert.equal(pruefung(ABDECKUNG).behalten, true, 'der Prüfjob kennt das Board nicht');
    assert.equal(board.exit, 1);
    for (const kommando of [ABDECKUNG, AENDERUNG]) {
      assert.ok(board.block.includes(`gelaufen: ${kommando} → rot`), board.text);
      assert.ok(!board.block.some((z) => z.startsWith(`behalten: ${kommando}`)), board.text);
      assert.ok(board.block.some((z) => z.startsWith(`Verursacher (${kommando}): Überfällige Karten`) && z.includes('#77')), board.text);
      const { urteil, lauf: urteilsLauf, commit, behalten } = json('board', ERGEBNIS_PFAD).pruefungen.find((p) => p.kommando === kommando);
      assert.deepEqual({ urteil, urteilsLauf, commit, behalten }, { urteil: 'rot', urteilsLauf: lauf, commit: stand.commit, behalten: false });
    }
    // Das Rot gilt auch für den nächsten Lauf: Er fährt die Prüfungen neu, statt sie zu behalten.
    const dritter = await fahre();
    assert.deepEqual(dritter.neu, [ABDECKUNG, AENDERUNG, VOLLAUF].sort());
    assert.match(dritter.pruefung(ABDECKUNG).grund, /rot im Job board/);
    assert.equal(dritter.board.exit, 0);
  },
  'Kette: ein Ergebnis überdauert mehrere Läufe mit Herkunft und Messwerten': async (fahre, t) => {
    const erster = await fahre({ aendern: [APP, 'src/main/java/A.java'], rot: [LINT] });
    await fahre({ aendern: [APP], rot: [LINT] });
    const dritter = await fahre({ aendern: [APP], rot: [LINT] });

    for (const kommando of [VERIFY, ABDECKUNG, AENDERUNG]) {
      const { behalten, urteil, lauf, commit, commitZeit } = dritter.pruefung(kommando);
      assert.deepEqual({ behalten, urteil, lauf, commit, commitZeit }, {
        behalten: true, urteil: 'gruen', lauf: erster.lauf, commit: erster.stand.commit, commitZeit: erster.stand.zeit,
      }, kommando);
    }
    assert.equal(dritter.artefakte.backend[BERICHT_PFAD], erster.artefakte.backend[BERICHT_PFAD]);
    assert.deepEqual(dritter.json('backend', ABDECKUNG_PFAD), erster.json('board', ABDECKUNG_PFAD));
    const mutation = dritter.json('mutation-backend', MUTATION_PFAD);
    assert.deepEqual(mutation['aenderung backend'], erster.json('board', MUTATION_PFAD)['aenderung backend']);
    assert.equal(mutation['vollauf backend'].stand, dritter.stand.commit, 'der Vollauf lief neu, sein Eintrag steht daneben');
    assert.deepEqual(Object.keys(dritter.json('backend', GRUNDLAGE_PFAD).laeufe).sort(), [erster.lauf, dritter.lauf]);

    // Ohne Änderung bleibt alles Grüne: Das Kit nimmt die fünf Grundlagen des dritten Laufs zusammen an.
    const vierter = await fahre();
    assert.deepEqual(vierter.neu, [LINT]);
    assert.equal(vierter.pruefung(ABDECKUNG).lauf, erster.lauf);
    assert.equal(vierter.pruefung(VOLLAUF).lauf, dritter.lauf);
    assert.equal(vierter.artefakte['mutation-backend'][GEDAECHTNIS_PFAD], dritter.artefakte['mutation-backend'][GEDAECHTNIS_PFAD]);
  },
};

/** Fährt den Ablauf, der wie der Test heißt. */
const mitDoppel = (t) => ABLAEUFE[t.name](ablauf(t, doppelWelt()), t);

test('Szenario: Korrektur nach einem roten Lauf', mitDoppel);
test('Szenario: Korrektur berührt etwas ohne Bereich', mitDoppel);
test('Szenario: Kein voriger Lauf, auf den sich der neue stützen kann', mitDoppel);
test('Szenario: Ergebnisse des vorigen Laufs fehlen', mitDoppel);
test('Szenario: Nur die Testabdeckung war rot', mitDoppel);
test('Szenario: Karte wird zwischen zwei Läufen überfällig', mitDoppel);
test('Kette: ein Ergebnis überdauert mehrere Läufe mit Herkunft und Messwerten', mitDoppel);

test('behaltene Prüfungen schreiben keine zweite Karte, die Frist wird je Skript einmal gefragt', async (t) => {
  const fahre = ablauf(t, doppelWelt());
  const erster = await fahre({ aendern: [APP, JAVA], rot: [LINT] });
  assert.equal(erster.board.auftraege.filter((a) => a.auftrag === 'schreiben').length, 3);
  const zweiter = await fahre();
  assert.deepEqual(zweiter.neu, [LINT]);
  assert.deepEqual(zweiter.board.auftraege.map((a) => a.auftrag), ['liegezeit', 'liegezeit']);
  assert.deepEqual(zweiter.json('board', MUTATION_PFAD), erster.json('board', MUTATION_PFAD));
});

test('ein Neustart der roten Jobs liest die Entscheidung des ersten Versuchs und fährt dieselben Prüfungen', async (t) => {
  const fahre = ablauf(t, doppelWelt());
  await fahre({ aendern: [APP, JAVA], rot: [ABDECKUNG] });
  const { job, jobs } = await fahre({ rot: [ABDECKUNG] });
  const zweiterVersuch = await job('backend');
  assert.deepEqual(zweiterVersuch.gestartet.map((g) => g.kommando), [ABDECKUNG]);
  assert.deepEqual(zweiterVersuch.block, jobs.backend.block);
  assert.deepEqual(zweiterVersuch.artefakt, jobs.backend.artefakt);
});

test('ohne das Artefakt entscheidung fahren alle fünf Jobs ihre ganze Teilmenge', async (t) => {
  const fahre = ablauf(t, doppelWelt());
  await fahre({ aendern: [APP], rot: [LINT] });
  const { jobs, entscheidung } = await fahre({ ohneAblage: true });
  assert.equal(entscheidung.pruefungen.filter((p) => !p.behalten).length, 1);
  for (const [job, { gestartet, text, exit, artefakt }] of Object.entries(jobs)) {
    assert.deepEqual(gestartet.map((g) => g.kommando), JOBS[job]);
    assert.equal(exit, 0);
    assert.equal(artefakt[GRUNDLAGE_PFAD], undefined);
    const [vorBlock] = text.split(BERICHT_KOPF);
    assert.match(vorBlock, /Der nächste Lauf kann von diesem Job nichts behalten: die Entscheidung fehlt/);
  }
});

test('bei einem Abbruch stehen die behaltenen Prüfungen in Block, Ergebnis und Grundlage, die laufende nicht', async (t) => {
  const fahre = ablauf(t, doppelWelt());
  const erster = await fahre({ aendern: [APP, JAVA], rot: [AENDERUNG] });
  const { job } = await fahre();
  const { exit, block, artefakt } = await job('mutation-backend', { abbruchBei: AENDERUNG });
  assert.equal(exit, 1);
  assert.deepEqual(block, [`behalten: ${VOLLAUF} → gruen aus Lauf ${erster.lauf}`]);
  assert.deepEqual(JSON.parse(artefakt[ERGEBNIS_PFAD]).pruefungen.map((p) => p.kommando), [VOLLAUF]);
  assert.deepEqual(JSON.parse(artefakt[GRUNDLAGE_PFAD]).laufen.map((e) => [e.cmd, e.ergebnis, e.lauf]), [[VOLLAUF, 'gruen', erster.lauf]]);
});

test('das übernommene Gedächtnis ersetzt das geladene erst nach der Änderungsprüfung', async (t) => {
  const fahre = ablauf(t, doppelWelt());
  const erster = await fahre({ aendern: [APP, JAVA], rot: [AENDERUNG] });
  const { neu, gestartet, json } = await fahre();
  assert.deepEqual(neu, [AENDERUNG]);
  assert.deepEqual(gestartet(AENDERUNG).gedaechtnis, GELADEN);
  assert.equal(json('mutation-backend', GEDAECHTNIS_PFAD).stand, erster.stand.commit);
});

const PRUEFFASSUNG = process.env.KIT_PRUEFFASSUNG;
const OHNE_KIT = 'KIT_PRUEFFASSUNG ist nicht gesetzt: Ohne das Kit am festen Commit läuft dieser Teil nicht';

for (const [name, ablaufen] of Object.entries(ABLAEUFE)) {
  test(`Ablauf mit dem echten Kit: ${name}`, { skip: PRUEFFASSUNG ? false : OHNE_KIT }, (t) => ablaufen(ablauf(t, echteWelt(t, PRUEFFASSUNG)), t));
}

test('nennt KIT_PRUEFFASSUNG einen Ordner ohne Kit, ist der Teil rot statt übersprungen', (t) => {
  assert.throws(() => echteWelt(t, leererOrdner(t)), /dort fehlt kit\/checks\.mjs/);
});
