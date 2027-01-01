/**
 * kopie.mjs — Kopie für eine Firma erstellen und ihre Frische prüfen (Issue #2529, Plan #2527, E8).
 *
 * `kopieErstellen` exportiert einen Commit ohne Versionsgeschichte und legt in der Kopie die Kennung
 * `.zuschnitt-kopie.json` ab: der Commit und je Datei eine Prüfsumme. `frischePruefen` vergleicht
 * einen Ordner mit seiner Kennung. Nur wenn beides genau übereinstimmt, darf der Zuschnitt dort
 * löschen; im Zweifel gilt ein Ordner als Entwicklungsstand.
 *
 * Die Kennung trägt weder Zeit noch Rechnername: Zwei Kopien desselben Commits sind gleich.
 */
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import {
  lstatSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, readlinkSync, realpathSync, rmSync, writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';

export const KENNUNG = '.zuschnitt-kopie.json';
/** Kennzeichnet eine Kopie, deren Zuschnitt begonnen hat und nicht in Ordnung geendet ist (E10). */
export const KENNZEICHEN = 'NICHT-UEBERGABEFAEHIG.md';

/** Ein erwarteter Abbruch: Die Meldung richtet sich an den Menschen, ohne Aufrufliste. */
export class Ablehnung extends Error {}

/** Diese Variablen lenkten Git auf ein anderes Repository, etwa beim Aufruf aus einem Hook. */
const FREMDES_REPOSITORY = ['GIT_DIR', 'GIT_WORK_TREE', 'GIT_INDEX_FILE', 'GIT_PREFIX', 'GIT_OBJECT_DIRECTORY', 'GIT_COMMON_DIR', 'GIT_NAMESPACE'];

function ausfuehren(programm, args, cwd) {
  const env = { ...process.env };
  for (const name of FREMDES_REPOSITORY) delete env[name];
  const res = spawnSync(programm, args, { cwd, env, encoding: 'utf-8', maxBuffer: 64 * 1024 * 1024 });
  return {
    ok: res.status === 0,
    ausgabe: res.stdout ?? '',
    grund: res.error?.message ?? (res.stderr?.trim() || `Exit ${res.status}`),
  };
}

function verlangt(programm, args, cwd) {
  const res = ausfuehren(programm, args, cwd);
  if (!res.ok) throw new Ablehnung(`${programm} ist gescheitert: ${res.grund}`);
  return res.ausgabe;
}

const vorhanden = (pfad) => lstatSync(pfad, { throwIfNoEntry: false });

/** Prüfsumme über Art und Inhalt; `null` für alles, was Git nicht führt (Socket, Pipe). */
function pruefsumme(pfad) {
  const stat = lstatSync(pfad);
  const summe = (art, inhalt) => createHash('sha256').update(`${art}\0`).update(inhalt).digest('hex');
  if (stat.isSymbolicLink()) return summe('verweis', readlinkSync(pfad));
  if (!stat.isFile()) return null;
  return summe(stat.mode & 0o100 ? 'ausfuehrbar' : 'datei', readFileSync(pfad));
}

/** Alle Dateien und Verweise des Ordners, nach Pfad sortiert, ohne Kennung und `.git` der Wurzel. */
export function dateienListen(wurzel) {
  const pfade = [];
  const sammeln = (ordner) => {
    for (const eintrag of readdirSync(join(wurzel, ordner), { withFileTypes: true })) {
      const pfad = ordner ? `${ordner}/${eintrag.name}` : eintrag.name;
      if (pfad === KENNUNG || pfad === '.git') continue;
      if (eintrag.isDirectory()) sammeln(pfad);
      else pfade.push(pfad);
    }
  };
  sammeln('');
  return pfade.sort();
}

const bestand = (wurzel) => dateienListen(wurzel).map((pfad) => ({ pfad, pruefsumme: pruefsumme(join(wurzel, pfad)) }));

/**
 * Lehnt ab, wenn die Kopie nicht genau die Dateien des Commits enthält. Ursachen: `export-ignore`,
 * ein Dateisystem ohne Groß- und Kleinschreibung oder ein `tar`, das Umlaute in Namen umformt.
 */
function vollstaendigkeitPruefen(wurzel, commit, dateien) {
  const imCommit = new Set(verlangt('git', ['ls-tree', '-r', '-z', '--name-only', commit], wurzel).split('\0').filter(Boolean));
  const inKopie = new Set(dateien.map(({ pfad }) => pfad));
  const abweichend = [...imCommit.symmetricDifference(inKopie)];
  if (abweichend.length > 0) {
    throw new Ablehnung(`Die Kopie stimmt nicht mit dem Commit überein: ${abweichend.slice(0, 5).join(', ')}`);
  }
}

/** Der wirkliche Ort des Ziels, auch wenn es oder seine Elternordner noch fehlen. */
function wirklicherOrt(pfad) {
  if (!vorhanden(pfad)) {
    const eltern = dirname(pfad);
    return eltern === pfad ? pfad : join(wirklicherOrt(eltern), basename(pfad));
  }
  try {
    return realpathSync.native(pfad);
  } catch {
    throw new Ablehnung(`${pfad} ist ein Verweis ins Leere.`);
  }
}

function zielPruefen(wurzel, zielordner) {
  const ziel = wirklicherOrt(resolve(zielordner));
  const weg = relative(realpathSync.native(wurzel), ziel);
  const ausserhalb = weg === '..' || weg.startsWith(`..${sep}`) || isAbsolute(weg);
  if (!ausserhalb) throw new Ablehnung(`Der Zielordner ${ziel} liegt im Projekt.`);
  const stat = vorhanden(ziel);
  if (stat && !stat.isDirectory()) throw new Ablehnung(`${ziel} ist kein Ordner.`);
  if (stat && readdirSync(ziel).length > 0) throw new Ablehnung(`Der Zielordner ${ziel} ist nicht leer.`);
  return { ziel, gabEsSchon: Boolean(stat) };
}

/** Der volle Commit, wenn `wurzel` ein eigenes Repository ohne offene Änderungen ist. */
function commitBestimmen(wurzel, angabe) {
  const oben = ausfuehren('git', ['rev-parse', '--show-toplevel'], wurzel);
  if (!oben.ok || realpathSync.native(oben.ausgabe.replace(/\n$/, '')) !== realpathSync.native(wurzel)) {
    throw new Ablehnung(`${wurzel} ist kein eigenes Git-Repository.`);
  }
  if (verlangt('git', ['status', '--porcelain', '--untracked-files=normal'], wurzel) !== '') {
    throw new Ablehnung('Es gibt nicht festgeschriebene Änderungen. Erst festschreiben oder verwerfen.');
  }
  const commit = ausfuehren('git', ['rev-parse', '--verify', '--quiet', '--end-of-options', `${angabe}^{commit}`], wurzel);
  if (!commit.ok) throw new Ablehnung(`„${angabe}“ ist kein Commit dieses Projekts.`);
  return commit.ausgabe.trim();
}

/**
 * Legt im `zielordner` eine Kopie des Commits samt Kennung an und gibt `{ ziel, commit, anzahl }`
 * zurück. Scheitert es, bleibt vom Ziel nichts Halbes übrig.
 */
export function kopieErstellen({ wurzel, zielordner, commit: angabe = 'HEAD' }) {
  const { ziel, gabEsSchon } = zielPruefen(wurzel, zielordner);
  const commit = commitBestimmen(wurzel, angabe);
  if (verlangt('git', ['ls-tree', '--name-only', commit, '--', KENNUNG], wurzel) !== '') {
    throw new Ablehnung(`Der Commit enthält ${KENNUNG} und ist damit selbst eine Kopie.`);
  }

  const ablage = mkdtempSync(join(tmpdir(), 'zuschnitt-archiv-'));
  try {
    const archiv = join(ablage, 'kopie.tar');
    // Persönliche Git-Einstellungen dürfen weder Zeilenenden noch Rechte der Kopie ändern.
    verlangt('git', ['-c', 'core.autocrlf=false', '-c', 'tar.umask=0022', 'archive', '--format=tar', `--output=${archiv}`, commit], wurzel);
    mkdirSync(ziel, { recursive: true });
    try {
      verlangt('tar', ['-xf', archiv, '-C', ziel], ablage);
      const dateien = bestand(ziel);
      vollstaendigkeitPruefen(wurzel, commit, dateien);
      writeFileSync(join(ziel, KENNUNG), `${JSON.stringify({ commit, dateien }, null, 2)}\n`);
      return { ziel, commit, anzahl: dateien.length };
    } catch (fehler) {
      // Der Ordner war leer oder neu: Was jetzt darin liegt, stammt aus diesem Lauf.
      for (const name of readdirSync(ziel)) rmSync(join(ziel, name), { recursive: true, force: true });
      if (!gabEsSchon) rmSync(ziel, { recursive: true, force: true });
      throw fehler;
    }
  } finally {
    rmSync(ablage, { recursive: true, force: true });
  }
}

/** Die Prüfsummen der Kennung nach Pfad, oder `null`, wenn sie nicht die erwartete Form hat. */
function kennungLesen(pfad) {
  try {
    const { commit, dateien } = JSON.parse(readFileSync(pfad, 'utf-8'));
    const gueltig = typeof commit === 'string' && Array.isArray(dateien)
      && dateien.every((d) => typeof d?.pfad === 'string' && typeof d.pruefsumme === 'string');
    return gueltig ? new Map(dateien.map((d) => [d.pfad, d.pruefsumme])) : null;
  } catch {
    return null;
  }
}

/** Die Gründe, warum `wurzel` keine frische Kopie ist; leer heißt frisch. Verändert nichts. */
export function frischePruefen(wurzel) {
  const gruende = [];
  if (vorhanden(join(wurzel, '.git'))) {
    gruende.push('.git ist vorhanden: Eine frische Kopie hat keine Versionsgeschichte.');
  }
  if (vorhanden(join(wurzel, KENNZEICHEN))) {
    gruende.push(`${KENNZEICHEN} ist vorhanden: Hier lief schon ein Zuschnitt. Beginne mit einer neuen frischen Kopie.`);
  }
  const kennung = vorhanden(join(wurzel, KENNUNG));
  if (!kennung) {
    gruende.push(`${KENNUNG} fehlt: Der Ordner ist nicht mit dem Kommando „kopie“ entstanden.`);
    return gruende;
  }
  const erwartet = kennung.isFile() ? kennungLesen(join(wurzel, KENNUNG)) : null;
  if (!erwartet) {
    gruende.push(`${KENNUNG} ist nicht lesbar.`);
    return gruende;
  }
  const gefunden = new Map(bestand(wurzel).map((d) => [d.pfad, d.pruefsumme]));
  for (const [pfad, summe] of erwartet) {
    if (!gefunden.has(pfad)) gruende.push(`Datei fehlt: ${pfad}`);
    else if (gefunden.get(pfad) !== summe) gruende.push(`Datei weicht ab: ${pfad}`);
  }
  for (const pfad of gefunden.keys()) {
    if (!erwartet.has(pfad) && pfad !== KENNZEICHEN) gruende.push(`Datei hinzugekommen: ${pfad}`);
  }
  return gruende;
}
