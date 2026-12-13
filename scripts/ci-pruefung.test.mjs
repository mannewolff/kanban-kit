// Tests des Treibers der vollen Prüfung im Build-Dienst (Issue #2368, Plan #2363, E2, E3, E4, E12).
//
// Sie laufen auch im CI-Job `bezug`, also ohne vollen Verlauf und ohne die installierte Kopie des
// Kits. Prüfungen starten sie nie: Der Prozessstart ist eingespeist, nur `starten` selbst läuft
// gegen winzige Node-Einzeiler.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  BERICHT_KOPF, ERGEBNIS_PFAD, JOBS, jobPruefungen, laufen, starten, ursacheAus, zuordnungPruefen,
} from './ci-pruefung.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const SKRIPT = fileURLToPath(new URL('./ci-pruefung.mjs', import.meta.url));
const CONFIG = readFileSync(join(WURZEL, '.claude/workflow.config.json'), 'utf-8');
const KOMMANDOS = JSON.parse(CONFIG).buildChecks.map((e) => e.cmd);
const STAND = 'a'.repeat(40);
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
  const exit = await laufen([job].filter((a) => a !== undefined), {
    wurzel,
    ausgabe: (stueck) => { text += stueck; },
    git: () => (stand === null ? { status: 128, stdout: '' } : { status: 0, stdout: `${stand}\n` }),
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

test('pruefergebnis.json entsteht in den Jobs mit Board, bei Grün und bei Rot', async (t) => {
  for (const job of ['backend', 'mutation-backend', 'mutation-frontend']) {
    const [erste, ...weitere] = jobPruefungen(job, KOMMANDOS);
    for (const [code, urteil] of [[0, 'gruen'], [1, 'rot']]) {
      const { ergebnis, exit } = await fahren(t, job, { antworten: { [erste]: { code } } });
      assert.equal(exit, code);
      assert.deepEqual(ergebnis, {
        job,
        stand: STAND,
        pruefungen: [{ kommando: erste, urteil }, ...weitere.map((kommando) => ({ kommando, urteil: 'gruen' }))],
      });
    }
  }
});

test('in den Jobs ohne Board entsteht kein pruefergebnis.json', async (t) => {
  for (const job of ['paket', 'frontend']) {
    assert.equal((await fahren(t, job)).ergebnis, null, job);
    assert.equal((await fahren(t, job, { antworten: { [jobPruefungen(job, KOMMANDOS)[0]]: { code: 1 } } })).ergebnis, null, job);
  }
});

test('ohne auflösbaren Commit läuft im Job mit Board nichts, und ein altes Ergebnis verschwindet', async (t) => {
  const vorher = (wurzel) => {
    mkdirSync(join(wurzel, ERGEBNIS_PFAD, '..'), { recursive: true });
    writeFileSync(join(wurzel, ERGEBNIS_PFAD), '{"job":"backend","stand":"alt"}');
  };
  const { exit, text, gestartet, ergebnis } = await fahren(t, 'backend', { stand: null, vorher });
  assert.equal(exit, 1);
  assert.match(text, /HEAD/);
  assert.deepEqual(gestartet, []);
  assert.equal(ergebnis, null);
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

test('starten meldet einen Startfehler, statt zu werfen', async () => {
  const ende = await starten('true', { cwd: join(tmpdir(), 'gibt-es-nicht-2368'), empfange: () => {} });
  assert.equal(ende.code, null);
  assert.match(ende.fehler.message, /ENOENT/);
});
