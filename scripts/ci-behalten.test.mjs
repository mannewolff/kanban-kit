// Tests des Moduls, das entscheidet, welche grünen Ergebnisse des vorigen Laufs gelten (Issue #2417,
// Plan #2414, E1, E3, E4, E5, E10, E11, E12).
//
// Kein Test braucht das Netz oder das installierte Kit: GitHub, Git und das Kit sind eingespeist. Das
// Doppel des Kits spricht die Form der Dateien unter testdaten/kit-grundlage/, die das Kit am festen
// Commit selbst geschrieben hat.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, posix } from 'node:path';
import { fileURLToPath } from 'node:url';

import { BERICHT_PFAD } from './abdeckungspruefung.mjs';
import { ABLAGE, KIT_QUELLE, WERKZEUGE, dauerZeile, entscheiden, kitUmgebung, laufen, werkzeugeVon } from './ci-behalten.mjs';
import { ABDECKUNG_PFAD, MUTATION_PFAD } from './ci-ergebnisse.mjs';
import { ERGEBNIS_PFAD, GEDAECHTNIS_PFAD, JOBS as JOB_TABELLE, jobPruefungen } from './ci-pruefung.mjs';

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
const LINT = 'npm --prefix frontend run lint';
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
      'pruefergebnis/grundlage.json': {
        ...geruest,
        laufen: kommandos.map((cmd) => ({ cmd, ergebnis: urteil(cmd), dauerMs, lauf: LAUF })),
        laeufe: { [LAUF]: stand },
      },
    }];
  }));
  artefakte.backend[BERICHT_PFAD] = '<?xml version="1.0"?><report name="kanban-kit"></report>\n';
  artefakte.backend[ABDECKUNG_PFAD] = { stand: GEMESSEN, karten: [] };
  artefakte['mutation-backend'][MUTATION_PFAD] = { 'vollauf backend': { stand: GEMESSEN } };
  artefakte['mutation-backend'][GEDAECHTNIS_PFAD] = { stand: GEMESSEN, mutanten: [] };
  artefakte.board = { [MUTATION_PFAD]: { 'vollauf backend': { stand: GEMESSEN, karten: [{ nummer: 7 }] } } };
  return artefakte;
}

const laufVon = (felder = {}) => ({
  databaseId: Number(LAUF), number: 11, status: 'completed', conclusion: 'failure', headBranch: 'kit-pruefung-manne', event: 'push', ...felder,
});

// --- Doppel des Kits ------------------------------------------------------------------------------

const alsRegExp = (muster) => new RegExp(`^${muster.replaceAll(/[.+]/g, String.raw`\$&`).replaceAll('**', '§').replaceAll('*', '[^/]*').replaceAll('§', '.*')}$`);
const bereicheVon = (datei) => Object.entries(CONFIG.checkAreas)
  .filter(([, muster]) => muster.some((m) => alsRegExp(m).test(datei))).map(([name]) => name);

/** Die Regel des Kits im Kleinen: welche Prüfung nach einer Änderung an `geaendert` behalten wird. */
function urteilVon({ cmd, areas }, eintrag, geaendert) {
  if (!eintrag) return [false, 'kein Ergebnis in der Grundlage'];
  if (eintrag.ergebnis !== 'gruen') return [false, `kein gruenes Ergebnis (${eintrag.ergebnis})`];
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
  return { laufen: teile.flatMap((g) => g.laufen), laeufe: Object.assign({}, ...teile.map((g) => g.laeufe)) };
}

