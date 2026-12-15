#!/usr/bin/env node
/**
 * ci-behalten.mjs — welche gruenen Ergebnisse des vorigen Laufs der vollen Pruefung im Build-Dienst
 * gelten (Issue #2417, Plan #2414), und wie sie in die Pruefjobs kommen (Issue #2418).
 *
 * Nutzung: node scripts/ci-behalten.mjs kit-holen <leerer Ordner>
 *
 * Die Regel steht im Kit, nicht hier: `entscheiden` holt es an einem festen Commit (E1), gibt ihm die
 * Grundlagen des vorigen Laufs und uebernimmt sein Urteil. Dazu kommt nur eine Verschaerfung.
 *
 * 1. Voriger Lauf ist der juengste fruehere Push auf demselben Zweig (E11). Weiter zurueck wird nicht
 *    gesucht.
 * 2. Das Kit schreibt auch das Geruest, aus dem die Pruefjobs die Grundlage fuer den naechsten Lauf
 *    bauen: Ein leerer Teil faehrt keine Pruefung, traegt aber alle Abdruecke (E3).
 * 3. Die Verschaerfung macht aus „behalten“ nur „laeuft neu“, nie umgekehrt (E4, E5): wenn sich ein
 *    Werkzeug der Pruefung geaendert hat (bei den Skripttests irgendeine Datei), die Herkunft der Messung nicht feststeht, der JaCoCo-Bericht
 *    fehlt oder der Job `board` die Pruefung rot geurteilt hat. Er prueft die Frist der Karten (E6), und
 *    sein Urteil steht in keiner Grundlage.
 * 4. Jeder Fehler fuehrt zum vollen Lauf mit Grund, nie zu einem Abbruch.
 *
 * 5. Die Pruefjobs lesen dieselbe Entscheidung: `uebernehmen` legt die Messwerte behaltener Pruefungen an
 *    ihren Ort, `grundlageSchreiben` legt ab, woraus der naechste Lauf entscheidet. Gelingt eine
 *    Uebernahme nicht, laeuft die Pruefung neu.
 *
 * Das Ergebnis liegt im Ordner `pruefentscheidung/` unter `RUNNER_TEMP`: `entscheidung.json`,
 * `geruest.json` und je Artefakt des vorigen Laufs (`pruefergebnis-<job>/…`) die Dateien, die behaltene
 * Pruefungen brauchen. Artefakte stammen aus Jobs mit fremdem Code: Sie sind Daten, ihr Text kommt nur
 * einzeilig ins Protokoll, und Verknuepfungen darin werden nicht verfolgt.
 *
 * Der Treiber `ci-pruefung.mjs` importiert dieses Modul, nie umgekehrt; seine Tabelle der Jobs kommt
 * als Parameter.
 */
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, realpathSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, normalize, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Das Kit in der Fassung 6.5.0. Der Commit statt des Tags: Ein Tag laesst sich verschieben. */
export const KIT_QUELLE = {
  adresse: 'https://github.com/mannewolff/ki-workflow-kit.git',
  commit: '20be9e603dd63a7cd76ee359236e030213a87b5e',
};
export const WORKFLOW = 'pruefung.yml';
/** Der Ordner des Ergebnisses unter `RUNNER_TEMP`. */
export const ABLAGE = 'pruefentscheidung';

const KIT_SKRIPT = 'kit/checks.mjs';
const FRIST_MS = 60_000;
const GROESSE_HOECHSTENS = 50 * 1024 * 1024;
const GRUND_LAENGE = 500;

// Wo die Dateien in den Artefakten liegen; die Treiber schreiben sie an dieselben Orte.
const ERGEBNIS = 'pruefergebnis/pruefergebnis.json';
/** Woraus der naechste Lauf entscheidet, je Pruefjob. */
export const GRUNDLAGE_PFAD = 'pruefergebnis/grundlage.json';
const JACOCO = 'target/site/jacoco/jacoco.xml';
const ABDECKUNGSDURCHLASS = '.claude/abdeckungsdurchlass.json';
const MUTATIONSDURCHLASS = '.claude/mutationsdurchlass.json';
const GEDAECHTNIS = '.claude/mutationsvollauf-backend.json';
/** Traegt die Karten zu den Durchlaessen; die Pruefjobs kennen sie nicht. */
const BOARD_JOB = 'board';

export const VERIFY = /^mvn verify$/;
export const ABDECKUNG = /^node scripts\/abdeckungspruefung\.mjs$/;
const MUTATION = /^node scripts\/mutationspruefung\.mjs /;
export const VOLLAUF = /^node scripts\/mutationspruefung\.mjs vollauf backend$/;

const MUTATIONSWERKZEUGE = [
  'scripts/mutationspruefung.mjs', 'scripts/mutationskarten.mjs', 'cli/tbx.mjs', 'frontend/mutationsbereich.mjs',
  'scripts/mutationszuordnung.json', 'frontend/mutationsstufen.json', '.claude/workflow.config.json',
];

