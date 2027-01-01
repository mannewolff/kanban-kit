/**
 * Tests zu `scripts/zuschnitt.mjs` (Issue #2529, Plan #2527): Kopie für eine Firma und Frischeprüfung.
 *
 * Jeder Test arbeitet an einem kleinen Beispiel-Repository in einem temporären Ordner. Das Werkzeug
 * liegt darin wie in kanban-kit und läuft als eigener Prozess — in der Kopie also das mitkopierte.
 */
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import {
  chmodSync, cpSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, readlinkSync,
  realpathSync, rmSync, symlinkSync, unlinkSync, writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

import { KENNUNG } from './zuschnitt/kopie.mjs';
import { TEILE } from './zuschnitt/teile.mjs';

const SKRIPTE = fileURLToPath(new URL('.', import.meta.url));
let basis;
let projekt;

before(() => {
  basis = realpathSync(mkdtempSync(join(tmpdir(), 'zuschnitt-')));
  projekt = beispielProjekt('projekt');
});
after(() => rmSync(basis, { recursive: true, force: true }));

/** Git ohne Einfluss der persönlichen Einstellungen und ohne Hooks. */
function git(ordner, ...args) {
  const res = spawnSync('git', ['-c', 'user.name=t', '-c', 'user.email=t@t', '-c', 'commit.gpgsign=false', '-c', 'core.hooksPath=/dev/null', ...args], { cwd: ordner, encoding: 'utf-8' });
  assert.equal(res.status, 0, res.stderr);
  return res.stdout.trim();
}

function beispielProjekt(name) {
  const ordner = join(basis, name);
  mkdirSync(join(ordner, 'scripts'), { recursive: true });
  mkdirSync(join(ordner, 'docs'));
  cpSync(join(SKRIPTE, 'zuschnitt.mjs'), join(ordner, 'scripts', 'zuschnitt.mjs'));
  cpSync(join(SKRIPTE, 'zuschnitt'), join(ordner, 'scripts', 'zuschnitt'), { recursive: true });
  writeFileSync(join(ordner, 'README.md'), 'Beispiel\n');
  writeFileSync(join(ordner, '.gitignore'), 'target/\n');
  writeFileSync(join(ordner, 'docs', 'Übersicht mit Leerzeichen.md'), 'Umlaut im Namen\n');
  writeFileSync(join(ordner, 'bild.bin'), Buffer.from([0, 13, 10, 255, 10]));
  writeFileSync(join(ordner, 'start.sh'), '#!/bin/sh\n');
  chmodSync(join(ordner, 'start.sh'), 0o755);
  symlinkSync('README.md', join(ordner, 'verweis'));
  git(ordner, 'init', '-q');
  git(ordner, 'add', '.');
  git(ordner, 'commit', '-q', '-m', 'start');
  return ordner;
}

function werkzeug(ordner, args, umgebung = {}) {
  const res = spawnSync(process.execPath, [join(ordner, 'scripts', 'zuschnitt.mjs'), ...args], {
    cwd: ordner, encoding: 'utf-8', env: { ...process.env, ...umgebung },
  });
  return { code: res.status, text: `${res.stdout}${res.stderr}` };
}

let zaehler = 0;
const neuerPfad = () => join(basis, `kopie-${zaehler += 1}`);

function frischeKopie(...commit) {
  const ziel = neuerPfad();
  const { code, text } = werkzeug(projekt, ['kopie', ziel, ...commit]);
  assert.equal(code, 0, text);
  return ziel;
}

/** Jeder Eintrag des Ordners mit Art, Ausführbarkeit und Inhalt, auch unter `.git`. */
function abbild(ordner) {
  return readdirSync(ordner, { recursive: true }).sort().map((pfad) => {
    const voll = join(ordner, pfad);
    const stat = lstatSync(voll);
    if (stat.isSymbolicLink()) return [pfad, 'verweis', readlinkSync(voll)];
    if (stat.isDirectory()) return [pfad, 'ordner'];
    return [pfad, stat.mode & 0o777, readFileSync(voll).toString('base64')];
  });
}

/** `zuschneiden` muss ablehnen, den Grund nennen und darf nichts verändern. */
function lehntAb(ordner, ...muster) {
  const vorher = abbild(ordner);
  const { code, text } = werkzeug(ordner, ['zuschneiden']);
  assert.equal(code, 1, text);
  assert.match(text, /nichts verändert/);
  for (const m of muster) assert.match(text, m);
  assert.deepEqual(abbild(ordner), vorher);
}

test('Szenario: Falscher Ort', async (t) => {
  await t.test('im Entwicklungsstand', () => lehntAb(projekt, /\.zuschnitt-kopie\.json fehlt/, /\.git/));

  await t.test('Kennung fehlt', () => {
    const kopie = frischeKopie();
    unlinkSync(join(kopie, KENNUNG));
    lehntAb(kopie, /\.zuschnitt-kopie\.json fehlt/);
  });
  await t.test('.git vorhanden, als Ordner', () => {
    const kopie = frischeKopie();
    git(kopie, 'init', '-q');
    lehntAb(kopie, /\.git ist vorhanden/);
  });
  await t.test('.git vorhanden, als Datei wie in einem Worktree', () => {
    const kopie = frischeKopie();
    writeFileSync(join(kopie, '.git'), 'gitdir: /nirgends\n');
    lehntAb(kopie, /\.git ist vorhanden/);
  });
  await t.test('Datei fehlt', () => {
    const kopie = frischeKopie();
    unlinkSync(join(kopie, 'README.md'));
    lehntAb(kopie, /Datei fehlt: README\.md/);
  });
  await t.test('Datei weicht ab', () => {
    const kopie = frischeKopie();
    writeFileSync(join(kopie, 'docs', 'Übersicht mit Leerzeichen.md'), 'anders\n');
    lehntAb(kopie, /Datei weicht ab: docs\/Übersicht mit Leerzeichen\.md/);
  });
  await t.test('Datei hinzugekommen, auch eine von Git ignorierte', () => {
    const kopie = frischeKopie();
    mkdirSync(join(kopie, 'target'));
    writeFileSync(join(kopie, 'target', 'neu.txt'), 'neu\n');
    lehntAb(kopie, /Datei hinzugekommen: target\/neu\.txt/);
  });
});

test('Frischeprüfung: Ausführbarkeit und Art der Datei zählen mit', () => {
  const kopie = frischeKopie();
  chmodSync(join(kopie, 'start.sh'), 0o644);
  unlinkSync(join(kopie, 'verweis'));
  writeFileSync(join(kopie, 'verweis'), 'README.md');
  lehntAb(kopie, /Datei weicht ab: start\.sh/, /Datei weicht ab: verweis/);
});

test('Frischeprüfung: eine unbrauchbare Kennung wird abgelehnt', () => {
  const kopie = frischeKopie();
  for (const inhalt of ['kein json', 'null', '{}', '{"commit":"a","dateien":[null]}']) {
    writeFileSync(join(kopie, KENNUNG), inhalt);
    lehntAb(kopie, /\.zuschnitt-kopie\.json ist nicht lesbar/);
  }
});

test('Frischeprüfung: viele Abweichungen werden gekürzt und gezählt', () => {
  const kopie = frischeKopie();
  for (let i = 10; i < 40; i += 1) writeFileSync(join(kopie, `neu-${i}`), '');
  lehntAb(kopie, /neu-10/, /und 10 weitere/);
});

test('zuschneiden: in einer frischen Kopie endet es mit dem Hinweis auf die fehlende Auswahl', () => {
  const kopie = frischeKopie();
  const vorher = abbild(kopie);
  const { code, text } = werkzeug(kopie, ['zuschneiden']);
  assert.equal(code, 1);
  assert.match(text, /Kopie ist frisch/);
  assert.match(text, /Auswahl .*noch nicht gebaut/);
  assert.deepEqual(abbild(kopie), vorher);
});

test('kopie: nicht festgeschriebene Änderungen werden abgelehnt, es entsteht kein Zielordner', () => {
  const ordner = beispielProjekt('geaendert');
  const ziel = neuerPfad();
  const ablehnung = () => {
    const { code, text } = werkzeug(ordner, ['kopie', ziel]);
    assert.equal(code, 1);
    assert.match(text, /nicht festgeschriebene Änderungen/);
    assert.equal(existsSync(ziel), false);
  };
  writeFileSync(join(ordner, 'README.md'), 'geändert\n');
  ablehnung();
  git(ordner, 'add', '.');
  ablehnung();
  git(ordner, 'commit', '-q', '-m', 'zwei');
  git(ordner, 'config', 'status.showUntrackedFiles', 'no');
  writeFileSync(join(ordner, 'unbekannt.txt'), 'neu\n');
  ablehnung();
});

test('kopie: zwei Kopien desselben Commits sind Datei für Datei gleich, ohne .git', () => {
  const [eins, zwei] = [frischeKopie(), frischeKopie()];
  assert.deepEqual(abbild(eins), abbild(zwei));
  assert.equal(existsSync(join(eins, '.git')), false);
  assert.equal(existsSync(join(zwei, '.git')), false);

  const ohneGit = abbild(projekt).filter(([pfad]) => pfad !== '.git' && !pfad.startsWith('.git/'));
  assert.deepEqual(abbild(eins).filter(([pfad]) => pfad !== KENNUNG), ohneGit);
});

test('kopie: die Kennung nennt Commit und Prüfsummen in fester Reihenfolge, sonst nichts', () => {
  const kennung = JSON.parse(readFileSync(join(frischeKopie(), KENNUNG), 'utf-8'));
  assert.deepEqual(Object.keys(kennung), ['commit', 'dateien']);
  assert.equal(kennung.commit, git(projekt, 'rev-parse', 'HEAD'));
  const pfade = kennung.dateien.map(({ pfad }) => pfad);
  assert.deepEqual(pfade, [...pfade].sort());
  assert.ok(pfade.includes('scripts/zuschnitt.mjs'));
  assert.equal(pfade.includes(KENNUNG), false);
});

test('kopie: persönliche Git-Einstellungen und die Sprache der Umgebung ändern den Inhalt nicht', () => {
  const ziel = neuerPfad();
  const { code, text } = werkzeug(projekt, ['kopie', ziel], {
    LC_ALL: 'C',
    GIT_CONFIG_COUNT: '2',
    GIT_CONFIG_KEY_0: 'core.autocrlf',
    GIT_CONFIG_VALUE_0: 'true',
    GIT_CONFIG_KEY_1: 'tar.umask',
    GIT_CONFIG_VALUE_1: '0777',
  });
  assert.equal(code, 0, text);
  assert.deepEqual(abbild(ziel), abbild(frischeKopie()));
});

test('kopie: ein aus einem Hook geerbtes GIT_DIR lenkt nicht auf ein anderes Repository', () => {
  const fremd = beispielProjekt('fremd');
  const ziel = neuerPfad();
  git(fremd, 'commit', '-q', '--allow-empty', '-m', 'fremder Stand');
  const { code, text } = werkzeug(projekt, ['kopie', ziel], { GIT_DIR: join(fremd, '.git'), GIT_WORK_TREE: projekt });
  assert.equal(code, 0, text);
  assert.equal(JSON.parse(readFileSync(join(ziel, KENNUNG), 'utf-8')).commit, git(projekt, 'rev-parse', 'HEAD'));
});

test('kopie: fehlt in der Kopie eine Datei des Commits, wird abgelehnt und nichts bleibt zurück', () => {
  const ordner = beispielProjekt('ausgelassen');
  mkdirSync(join(ordner, '.git', 'info'), { recursive: true });
  writeFileSync(join(ordner, '.git', 'info', 'attributes'), 'README.md export-ignore\n');
  const neu = neuerPfad();
  const leer = neuerPfad();
  mkdirSync(leer);
  for (const ziel of [neu, leer]) {
    const { code, text } = werkzeug(ordner, ['kopie', ziel]);
    assert.equal(code, 1);
    assert.match(text, /stimmt nicht mit dem Commit überein: README\.md/);
  }
  assert.equal(existsSync(neu), false);
  assert.deepEqual(readdirSync(leer), []);
});

test('kopie: ein angegebener Commit wird statt HEAD exportiert, ein unbekannter abgelehnt', () => {
  const ordner = beispielProjekt('zwei-staende');
  const erster = git(ordner, 'rev-parse', 'HEAD');
  writeFileSync(join(ordner, 'README.md'), 'zweiter Stand\n');
  git(ordner, 'commit', '-q', '-a', '-m', 'zwei');

  const ziel = neuerPfad();
  assert.equal(werkzeug(ordner, ['kopie', ziel, erster.slice(0, 10)]).code, 0);
  assert.equal(readFileSync(join(ziel, 'README.md'), 'utf-8'), 'Beispiel\n');
  assert.equal(JSON.parse(readFileSync(join(ziel, KENNUNG), 'utf-8')).commit, erster);

  for (const falsch of ['gibtesnicht', '--output=boese']) {
    const daneben = neuerPfad();
    const { code, text } = werkzeug(ordner, ['kopie', daneben, falsch]);
    assert.equal(code, 1);
    assert.match(text, /kein Commit/);
    assert.equal(existsSync(daneben), false);
  }
});

test('kopie: der Zielordner muss leer sein und außerhalb des Projekts liegen', () => {
  const leer = neuerPfad();
  mkdirSync(leer);
  assert.equal(werkzeug(projekt, ['kopie', leer]).code, 0);

  const ablehnung = (ziel, muster) => {
    const vorher = abbild(basis);
    const { code, text } = werkzeug(projekt, ['kopie', ziel]);
    assert.equal(code, 1, ziel);
    assert.match(text, muster);
    assert.deepEqual(abbild(basis), vorher);
  };
  ablehnung(leer, /nicht leer/);
  ablehnung(join(leer, 'README.md'), /kein Ordner/);
  ablehnung(projekt, /im Projekt/);
  ablehnung('unterordner/tief', /im Projekt/);

  const umweg = neuerPfad();
  symlinkSync(projekt, umweg);
  ablehnung(join(umweg, 'neu'), /im Projekt/);
  const insLeere = neuerPfad();
  symlinkSync(join(projekt, 'neu'), insLeere);
  ablehnung(insLeere, /Verweis/);
});

test('kopie: ein Ordner neben dem Projekt mit gleichem Namensanfang ist erlaubt', () => {
  const { code, text } = werkzeug(projekt, ['kopie', `${projekt}-firma`]);
  assert.equal(code, 0, text);
  assert.equal(existsSync(join(`${projekt}-firma`, KENNUNG)), true);
});

test('kopie: aus einer Kopie entsteht keine weitere Kopie', () => {
  const kopie = frischeKopie();
  const ziel = neuerPfad();
  assert.match(werkzeug(kopie, ['kopie', ziel]).text, /kein eigenes Git-Repository/);

  git(kopie, 'init', '-q');
  git(kopie, 'add', '.');
  git(kopie, 'commit', '-q', '-m', 'eigener Stand');
  const { code, text } = werkzeug(kopie, ['kopie', ziel]);
  assert.equal(code, 1);
  assert.match(text, /selbst eine Kopie/);
  assert.equal(existsSync(ziel), false);
});

test('kopie: in einem Ordner innerhalb eines fremden Repositories wird nicht das fremde exportiert', () => {
  const aussen = beispielProjekt('aussen');
  const innen = join(aussen, 'innen');
  cpSync(frischeKopie(), innen, { recursive: true, verbatimSymlinks: true });
  git(aussen, 'add', '.');
  git(aussen, 'commit', '-q', '-m', 'innen');
  const ziel = neuerPfad();
  const { code, text } = werkzeug(innen, ['kopie', ziel]);
  assert.equal(code, 1);
  assert.match(text, /kein eigenes Git-Repository/);
  assert.equal(existsSync(ziel), false);
});

test('Kommandos: probe ist noch nicht gebaut, alles Unbekannte nennt den Gebrauch', () => {
  const probe = werkzeug(projekt, ['probe']);
  assert.equal(probe.code, 1);
  assert.match(probe.text, /noch nicht gebaut/);

  for (const args of [[], ['quatsch'], ['toString'], ['kopie'], ['kopie', ''], ['kopie', 'a', 'b', 'c'], ['zuschneiden', 'x']]) {
    const { code, text } = werkzeug(projekt, args);
    assert.equal(code, 1, args.join(' '));
    assert.match(text, /Gebrauch:/);
    assert.match(text, /kopie <zielordner> \[<commit>\]/);
  }
});

test('Teile: gitlab ist abwählbar, unterlagen und werkzeug fallen immer weg', () => {
  assert.deepEqual(TEILE.map(({ kennung, abwaehlbar }) => [kennung, abwaehlbar]), [
    ['gitlab', true], ['unterlagen', false], ['werkzeug', false],
  ]);
  for (const { name, beschreibung } of TEILE) {
    assert.ok(name);
    assert.ok(beschreibung);
  }
  assert.deepEqual(TEILE[2].pfade, ['scripts/zuschnitt.mjs', 'scripts/zuschnitt/', 'scripts/zuschnitt*.test.mjs']);
});
