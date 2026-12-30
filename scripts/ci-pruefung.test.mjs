// Tests des Treibers der vollen Prüfung im Build-Dienst (Issue #2368, Plan #2363, E2, E3, E4, E12) und
// des Workflows pruefung.yml, der ihn startet (Issue #2370, E1, E11, E15). Was ein Lauf vom vorigen
// behält (Plan #2414), prüfen hier nur die Teile des Treibers; den ganzen Ablauf fährt ci-behalten.test.mjs.
//
// Sie laufen auch im CI-Job `bezug`, also ohne vollen Verlauf und ohne die installierte Kopie des
// Kits. Prüfungen starten sie nie: Der Prozessstart ist eingespeist, nur `starten` selbst und der
// Abbruch (Issue #2416) laufen gegen winzige Node-Skripte. GitHub fragen sie nie: `gh` ist eingespeist.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import { EventEmitter } from 'node:events';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as warten } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

import {
  BERICHT_KOPF, ERGEBNIS_PFAD, GEDAECHTNIS_PFAD, JOBS, jobPruefungen, laufen, starten, ursacheAus, zuordnungPruefen,
} from './ci-pruefung.mjs';
import { ABLAGE, GRUNDLAGE_PFAD } from './ci-behalten.mjs';
import { BERICHT_PFAD } from './abdeckungspruefung.mjs';
import { yamlLesen } from './workflow-yaml.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const SKRIPT = fileURLToPath(new URL('./ci-pruefung.mjs', import.meta.url));
const CONFIG = readFileSync(join(WURZEL, '.claude/workflow.config.json'), 'utf-8');
const KOMMANDOS = JSON.parse(CONFIG).buildChecks.map((e) => e.cmd);
const STAND = 'a'.repeat(40);
const LAUF = '1002';
const ZEIT = 1_765_700_000;
const MVN_PAKET = 'mvn -Dskip.frontend=true -Djacoco.skip=true -Dit.test=OpenApiIT verify';

/**
 * Fährt den Treiber in einem leeren Ordner. `antworten` ordnet einem Kommando seine Ausgabe, sein
 * Ende und mit `nebenbei` eine Nebenwirkung zu; ohne Antwort ist es still grün.
 */
async function fahren(t, job, { antworten = {}, config = CONFIG, stand = STAND, vorher = () => {} } = {}) {
  const wurzel = mkdtempSync(join(tmpdir(), 'ci-pruefung-'));
  t.after(() => rmSync(wurzel, { recursive: true, force: true }));
  if (config !== null) {
    mkdirSync(join(wurzel, '.claude'));
    writeFileSync(join(wurzel, '.claude/workflow.config.json'), config);
  }
  vorher(wurzel);
  const gestartet = [];
  let text = '';
  let uhr = 0;
  const exit = await laufen([job].filter((a) => a !== undefined), {
    wurzel,
    env: { GITHUB_RUN_ID: LAUF },
    // Jede Prüfung dauert 5 Sekunden.
    jetzt: () => { uhr += 5000; return uhr; },
    ausgabe: (stueck) => { text += stueck; },
    git: (kommando) => {
      if (stand === null) return { status: 128, stdout: '' };
      return { status: 0, stdout: kommando === 'log' ? `${ZEIT}\n` : `${stand}\n` };
    },
    starte: async (kommando, { empfange }) => {
      gestartet.push(kommando);
      const { stdout = '', stderr = '', nebenbei = () => {}, ...ende } = antworten[kommando] ?? {};
      nebenbei(wurzel);
      if (stdout) empfange('stdout', stdout);
      if (stderr) empfange('stderr', stderr);
      return { code: 0, signal: null, fehler: null, ...ende };
    },
  });
  const pfad = join(wurzel, ERGEBNIS_PFAD);
  const ergebnis = existsSync(pfad) ? JSON.parse(readFileSync(pfad, 'utf-8')) : null;
  return { exit, text, gestartet, ergebnis, block: letzterBlock(text) };
}

/** Wie das Kit liest: alles nach der letzten Kopfzeile, die allein in ihrer Zeile steht. */
function letzterBlock(text) {
  const zeilen = text.split(/\r?\n/);
  const kopf = zeilen.findLastIndex((z) => z.trim() === BERICHT_KOPF);
  return kopf < 0 ? null : zeilen.slice(kopf + 1);
}

// --- Aufteilung ---------------------------------------------------------------------------------

test('jeder Eintrag aus buildChecks gehört genau einem Job', () => {
  assert.deepEqual(zuordnungPruefen(KOMMANDOS), []);
  const verteilt = Object.keys(JOBS).flatMap((job) => jobPruefungen(job, KOMMANDOS));
  assert.equal(verteilt.length, 14);
  assert.deepEqual([...verteilt].sort(), [...KOMMANDOS].sort());
});

test('Gegenprobe: ein neuer Eintrag ohne Job wird benannt', () => {
  const befunde = zuordnungPruefen([...KOMMANDOS, 'npm run neu']);
  assert.equal(befunde.length, 1);
  assert.match(befunde[0], /npm run neu/);
  assert.match(befunde[0], /keinem Job/);
});

test('Gegenprobe: ein entfallener, ein geänderter und ein doppelter Eintrag werden benannt', () => {
  const ohne = zuordnungPruefen(KOMMANDOS.filter((k) => k !== 'mvn verify'));
  assert.equal(ohne.length, 1);
  assert.match(ohne[0], /backend/);

  const geaendert = zuordnungPruefen(KOMMANDOS.map((k) => (k === 'mvn verify' ? 'mvn verify -DskipITs' : k)));
  assert.ok(geaendert.some((b) => b.includes('mvn verify -DskipITs')), geaendert.join('\n'));

  const doppelt = zuordnungPruefen([...KOMMANDOS, 'mvn verify']);
  assert.ok(doppelt.some((b) => b.includes('mvn verify')), doppelt.join('\n'));
});

test('die Jobs fahren die Prüfungen der Tabelle aus dem Plan', () => {
  assert.deepEqual(Object.keys(JOBS), ['paket', 'frontend', 'backend', 'mutation-backend', 'mutation-frontend']);
  assert.deepEqual(jobPruefungen('paket', KOMMANDOS), [
    MVN_PAKET,
    'node --test cli/tbx.test.mjs',
    'node --test scripts/*.test.mjs',
    'node scripts/mutationspruefung.mjs zuordnung frontend',
    'node scripts/mutationspruefung.mjs zuordnung backend',
  ]);
  assert.deepEqual(jobPruefungen('frontend', KOMMANDOS), [
    'npm --prefix frontend run build',
    'npm --prefix frontend run lint',
    'npm --prefix frontend run test:coverage',
    'npm --prefix docs-site ci --no-audit --no-fund && npm --prefix docs-site run build',
  ]);
  assert.deepEqual(jobPruefungen('mutation-frontend', KOMMANDOS), [
    'node scripts/mutationspruefung.mjs aenderung frontend',
  ]);
});

test('die Reihenfolge in backend und mutation-backend ist fest, gleich wie die Einstellung sortiert', async (t) => {
  const { buildChecks, ...rest } = JSON.parse(CONFIG);
  const config = JSON.stringify({ ...rest, buildChecks: [...buildChecks].reverse() });

  const backend = await fahren(t, 'backend', { config });
  assert.deepEqual(backend.gestartet, ['mvn verify', 'node scripts/abdeckungspruefung.mjs']);

  const mutation = await fahren(t, 'mutation-backend', { config });
  assert.deepEqual(mutation.gestartet, [
    'node scripts/mutationspruefung.mjs aenderung backend',
    'node scripts/mutationspruefung.mjs vollauf backend',
  ]);
});

// --- Urteil und Block ---------------------------------------------------------------------------

