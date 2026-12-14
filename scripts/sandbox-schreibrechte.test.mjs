import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync, realpathSync } from 'node:fs';
import { homedir } from 'node:os';
import { basename, dirname, isAbsolute, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Haelt die Schreibfreigabe der Sandbox in .claude/settings.json auf dieses Projekt begrenzt
// (Issue #2293, Angriffsklasse oberflaeche-rechte). Angreifer ist der Autor eines manipulierten
// Tests oder einer Abhaengigkeit, deren Code in der Sandbox dieses Projekts laeuft. Jede Freigabe
// in `sandbox.filesystem.allowWrite` gilt auch fuer seine Unterprozesse. Oeffnet sie den
// gemeinsamen Stamm der Arbeitsbereiche aller Projekte, kann er Quell- und Builddateien fremder
// Release-Arbeitskopien veraendern oder loeschen. Der Test stellt genau diesen Schreibversuch nach.

const HIER = dirname(fileURLToPath(import.meta.url));
const WURZEL = join(HIER, '..');

/** Die Eintraege von `sandbox.filesystem.allowWrite` einer Einstellungsdatei; fehlt sie, keine. */
function freigabenAus(datei) {
  if (!existsSync(datei)) return [];
  return JSON.parse(readFileSync(datei, 'utf-8')).sandbox?.filesystem?.allowWrite ?? [];
}

/**
 * Das Hauptrepository als kanonischer Pfad — auch aus einem Worktree heraus, denn das Kit bildet
 * den Arbeitsbereich aus dem Hauptrepository und nicht aus dem Worktree (Issue #2303).
 */
function hauptrepo() {
  const gitVerzeichnis = execFileSync('git', ['rev-parse', '--path-format=absolute', '--git-common-dir'], {
    cwd: WURZEL,
    encoding: 'utf-8',
  }).trim();
  return realpathSync(dirname(gitVerzeichnis));
}

const HAUPTREPO = hauptrepo();
/** Versioniert, gilt also fuer jeden Checkout auf jedem Rechner. */
const versionierteFreigaben = freigabenAus(join(WURZEL, '.claude', 'settings.json'));
/** Unversioniert, gehoert zu genau diesem Checkout; im Build-Dienst fehlt die Datei. */
const lokaleFreigaben = freigabenAus(join(HAUPTREPO, '.claude', 'settings.local.json'));
const freigaben = [...new Set([...versionierteFreigaben, ...lokaleFreigaben])];

/** Der gemeinsame Stamm der festen Arbeitsbereiche aller Projekte (Kit, `festeBasis`). */
const STAMM = join(homedir(), '.cache', 'claude-workflow-kit', 'worktrees');

/**
 * Der Arbeitsbereich eines Projekts unter dem Stamm, gebildet wie `wurzelFuer` im Kit
 * (.claude/kit/board/arbeitskopie.mjs, Issue #2756): `<basename>-<erste 12 Hex-Zeichen von
 * SHA-256 ueber den kanonischen Repo-Pfad>`. Das Kit ist nicht versioniert, darum steht die
 * Pfadbildung hier nachgebildet.
 */
function arbeitsbereichFuer(repoPfad) {
  const kennung = createHash('sha256').update(repoPfad).digest('hex').slice(0, 12);
  return join(STAMM, `${basename(repoPfad)}-${kennung}`);
}

/** Ein Eintrag aus `allowWrite` als absoluter Pfad (`~` = Heimatverzeichnis). */
function ausgeschrieben(eintrag) {
  if (eintrag === '~') return homedir();
  if (eintrag.startsWith('~/')) return join(homedir(), eintrag.slice(2));
  if (eintrag.startsWith('//')) return resolve(eintrag.slice(1));
  return resolve(WURZEL, eintrag);
}

/** Liegt `pfad` in einer der Freigaben, gilt dort also Schreibrecht der Sandbox? */
function beschreibbar(pfad, eintraege) {
  return eintraege.map(ausgeschrieben).some((freigabe) => {
    const abstand = relative(freigabe, pfad);
    return abstand === '' || (!abstand.startsWith('..') && !isAbsolute(abstand));
  });
}

/**
 * Was an den Freigaben `eintraege` fuer das Repository `repo` fehlt oder zu viel ist: Sein
 * Arbeitsbereich muss beschreibbar sein, und unter dem Stamm darf nur er freigegeben sein.
 * Leer, wenn beides stimmt (Issue #2304).
 */
function maengelDerEigenenFreigabe(eintraege, repo) {
  const eigener = arbeitsbereichFuer(repo);
  const maengel = [];
  if (!beschreibbar(join(eigener, 'release-1', 'pom.xml'), eintraege)) maengel.push(`${eigener} ist nicht freigegeben`);
  for (const pfad of eintraege.map(ausgeschrieben).filter((p) => beschreibbar(p, [STAMM]))) {
    if (pfad !== eigener) maengel.push(`${pfad} ist nicht der Arbeitsbereich von ${repo}`);
  }
  return maengel;
}

/** Dateien, die ein Angreifer in der Release-Arbeitskopie eines fremden Projekts anfasst. */
function zieleIn(fremdesRepo) {
  const kopie = join(arbeitsbereichFuer(fremdesRepo), 'release-2026-11-28-081158');
  return [join(kopie, 'src', 'main', 'java', 'Main.java'), join(kopie, 'pom.xml'), join(kopie, 'package.json')];
}

const FREMDE_REPOS = ['/Users/jemand/kunde-a/app', '/home/ci/kunde-b/app', '/srv/anderes-projekt'];

test('Angriff: Code in der Sandbox kann keine Datei einer fremden Release-Arbeitskopie schreiben', () => {
  for (const repo of FREMDE_REPOS) {
    for (const ziel of zieleIn(repo)) {
      assert.equal(beschreibbar(ziel, freigaben), false, `${ziel} liegt in einer Schreibfreigabe: ${freigaben.join(', ')}`);
    }
  }
});

test('Angriff: Code in der Sandbox kann im gemeinsamen Stamm keinen Projektordner anlegen oder loeschen', () => {
  assert.equal(beschreibbar(STAMM, freigaben), false, `der Stamm ${STAMM} liegt in einer Schreibfreigabe`);
  assert.equal(beschreibbar(join(STAMM, 'fremd-000000000000'), freigaben), false);
});

test('jede Freigabe unter dem Stamm ist genau der Arbeitsbereich eines einzelnen Projekts', () => {
  const unterDemStamm = [...new Set(freigaben.map(ausgeschrieben))].filter((pfad) => beschreibbar(pfad, [STAMM]));
  assert.ok(unterDemStamm.length <= 1, `mehr als ein Projekt freigegeben: ${unterDemStamm.join(', ')}`);
  for (const pfad of unterDemStamm) {
    assert.equal(dirname(pfad), STAMM, `${pfad} ist nicht der Projektordner direkt unter dem Stamm`);
    assert.match(basename(pfad), /^.+-[0-9a-f]{12}$/, `${pfad} hat nicht die Form <Repo>-<Kennung>`);
  }
});

test('Gegenprobe: die fruehere Freigabe des ganzen Stamms und weitere Freigaben oeffnen fremde Arbeitskopien', () => {
  const [ziel] = zieleIn(FREMDE_REPOS[0]);
  assert.equal(beschreibbar(ziel, ['~/.cache/claude-workflow-kit/worktrees']), true);
  assert.equal(beschreibbar(ziel, ['~/.cache']), true);
  assert.equal(beschreibbar(ziel, ['~']), true);
  assert.equal(beschreibbar(ziel, [`/${STAMM}`]), true);
  assert.equal(beschreibbar(ziel, [arbeitsbereichFuer('/Users/manfredwolff/ki-projects/kanban-kit')]), false);
});

test('die Nachbildung der Pfadbildung trifft den Arbeitsbereich, den das Kit fuer diesen Checkout bildet', () => {
  assert.equal(
    basename(arbeitsbereichFuer('/Users/manfredwolff/ki-projects/kanban-kit')),
    'kanban-kit-b127da95290d',
  );
});

// Issue #2304: Die Gegenprobe prueft die tatsaechlich geladenen Freigaben, nicht eine selbst gebaute
// Liste. Nur so faellt auf, wenn die Freigabe des eigenen Arbeitsbereichs fehlt oder auf einen
// anderen Projektordner zeigt — dann scheitert jede Veroeffentlichung aus der Sandbox heraus.

test('Gegenprobe: im eigenen Arbeitsbereich bleibt das Schreiben laut Einstellung erlaubt', (t) => {
  if (!existsSync(join(HAUPTREPO, '.claude', 'settings.local.json'))) {
    t.skip('ohne .claude/settings.local.json (Build-Dienst) laeuft keine Sandbox, die eine Freigabe braucht');
    return;
  }
  assert.deepEqual(maengelDerEigenenFreigabe(freigaben, HAUPTREPO), []);
});

test('Issue #2304: eine fehlende oder auf ein anderes Projekt zeigende Freigabe faellt auf', () => {
  const repo = '/Users/manfredwolff/ki-projects/kanban-kit';
  const eigener = arbeitsbereichFuer(repo);
  const fremder = arbeitsbereichFuer('/srv/anderes-projekt');
  assert.deepEqual(maengelDerEigenenFreigabe([eigener], repo), []);
  assert.deepEqual(maengelDerEigenenFreigabe(['~/Nextcloud/ClaudeMemory', eigener], repo), []);
  assert.deepEqual(maengelDerEigenenFreigabe([], repo), [`${eigener} ist nicht freigegeben`]);
  assert.deepEqual(maengelDerEigenenFreigabe(['~/Nextcloud/ClaudeMemory'], repo), [`${eigener} ist nicht freigegeben`]);
  assert.deepEqual(maengelDerEigenenFreigabe([fremder], repo), [
    `${eigener} ist nicht freigegeben`,
    `${fremder} ist nicht der Arbeitsbereich von ${repo}`,
  ]);
  assert.deepEqual(maengelDerEigenenFreigabe([eigener, fremder], repo), [
    `${fremder} ist nicht der Arbeitsbereich von ${repo}`,
  ]);
});

// Issue #2303: Der Arbeitsbereich haengt am absoluten Pfad des Checkouts. Eine Freigabe dafuer in
// der versionierten .claude/settings.json passt darum nur zu einem einzigen Rechner und Pfad; auf
// jedem anderen Checkout gibt sie einen Ordner frei, den es dort nicht gibt, und der eigene fehlt.
// Die Freigabe gehoert in die unversionierte .claude/settings.local.json des jeweiligen Checkouts.

test('Issue #2303: derselbe Repo-Name an einem zweiten Checkout-Pfad ergibt einen anderen Arbeitsbereich', () => {
  const zweiter = arbeitsbereichFuer('/home/ci/kanban-kit');
  assert.equal(basename(zweiter), 'kanban-kit-91ed31348d59');
  const erster = arbeitsbereichFuer('/Users/manfredwolff/ki-projects/kanban-kit');
  assert.equal(beschreibbar(join(zweiter, 'release-1', 'pom.xml'), [erster]), false);
});

test('Issue #2303: die versionierte Einstellung gibt keinen Arbeitsbereich frei, der an einem Checkout-Pfad haengt', () => {
  const gebunden = versionierteFreigaben.filter((eintrag) => beschreibbar(ausgeschrieben(eintrag), [STAMM]));
  assert.deepEqual(
    gebunden,
    [],
    `.claude/settings.json gibt ${gebunden.join(', ')} frei — das passt nur zu einem Checkout-Pfad; ` +
      'die Freigabe gehoert in .claude/settings.local.json',
  );
});

test('Issue #2303: die lokale Einstellung gibt unter dem Stamm nur den Arbeitsbereich dieses Checkouts frei', () => {
  const eigener = arbeitsbereichFuer(HAUPTREPO);
  const unterDemStamm = lokaleFreigaben.map(ausgeschrieben).filter((pfad) => beschreibbar(pfad, [STAMM]));
  for (const pfad of unterDemStamm) {
    assert.equal(pfad, eigener, `${pfad} ist nicht der Arbeitsbereich von ${HAUPTREPO}`);
  }
});