/**
 * Die Dateien, deren Aenderung eine Pruefung neu laufen laesst, obwohl sie nicht in ihrem Bereich
 * liegen (E4): der Ablauf im Build-Dienst fuer alle, Skript, Module und Einstellungen fuer die eigenen
 * Treiber. Ein neuer Import der Treiber gehoert hierher; ein Test haelt das fest.
 */
export const WERKZEUGE = [
  { muster: /^/, dateien: ['scripts/ci-pruefung.mjs', 'scripts/ci-behalten.mjs'] },
  { muster: MUTATION, dateien: MUTATIONSWERKZEUGE },
  { muster: ABDECKUNG, dateien: ['scripts/abdeckungspruefung.mjs', ...MUTATIONSWERKZEUGE] },
];

/** Was eine behaltene Pruefung aus den Artefakten des vorigen Laufs braucht. */
const MITZUNEHMEN = [
  { muster: VERIFY, dateien: [JACOCO] },
  { muster: ABDECKUNG, dateien: [ABDECKUNGSDURCHLASS] },
  { muster: MUTATION, dateien: [MUTATIONSDURCHLASS] },
  { muster: VOLLAUF, dateien: [GEDAECHTNIS] },
];

/**
 * Die Pruefungen, deren Tests Dateien aus dem ganzen Repository lesen (Issue #2432): Die Skripttests lesen
 * Doku, Workflows, Dockerfiles und Quellen, `renovate.test.mjs` durchsucht sogar den ganzen Baum. Ihr
 * Bereich `scripts` erfasst das nicht, und eine Liste der gelesenen Dateien bliebe unvollstaendig. Darum
 * laesst jede geaenderte Datei sie neu laufen.
 */
export const GANZES_REPOSITORY = [/^node --test scripts\/\*\.test\.mjs$/];

const dateienVon = (tabelle, kommando) => tabelle.filter((e) => e.muster.test(kommando)).flatMap((e) => e.dateien);
export const werkzeugeVon = (kommando) => dateienVon(WERKZEUGE, kommando);
const liestAlles = (kommando) => GANZES_REPOSITORY.some((muster) => muster.test(kommando));

const MESSUNG_ANDERS = 'gehört nicht zum Commit der Messung';

const istObjekt = (wert) => typeof wert === 'object' && wert !== null && !Array.isArray(wert);

/** Eine begrenzte Zeile ohne Steuerzeichen: Fremder Text darf im Protokoll keine eigene Zeile beginnen. */
export const einzeilig = (text) => String(text).replaceAll(/[\s\p{Cc}]+/gu, ' ').trim().slice(0, GRUND_LAENGE);

// --- Aufrufe --------------------------------------------------------------------

/**
 * Der Grund eines gescheiterten Aufrufs in der Form von `spawnSync`, sonst `null`: die erste Zeile der
 * Meldung; stuerzt ein Skript ab, steht davor noch die Stelle im Code.
 */
function fehlschlag({ status, stderr, error }) {
  if (!error && status === 0) return null;
  const zeilen = String(stderr ?? '').trim().split('\n');
  return error?.message ?? ((zeilen.find((z) => /^\w*Error\b/.test(z)) ?? zeilen[0]) || `Exit-Code ${status}`);
}

/** Ein Aufruf von `gh`; wirft mit der ersten Zeile der Meldung, wenn er scheitert. */
export function ghLesen(gh, ...args) {
  const antwort = gh(...args);
  const grund = fehlschlag(antwort);
  if (grund !== null) throw new Error(`GitHub antwortet nicht: ${grund}`);
  return antwort.stdout;
}

/** Das Repository des Laufs; ohne Angabe riete `gh` es aus den Remotes. */
export function repository(env) {
  if (!env.GITHUB_REPOSITORY) throw new Error('GITHUB_REPOSITORY ist nicht gesetzt');
  return env.GITHUB_REPOSITORY;
}

function gitLesen(git, ...args) {
  const antwort = git(...args);
  const grund = fehlschlag(antwort);
  if (grund !== null) throw new Error(`Git scheitert: ${grund}`);
  return String(antwort.stdout).trim();
}

/** Git mit Frist und ohne Rueckfrage nach Zugangsdaten. */
const gitMitFrist = (wurzel) => (...args) => spawnSync('git', args, {
  cwd: wurzel, encoding: 'utf-8', timeout: FRIST_MS, env: { ...process.env, GIT_TERMINAL_PROMPT: '0' },
});

/** Die Umgebung fuer das Kit: Es ist fremder Code und braucht kein Token. */
export function kitUmgebung({ GITHUB_TOKEN, GH_TOKEN, TBX_TOKEN, ...rest }) {
  return rest;
}

const kitMitFrist = (wurzel) => (ordner, args) => spawnSync(process.execPath, [join(ordner, KIT_SKRIPT), ...args], {
  cwd: wurzel, encoding: 'utf-8', timeout: FRIST_MS, env: kitUmgebung(process.env),
});