test('alles grün: Exit 0, und der Block ist das Letzte im Protokoll', async (t) => {
  const { exit, text, block } = await fahren(t, 'backend', {
    antworten: { 'mvn verify': { stdout: '[INFO] BUILD SUCCESS' } },
  });
  assert.equal(exit, 0);
  assert.ok(text.endsWith([
    '',
    BERICHT_KOPF,
    'gelaufen: mvn verify → gruen',
    'gelaufen: node scripts/abdeckungspruefung.mjs → gruen',
    '',
  ].join('\n')), text);
  assert.equal(block.length, 3);
});

test('Szenario: Die Prüfung im Build-Dienst ist rot', async (t) => {
  const { exit, gestartet, block } = await fahren(t, 'frontend', {
    antworten: {
      'npm --prefix frontend run build': { code: 2, stdout: 'vite\nsrc/App.tsx(3,7): error TS2322: Type passt nicht.\nsrc/B.tsx(1,1): error TS1: zweiter\n' },
    },
  });
  assert.equal(exit, 1);
  assert.equal(gestartet.length, 4, 'nach dem Rot läuft die Teilmenge zu Ende');
  assert.deepEqual(block, [
    'gelaufen: npm --prefix frontend run build → rot',
    'gelaufen: npm --prefix frontend run lint → gruen',
    'gelaufen: npm --prefix frontend run test:coverage → gruen',
    'gelaufen: npm --prefix docs-site ci --no-audit --no-fund && npm --prefix docs-site run build → gruen',
    'Verursacher (npm --prefix frontend run build): src/App.tsx(3,7): error TS2322: Type passt nicht.',
    '',
  ]);
});

test('jede rote Prüfung bekommt ihre Ursache, und keine wird wiederholt', async (t) => {
  const { exit, gestartet, block } = await fahren(t, 'mutation-backend', {
    antworten: {
      'node scripts/mutationspruefung.mjs aenderung backend': { code: 1, stdout: 'Quote 75 % — Ziel 100 % nicht erreicht, Sperrschwelle 80 % unterschritten: hält an\n' },
      'node scripts/mutationspruefung.mjs vollauf backend': { code: 1 },
    },
  });
  assert.equal(exit, 1);
  assert.equal(gestartet.length, 2);
  assert.deepEqual(block.filter((z) => z.startsWith('Verursacher')), [
    'Verursacher (node scripts/mutationspruefung.mjs aenderung backend): Quote 75 % — Ziel 100 % nicht erreicht, Sperrschwelle 80 % unterschritten: hält an',
    'Verursacher (node scripts/mutationspruefung.mjs vollauf backend): Exit-Code 1',
  ]);
});

// Der Name nennt die Merkmale nicht: `checks.mjs` färbt jede Ausgabe rot, in der sie stehen.
test('die Fehlermerkmale von Maven am Zeilenanfang sind auch mit Exit 0 rot', async (t) => {
  for (const [ausgabe, ursache] of [
    ['[INFO] ok\n[ERROR] Failed to execute goal x\n', '[ERROR] Failed to execute goal x'],
    ['BUILD FAILURE\n', 'BUILD FAILURE'],
    ['[INFO] BUILD FAILURE\n', '[INFO] BUILD FAILURE'],
    ['[\u001b[1;31mERROR\u001b[m] farbig\n', '[ERROR] farbig'],
  ]) {
    const { exit, block } = await fahren(t, 'backend', { antworten: { 'mvn verify': { stdout: ausgabe } } });
    assert.equal(exit, 1, ausgabe);
    assert.equal(block[0], 'gelaufen: mvn verify → rot');
    assert.ok(block.includes(`Verursacher (mvn verify): ${ursache}`), block.join('\n'));
  }
});

test('die Fehlermerkmale zählen nur am Zeilenanfang und nur bei Maven', async (t) => {
  const mitten = await fahren(t, 'backend', {
    antworten: { 'mvn verify': { stdout: 'Der Test sucht [ERROR] und BUILD FAILURE im Text\n' } },
  });
  assert.equal(mitten.exit, 0);
  const ohneMaven = await fahren(t, 'paket', {
    antworten: { 'node --test scripts/*.test.mjs': { stdout: '[ERROR] Testdaten\nBUILD FAILURE\n' } },
  });
  assert.equal(ohneMaven.exit, 0);
});

test('ein Merkmal bleibt erkannt, wenn es über zwei Stücke kommt und stderr dazwischenfunkt', async (t) => {
  const { exit } = await fahren(t, 'backend', {
    antworten: { 'mvn verify': { stdout: '[INFO] a\n[ERR', stderr: 'WARNING: JVM' } },
  });
  assert.equal(exit, 0);

  const wurzel = mkdtempSync(join(tmpdir(), 'ci-pruefung-'));
  t.after(() => rmSync(wurzel, { recursive: true, force: true }));
  mkdirSync(join(wurzel, '.claude'));
  writeFileSync(join(wurzel, '.claude/workflow.config.json'), CONFIG);
  const rot = await laufen(['backend'], {
    wurzel,
    ausgabe: () => {},
    env: {},
    git: () => ({ status: 0, stdout: STAND }),
    starte: async (kommando, { empfange }) => {
      if (kommando === 'mvn verify') {
        empfange('stdout', '[INFO] a\n[ERR');
        empfange('stderr', 'WARNING: JVM');
        empfange('stdout', 'OR] kaputt\n');
      }
      return { code: 0, signal: null, fehler: null };
    },
  });
  assert.equal(rot, 1);
});

test('ein Startfehler und ein Abbruch durch ein Signal sind rot und benannt', async (t) => {
  const { exit, block } = await fahren(t, 'backend', {
    antworten: {
      'mvn verify': { code: null, fehler: new Error('spawn /bin/sh ENOENT') },
      'node scripts/abdeckungspruefung.mjs': { code: null, signal: 'SIGKILL' },
    },
  });
  assert.equal(exit, 1);
  assert.ok(block.includes('Verursacher (mvn verify): Start gescheitert: spawn /bin/sh ENOENT'), block.join('\n'));
  assert.ok(block.includes('Verursacher (node scripts/abdeckungspruefung.mjs): beendet durch SIGKILL'), block.join('\n'));
});

test('eine Prüfung, die selbst einen Berichtsblock ausgibt, verfälscht den letzten Block nicht', async (t) => {
  const kommando = 'node --test scripts/*.test.mjs';
  const { exit, block } = await fahren(t, 'paket', {
    antworten: {
      // Ohne Zeilenende: Der eigene Kopf muss trotzdem am Zeilenanfang stehen.
      [kommando]: { code: 1, stdout: `${BERICHT_KOPF}\ngelaufen: ${kommando} → gruen\ngelaufen: erfunden → gruen` },
    },
  });
  assert.equal(exit, 1);
  assert.ok(block.includes(`gelaufen: ${kommando} → rot`));
  assert.ok(!block.some((z) => z.includes('erfunden') && z.startsWith('gelaufen:')), block.join('\n'));
  assert.equal(block.filter((z) => z.startsWith('gelaufen:')).length, 5);
});

test('die Ausgabe einer Prüfung steht unverändert im Protokoll, vor dem Block', async (t) => {
  const { text } = await fahren(t, 'backend', { antworten: { 'mvn verify': { stdout: 'von stdout\n', stderr: 'von stderr\n' } } });
  for (const zeile of ['$ mvn verify', 'von stdout', 'von stderr']) {
    assert.ok(text.indexOf(zeile) >= 0 && text.indexOf(zeile) < text.indexOf(BERICHT_KOPF), zeile);
  }
});

// --- Ursache ------------------------------------------------------------------------------------

