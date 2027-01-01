/**
 * Schneidet den Arbeitsstand von kanban-kit zur Probe (Issue #2531, Plan #2527).
 *
 * Arbeitsstand heißt: versionierte und neue, nicht ignorierte Dateien samt ungesicherter Änderungen.
 * So sieht der Test die Änderung des laufenden Pakets. Die langen Prüfungen der Kopie fährt er nicht.
 * Wer Marker oder Teile ändert, ergänzt hier die Zusagen seines Bereichs.
 */
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { cpSync, lstatSync, mkdirSync, mkdtempSync, readFileSync, readlinkSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

import { dateienListen } from './zuschnitt/kopie.mjs';
import { schneiden } from './zuschnitt/schnitt.mjs';
import { TEILE } from './zuschnitt/teile.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const AUSWAHLEN = [['mit gitlab', []], ['ohne gitlab', ['gitlab']]];

let basis;
let arbeitsstand;

before(() => {
  basis = mkdtempSync(join(tmpdir(), 'zuschnitt-struktur-'));
  arbeitsstand = join(basis, 'arbeitsstand');
  for (const pfad of arbeitsdateien()) {
    mkdirSync(dirname(join(arbeitsstand, pfad)), { recursive: true });
    cpSync(join(WURZEL, pfad), join(arbeitsstand, pfad), { verbatimSymlinks: true });
  }
});
after(() => rmSync(basis, { recursive: true, force: true }));

function arbeitsdateien() {
  // Aus einem Git-Hook geerbte Variablen lenkten auf ein anderes Repository.
  const env = Object.fromEntries(Object.entries(process.env).filter(([name]) => !name.startsWith('GIT_')));
  const res = spawnSync('git', ['ls-files', '-z', '--cached', '--others', '--exclude-standard'], {
    cwd: WURZEL, env, encoding: 'utf-8', maxBuffer: 64 * 1024 * 1024,
  });
  assert.equal(res.status, 0, res.stderr);
  // Gelöschte, noch versionierte Dateien fehlen auf der Platte; ein fremdes Repository ist ein Ordner.
  return [...new Set(res.stdout.split('\0').filter(Boolean))].filter((pfad) => {
    const stat = lstatSync(join(WURZEL, pfad), { throwIfNoEntry: false });
    return stat?.isFile() || stat?.isSymbolicLink();
  });
}

/** Schneidet eine neue Kopie des Arbeitsstands und gibt ihren Ordner zurück. */
function geschnitten(abgewaehlt) {
  const ordner = mkdtempSync(join(basis, 'kopie-'));
  cpSync(arbeitsstand, ordner, { recursive: true, verbatimSymlinks: true });
  schneiden({ ordner, teile: TEILE, abgewaehlt });
  return ordner;
}

function abbild(ordner) {
  return new Map(dateienListen(ordner).map((pfad) => {
    const voll = join(ordner, pfad);
    const stat = lstatSync(voll);
    return [pfad, stat.isSymbolicLink() ? `-> ${readlinkSync(voll)}` : `${stat.mode & 0o777} ${readFileSync(voll, 'latin1')}`];
  }));
}

test('Arbeitsstand: er enthält das Werkzeug und die Anwendung', () => {
  const dateien = dateienListen(arbeitsstand);
  for (const pfad of ['pom.xml', 'frontend/package.json', 'scripts/zuschnitt.mjs', 'scripts/zuschnitt-struktur.test.mjs']) {
    assert.ok(dateien.includes(pfad), pfad);
  }
});

for (const [name, abgewaehlt] of AUSWAHLEN) {
  test(`Zuschnitt ${name}`, async (t) => {
    const kopie = abbild(geschnitten(abgewaehlt));

    await t.test('die Anwendung bleibt', () => {
      for (const pfad of ['pom.xml', 'frontend/package.json', 'LICENSE']) assert.ok(kopie.has(pfad), pfad);
    });
    await t.test('es bleibt kein Marker', () => {
      const mitMarker = [...kopie].filter(([, inhalt]) => /zuschnitt:(?:anfang|statt|ende)/i.test(inhalt));
      assert.deepEqual(mitMarker.map(([pfad]) => pfad), []);
    });
    await t.test('das Werkzeug fehlt', () => {
      assert.deepEqual([...kopie.keys()].filter((pfad) => pfad.startsWith('scripts/zuschnitt')), []);
    });
    await t.test('zwei Läufe sind Datei für Datei gleich', () => {
      const zweite = abbild(geschnitten(abgewaehlt));
      assert.deepEqual([...zweite.keys()], [...kopie.keys()]);
      // Nur die Namen melden: Ein Vergleich der Inhalte gäbe ganze Dateien aus.
      assert.deepEqual([...kopie.keys()].filter((pfad) => zweite.get(pfad) !== kopie.get(pfad)), []);
    });
  });
}