/**
 * Legt den Baum des festen Commits in einen leeren Ordner. Geholt und ausgecheckt wird ueber den
 * Commit selbst: Lieferte der Server etwas anderes, gaebe es ihn danach nicht.
 */
function kitHolen(ordner, { git, quelle = KIT_QUELLE }) {
  mkdirSync(ordner, { recursive: true });
  if (readdirSync(ordner).length > 0) throw new Error(`${ordner} ist nicht leer`);
  gitLesen(git, '-C', ordner, 'init', '--quiet');
  gitLesen(git, '-C', ordner, 'fetch', '--quiet', '--depth', '1', quelle.adresse, quelle.commit);
  gitLesen(git, '-C', ordner, 'checkout', '--quiet', '--detach', quelle.commit);
  if (!existsSync(join(ordner, KIT_SKRIPT))) throw new Error(`${KIT_SKRIPT} fehlt im Commit ${quelle.commit}`);
}

// --- Voriger Lauf (E11) -----------------------------------------------------------

function vorigerLauf({ gh, env }) {
  const { GITHUB_REF_NAME: zweig, GITHUB_RUN_NUMBER: nummer } = env;
  if (!zweig || !/^\d+$/.test(nummer ?? '')) throw new Error('GITHUB_REF_NAME oder GITHUB_RUN_NUMBER ist nicht gesetzt');
  const laeufe = JSON.parse(ghLesen(
    gh, 'run', 'list', '--repo', repository(env), '--workflow', WORKFLOW, '--branch', zweig, '--event', 'push',
    '--limit', '20', '--json', 'databaseId,number,status,conclusion,headBranch,event',
  ));
  const [voriger] = laeufe
    .filter((l) => l.headBranch === zweig && l.event === 'push' && l.number < Number(nummer))
    .sort((a, b) => b.number - a.number);
  if (!voriger) throw new Error(`kein voriger Lauf auf ${zweig}`);
  if (voriger.status !== 'completed') throw new Error(`der vorige Lauf ${voriger.databaseId} läuft noch`);
  return { id: String(voriger.databaseId), gruen: voriger.conclusion === 'success' };
}

function artefakteHolen(lauf, ordner, { gh, env }) {
  try {
    ghLesen(gh, 'run', 'download', lauf.id, '--repo', repository(env), '--pattern', 'pruefergebnis-*', '--dir', ordner);
  } catch (err) {
    throw new Error(`die Ergebnisse des Laufs ${lauf.id} sind nicht abrufbar: ${err.message}`);
  }
}

/** Der Text einer gewoehnlichen Datei eines Artefakts, `null`, wenn sie fehlt; wirft, wenn sie nicht lesbar ist. */
function artefaktLesen(ordner, job, pfad) {
  const name = `pruefergebnis-${job}/${pfad}`;
  let echt;
  try {
    echt = realpathSync(join(ordner, name));
  } catch (err) {
    if (err.code === 'ENOENT') return null;
    throw err;
  }
  if (echt !== join(realpathSync(ordner), normalize(name))) throw new Error(`${name} ist eine Verknüpfung`);
  if (statSync(echt).size > GROESSE_HOECHSTENS) throw new Error(`${name} ist zu groß`);
  return readFileSync(echt, 'utf-8');
}

/** Was ein Job gemessen hat, je Kommando; ohne lesbares Ergebnis nichts, dann laufen seine Pruefungen neu. */
function messungenLesen(ordner, job) {
  try {
    const { pruefungen } = JSON.parse(artefaktLesen(ordner, job, ERGEBNIS));
    return pruefungen.map((p) => [p.kommando, p]);
  } catch {
    return [];
  }
}

/** Legt je Job seine Grundlage als eine Datei nach `ziel`; das Kit liest dort alles und nichts anderes. */
function grundlagenSammeln(artefakte, ziel, jobs, lauf) {
  const grundlagen = Object.keys(jobs).map((job) => [job, artefaktLesen(artefakte, job, GRUNDLAGE_PFAD)]).filter(([, text]) => text !== null);
  if (grundlagen.length === 0) throw new Error(`der vorige Lauf ${lauf.id} hat keine Grundlage abgelegt`);
  for (const [job, text] of grundlagen) writeFileSync(join(ziel, `${job}.json`), text);
}

// --- Kit --------------------------------------------------------------------------

function jsonLesen(pfad, name) {
  try {
    return JSON.parse(readFileSync(pfad, 'utf-8'));
  } catch {
    throw new Error(`${name} fehlt oder ist nicht lesbar`);
  }
}

/** Ein Aufruf des Kits fuer die Stufe push; seine Ausgabe erscheint nicht, sonst stuenden zwei Entscheidungen da. */
function kitFahren(kit, { ordner, basis }, ...args) {
  const grund = fehlschlag(kit(ordner, ['run', '--stage', 'push', '--since', basis, ...args]));
  if (grund !== null) throw new Error(`Das Kit scheitert: ${grund}`);
}