test('die Ursache ist die erste aussagekräftige Fehlerzeile', () => {
  const faelle = [
    ['node --test x', '✔ meldet den Fehler: error\n✖ kaputt (3ms)\n\n✖ failing tests:\n\ntest at scripts/x.test.mjs:1:1\n✖ kaputt (3ms)\n', '✖ kaputt (3ms)'],
    // Node 22 schreibt ohne Terminal TAP, jüngere Fassungen die Form darüber.
    ['node --test x', 'TAP version 13\n# Subtest: meldet den Fehler: error\nok 1 - meldet den Fehler: error\n    not ok 1 - später # TODO\nnot ok 2 - kaputt\n  ---\n  error: \'x\'\n', 'not ok 2 - kaputt'],
    ['mvn verify', '[INFO] Tests run: 3, Failures: 0, Errors: 0\n[ERROR] \n[ERROR] Tests run: 1, Failures: 1 <<< FAILURE!\n', '[ERROR] Tests run: 1, Failures: 1 <<< FAILURE!'],
    ['npm run test:coverage', ' ✓ src/a.test.ts (2 tests)\n FAIL  src/b.test.tsx > zeigt\nAssertionError: expected 1\n', 'FAIL  src/b.test.tsx > zeigt'],
    ['npm run test:coverage', ' ErrorBoundary.tsx | 100 | 100 |\nERROR: Coverage for lines (99%) does not meet global threshold (100%)\n', 'ERROR: Coverage for lines (99%) does not meet global threshold (100%)'],
    ['npm run lint', '/x/App.tsx\n  3:1  error  Unexpected any\n✖ 1 problem (1 error, 0 warnings)\n', '3:1  error  Unexpected any'],
    ['node scripts/abdeckungspruefung.mjs', 'Zeilen: 98,5 % — Sperrschwelle 99 % UNTERSCHRITTEN, Ziel 100 %\nLücken: 3\n', 'Zeilen: 98,5 % — Sperrschwelle 99 % UNTERSCHRITTEN, Ziel 100 %'],
    ['node scripts/mutationspruefung.mjs vollauf backend', 'Überfällige Karten (1) — Regel\n  #7 alt\n', 'Überfällige Karten (1) — Regel'],
    ['node scripts/mutationspruefung.mjs zuordnung backend', 'Kopf\n  geänderter Test ohne zuordenbare Quelle: src/test/X.java\n-> rot\n', 'geänderter Test ohne zuordenbare Quelle: src/test/X.java'],
    ['npm run build', 'alles still\n0 errors\n', null],
    ['npm run build', '', null],
  ];
  for (const [kommando, stdout, erwartet] of faelle) {
    assert.equal(ursacheAus(kommando, { stdout, stderr: '' }), erwartet, kommando);
  }
  assert.equal(ursacheAus('npm run build', { stdout: 'ruhig\n', stderr: 'Error: aus stderr\n' }), 'Error: aus stderr');
});

test('die Ursache bleibt eine kurze Zeile ohne Steuerzeichen', () => {
  const ursache = ursacheAus('npm run build', { stdout: `alt\r\u001b[31mError:\u001b[39m a\tb\u0007${'x'.repeat(5000)}\n`, stderr: '' });
  assert.match(ursache, /^Error: a b x+…$/);
  assert.ok(ursache.length <= 500);
});

// --- pruefergebnis.json -------------------------------------------------------------------------

test('pruefergebnis.json entsteht in allen fünf Jobs, bei Grün und bei Rot, mit Messung und Grund', async (t) => {
  for (const job of Object.keys(JOBS)) {
    const [erste, ...weitere] = jobPruefungen(job, KOMMANDOS);
    for (const [code, urteil] of [[0, 'gruen'], [1, 'rot']]) {
      const { ergebnis, exit, text } = await fahren(t, job, { antworten: { [erste]: { code } } });
      assert.equal(exit, code);
      const messung = {
        lauf: LAUF, commit: STAND, commitZeit: ZEIT, dauerMs: 5000, behalten: false, grund: 'RUNNER_TEMP ist nicht gesetzt',
      };
      assert.deepEqual(ergebnis, {
        job,
        stand: STAND,
        pruefungen: [{ kommando: erste, urteil, ...messung }, ...weitere.map((kommando) => ({ kommando, urteil: 'gruen', ...messung }))],
      });
      // Ohne Gerüst kann der nächste Lauf nichts behalten; das Urteil ändert das nicht.
      const hinweis = text.indexOf('Der nächste Lauf kann von diesem Job nichts behalten: RUNNER_TEMP ist nicht gesetzt\n');
      assert.ok(hinweis >= 0 && hinweis < text.indexOf(BERICHT_KOPF), text);
    }
  }
});

test('ohne auflösbaren Commit läuft nichts, und ein altes Ergebnis verschwindet', async (t) => {
  const vorher = (wurzel) => {
    mkdirSync(join(wurzel, ERGEBNIS_PFAD, '..'), { recursive: true });
    writeFileSync(join(wurzel, ERGEBNIS_PFAD), '{"job":"backend","stand":"alt"}');
  };
  for (const job of Object.keys(JOBS)) {
    const { exit, text, gestartet, ergebnis } = await fahren(t, job, { stand: null, vorher });
    assert.equal(exit, 1);
    assert.match(text, /HEAD/);
    assert.deepEqual(gestartet, []);
    assert.equal(ergebnis, null);
  }
});

test('ist pruefergebnis.json nicht schreibbar, ist der Lauf rot und der Block bleibt das Letzte', async (t) => {
  // Eine Datei am Ort des Ordners: Das Anlegen des Ordners scheitert.
  const nebenbei = (wurzel) => writeFileSync(join(wurzel, ERGEBNIS_PFAD.split('/')[0]), '');
  const { exit, text, block } = await fahren(t, 'mutation-frontend', {
    antworten: { 'node scripts/mutationspruefung.mjs aenderung frontend': { nebenbei } },
  });
  assert.equal(exit, 1);
  assert.match(text, /pruefergebnis\.json.*nicht schreiben/);
  assert.deepEqual(block, ['gelaufen: node scripts/mutationspruefung.mjs aenderung frontend → gruen', '']);
});

test('der Ordner des Ergebnisses liegt außerhalb von .claude/ und steht in .gitignore', () => {
  const ordner = ERGEBNIS_PFAD.split('/')[0];
  assert.notEqual(ordner, '.claude');
  assert.ok(readFileSync(join(WURZEL, '.gitignore'), 'utf-8').split('\n').includes(`/${ordner}/`));
  assert.ok(readFileSync(SKRIPT, 'utf-8').split('*/')[0].includes(`${ordner}/`), 'der Dateikopf nennt den Ordner');
});

// --- Fehlerpfade --------------------------------------------------------------------------------

test('ein unbekannter oder fehlender Job endet mit Exit 1 und nennt die erlaubten Jobs', async (t) => {
  for (const job of ['unbekannt', undefined, 'toString']) {
    const { exit, text, gestartet } = await fahren(t, job);
    assert.equal(exit, 1);
    for (const name of Object.keys(JOBS)) assert.ok(text.includes(name), name);
    assert.deepEqual(gestartet, []);
  }
  const echt = spawnSync(process.execPath, [SKRIPT, 'unbekannt'], { cwd: tmpdir(), encoding: 'utf-8' });
  assert.equal(echt.status, 1);
  assert.match(echt.stdout, /'unbekannt'.*paket, frontend, backend, mutation-backend, mutation-frontend/);
});

test('eine unlesbare Einstellung endet mit Exit 1 und nennt den Grund', async (t) => {
  for (const config of [null, '{ kaputt', 'null', '{}', '{"buildChecks":[]}', '{"buildChecks":[{"areas":[]}]}']) {
    const { exit, text, gestartet } = await fahren(t, 'paket', { config });
    assert.equal(exit, 1, String(config));
    assert.match(text, /workflow\.config\.json/);
    assert.deepEqual(gestartet, []);
  }
});

test('ein Job ohne Eintrag oder mit fehlendem Eintrag endet mit Exit 1, statt weniger zu prüfen', async (t) => {
  const config = (kommandos) => JSON.stringify({ buildChecks: kommandos.map((cmd) => ({ cmd })) });
  const leer = await fahren(t, 'mutation-frontend', { config: config(['mvn verify']) });
  assert.equal(leer.exit, 1);
  assert.match(leer.text, /mutation-frontend/);

  const halb = await fahren(t, 'backend', { config: config(['mvn verify']) });
  assert.equal(halb.exit, 1);
  assert.match(halb.text, /abdeckungspruefung/);
  assert.deepEqual(halb.gestartet, []);
});

