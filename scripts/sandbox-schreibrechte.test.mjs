import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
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
const einstellungen = JSON.parse(readFileSync(join(WURZEL, '.claude', 'settings.json'), 'utf-8'));
const freigaben = einstellungen.sandbox?.filesystem?.allowWrite ?? [];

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
  const unterDemStamm = freigaben.map(ausgeschrieben).filter((pfad) => beschreibbar(pfad, [STAMM]));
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

test('Gegenprobe: im eigenen Arbeitsbereich bleibt das Schreiben erlaubt', () => {
  const eigener = arbeitsbereichFuer('/Users/manfredwolff/ki-projects/kanban-kit');
  assert.equal(beschreibbar(join(eigener, 'release-1', 'pom.xml'), [eigener]), true);
  assert.equal(basename(eigener), 'kanban-kit-b127da95290d');
});