/** Ein Kit, das Gerüst und Entscheidung schreibt, wie `checks.mjs run` am festen Commit es tut. */
function kitDoppel({ geaendert = [], antwort = (a) => a, geruest = (g) => g } = {}) {
  return (_ordner, args) => {
    const wert = (schalter) => args[args.indexOf(schalter) + 1];
    assert.deepEqual(args.slice(0, 5), ['run', '--stage', 'push', '--since', 'basis']);
    if (args.includes('--baseline-out')) {
      assert.equal(wert('--part'), '99/100');
      const inhalt = geruest(testdaten('geruest'));
      if (inhalt !== null) schreiben(wert('--baseline-out'), inhalt);
      return ok('Behalten: Ausgabe des Kits — Lauf 1\n');
    }
    const hashes = { ...VORHER, ...Object.fromEntries(geaendert.map((d) => [d, 'neu'])) };
    const vorlage = { ...testdaten('entscheidung'), commit: HEAD, stand: { hashes, einstellungen: 'x' } };
    const alles = (grund) => ({
      ...vorlage, alles: grund, laeufe: {}, pruefungen: KOMMANDOS.map((cmd) => ({ cmd, behalten: false, grund, dauerMs: null })),
    });
    let ergebnis;
    try {
      const g = grundlageLesen(wert('--baseline'));
      if (!args.includes('--baseline-not-green') && g.laufen.every((e) => e.ergebnis === 'gruen')) throw new Error('Grundlage ganz gruen');
      const pruefungen = CONFIG.buildChecks.map((check) => {
        const eintrag = g.laufen.find((e) => e.cmd === check.cmd);
        const [behalten, grund] = urteilVon(check, eintrag, geaendert);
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

/** Entscheidet in einem leeren Ordner; `artefakte: null` lässt den Download scheitern. */
function fahren(t, { laeufe = [laufVon()], artefakte = artefakteVon(), git = gitDoppel(), kit, env = {}, gh, ...regeln } = {}) {
  const temp = mkdtempSync(join(tmpdir(), 'ci-behalten-'));
  t.after(() => rmSync(temp, { recursive: true, force: true }));
  const aufrufe = [];
  const github = (...args) => {
    aufrufe.push(args);
    if (args[1] === 'list') return ok(JSON.stringify(laeufe));
    if (artefakte === null) return gescheitert('no valid artifacts found to download\nmehr');
    for (const [job, dateien] of Object.entries(artefakte)) {
      for (const [pfad, inhalt] of Object.entries(dateien)) schreiben(join(args.at(-1), `pruefergebnis-${job}`, pfad), inhalt);
    }
    return ok();
  };
  const { entscheidung, zeilen } = entscheiden({
    jobs: JOBS, wurzel: temp, gh: gh ?? github, git, kit: kit ?? kitDoppel(regeln), env: { ...ENV, RUNNER_TEMP: temp, ...env },
  });
  const ablage = join(temp, ABLAGE);
  return {
    entscheidung,
    zeilen,
    aufrufe,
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

// --- Szenarien ------------------------------------------------------------------------------------

test('Szenario: Korrektur nach einem roten Lauf', (t) => {
  const { entscheidung, zeilen, neu, abgelegt, aufrufe, reste } = fahren(t, { geaendert: ['frontend/src/App.tsx'] });
  assert.deepEqual(neu, [...FRONTEND, VOLLAUF].sort());

  const gelesen = wieDasKit(zeilen);
  assert.deepEqual(gelesen.neu.map((n) => n.cmd).sort(), neu);
  assert.equal(gelesen.behalten.length, 8);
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

test('Szenario: Korrektur berührt etwas ohne Bereich', (t) => {
  const ergebnis = fahren(t, { geaendert: ['.github/workflows/ci.yml', 'frontend/src/App.tsx'] });
  assert.equal(ergebnis.neu.length, 14);
  assert.match(ergebnis.grund(VERIFY), /'\.github\/workflows\/ci\.yml' trifft kein Muster/);
  assert.equal(wieDasKit(ergebnis.zeilen).neu.length, 14);
  assert.ok(ergebnis.entscheidung.pruefungen.every((p) => p.grund !== ''));
});

test('Szenario: Kein voriger Lauf, auf den sich der neue stützen kann', (t) => {
  vollerLauf(fahren(t, { laeufe: [] }), /kein voriger Lauf/);

  const gruen = fahren(t, { laeufe: [laufVon({ conclusion: 'success' })], artefakte: artefakteVon({ rot: [] }) });
  vollerLauf(gruen, /ganz gruen/);
  assert.equal(wieDasKit(gruen.zeilen).dauer, '5 min', 'auch nach einem grünen Lauf ist die Dauer bekannt');

  vollerLauf(fahren(t, { laeufe: [laufVon({ status: 'in_progress', conclusion: null })] }), /läuft noch/);
});

test('Szenario: Ergebnisse des vorigen Laufs fehlen', (t) => {
  const ohne = fahren(t, { artefakte: null });
  vollerLauf(ohne, /nicht abrufbar.*no valid artifacts found to download$/);
  assert.equal(ohne.zeilen.at(-1), 'Dauer noch unbekannt');

  const unlesbar = artefakteVon();
  unlesbar.paket['pruefergebnis/grundlage.json'] = '{ halb';
  vollerLauf(fahren(t, { artefakte: unlesbar }), /^Grundlage grundlagen\/paket\.json unlesbar \(kein JSON\)$/);

  const { backend, ...uebrige } = artefakteVon();
  assert.ok(backend);
  const einer = fahren(t, { artefakte: uebrige });
  assert.deepEqual(einer.neu, [LINT, VERIFY, ABDECKUNG].sort());
  assert.match(einer.grund(VERIFY), /kein Ergebnis/);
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
  for (const dateien of Object.values(artefakte)) delete dateien['pruefergebnis/grundlage.json'];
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
    assert.deepEqual(neu, KOMMANDOS.filter((k) => werkzeugeVon(k).includes(datei)).sort(), datei);
    assert.ok(neu.length > 0, datei);
    for (const kommando of neu) assert.ok(grund(kommando).includes(datei), grund(kommando));
  }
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
  const grundlage = artefakte.paket['pruefergebnis/grundlage.json'];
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

function leererOrdner(t) {
  const ordner = mkdtempSync(join(tmpdir(), 'kit-holen-'));
  t.after(() => rmSync(ordner, { recursive: true, force: true }));
  return ordner;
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