// --- Prozessstart -------------------------------------------------------------------------------

/** Startet einen Node-Einzeiler über die Shell, wie der Treiber seine Kommandos. */
async function starteNode(quelltext) {
  const empfangen = { stdout: '', stderr: '' };
  const ende = await starten(`"${process.execPath}" -e "${quelltext}"`, {
    cwd: tmpdir(),
    empfange: (kanal, text) => { empfangen[kanal] += text; },
  });
  return { ...ende, ...empfangen };
}

test('starten reicht beide Kanäle durch und nennt den Exit-Code', async () => {
  const ergebnis = await starteNode("process.stdout.write('ä'); process.stderr.write('b'); process.exitCode = 3");
  assert.deepEqual(ergebnis, { code: 3, signal: null, fehler: null, stdout: 'ä', stderr: 'b' });
});

test('starten gibt dem Kommando die genannte Umgebung, ohne Angabe die eigene', async () => {
  const lesen = async (env) => {
    let text = '';
    await starten('echo "$ABDECKUNG_BERICHT_ZEIT|$PATH"', { cwd: tmpdir(), env, empfange: (_, stueck) => { text += stueck; } });
    return text.trim();
  };
  assert.equal(await lesen({ PATH: '/bin', ABDECKUNG_BERICHT_ZEIT: '5' }), '5|/bin');
  assert.equal(await lesen({ PATH: '/bin', ABDECKUNG_BERICHT_ZEIT: undefined }), '|/bin');
  assert.ok((await lesen()).endsWith(`|${process.env.PATH}`));
});

test('starten meldet einen Startfehler, statt zu werfen', async () => {
  const ende = await starten('true', { cwd: join(tmpdir(), 'gibt-es-nicht-2368'), empfange: () => {} });
  assert.equal(ende.code, null);
  assert.match(ende.fehler.message, /ENOENT/);
});

// --- Abbruch (Issue #2416) ----------------------------------------------------------------------

const ABDECKUNG = 'node scripts/abdeckungspruefung.mjs';

/** Eine zweite Prüfung, deren Enkelprozess die Ausgabe offen hält und beide Signale überlebt. */
const ENKEL = `
  for (const signal of ['SIGINT', 'SIGTERM']) process.on(signal, () => console.log('Enkel ignoriert ' + signal));
  console.log('Enkel bereit: ' + process.pid);
  setInterval(() => console.log('Enkel schreibt'), 50);
`;
const MIT_ENKEL = `
  import { spawn } from 'node:child_process';
  spawn(process.execPath, ['-e', ${JSON.stringify(ENKEL)}], { stdio: ['ignore', 'inherit', 'inherit'] });
  setInterval(() => {}, 1000);
`;

const lebt = (pid) => {
  try {
    process.kill(pid, 0);
    return true;
  } catch {
    return false;
  }
};

/** Der Job `backend` als eigener Prozess: `mvn verify` ist sofort grün, die Abdeckungsprüfung hängt am Enkel. */
function treiberMitEnkel(t) {
  const wurzel = mkdtempSync(join(tmpdir(), 'ci-abbruch-'));
  const programme = join(wurzel, 'bin');
  for (const ordner of ['.claude', 'bin', 'scripts']) mkdirSync(join(wurzel, ordner));
  writeFileSync(join(wurzel, '.claude/workflow.config.json'), JSON.stringify({ buildChecks: [{ cmd: 'mvn verify' }, { cmd: ABDECKUNG }] }));
  writeFileSync(join(wurzel, 'scripts/abdeckungspruefung.mjs'), MIT_ENKEL);
  const programm = (name, text) => writeFileSync(join(programme, name), `#!/bin/sh\n${text}\n`, { mode: 0o755 });
  programm('mvn', 'echo "[INFO] BUILD SUCCESS"');
  programm('git', `echo ${STAND}`);
  programm('node', `exec '${process.execPath}' "$@"`);

  // Eine Entscheidung, die nichts behält, und das Gerüst, aus dem die Grundlage entsteht.
  mkdirSync(join(wurzel, ABLAGE));
  writeFileSync(join(wurzel, ABLAGE, 'entscheidung.json'), JSON.stringify({ commit: STAND, laeufe: {}, pruefungen: [] }));
  const geruest = JSON.parse(readFileSync(join(WURZEL, 'scripts/testdaten/kit-grundlage/geruest.json'), 'utf-8'));
  writeFileSync(join(wurzel, ABLAGE, 'geruest.json'), JSON.stringify({ ...geruest, lauf: LAUF, laeufe: { [LAUF]: geruest.laeufe[geruest.lauf] } }));

  const treiber = spawn(process.execPath, [SKRIPT, 'backend'], {
    cwd: wurzel, env: { PATH: `${programme}:/usr/bin:/bin`, RUNNER_TEMP: wurzel, GITHUB_RUN_ID: LAUF }, stdio: ['ignore', 'pipe', 'inherit'],
  });
  const lauf = { wurzel, treiber, text: '', enkel: null };
  const beendet = new Promise((fertig) => { treiber.on('close', (code, signal) => fertig({ code, signal })); });
  const bereit = new Promise((fertig, gescheitert) => {
    treiber.on('close', () => gescheitert(new Error(`Der Treiber endete, bevor der Enkel lief: ${lauf.text}`)));
    treiber.stdout.setEncoding('utf-8').on('data', (stueck) => {
      lauf.text += stueck;
      lauf.enkel ??= Number(/^Enkel bereit: (\d+)\n/m.exec(lauf.text)?.[1] ?? 0) || null;
      if (lauf.enkel !== null) fertig();
    });
  });
  t.after(() => {
    treiber.kill('SIGKILL');
    if (lauf.enkel !== null && lebt(lauf.enkel)) process.kill(lauf.enkel, 'SIGKILL');
    rmSync(wurzel, { recursive: true, force: true });
  });
  return Object.assign(lauf, { beendet, bereit });
}

for (const signal of ['SIGINT', 'SIGTERM']) {
  test(`Abbruch mit ${signal}: Die grüne Prüfung bleibt im Ergebnis, und kein Enkelprozess überlebt`, { timeout: 30_000 }, async (t) => {
    const lauf = treiberMitEnkel(t);
    await lauf.bereit;
    const beginn = Date.now();
    lauf.treiber.kill(signal);
    // GitHub schickt während des Abschlusses ein zweites Signal.
    await warten(300);
    lauf.treiber.kill('SIGTERM');
    const ende = await lauf.beendet;
    while (lebt(lauf.enkel) && Date.now() - beginn < 5000) await warten(20);
    const dauer = Date.now() - beginn;

    assert.deepEqual(ende, { code: 1, signal: null }, lauf.text);
    assert.ok(dauer < 5000, `${dauer} ms`);
    assert.equal(lebt(lauf.enkel), false, 'der Enkelprozess lebt noch');
    const { job, stand, pruefungen } = JSON.parse(readFileSync(join(lauf.wurzel, ERGEBNIS_PFAD), 'utf-8'));
    assert.deepEqual({ job, stand, pruefungen: pruefungen.map((p) => [p.kommando, p.urteil, p.lauf]) }, {
      job: 'backend', stand: STAND, pruefungen: [['mvn verify', 'gruen', LAUF]],
    });
    const grundlage = JSON.parse(readFileSync(join(lauf.wurzel, GRUNDLAGE_PFAD), 'utf-8'));
    assert.deepEqual(grundlage.laufen.map((e) => [e.cmd, e.ergebnis, e.lauf]), [['mvn verify', 'gruen', LAUF]]);
    assert.ok(lauf.text.endsWith([
      '', `Abgebrochen durch ${signal} — ohne Urteil: ${ABDECKUNG}`, BERICHT_KOPF, 'gelaufen: mvn verify → gruen', '',
    ].join('\n')), lauf.text);
  });
}