function geruestLesen(pfad) {
  const geruest = jsonLesen(pfad, 'Das Gerüst des Kits');
  if (geruest?.art !== 'kit-pruefgrundlage' || geruest.fassung !== 1 || !istObjekt(geruest.laeufe?.[geruest.lauf])) {
    throw new Error('Das Gerüst des Kits hat eine fremde Form');
  }
  if (!Array.isArray(geruest.laufen) || geruest.laufen.length > 0) throw new Error('Das Gerüst des Kits ist nicht leer');
  return geruest;
}

function geruestHolen(kit, aufruf, pfad) {
  // Bei vierzehn Pruefungen ist der vorletzte von hundert Teilen leer.
  kitFahren(kit, aufruf, '--part', '99/100', '--baseline-out', pfad);
  return geruestLesen(pfad);
}

function antwortHolen(kit, aufruf, { grundlagen, pfad, nichtGruen, commit }) {
  kitFahren(kit, aufruf, '--baseline', grundlagen, '--decide-only', pfad, ...(nichtGruen ? ['--baseline-not-green'] : []));
  const name = 'Die Entscheidung des Kits';
  const antwort = jsonLesen(pfad, name);
  if (antwort?.art !== 'kit-pruefentscheidung' || antwort.fassung !== 3 || !Array.isArray(antwort.pruefungen)
    || !istObjekt(antwort.stand?.hashes) || !istObjekt(antwort.laeufe)) {
    throw new Error(`${name} hat eine fremde Form`);
  }
  if (antwort.commit !== commit) throw new Error(`${name} gilt für einen anderen Commit`);
  return antwort;
}

// --- Urteil -----------------------------------------------------------------------

const dauerVon = (messung) => (Number.isFinite(messung?.dauerMs) && messung.dauerMs >= 0 ? messung.dauerMs : null);

/** Ob Lauf, Commit und Commit-Zeit (Unix-Sekunden) einer Messung feststehen. */
const istHerkunft = ({ lauf, commit, commitZeit }) => typeof lauf === 'string' && /^\d+$/.test(lauf)
  && /^[0-9a-f]{40}$/.test(commit) && Number.isSafeInteger(commitZeit) && commitZeit > 0;

/** Ob die Messung gruen ist und zum Lauf des Kits passt. */
const istBelegt = (messung, lauf) => messung?.urteil === 'gruen' && messung.lauf === lauf && istHerkunft(messung);

/**
 * Das erste Werkzeug der Pruefung, dessen Abdruck sich unterscheidet oder nur in einem Stand steht; liest
 * die Pruefung das ganze Repository, die erste solche Datei ueberhaupt.
 */
function geaendertesWerkzeug(kommando, alt, neu) {
  const dateien = liestAlles(kommando) ? Object.keys({ ...alt, ...neu }).sort() : werkzeugeVon(kommando);
  return dateien.find((datei) => Object.hasOwn(alt, datei) !== Object.hasOwn(neu, datei) || alt[datei] !== neu[datei]);
}

/** Warum eine vom Kit behaltene Pruefung doch neu laeuft, sonst `null`. */
function verschaerfen(kommando, { lauf }, { antwort, messungen, amBoardRot }) {
  if (amBoardRot.has(kommando)) return 'im vorigen Lauf rot im Job board (Karten)';
  if (!istBelegt(messungen.get(kommando), lauf)) return `Herkunft der Messung im Lauf ${lauf} nicht feststellbar`;
  const frueher = antwort.laeufe[lauf]?.hashes;
  if (!istObjekt(frueher)) return `Stand des Laufs ${lauf} unbekannt`;
  const datei = geaendertesWerkzeug(kommando, frueher, antwort.stand.hashes);
  return datei === undefined ? null : `${datei} geändert seit dem Lauf ${lauf}`;
}

function urteilen(kommando, lage) {
  const messung = lage.messungen.get(kommando);
  const neu = (grund) => ({ kommando, behalten: false, grund: einzeilig(grund) || 'ohne Grund', dauerMs: dauerVon(messung) });
  if (lage.grund !== null) return neu(lage.grund);
  const urteil = lage.antwort.pruefungen.find((p) => p?.cmd === kommando);
  if (!urteil) return neu('das Kit nennt kein Urteil');
  const grund = urteil.behalten === true ? verschaerfen(kommando, urteil, lage) : urteil.grund ?? '';
  if (grund !== null) return neu(grund);
  const { lauf, commit, commitZeit } = messung;
  return { kommando, behalten: true, grund: einzeilig(urteil.grund), lauf, commit, commitZeit, dauerMs: dauerVon(messung) };
}

const istJacoco = (text) => text !== null && text.includes('<report') && text.trimEnd().endsWith('</report>');

function jacocoLesbar(artefakte, jobs) {
  const job = Object.keys(jobs).find((name) => jobs[name].some((k) => VERIFY.test(k)));
  try {
    return istJacoco(artefaktLesen(artefakte, job, JACOCO));
  } catch {
    return false;
  }
}

