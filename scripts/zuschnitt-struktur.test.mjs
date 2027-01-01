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
import { dirname, join, posix } from 'node:path';
import { fileURLToPath } from 'node:url';

import { dateienListen } from './zuschnitt/kopie.mjs';
import { schneiden } from './zuschnitt/schnitt.mjs';
import { TEILE } from './zuschnitt/teile.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const AUSWAHLEN = [['mit gitlab', []], ['ohne gitlab', ['gitlab']]];

/**
 * Manfreds Arbeitsunterlagen (Issue #2532, Plan #2527, E18): Sie fehlen in jeder Kopie. Die Liste steht hier
 * eigens und nicht aus `teile.mjs`, damit eine Lücke in der Beschreibung des Teils auffällt.
 */
const UNTERLAGEN = [
  /^CLAUDE[^/]*\.md$/, /^(?:AGENTS|RELEASING|CONTRIBUTING|CODE_OF_CONDUCT|SECURITY|deployment-spec)\.md$/,
  /^sonar-project\.properties$/, /^renovate\.json$/, /^\.(?:claude|githooks|github)\//,
  /^2026-09-[^/]*\.md$/, /^(?:praesentationen|Bilder|perf)\//,
  /^docs\/(?:ARCHITEKTUR-ANALYSE|befund-interaktive-sitzungen|deployment-hostinger)\.md$/, /^docs\/(?:entwurf|mockup)-[^/]*\.html$/,
  /^docker-compose\.(?:prod|bau|backup-bau)\.yml$/,
  /^frontend\/stryker\//, /^frontend\/stryker\.config\.mjs$/, /^frontend\/mutation[^/]*$/, /^frontend\/vitest\.mutation\.config[^/]*$/,
  /^frontend\/src\/designQuelle\.test\.ts$/, /^frontend\/src\/lib\/(?:mutationsstufen|strykerUmfang)\.test\.ts$/,
  /^src\/test\/java\/org\/mwolff\/manban\/(?:BefundInteraktiveSitzungen|Veroeffentlichungsdateien)Test\.java$/,
];
/** Was von `scripts/` in der Kopie bleibt; alles andere darunter fällt weg. */
const SKRIPTE_BLEIBEN = [
  /^scripts\/(?:vapid-schluessel|sicherheitspruefung|bezugspruefung)(?:\.test)?\.mjs$/, /^scripts\/warte-auf-bereitschaft\.sh$/,
  /^scripts\/dockerfile\.test\.mjs$/, /^scripts\/(?:bausteine|sicherheitsausnahmen)\.json$/, /^scripts\/testdaten\/sicherheit\//,
];
const QUELLTEXT = /\.(?:[cm]?js|jsx|ts|tsx)$/;
const BEZUG = /(?:\bfrom\s*|\bimport\s*\(?\s*|\brequire\s*\(\s*|new URL\(\s*)(['"])(\.{1,2}\/[^'"]+)\1/g;
const ENDUNGEN = ['', '.ts', '.tsx', '.js', '.mjs', '.cjs', '.jsx', '/index.ts', '/index.tsx', '/index.js'];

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

/** Die relativen Bezüge einer Quelldatei auf eine Datei, die im Arbeitsstand liegt. */
function bezuege(pfad, inhalt, vorhanden) {
  return [...inhalt.matchAll(BEZUG)].flatMap(([, , angabe]) => {
    const ziel = posix.normalize(posix.join(posix.dirname(pfad), angabe.replace(/\?.*$/, '')));
    const datei = ENDUNGEN.map((endung) => ziel + endung).find((kandidat) => vorhanden.has(kandidat));
    return datei ? [datei] : [];
  });
}

/** Fährt die Tests `scripts/*.test.mjs` der Kopie ohne Netz und ohne Zugangsdaten. */
function skripttestsFahren(ordner) {
  const tests = dateienListen(ordner).filter((pfad) => /^scripts\/[^/]+\.test\.mjs$/.test(pfad));
  const heim = mkdtempSync(join(basis, 'heim-'));
  // Ohne Variablen, die ein Board, einen Zugang oder ein Repository nennen, und mit leerem Heimordner.
  const env = Object.fromEntries(Object.entries(process.env).filter(([name]) => !/TOKEN|KANBAN|BOARD|KIT_|GIT|^GH_|NODE_OPTIONS|NODE_TEST/i.test(name)));
  // Das Rechtemodell von Node sperrt das Netz, auch für Kindprozesse; lesen und schreiben bleibt.
  const res = spawnSync(process.execPath, [
    '--permission', '--allow-fs-read=*', `--allow-fs-write=${tmpdir()}`, `--allow-fs-write=${ordner}`, '--allow-child-process',
    '--test', ...tests,
  ], { cwd: ordner, env: { ...env, HOME: heim, USERPROFILE: heim, TMPDIR: tmpdir() }, encoding: 'utf-8', maxBuffer: 64 * 1024 * 1024 });
  return { tests, res };
}

/** Die wirksamen, getrimmten Zeilen eines Dienstes in einer Compose-Datei, ohne Kommentare. */
function dienst(ordner, datei, name) {
  const zeilen = readFileSync(join(ordner, datei), 'utf-8').split('\n');
  const start = zeilen.findIndex((zeile) => zeile === `  ${name}:`);
  assert.notEqual(start, -1, `${name} in ${datei}`);
  const ende = zeilen.findIndex((zeile, index) => index > start && /^ {0,2}\S/.test(zeile));
  return zeilen.slice(start + 1, ende === -1 ? undefined : ende).map((zeile) => zeile.trim())
    .filter((zeile) => zeile !== '' && !zeile.startsWith('#'));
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
    const ordner = geschnitten(abgewaehlt);
    const kopie = abbild(ordner);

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
    await t.test('Manfreds Arbeitsunterlagen fehlen', () => {
      const uebrig = [...kopie.keys()].filter((pfad) => UNTERLAGEN.some((muster) => muster.test(pfad))
        || (pfad.startsWith('scripts/') && !SKRIPTE_BLEIBEN.some((muster) => muster.test(pfad))));
      assert.deepEqual(uebrig, []);
      for (const pfad of ['scripts/sicherheitspruefung.mjs', 'scripts/bezugspruefung.mjs', 'scripts/vapid-schluessel.mjs', 'scripts/testdaten/sicherheit/']) {
        assert.ok([...kopie.keys()].some((datei) => datei.startsWith(pfad)), pfad);
      }
    });
    await t.test('LICENSE ist Byte für Byte gleich, cli/ ist da', () => {
      assert.ok(readFileSync(join(ordner, 'LICENSE')).equals(readFileSync(join(arbeitsstand, 'LICENSE'))));
      assert.ok([...kopie.keys()].some((pfad) => pfad.startsWith('cli/')));
    });
    await t.test('keine Datei unter scripts/ oder frontend/ bezieht sich auf eine entfernte', () => {
      const vorher = new Set(dateienListen(arbeitsstand));
      const verwaist = [...kopie].filter(([pfad]) => /^(?:scripts|frontend)\//.test(pfad) && QUELLTEXT.test(pfad))
        .flatMap(([pfad, inhalt]) => bezuege(pfad, inhalt, vorher).filter((ziel) => !kopie.has(ziel)).map((ziel) => `${pfad} -> ${ziel}`));
      assert.deepEqual(verwaist, []);
    });
    await t.test('die Einstellungen des Frontends nennen nichts Entferntes', () => {
      const paket = JSON.parse(readFileSync(join(ordner, 'frontend/package.json'), 'utf-8'));
      assert.equal(paket.scripts.lint, 'eslint src');
      assert.equal(paket.scripts['test:mutation'], undefined);
      const { include } = JSON.parse(readFileSync(join(ordner, 'frontend/tsconfig.json'), 'utf-8'));
      assert.deepEqual(include.filter((eintrag) => !kopie.has(`frontend/${eintrag}`) && eintrag !== 'src'), []);
      const { bausteine } = JSON.parse(readFileSync(join(ordner, 'scripts/bausteine.json'), 'utf-8'));
      assert.deepEqual(bausteine.filter((b) => b.bezugsstelle.includes('mannewolff')).map((b) => b.name), []);
    });
    await t.test('die verbliebenen Tests unter scripts/ sind grün, ohne Netz und ohne Board', () => {
      const { tests, res } = skripttestsFahren(ordner);
      assert.ok(tests.length > 0);
      assert.equal(res.status, 0, `${res.stdout.split('\n').filter((zeile) => /^not ok|✖|Error/.test(zeile)).join('\n')}\n${res.stderr}`);
    });
    await t.test('Compose nennt kein Abbild von kanban-kit, Anwendung und Sicherung bauen aus dem Quelltext', () => {
      const compose = [...kopie.keys()].filter((pfad) => /^docker-compose[^/]*\.ya?ml$/.test(pfad));
      assert.ok(compose.includes('docker-compose.yml') && compose.includes('docker-compose.backup.yml'), compose.join(', '));
      for (const pfad of compose) {
        assert.doesNotMatch(readFileSync(join(ordner, pfad), 'utf-8'), /ghcr\.io\/mannewolff|kanban-kit(?:-backup)?:\d/, pfad);
      }
      assert.deepEqual(dienst(ordner, 'docker-compose.yml', 'manban-api').filter((zeile) => /^(?:image|build):/.test(zeile)), ['build: .']);
      const sicherung = dienst(ordner, 'docker-compose.backup.yml', 'manban-backup');
      assert.deepEqual(sicherung.filter((zeile) => /^(?:image|build|context):/.test(zeile)), ['build:', 'context: ./backup']);
    });
    await t.test('die Umgebungsvorlage nennt weder Manfreds Server noch das Bau-Overlay', () => {
      const vorlage = readFileSync(join(ordner, '.env.example'), 'utf-8');
      for (const wort of ['Traefik', 'Hostinger', 'kanban.mwolff.org', 'docker-compose.prod.yml', 'docker-compose.bau.yml', 'deployment-hostinger']) {
        assert.ok(!vorlage.includes(wort), wort);
      }
      assert.match(vorlage, /^MANBAN_SESSION_SECRET=$/m);
    });
    await t.test('statt der Prüfung der Veröffentlichung liegt der Test des Baus aus dem Quelltext', () => {
      const java = 'src/test/java/org/mwolff/manban/';
      assert.ok(kopie.has(`${java}BetriebsdateienTest.java`));
      assert.ok(!kopie.has(`${java}VeroeffentlichungsdateienTest.java`));
      assert.ok(readFileSync(join(ordner, `${java}QuelltextBauTest.java`))
        .equals(readFileSync(join(arbeitsstand, 'scripts/zuschnitt/ersatz/QuelltextBauTest.java'))));
    });
    await t.test('zwei Läufe sind Datei für Datei gleich', () => {
      const zweite = abbild(geschnitten(abgewaehlt));
      assert.deepEqual([...zweite.keys()], [...kopie.keys()]);
      // Nur die Namen melden: Ein Vergleich der Inhalte gäbe ganze Dateien aus.
      assert.deepEqual([...kopie.keys()].filter((pfad) => zweite.get(pfad) !== kopie.get(pfad)), []);
    });
  });
}