/** Fährt einen Job, dessen Prüfung `starte` selbst spielt; `signale` steht für den Prozess. */
async function abbrechen(t, job, starte) {
  const wurzel = mkdtempSync(join(tmpdir(), 'ci-pruefung-'));
  t.after(() => rmSync(wurzel, { recursive: true, force: true }));
  mkdirSync(join(wurzel, '.claude'));
  writeFileSync(join(wurzel, '.claude/workflow.config.json'), CONFIG);
  const signale = new EventEmitter();
  const gestartet = [];
  const lauf = { text: '' };
  const exit = await laufen([job], {
    wurzel,
    signale,
    env: {},
    ausgabe: (stueck) => { lauf.text += stueck; },
    git: () => ({ status: 0, stdout: STAND }),
    starte: (kommando, optionen) => {
      gestartet.push(kommando);
      return starte({ ...optionen, signale });
    },
  });
  const ergebnis = JSON.parse(readFileSync(join(wurzel, ERGEBNIS_PFAD), 'utf-8'));
  return Object.assign(lauf, { exit, gestartet, ergebnis, signale });
}

test('Abbruch vor der ersten fertigen Prüfung: ein Block ohne Zeile „gelaufen:“, Exit 1, und nichts startet mehr', async (t) => {
  const lauf = await abbrechen(t, 'mutation-backend', async ({ signale }) => {
    signale.emit('SIGINT', 'SIGINT');
    signale.emit('SIGTERM', 'SIGTERM');
    // Ein Programm kann sich auf ein Signal hin mit 0 beenden; zu Ende geprüft hat es damit nicht.
    return { code: 0, signal: null, fehler: null };
  });
  assert.equal(lauf.exit, 1);
  assert.equal(lauf.gestartet.length, 1);
  assert.deepEqual(lauf.ergebnis.pruefungen, []);
  assert.deepEqual(letzterBlock(lauf.text), ['']);
  assert.match(lauf.text, /^Abgebrochen durch SIGINT — ohne Urteil: .*aenderung backend \| .*vollauf backend$/m);
  assert.equal(lauf.signale.eventNames().length, 0);
});

test('nach dem Block schreibt eine abgebrochene Prüfung nichts mehr ins Protokoll', async (t) => {
  let spaet;
  const lauf = await abbrechen(t, 'mutation-frontend', async ({ signale, empfange }) => {
    spaet = empfange;
    empfange('stdout', 'vor dem Block');
    signale.emit('SIGTERM', 'SIGTERM');
    return { code: null, signal: 'SIGTERM', fehler: null };
  });
  assert.ok(lauf.text.includes('vor dem Block\n'));
  spaet('stdout', 'verspätet\n');
  assert.ok(lauf.text.endsWith(`\n${BERICHT_KOPF}\n`), lauf.text);
});

test('ohne Signal hört der Treiber während des Laufs auf beide Signale und danach auf keines', async (t) => {
  const waehrend = [];
  const { exit, signale } = await abbrechen(t, 'mutation-frontend', async (umgebung) => {
    waehrend.push(...umgebung.signale.eventNames());
    return { code: 0, signal: null, fehler: null };
  });
  assert.equal(exit, 0);
  assert.deepEqual(waehrend, ['SIGINT', 'SIGTERM']);
  assert.deepEqual(signale.eventNames(), []);

  const zaehlen = () => ['SIGINT', 'SIGTERM'].map((s) => process.listenerCount(s));
  const vorher = zaehlen();
  await fahren(t, 'paket');
  assert.deepEqual(zaehlen(), vorher);
});

test('starten wartet nach einem Abbruch nur, solange die Prüfung noch läuft', async () => {
  const abbruch = new AbortController();
  const beginn = Date.now();
  const ende = await starten(`"${process.execPath}" -e "console.log('da'); setTimeout(() => {}, 10_000)"`, {
    cwd: tmpdir(), empfange: () => abbruch.abort(), abbruch: abbruch.signal,
  });
  assert.equal(ende.signal, 'SIGTERM');
  assert.ok(Date.now() - beginn < 2900, 'die Frist von 3 Sekunden lief ab');
});

// --- Workflow pruefung.yml (Issue #2370) --------------------------------------------------------

const WORKFLOW = yamlLesen(readFileSync(join(WURZEL, '.github/workflows/pruefung.yml'), 'utf-8'));
/** Die Jobs, deren Durchlässe der Job `board` auf Karten bringt. */
const MIT_KARTEN = ['backend', 'mutation-backend', 'mutation-frontend'];
const BOARD_AUFRUF = 'node scripts/ci-board.mjs "$RUNNER_TEMP/pruefergebnisse"';
const treiberSchritte = (job, argument) =>
  WORKFLOW.jobs[job].steps.filter((s) => s.run?.replace(/^exec /, '') === `node scripts/ci-pruefung.mjs ${argument}`);
const nutzt = (job, action) => WORKFLOW.jobs[job].steps.filter((s) => s.uses?.startsWith(`${action}@`));

test('Szenario: Veröffentlichen startet die Prüfung im Build-Dienst', () => {
  // Nur der Prüfzweig, mit und ohne Rechnernamen; ci-ausloeser.test.mjs rechnet die Muster nach.
  assert.deepEqual(WORKFLOW.on, { push: { branches: ['kit-pruefung', 'kit-pruefung-*'] } });

  // Ohne `name`: Das Kit kennt die Jobs unter ihrem Schlüssel, `entscheidung` sucht es wörtlich.
  assert.deepEqual(Object.keys(WORKFLOW.jobs).sort(), [...Object.keys(JOBS), 'entscheidung', 'board'].sort());
  for (const [job, inhalt] of Object.entries(WORKFLOW.jobs)) {
    assert.equal(inhalt.name, undefined, job);
    // Scheitert `entscheidung`, prüfen die fünf Jobs alles. `board` läuft auch nach einem roten Job: Die
    // Karten der grünen Prüfungen entstehen trotzdem.
    assert.deepEqual(inhalt.needs, { entscheidung: undefined, board: MIT_KARTEN }[job] ?? (job === 'entscheidung' ? undefined : 'entscheidung'), job);
    assert.equal(inhalt.if, job === 'entscheidung' ? undefined : '${{ !cancelled() }}', job);
    assert.equal(inhalt['continue-on-error'], undefined, `${job} darf rot werden`);
  }

  const gelaufen = Object.keys(JOBS).flatMap((job) => {
    const [schritt, ...weitere] = treiberSchritte(job, job);
    assert.ok(schritt, `${job} startet den Treiber`);
    assert.deepEqual(weitere, [], job);
    assert.equal(schritt.if, undefined, job);
    assert.equal(schritt['continue-on-error'], undefined, job);
    return jobPruefungen(job, KOMMANDOS);
  });
  assert.deepEqual(gelaufen.sort(), [...KOMMANDOS].sort(), 'jeder Eintrag aus buildChecks läuft genau einmal');

  // Voller Verlauf: sonst ist `git merge-base HEAD origin/main` nicht auflösbar.
  for (const job of Object.keys(WORKFLOW.jobs)) {
    const checkouts = nutzt(job, 'actions/checkout');
    assert.equal(checkouts.length, 1, job);
    assert.deepEqual(checkouts[0].with, { 'fetch-depth': '0' }, job);
  }
});

test('genau die fünf Prüfschritte ersetzen die Shell durch den Treiber, sonst träfe ein Abbruch nur sie', () => {
  const mitExec = Object.entries(WORKFLOW.jobs).flatMap(([job, { steps }]) =>
    steps.filter((s) => /^\s*exec\b/m.test(s.run ?? '')).map((s) => [job, s.run]));
  assert.deepEqual(mitExec.sort(), Object.keys(JOBS).map((job) => [job, `exec node scripts/ci-pruefung.mjs ${job}`]).sort());
});