/** Ohne den Bericht, den `mvn verify` schreibt, laufen es und die Abdeckungspruefung neu (E5). */
function mitBericht(pruefungen, artefakte, jobs) {
  if (!pruefungen.some((p) => p.behalten && VERIFY.test(p.kommando)) || jacocoLesbar(artefakte, jobs)) return pruefungen;
  return pruefungen.map((p) => (p.behalten && (VERIFY.test(p.kommando) || ABDECKUNG.test(p.kommando))
    ? { kommando: p.kommando, behalten: false, grund: `JaCoCo-Bericht aus dem Lauf ${p.lauf} fehlt oder ist nicht lesbar`, dauerMs: p.dauerMs }
    : p));
}

// --- Zeilen (E10, E12) --------------------------------------------------------------

/** Die Summe als Text; je Pruefung steht die Dauer in Sekunden, weil das Kit nur diese Form rechnet. */
const summeText = (ms) => (ms < 60_000 ? `${Math.round(ms / 1000)} s` : `${Math.round(ms / 60_000)} min`);

/** Die erwartete Dauer: Die Jobs laufen gleichzeitig, darum zaehlt der laengste. */
export function dauerZeile(pruefungen, jobs) {
  const neu = pruefungen.filter((p) => !p.behalten);
  const bekannt = new Map(neu.filter((p) => p.dauerMs !== null).map((p) => [p.kommando, p.dauerMs]));
  if (neu.length > 0 && bekannt.size === 0) return 'Dauer noch unbekannt';
  const summen = Object.values(jobs).map((kommandos) => kommandos.reduce((summe, k) => summe + (bekannt.get(k) ?? 0), 0));
  return `Erwartete Dauer: ${summeText(Math.max(...summen))}${bekannt.size < neu.length ? ' (unvollständig)' : ''}`;
}

/** Genau die Zeilen, die das Kit am Zeilenanfang liest. */
function zeilenVon({ wiederholung, pruefungen }, jobs) {
  return [
    ...(wiederholung ? [`Wiederholung: ${wiederholung}`] : []),
    ...pruefungen.map((p) => {
      if (p.behalten) return `Behalten: ${p.kommando} — Lauf ${p.lauf}`;
      const dauer = p.dauerMs === null ? 'Dauer noch unbekannt' : `erwartet ${Math.round(p.dauerMs / 100) / 10} s`;
      return `Läuft neu: ${p.kommando} — ${p.grund} — ${dauer}`;
    }),
    dauerZeile(pruefungen, jobs),
  ];
}

// --- Ablauf -------------------------------------------------------------------------

/**
 * Sammelt, was zur Entscheidung noetig ist. Scheitert ein Schritt, steht sein Grund in `grund`, und
 * die uebrigen laufen weiter: Geruest und Dauern gelten auch fuer einen vollen Lauf.
 */
function lageErmitteln({ jobs, gh, git, kit, env, quelle }, arbeit) {
  const maengel = [];
  const versuchen = (tun) => {
    try {
      return tun();
    } catch (err) {
      maengel.push(err.message);
      return null;
    }
  };
  const pfad = (name) => join(arbeit, name);
  for (const name of ['artefakte', 'grundlagen']) mkdirSync(pfad(name));

  const commit = versuchen(() => gitLesen(git, 'rev-parse', 'HEAD'));
  const lauf = versuchen(() => vorigerLauf({ gh, env }));
  if (lauf) {
    versuchen(() => {
      artefakteHolen(lauf, pfad('artefakte'), { gh, env });
      grundlagenSammeln(pfad('artefakte'), pfad('grundlagen'), jobs, lauf);
    });
  }
  const aufruf = versuchen(() => {
    try {
      kitHolen(pfad('kit'), { git, quelle });
    } catch (err) {
      throw new Error(`Das Kit ist nicht ladbar: ${err.message}`);
    }
    return { ordner: pfad('kit'), basis: gitLesen(git, 'merge-base', 'HEAD', 'origin/main') };
  });
  const geruest = aufruf && versuchen(() => geruestHolen(kit, aufruf, pfad('geruest.json')));
  // Auch ohne Grundlage gefragt: Das Kit liest die verlangte Wiederholung aus der Nachricht des Commits.
  const antwort = geruest && versuchen(() => antwortHolen(kit, aufruf, {
    grundlagen: pfad('grundlagen'), pfad: pfad('entscheidung.json'), nichtGruen: lauf?.gruen === false, commit,
  }));
  if (maengel.length === 0 && antwort.voll === true) maengel.push('voller Prüflauf verlangt');
  if (maengel.length === 0 && antwort.alles !== undefined) maengel.push(antwort.alles);

  return {
    commit,
    geruest,
    antwort,
    artefakte: pfad('artefakte'),
    messungen: new Map(Object.keys(jobs).flatMap((job) => messungenLesen(pfad('artefakte'), job))),
    amBoardRot: new Set(messungenLesen(pfad('artefakte'), BOARD_JOB).filter(([, p]) => p.urteil === 'rot').map(([kommando]) => kommando)),
    grund: maengel.length === 0 ? null : maengel.join('; ').replaceAll(`${arbeit}/`, ''),
  };
}