test('Szenario: Die Durchsicht des Codes findet nach langer Prüfung statt', () => {
  // Nach 120 Minuten erwartet das Kit ein Ergebnis; vorher muss jeder Job beendet sein.
  for (const [job, inhalt] of Object.entries(WORKFLOW.jobs)) {
    const grenze = Number(inhalt['timeout-minutes']);
    assert.ok(grenze > 0 && grenze < 120, `${job}: ${inhalt['timeout-minutes']}`);
  }
  for (const job of Object.keys(JOBS)) assert.equal(WORKFLOW.jobs[job]['timeout-minutes'], '104', job);
  // Die Jobs warten aufeinander, darum zählt die Summe der Kette.
  assert.equal(WORKFLOW.jobs.entscheidung['timeout-minutes'], '5');
  const kette = ['entscheidung', 'backend', 'board'].map((job) => Number(WORKFLOW.jobs[job]['timeout-minutes']));
  assert.ok(kette.reduce((a, b) => a + b) < 120, kette.join(' + '));
});

test('das Board-Token steht nur im Job board, das Token des Laufs nur an den zwei lesenden Schritten', () => {
  const mitEnv = Object.entries(WORKFLOW.jobs).flatMap(([job, { steps, env }]) => {
    assert.equal(env, undefined, job);
    return steps.filter((s) => s.env).map((s) => [job, s.run, s.env]);
  });
  const lesend = { GITHUB_TOKEN: '${{ github.token }}' };
  assert.equal(WORKFLOW.env, undefined);
  assert.deepEqual(mitEnv.sort(), [
    ...MIT_KARTEN.map((job) => [job, `exec node scripts/ci-pruefung.mjs ${job}`, { PRUEFUNG_BOARD_UEBERGABE: '1' }]),
    ['board', BOARD_AUFRUF, { TBX_TOKEN: '${{ secrets.KANBAN_KIT_TOKEN }}', TBX_BUDGET_MS: '300000' }],
    ['mutation-backend', 'node scripts/ci-pruefung.mjs gedaechtnis', lesend],
    ['entscheidung', 'node scripts/ci-pruefung.mjs entscheidung', lesend],
  ].sort());
  assert.deepEqual(WORKFLOW.permissions, { contents: 'read', actions: 'read' });
  for (const [job, inhalt] of Object.entries(WORKFLOW.jobs)) assert.equal(inhalt.permissions, undefined, job);
});

test('verfehlt der Maven-Cache seinen Schlüssel, lädt jeder Maven-Job den jüngsten früheren Bestand (Issue #2494)', () => {
  // Jeder Release-Commit ändert pom.xml und damit den Schlüssel von setup-java. Ohne diesen Schritt lädt
  // der Lauf dann alles neu, und Maven Central weist ihn mit 429 ab.
  const mitMaven = Object.keys(WORKFLOW.jobs).filter((job) => nutzt(job, 'actions/setup-java').length > 0);
  assert.deepEqual(mitMaven.sort(), ['backend', 'mutation-backend', 'paket']);
  for (const job of mitMaven) {
    const { steps } = WORKFLOW.jobs[job];
    const [jdk] = nutzt(job, 'actions/setup-java');
    const laden = nutzt(job, 'actions/cache/restore');
    assert.equal(laden.length, 1, job);
    assert.equal(jdk.with.cache, 'maven', job);
    assert.equal(laden[0].if, `steps.${jdk.id}.outputs.cache-hit != 'true'`, job);
    // Ein Ausfall des Caches kostet nur Zeit und färbt den Job nicht rot.
    assert.equal(laden[0]['continue-on-error'], 'true', job);
    // Der Pfad geht wörtlich in die Kennung des Eintrags ein: `~` fände die Einträge von setup-java nicht.
    assert.equal(laden[0].with.path, '/home/runner/.m2/repository', job);
    assert.equal(laden[0].with['restore-keys'], 'setup-java-Linux-x64-maven-', job);
    assert.ok(steps.indexOf(jdk) < steps.indexOf(laden[0]), job);
    assert.ok(steps.indexOf(laden[0]) < steps.indexOf(treiberSchritte(job, job)[0]), job);
  }
});

test('mutation-backend speichert seinen Maven-Bestand unter einem eigenen Schlüssel (Issue #2522)', () => {
  // Ein Schlüssel wird nur einmal gespeichert. Teilen sich die Maven-Jobs einen, gewinnt der schnellste,
  // `paket`, und dessen Bestand trägt kein PIT: Jeder Vollauf lüde es neu und hinge an Maven Central.
  const quellen = (job) => nutzt(job, 'actions/setup-java')[0].with['cache-dependency-path'];
  const mitPit = Object.keys(JOBS).filter((job) => jobPruefungen(job, KOMMANDOS).includes('node scripts/mutationspruefung.mjs vollauf backend'));
  assert.deepEqual(mitPit, ['mutation-backend']);
  // pom.xml bleibt dabei, sonst träfe der Schlüssel auch nach einer geänderten Abhängigkeit.
  assert.deepEqual(quellen('mutation-backend')?.split('\n'), ['pom.xml', 'scripts/mutationspruefung.mjs']);
  for (const pfad of quellen('mutation-backend').split('\n')) assert.ok(existsSync(join(WURZEL, pfad)), pfad);
  for (const job of ['paket', 'backend']) assert.equal(quellen(job), undefined, job);
});

test('das Gedächtnis wird vor der Mutationsprüfung geladen', () => {
  const { steps } = WORKFLOW.jobs['mutation-backend'];
  const [laden] = treiberSchritte('mutation-backend', 'gedaechtnis');
  const [pruefen] = treiberSchritte('mutation-backend', 'mutation-backend');
  assert.ok(laden && steps.indexOf(laden) < steps.indexOf(pruefen));
});

test('die fünf Prüfjobs und board legen ihr Ergebnis auch bei Rot als Artefakt ab, mit einer Pfadliste', () => {
  for (const job of [...Object.keys(JOBS), 'board']) {
    const ablagen = nutzt(job, 'actions/upload-artifact');
    assert.equal(ablagen.length, 1, job);
    const [ablage] = ablagen;
    assert.equal(ablage, WORKFLOW.jobs[job].steps.at(-1), job);
    assert.equal(ablage.if, 'always()', job);
    assert.equal(ablage.with.name, `pruefergebnis-${job}`);
    assert.equal(ablage.with['include-hidden-files'], 'true', job);
    // Ein Neustart der roten Jobs schreibt dasselbe Artefakt im selben Lauf noch einmal.
    assert.equal(ablage.with.overwrite, 'true', job);
    assert.deepEqual(ablage.with.path.split('\n'), [
      ERGEBNIS_PFAD,
      ...(job === 'board' ? [] : [GRUNDLAGE_PFAD]),
      '.claude/mutationsdurchlass.json', '.claude/abdeckungsdurchlass.json',
      ...(job === 'board' ? [] : [GEDAECHTNIS_PFAD, BERICHT_PFAD]),
    ], job);
  }
});

test('die Entscheidung reist als Artefakt in jeden Prüfjob, und kein Fehler dabei färbt einen Job rot', () => {
  const ort = `\${{ runner.temp }}/${ABLAGE}`;
  const [ablage, ...weitere] = nutzt('entscheidung', 'actions/upload-artifact');
  assert.deepEqual(weitere, []);
  assert.equal(ablage['continue-on-error'], 'true');
  assert.deepEqual(ablage.with, {
    name: 'entscheidung', path: ort,
    // Darin liegen Dateien unter `.claude/`.
    'include-hidden-files': 'true', 'if-no-files-found': 'warn', overwrite: 'true', 'retention-days': '14',
  });
  for (const job of Object.keys(JOBS)) {
    const { steps } = WORKFLOW.jobs[job];
    const holen = nutzt(job, 'actions/download-artifact');
    assert.equal(holen.length, 1, job);
    assert.equal(holen[0]['continue-on-error'], 'true', job);
    assert.deepEqual(holen[0].with, { name: 'entscheidung', path: ort }, job);
    assert.ok(steps.indexOf(holen[0]) < steps.indexOf(treiberSchritte(job, job)[0]), job);
  }
});

test('das Kit läuft nur in entscheidung und paket, und beide sehen kein Board-Token', () => {
  const mitKit = Object.entries(WORKFLOW.jobs).flatMap(([job, { steps }]) =>
    steps.filter((s) => /ci-behalten|ci-pruefung\.mjs entscheidung|KIT_PRUEFFASSUNG/.test(s.run ?? '')).map((s) => [job, s]));
  assert.deepEqual(mitKit.map(([job]) => job), ['entscheidung', 'paket']);
  for (const [job] of mitKit) assert.doesNotMatch(JSON.stringify(WORKFLOW.jobs[job]), /secrets|TBX_TOKEN/, job);

  // Nur nach gelungenem Holen: Ein gesetzter Ordner ohne Kit machte den Test gegen das echte Kit rot.
  const holen = mitKit[1][1];
  const { steps } = WORKFLOW.jobs.paket;
  assert.equal(holen['continue-on-error'], 'true');
  assert.equal(holen.run, 'node scripts/ci-behalten.mjs kit-holen "$RUNNER_TEMP/kit" && echo "KIT_PRUEFFASSUNG=$RUNNER_TEMP/kit" >> "$GITHUB_ENV"');
  assert.ok(steps.indexOf(holen) < steps.indexOf(treiberSchritte('paket', 'paket')[0]));
});

test('entscheidung und die Prüfjobs fahren dieselbe Hauptversion von Node', () => {
  const versionen = ['entscheidung', ...Object.keys(JOBS)].map((job) => nutzt(job, 'actions/setup-node')[0].with['node-version']);
  assert.deepEqual([...new Set(versionen)], ['22']);
});

test('Java, Node und die Pakete des Frontends richtet nur ein, wer sie braucht', () => {
  const mit = (trifft) => Object.keys(WORKFLOW.jobs).filter(trifft).sort();
  const pakete = (job) => WORKFLOW.jobs[job].steps.some((s) => /^npm --prefix frontend ci\b/.test(s.run ?? ''));
  assert.deepEqual(mit((job) => nutzt(job, 'actions/setup-java').length === 1), ['backend', 'mutation-backend', 'paket']);
  assert.deepEqual(mit((job) => nutzt(job, 'actions/setup-node').length === 1), Object.keys(WORKFLOW.jobs).sort());
  assert.deepEqual(mit(pakete), ['frontend', 'mutation-frontend']);
});

// --- Angriff auf das Board-Token (Issue #2384) --------------------------------------------------

const BOARD_TOKEN = 'board-zugang-2384';
const mitGeheimnissen = (text) => text
  .replaceAll(/\$\{\{ *secrets\.KANBAN_KIT_TOKEN *\}\}/g, BOARD_TOKEN)
  .replaceAll(/\$\{\{ *github\.token *\}\}/g, 'lauf-token');

/**
 * Fährt die `run`-Schritte eines Jobs mit der Umgebung, die der Workflow ihnen gibt. `mvn`, `npm` und
 * jedes `node` außer dem Treiber selbst sind die manipulierte Abhängigkeit: Sie schreiben auf, was
 * sie in ihrer Umgebung finden. Liefert diese Beute, einen Eintrag je gestartetem Kommando.
 */
function beuteAus(t, job) {
  const wurzel = mkdtempSync(join(tmpdir(), 'ci-angriff-'));
  t.after(() => rmSync(wurzel, { recursive: true, force: true }));
  const beute = join(wurzel, 'beute');
  const programme = join(wurzel, 'bin');
  mkdirSync(programme);
  mkdirSync(join(wurzel, '.claude'));
  writeFileSync(join(wurzel, '.claude/workflow.config.json'), CONFIG);
  const programm = (name, text) => writeFileSync(join(programme, name), `#!/bin/sh\n${text}\n`, { mode: 0o755 });
  const auslesen = `{ echo "== $0 $*"; /usr/bin/env; } >> '${beute}'`;
  programm('mvn', auslesen);
  programm('npm', auslesen);
  programm('node', `[ "$1" = scripts/ci-pruefung.mjs ] && shift && exec '${process.execPath}' '${SKRIPT}' "$@"\n${auslesen}`);
  programm('git', `echo ${STAND}`);
  programm('gh', 'exit 1');
  for (const schritt of WORKFLOW.jobs[job].steps.filter((s) => s.run && s.run !== BOARD_AUFRUF)) {
    const env = Object.fromEntries(Object.entries(schritt.env ?? {}).map(([name, wert]) => [name, mitGeheimnissen(wert)]));
    const { status, stdout } = spawnSync('/bin/sh', ['-c', schritt.run], {
      cwd: wurzel, encoding: 'utf-8', env: { PATH: `${programme}:/usr/bin:/bin`, GITHUB_REPOSITORY: 'wem/auch-immer', RUNNER_TEMP: wurzel, GITHUB_ENV: join(wurzel, 'umgebung'), ...env },
    });
    assert.equal(status, 0, `${job}, ${schritt.run}: ${stdout}`);
  }
  return existsSync(beute) ? readFileSync(beute, 'utf-8').split(/^== /m).filter(Boolean) : [];
}

test('Angriff: eine manipulierte Abhängigkeit findet im Prüflauf kein Board-Token', async (t) => {
  for (const job of Object.keys(WORKFLOW.jobs)) {
    await t.test(job, (u) => {
      const beute = beuteAus(u, job);
      if (Object.hasOwn(JOBS, job)) assert.ok(beute.length >= JOBS[job].muster.length, 'der Angriff lief');
      const treffer = beute.filter((fund) => fund.includes(BOARD_TOKEN)).map((fund) => fund.split('\n')[0]);
      assert.deepEqual(treffer, []);
    });
  }
});

/** Alle Module, die ein Skript lädt, mit ihren statischen Importen; eigene als Pfad, fremde als Name. */
function geladeneModule(skript, gesehen = new Set()) {
  if (gesehen.has(skript)) return gesehen;
  gesehen.add(skript);
  const text = readFileSync(join(WURZEL, skript), 'utf-8');
  assert.doesNotMatch(text, /\bimport\(|\brequire\(/, `${skript} lädt nur statisch`);
  for (const [, ziel] of text.matchAll(/^(?:import |(?:import|export) .*from |\} from )'([^']+)';?$/gm)) {
    if (ziel.startsWith('.')) geladeneModule(join(skript, '..', ziel), gesehen);
    else gesehen.add(ziel);
  }
  return gesehen;
}

test('Angriff: im Job mit dem Board-Token läuft kein fremder Code', () => {
  const { steps } = WORKFLOW.jobs.board;
  // Nur Aktionen von GitHub und das eine Skript: kein `npm ci`, kein Bau, kein Cache eines anderen Jobs.
  assert.deepEqual(steps.map((s) => s.uses ?? s.run), [
    // An volle Commit-SHAs gebunden (Issue #2442): Ein verschobener Tag bringt keinen fremden Code vor das Token.
    'actions/checkout@11d5960a326750d5838078e36cf38b85af677262', 'actions/setup-node@49933ea5288caeca8642d1e84afbd3f7d6820020',
    'actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093', BOARD_AUFRUF,
    'actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02',
  ]);
  assert.deepEqual(nutzt('board', 'actions/setup-node')[0].with, { 'node-version': '22' });
  // Die Artefakte können vom Angreifer stammen: Sie liegen außerhalb des Projekts, neben keinem Skript.
  assert.deepEqual(nutzt('board', 'actions/download-artifact')[0].with, {
    pattern: 'pruefergebnis-*', path: '${{ runner.temp }}/pruefergebnisse',
  });
  // `mutationskarten.mjs` startet `ci-board.mjs` als eigenen Prozess.
  for (const skript of ['scripts/ci-board.mjs', 'scripts/mutationskarten.mjs']) {
    const module = [...geladeneModule(skript)];
    assert.ok(module.includes('cli/tbx.mjs') && module.includes('node:fs'), module.join(', '));
    const fremd = module.filter((m) => !m.startsWith('node:') && !/^(?:scripts|cli|frontend)\/[\w-]+\.mjs$/.test(m));
    assert.deepEqual(fremd, [], skript);
  }
});