/** Die Entscheidung mit den Staenden der Laeufe, aus denen behaltene Ergebnisse stammen. */
function zusammenstellen(lage, jobs) {
  const kommandos = Object.values(jobs).flat();
  const pruefungen = mitBericht(kommandos.map((k) => urteilen(k, lage)), lage.artefakte, jobs);
  const herkunft = new Set(pruefungen.filter((p) => p.behalten).map((p) => p.lauf));
  return {
    commit: lage.commit,
    wiederholung: lage.antwort?.wiederholung ? einzeilig(lage.antwort.wiederholung) : null,
    pruefungen,
    laeufe: Object.fromEntries([...herkunft].map((lauf) => [lauf, lage.antwort.laeufe[lauf]])),
  };
}

function ablegen(ziel, entscheidung, { geruest, artefakte }, jobs) {
  const schreiben = (name, inhalt) => {
    mkdirSync(dirname(join(ziel, name)), { recursive: true });
    writeFileSync(join(ziel, name), inhalt);
  };
  for (const { kommando } of entscheidung.pruefungen.filter((p) => p.behalten)) {
    const job = Object.keys(jobs).find((name) => jobs[name].includes(kommando));
    for (const quelle of [job, BOARD_JOB]) {
      for (const datei of dateienVon(MITZUNEHMEN, kommando)) {
        const text = artefaktLesen(artefakte, quelle, datei);
        if (text !== null) schreiben(`pruefergebnis-${quelle}/${datei}`, text);
      }
    }
  }
  if (geruest) schreiben('geruest.json', `${JSON.stringify(geruest, null, 2)}\n`);
  schreiben('entscheidung.json', `${JSON.stringify(entscheidung, null, 2)}\n`);
}

/** Der volle Lauf, wenn sich nichts ablegen laesst; die Dauern aus `messungen` gelten trotzdem. */
function ohneAblage(grund, jobs, messungen = new Map()) {
  return zusammenstellen({ commit: null, antwort: null, artefakte: null, messungen, grund }, jobs);
}

/**
 * Entscheidet, was behalten wird, legt das Ergebnis ab und liefert `{ entscheidung, zeilen }`; wirft
 * nie. `jobs` nennt je Job seine Kommandos in fester Reihenfolge, `gh` kommt vom Treiber (Form wie
 * `spawnSync`). Tests speisen `wurzel`, `git` und `kit` (`(ordner, argumente)`), beide in derselben
 * Form, `quelle` (wie `KIT_QUELLE`) und `env` ein.
 */
export function entscheiden({ jobs, ...umgebung }) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const env = umgebung.env ?? process.env;
  const werkzeug = {
    jobs,
    env,
    gh: umgebung.gh,
    git: umgebung.git ?? gitMitFrist(wurzel),
    kit: umgebung.kit ?? kitMitFrist(wurzel),
    quelle: umgebung.quelle,
  };
  const mitZeilen = (entscheidung) => ({ entscheidung, zeilen: zeilenVon(entscheidung, jobs) });
  if (!env.RUNNER_TEMP) return mitZeilen(ohneAblage('RUNNER_TEMP ist nicht gesetzt', jobs));

  const ziel = join(env.RUNNER_TEMP, ABLAGE);
  let arbeit = null;
  let lage = null;
  try {
    rmSync(ziel, { recursive: true, force: true });
    arbeit = mkdtempSync(join(env.RUNNER_TEMP, 'behalten-'));
    lage = lageErmitteln(werkzeug, arbeit);
    const entscheidung = zusammenstellen(lage, jobs);
    ablegen(ziel, entscheidung, lage, jobs);
    return mitZeilen(entscheidung);
  } catch (err) {
    // Eine halbe Ablage naehme ein Pruefjob fuer eine ganze; ohne sie faehrt er alles.
    rmSync(ziel, { recursive: true, force: true });
    return mitZeilen(ohneAblage(`die Entscheidung lässt sich nicht ablegen: ${err.message}`, jobs, lage?.messungen));
  } finally {
    if (arbeit !== null) rmSync(arbeit, { recursive: true, force: true });
  }
}

// --- Pruefjob -----------------------------------------------------------------------

/** Die Entscheidung fuer den Commit `stand`; wirft mit Grund, wenn sie nicht gilt. */
function entscheidungLesen(ablage, stand) {
  let entscheidung;
  try {
    entscheidung = JSON.parse(readFileSync(join(ablage, 'entscheidung.json'), 'utf-8'));
  } catch (err) {
    throw new Error(err.code === 'ENOENT' ? 'die Entscheidung fehlt' : `die Entscheidung ist nicht lesbar: ${err.message}`);
  }
  if (!istObjekt(entscheidung) || !istObjekt(entscheidung.laeufe) || !Array.isArray(entscheidung.pruefungen)) {
    throw new Error('die Entscheidung ist nicht lesbar: fremde Form');
  }
  if (entscheidung.commit !== stand) throw new Error('die Entscheidung gilt für einen anderen Commit');
  return entscheidung;
}