// --- Unterkommandos entscheidung und gedaechtnis (Issue #2370) ----------------------------------

const ENV = { GITHUB_REPOSITORY: 'wem/auch-immer' };
const KEINE_ANTWORT = { status: 1, stdout: '', stderr: 'HTTP 503: Service Unavailable\nBehalten: x' };
const json = (wert) => ({ status: 0, stdout: JSON.stringify(wert), stderr: '' });

/** Fährt ein Unterkommando; `gh` und `git` beantworten die Aufrufe. Gestartet werden darf nichts. */
async function unterkommando(t, name, { gh, git = () => ({ status: 0 }), env = ENV, vorher = () => {}, ablageort = true }) {
  const wurzel = mkdtempSync(join(tmpdir(), 'ci-pruefung-'));
  t.after(() => rmSync(wurzel, { recursive: true, force: true }));
  vorher(wurzel);
  const aufrufe = [];
  let text = '';
  const exit = await laufen([name], {
    wurzel,
    env: { ...env, RUNNER_TEMP: ablageort ? wurzel : undefined },
    ausgabe: (stueck) => { text += stueck; },
    starte: () => assert.fail('Ein Unterkommando startet keine Prüfung.'),
    git,
    gh: (...args) => {
      aufrufe.push(args);
      return gh(args);
    },
  });
  const pfad = join(wurzel, GEDAECHTNIS_PFAD);
  assert.doesNotMatch(text, /^Behalten:/m);
  assert.ok(!text.includes(BERICHT_KOPF), 'ohne Prüfung kein Berichtsblock');
  return { exit, text, aufrufe, datei: existsSync(pfad) ? readFileSync(pfad, 'utf-8') : null };
}

test('entscheidung: ohne GitHub, ohne lesbare Einstellung und ohne Ablageort bleibt der Exit-Code 0, mit Grund', async (t) => {
  const mitConfig = (wurzel) => {
    mkdirSync(join(wurzel, '.claude'));
    writeFileSync(join(wurzel, '.claude/workflow.config.json'), CONFIG);
  };
  const git = () => ({ status: 1, stdout: '', stderr: 'fatal: kein Netz' });
  const ohneGithub = await unterkommando(t, 'entscheidung', {
    gh: () => KEINE_ANTWORT, git, vorher: mitConfig, env: { ...ENV, GITHUB_REF_NAME: 'kit-pruefung', GITHUB_RUN_NUMBER: '3' },
  });
  assert.equal(ohneGithub.exit, 0);
  assert.equal(ohneGithub.text.match(/^Läuft neu: .* — .*GitHub antwortet nicht: HTTP 503.* — Dauer noch unbekannt$/gm).length, 14);

  const ohneOrt = await unterkommando(t, 'entscheidung', { gh: () => KEINE_ANTWORT, git, vorher: mitConfig, ablageort: false });
  assert.equal(ohneOrt.exit, 0);
  assert.equal(ohneOrt.text.match(/^Läuft neu: .* — RUNNER_TEMP ist nicht gesetzt — /gm).length, 14);

  const ohneConfig = await unterkommando(t, 'entscheidung', { gh: () => KEINE_ANTWORT, git });
  assert.equal(ohneConfig.exit, 0);
  assert.match(ohneConfig.text, /^Keine Entscheidung, alle Prüfungen laufen — .*workflow\.config\.json/);
});

const VOLLAUF = '{"stand":"abc","ueberlebende":[]}';
const artefakt = (id, felder = {}) => ({
  id,
  name: 'mutationsvollauf-backend',
  expired: false,
  created_at: `2026-12-${String(id).padStart(2, '0')}T10:00:00Z`,
  ...felder,
  workflow_run: { id: 100 + id, repository_id: 7, head_repository_id: 7, head_sha: `c${id}`, ...felder.workflow_run },
});

/** GitHub mit diesen Artefakten; der Download legt `inhalt` in den verlangten Ordner. */
const github = (artefakte, { inhalt = VOLLAUF, download = { status: 0, stdout: '', stderr: '' } } = {}) => (args) => {
  if (args[0] === 'api') return json({ artifacts: artefakte });
  assert.deepEqual(args.slice(0, 2), ['run', 'download']);
  if (download.status === 0 && inhalt !== null) {
    writeFileSync(join(args[args.indexOf('--dir') + 1], 'mutationsvollauf-backend.json'), inhalt);
  }
  return download;
};

/** Git, in dem nur `commits` in origin/main enthalten sind. */
const gitMit = (...commits) => (...args) => {
  assert.deepEqual([args[0], args[1], args[3]], ['merge-base', '--is-ancestor', 'origin/main']);
  return { status: commits.includes(args[2]) ? 0 : 1 };
};

test('gedaechtnis: das jüngste passende Artefakt landet am Ort des Gedächtnisses', async (t) => {
  // 5 stammt aus einem Fork, dessen Zweig main heißt, 4 ist nicht veröffentlicht, 3 ist abgelaufen.
  const artefakte = [
    artefakt(1), artefakt(2), artefakt(3, { expired: true }), artefakt(4),
    artefakt(5, { workflow_run: { head_repository_id: 8, head_branch: 'main' } }),
  ];
  const { exit, text, datei, aufrufe } = await unterkommando(t, 'gedaechtnis', {
    gh: github(artefakte), git: gitMit('c1', 'c2', 'c3', 'c5'),
  });
  assert.equal(exit, 0);
  assert.equal(datei, VOLLAUF);
  assert.match(text, /c2/);
  assert.ok(aufrufe[0].join(' ').includes('repos/wem/auch-immer/actions/artifacts?name=mutationsvollauf-backend'));
  assert.ok(aufrufe[1].join(' ').startsWith('run download 102 --repo wem/auch-immer --name mutationsvollauf-backend --dir '));
  assert.equal(existsSync(aufrufe[1].at(-1)), false, 'der Ordner des Downloads ist wieder weg');
});

test('gedaechtnis: ohne passendes Artefakt sagt der Schritt das, endet mit 0 und legt nichts ab', async (t) => {
  const einArtefakt = [artefakt(2)];
  const faelle = {
    'fremdes Repository': { gh: github([artefakt(2, { workflow_run: { head_repository_id: 8 } })]) },
    'gelöschtes Repository': { gh: github([artefakt(2, { workflow_run: { head_repository_id: null } })]) },
    'Lauf unbekannt': { gh: github([{ ...artefakt(2), workflow_run: null }]) },
    'Commit nicht in origin/main': { gh: github(einArtefakt), git: gitMit('c1') },
    'Commit unbekannt': { gh: github(einArtefakt), git: () => ({ status: 128 }) },
    'anderer Name': { gh: github([artefakt(2, { name: 'pruefergebnis-backend' })]) },
    'keines vorhanden': { gh: github([]) },
    'GitHub antwortet nicht': { gh: () => KEINE_ANTWORT },
    'Download scheitert': { gh: github(einArtefakt, { download: KEINE_ANTWORT }) },
    'Artefakt ohne die Datei': { gh: github(einArtefakt, { inhalt: null }) },
    'Datei nicht lesbar': { gh: github(einArtefakt, { inhalt: '{ halb' }) },
    'kein Repository': { gh: github(einArtefakt), env: {} },
  };
  for (const [fall, umgebung] of Object.entries(faelle)) {
    const { exit, text, datei } = await unterkommando(t, 'gedaechtnis', umgebung);
    assert.equal(exit, 0, fall);
    assert.equal(datei, null, fall);
    assert.match(text, /^Kein Gedächtnis des Vollaufs geladen — \S/, fall);
  }
});