function dateiSchreiben(wurzel, pfad, text) {
  mkdirSync(join(wurzel, dirname(pfad)), { recursive: true });
  writeFileSync(join(wurzel, pfad), text);
}

const jsonText = (inhalt) => `${JSON.stringify(inhalt, null, 2)}\n`;

/** Ein JSON-Objekt aus seinem Text; `null` bleibt `null`. */
function objektAus(text, name) {
  if (text === null) return null;
  let inhalt = null;
  try {
    inhalt = JSON.parse(text);
  } catch {
    // Unten gemeldet wie jede andere fremde Form.
  }
  if (!istObjekt(inhalt)) throw new Error(`${name} ist nicht lesbar`);
  return inhalt;
}

function jacocoUebernehmen({ ablage, job, wurzel }) {
  const text = artefaktLesen(ablage, job, JACOCO);
  if (!istJacoco(text)) throw new Error(`${JACOCO} fehlt oder ist nicht lesbar`);
  dateiSchreiben(wurzel, JACOCO, text);
}

/**
 * Legt den Eintrag einer Pruefung aus der Durchlassdatei `datei` unveraendert ab; ohne `schluessel` ist die
 * ganze Datei der Eintrag. Die Fassung des Jobs `board` geht vor, denn nur er kennt die Karten. Ein
 * Eintrag ohne Karten heisst, dass sie nie entstanden: Behalten ginge der Mangel verloren.
 */
function durchlassUebernehmen({ commit }, datei, schluessel, { ablage, job, wurzel }) {
  const eintraege = [BOARD_JOB, job].flatMap((quelle) => {
    const inhalt = objektAus(artefaktLesen(ablage, quelle, datei), datei);
    if (inhalt === null) return [];
    if (schluessel === null) return [inhalt];
    return Object.hasOwn(inhalt, schluessel) ? [inhalt[schluessel]] : [];
  });
  if (eintraege.length === 0) return;
  const [eintrag] = eintraege;
  if (eintrag?.stand !== commit) throw new Error(`der Eintrag in ${datei} ${MESSUNG_ANDERS}`);
  if (!Array.isArray(eintrag.karten) || eintrag.karten.length === 0) throw new Error(`der Eintrag in ${datei} nennt keine Karten`);
  if (schluessel === null) {
    dateiSchreiben(wurzel, datei, jsonText(eintrag));
    return;
  }
  const ort = join(wurzel, datei);
  const bisher = objektAus(existsSync(ort) ? readFileSync(ort, 'utf-8') : null, datei);
  dateiSchreiben(wurzel, datei, jsonText({ ...bisher, [schluessel]: eintrag }));
}

/** Der Text des Gedaechtnisses aus dem Vollauf der Messung. */
function gedaechtnisLesen({ commit }, { ablage, job }) {
  const text = artefaktLesen(ablage, job, GEDAECHTNIS);
  const inhalt = objektAus(text, GEDAECHTNIS);
  if (inhalt === null) throw new Error(`${GEDAECHTNIS} fehlt`);
  if (inhalt.stand !== commit) throw new Error(`${GEDAECHTNIS} ${MESSUNG_ANDERS}`);
  return text;
}

function dateienUebernehmen(pruefung, ort) {
  const { kommando } = pruefung;
  if (VERIFY.test(kommando)) jacocoUebernehmen(ort);
  // Vor dem Eintrag: Fehlt das Gedaechtnis, laeuft der Vollauf neu und braucht keinen.
  if (VOLLAUF.test(kommando)) gedaechtnisLesen(pruefung, ort);
  if (ABDECKUNG.test(kommando)) durchlassUebernehmen(pruefung, ABDECKUNGSDURCHLASS, null, ort);
  if (MUTATION.test(kommando)) durchlassUebernehmen(pruefung, MUTATIONSDURCHLASS, kommando.replace(MUTATION, ''), ort);
}

const gescheitert = ({ lauf }, err) => einzeilig(`Übernahme aus dem Lauf ${lauf} gescheitert: ${err.message}`);

/**
 * Was ein Pruefjob behaelt und was er faehrt; wirft nie. Die Dateien behaltener Pruefungen liegen danach
 * unter `wurzel`, nur das Gedaechtnis des Vollaufs nicht (`gedaechtnisUebernehmen`).
 *
 * `kommandos` sind die des Jobs, `stand` ist der volle Commit von HEAD. Der Auftrag nennt je Kommando in
 * `pruefungen` `behalten`, `grund` und `dauerMs`, bei einem behaltenen auch `lauf`, `commit` und
 * `commitZeit` der Messung; mit den Urteilen geht er an `grundlageSchreiben`.
 */
export function uebernehmen({ job, kommandos, stand, wurzel, env = process.env }) {
  const neu = (kommando, grund, dauerMs = null) => ({ kommando, behalten: false, grund, dauerMs });
  const ablage = join(env.RUNNER_TEMP ?? '', ABLAGE);
  let entscheidung;
  try {
    if (!env.RUNNER_TEMP) throw new Error('RUNNER_TEMP ist nicht gesetzt');
    entscheidung = entscheidungLesen(ablage, stand);
  } catch (err) {
    const grund = einzeilig(err.message);
    return { pruefungen: kommandos.map((k) => neu(k, grund)), laeufe: {}, geruest: null, ohneGeruest: grund };
  }

  const pruefungen = kommandos.map((kommando) => {
    const p = entscheidung.pruefungen.find((e) => e?.kommando === kommando);
    if (!p) return neu(kommando, 'die Entscheidung nennt sie nicht');
    const grund = einzeilig(p.grund);
    const dauerMs = dauerVon(p);
    if (p.behalten !== true) return neu(kommando, grund, dauerMs);
    if (!istHerkunft(p) || !istObjekt(entscheidung.laeufe[p.lauf])) return neu(kommando, 'die Herkunft der Messung steht nicht fest', dauerMs);
    try {
      dateienUebernehmen(p, { ablage, job, wurzel });
    } catch (err) {
      return neu(kommando, gescheitert(p, err), dauerMs);
    }
    return { kommando, behalten: true, grund, lauf: p.lauf, commit: p.commit, commitZeit: p.commitZeit, dauerMs };
  });

  const auftrag = { pruefungen, laeufe: entscheidung.laeufe, geruest: null, ohneGeruest: null };
  try {
    return { ...auftrag, geruest: geruestLesen(join(ablage, 'geruest.json')) };
  } catch (err) {
    return { ...auftrag, ohneGeruest: einzeilig(err.message) };
  }
}

/**
 * Ersetzt das geladene Gedaechtnis durch das des behaltenen Vollaufs `pruefung`. Der Job ruft das erst
 * nach der Aenderungspruefung auf, die noch das geladene liest. Liefert `null` oder den Grund, aus dem
 * der Vollauf doch neu laufen muss.
 */
export function gedaechtnisUebernehmen(pruefung, { job, wurzel, env = process.env }) {
  try {
    dateiSchreiben(wurzel, GEDAECHTNIS, gedaechtnisLesen(pruefung, { ablage: join(env.RUNNER_TEMP, ABLAGE), job }));
    return null;
  } catch (err) {
    return gescheitert(pruefung, err);
  }
}

/**
 * Schreibt die Grundlage des Jobs aus dem Auftrag und seinen Pruefungen mit `urteil`; eine ohne Urteil
 * fehlt darin. Nur ein behaltenes Gruen gehoert zum Lauf seiner Messung: Macht die Frist der Karten es
 * rot, ist das ein Urteil des jetzigen Laufs (E6). Liefert `null` oder den Grund, aus dem keine Datei
 * entstand; das Urteil des Jobs aendert das nicht.
 */
export function grundlageSchreiben({ geruest, laeufe, ohneGeruest }, pruefungen, { wurzel }) {
  try {
    // Eine liegengebliebene gehoerte zu einem anderen Stand.
    rmSync(join(wurzel, GRUNDLAGE_PFAD), { force: true });
    if (geruest === null) return ohneGeruest;
    const staende = { ...geruest.laeufe };
    const laufen = pruefungen.filter((p) => ['gruen', 'rot'].includes(p.urteil)).map((p) => {
      const behalten = p.behalten && p.urteil === 'gruen';
      if (behalten) staende[p.lauf] = laeufe[p.lauf];
      return { cmd: p.kommando, ergebnis: p.urteil, dauerMs: dauerVon(p), lauf: behalten ? p.lauf : geruest.lauf };
    });
    dateiSchreiben(wurzel, GRUNDLAGE_PFAD, jsonText({ ...geruest, laufen, laeufe: staende }));
    return null;
  } catch (err) {
    return einzeilig(`die Grundlage lässt sich nicht schreiben: ${err.message}`);
  }
}

/** Die Kommandozeile; liefert den Exit-Code. `umgebung` speist `git`, `quelle` und `ausgabe` ein. */
export function laufen(argv, umgebung = {}) {
  const ausgabe = umgebung.ausgabe ?? ((text) => process.stdout.write(text));
  const [kommando, ordner] = argv;
  if (argv.length !== 2 || kommando !== 'kit-holen') {
    ausgabe('Aufruf: node scripts/ci-behalten.mjs kit-holen <leerer Ordner>\n');
    return 1;
  }
  try {
    kitHolen(resolve(ordner), { git: umgebung.git ?? gitMitFrist(process.cwd()), quelle: umgebung.quelle });
  } catch (err) {
    ausgabe(`Das Kit ist nicht ladbar: ${einzeilig(err.message)}\n`);
    return 1;
  }
  ausgabe(`Kit geladen: ${join(ordner, KIT_SKRIPT)}\n`);
  return 0;
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = laufen(process.argv.slice(2));
}
