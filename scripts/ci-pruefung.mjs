#!/usr/bin/env node
/**
 * ci-pruefung.mjs — Treiber der vollen Pruefung im Build-Dienst (Issue #2368, Plan #2363).
 *
 * Nutzung: node scripts/ci-pruefung.mjs <paket|frontend|backend|mutation-backend|mutation-frontend>
 *
 * Im Build-Dienst laufen dieselben Pruefungen wie lokal bei `push main`, aber ohne das Kit: Es ist
 * nicht versioniert. Der Treiber liest die Kommandos aus `buildChecks` der versionierten Einstellung
 * und faehrt je Job eine Teilmenge nacheinander (E2, E4).
 *
 * 1. Rot ist ein Exit-Code ungleich 0, ein Startfehler und bei Maven ein Fehlermerkmal am
 *    Zeilenanfang. Nach einem Rot laeuft die Teilmenge zu Ende, wiederholt wird nichts (E3).
 * 2. Das Letzte im Protokoll ist der Block `Fuer den Abschlussbericht:`. Das Kit liest je Job nur den
 *    letzten Block; eine Pruefung, die selbst einen ausgibt, steht immer davor.
 * 3. Die Jobs mit Board legen `pruefergebnis/pruefergebnis.json` ab, auch bei Rot: `job`, `stand`
 *    (voller Commit von HEAD) und `pruefungen` mit `kommando` und `urteil`. Der Workflow laedt den
 *    Ordner hoch (E12).
 *
 * Passen Einstellung und Jobs nicht zusammen, laeuft nichts und der Exit-Code ist 1: Eine Pruefung,
 * die niemand faehrt, darf nicht wie eine gruene aussehen.
 */
import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync, realpathSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const BERICHT_KOPF = 'Fuer den Abschlussbericht:';
export const ERGEBNIS_PFAD = 'pruefergebnis/pruefergebnis.json';

const CONFIG_PFAD = '.claude/workflow.config.json';
const URSACHE_LAENGE = 500;

/**
 * Welche Pruefung in welchem Job laeuft, in fester Reihenfolge. Jedes Muster trifft genau einen
 * Eintrag aus `buildChecks`; das Kommando selbst steht nur dort.
 *
 * - `backend`: Die Abdeckungspruefung liest den Bericht, den `mvn verify` gerade geschrieben hat.
 * - `mutation-backend`: Die Aenderungspruefung liest das Gedaechtnis des vorigen Vollaufs, bevor der
 *   neue es ueberschreibt. Beide schreiben Karten zu denselben Dateien, parallel entstuenden doppelte.
 * - `paket`: Der Paketlauf von Maven steht fuer sich, weil er ohne JaCoCo in dasselbe `target/` baut.
 */
export const JOBS = {
  paket: {
    board: false,
    muster: [
      /^mvn .*-Dit\.test=OpenApiIT verify$/,
      /^node --test cli\//,
      /^node --test scripts\//,
      /^node scripts\/mutationspruefung\.mjs zuordnung frontend$/,
      /^node scripts\/mutationspruefung\.mjs zuordnung backend$/,
    ],
  },
  frontend: {
    board: false,
    muster: [
      /^npm --prefix frontend run build$/,
      /^npm --prefix frontend run lint$/,
      /^npm --prefix frontend run test:coverage$/,
      /^npm --prefix docs-site .*run build$/,
    ],
  },
  backend: {
    board: true,
    muster: [/^mvn verify$/, /^node scripts\/abdeckungspruefung\.mjs$/],
  },
  'mutation-backend': {
    board: true,
    muster: [
      /^node scripts\/mutationspruefung\.mjs aenderung backend$/,
      /^node scripts\/mutationspruefung\.mjs vollauf backend$/,
    ],
  },
  'mutation-frontend': {
    board: true,
    muster: [/^node scripts\/mutationspruefung\.mjs aenderung frontend$/],
  },
};

// --- Aufteilung ---------------------------------------------------------------

/** Die Kommandos eines Jobs in seiner Reihenfolge. */
export function jobPruefungen(job, kommandos) {
  return JOBS[job].muster.flatMap((muster) => kommandos.filter((k) => muster.test(k)));
}

/** Muster eines Jobs, die keinen oder mehrere Eintraege treffen. */
function musterBefunde(job, kommandos) {
  return JOBS[job].muster.flatMap((muster) => {
    const treffer = kommandos.filter((k) => muster.test(k));
    if (treffer.length === 1) return [];
    return [treffer.length === 0
      ? `Job '${job}': kein Eintrag in buildChecks passt zu ${muster}`
      : `Job '${job}': mehrere Einträge in buildChecks passen zu ${muster}: ${treffer.join(' | ')}`];
  });
}

/** Wo Einstellung und Jobs nicht zusammenpassen; leer, wenn jeder Eintrag genau einem Job gehoert. */
export function zuordnungPruefen(kommandos) {
  const befunde = Object.keys(JOBS).flatMap((job) => musterBefunde(job, kommandos));
  for (const kommando of new Set(kommandos)) {
    const jobs = Object.keys(JOBS).filter((job) => JOBS[job].muster.some((m) => m.test(kommando)));
    if (jobs.length === 0) befunde.push(`'${kommando}' gehört keinem Job — in JOBS (scripts/ci-pruefung.mjs) eintragen`);
    if (jobs.length > 1) befunde.push(`'${kommando}' gehört mehreren Jobs: ${jobs.join(', ')}`);
  }
  return befunde;
}

/** Die Kommandos aus `buildChecks`; wirft mit Grund, wenn die Einstellung nicht lesbar ist. */
function kommandosLesen(wurzel) {
  let eintraege;
  try {
    eintraege = JSON.parse(readFileSync(join(wurzel, CONFIG_PFAD), 'utf-8'))?.buildChecks;
  } catch (err) {
    throw new Error(`${CONFIG_PFAD} ist nicht lesbar: ${err.message}`);
  }
  if (!Array.isArray(eintraege) || eintraege.length === 0) {
    throw new Error(`${CONFIG_PFAD} nennt keine buildChecks.`);
  }
  if (!eintraege.every((e) => typeof e?.cmd === 'string' && e.cmd !== '')) {
    throw new Error(`${CONFIG_PFAD}: ein Eintrag in buildChecks hat kein Kommando (cmd).`);
  }
  return eintraege.map((e) => e.cmd);
}

// --- Urteil und Ursache -------------------------------------------------------

const MAVEN = /^mvnw?\s/;
// Maven setzt vor `BUILD FAILURE` sein Log-Level: `[INFO] BUILD FAILURE`.
const MERKMAL = /^(?:\[ERROR\]|(?:\[[A-Z]+\] )?BUILD FAILURE)/;
const MERKMAL_MIT_INHALT = /^\[ERROR\]\s*\S/;

const PROJEKTTREIBER = /^node scripts\/(?:mutations|abdeckungs)pruefung\.mjs\b/;
// Die Saetze, mit denen die Projekttreiber ein Rot begruenden.
const TREIBER_GRUND = /unterschritten|Board-Fehler|^Überfällige Karten|nicht prüfbar|Geprüft wurde deshalb nichts|fehlt oder ist nicht lesbar|ohne zuordenbare Quelle/i;

const BESTANDENER_TEST = /^(?:✔|✓|ok\s)/;
const FEHLERWORT = /\b(?:\w*(?:Error|Exception):|errors?\b|failed\b|failures?\b|fehler\b)/i;
const NULL_ZAEHLER = /\b(?:errors?|failures?|failed|fehler)\s*[:=]\s*0\b|\b0\s+(?:errors?|failures?|failed|fehler)\b/gi;

const hatFehlerwort = (zeile) => !BESTANDENER_TEST.test(zeile) && FEHLERWORT.test(zeile.replaceAll(NULL_ZAEHLER, ''));

const ANSI = /\u001b\[[0-9;?]*[A-Za-z]/g;
const STEUERZEICHEN = /[\u0000-\u001f\u007f]+/g;

/** Die Zeilen eines Kanals ohne Farbcodes; ein Wagenruecklauf (Fortschrittsanzeige) beendet eine Zeile. */
const zeilenVon = (text) => text.replaceAll(ANSI, '').split(/\r\n|\n|\r/);

/** Der erste gescheiterte Test von `node --test`: aus der Zusammenfassung oder, ohne Terminal unter Node 22, aus TAP. */
function ersterFehlschlag(zeilen) {
  const kopf = zeilen.indexOf('✖ failing tests:');
  if (kopf >= 0) return zeilen.slice(kopf + 1).find((z) => z.startsWith('✖ '));
  return zeilen.find((z) => /^not ok \d+/.test(z) && !/ # (?:TODO|SKIP)\b/i.test(z));
}

/**
 * Die erste aussagekraeftige Fehlerzeile einer roten Ausgabe oder `null`. Erst die Stelle, an der ein
 * Werkzeug seinen Fehlschlag selbst nennt, dann die erste Zeile mit einem Fehlerwort. stdout geht vor:
 * Auf stderr stehen oft Meldungen bestandener Tests.
 */
export function ursacheAus(kommando, { stdout, stderr }) {
  const zeilen = [...zeilenVon(stdout), ...zeilenVon(stderr)].map((z) => z.replaceAll(STEUERZEICHEN, ' ').trim());
  const zeile = (PROJEKTTREIBER.test(kommando) ? zeilen.find((z) => TREIBER_GRUND.test(z)) : undefined)
    ?? ersterFehlschlag(zeilen)
    ?? (MAVEN.test(kommando) ? zeilen.find((z) => MERKMAL_MIT_INHALT.test(z)) : undefined)
    ?? zeilen.find((z) => /^FAIL\s/.test(z))
    ?? zeilen.find(hatFehlerwort)
    ?? (MAVEN.test(kommando) ? zeilen.find((z) => MERKMAL.test(z)) : undefined);
  if (zeile === undefined) return null;
  return zeile.length > URSACHE_LAENGE ? `${zeile.slice(0, URSACHE_LAENGE - 1)}…` : zeile;
}

/** Urteil und bei Rot die Ursache einer gelaufenen Pruefung. */
function urteilen(kommando, { code, signal, fehler }, ausgabe) {
  if (fehler) return { kommando, urteil: 'rot', ursache: `Start gescheitert: ${fehler.message}` };
  const merkmal = MAVEN.test(kommando)
    && [ausgabe.stdout, ausgabe.stderr].some((text) => zeilenVon(text).some((z) => MERKMAL.test(z)));
  if (code === 0 && !merkmal) return { kommando, urteil: 'gruen' };
  if (signal) return { kommando, urteil: 'rot', ursache: `beendet durch ${signal}` };
  return { kommando, urteil: 'rot', ursache: ursacheAus(kommando, ausgabe) ?? `Exit-Code ${code}` };
}

// --- Prozess ------------------------------------------------------------------

/**
 * Startet ein Kommando ueber die Shell, wie das Kit es tut: Die Einstellung nutzt `&&` und Muster wie
 * `scripts/*.test.mjs`. Gewartet wird auf `close`, nicht auf `exit` — erst dann ist auch die Ausgabe
 * von Enkelprozessen da, und nach dem Berichtsblock kommt nichts mehr.
 */
export function starten(kommando, { cwd, empfange }) {
  return new Promise((fertig) => {
    const kind = spawn(kommando, { cwd, shell: true, stdio: ['ignore', 'pipe', 'pipe'] });
    for (const kanal of ['stdout', 'stderr']) {
      kind[kanal].setEncoding('utf-8');
      kind[kanal].on('data', (text) => empfange(kanal, text));
    }
    kind.on('error', (fehler) => fertig({ code: null, signal: null, fehler }));
    kind.on('close', (code, signal) => fertig({ code, signal, fehler: null }));
  });
}

/** Schreibt fortlaufend und weiss, ob die letzte Zeile beendet ist — der Block braucht den Zeilenanfang. */
function protokoll(ausgabe) {
  let offen = false;
  const schreibe = (text) => {
    if (text === '') return;
    ausgabe(text);
    offen = !text.endsWith('\n');
  };
  return { schreibe, zeile: (text) => schreibe(`${offen ? '\n' : ''}${text}\n`) };
}

async function pruefungFahren(kommando, { wurzel, starte, log }) {
  // Je Kanal getrennt: Ein Stueck stderr mitten in einer Zeile von stdout verdeckte sonst ein Merkmal.
  const gesammelt = { stdout: [], stderr: [] };
  log.zeile(`$ ${kommando}`);
  const ende = await starte(kommando, {
    cwd: wurzel,
    empfange: (kanal, text) => {
      gesammelt[kanal].push(text);
      log.schreibe(text);
    },
  });
  return urteilen(kommando, ende, { stdout: gesammelt.stdout.join(''), stderr: gesammelt.stderr.join('') });
}

// --- Ergebnis -----------------------------------------------------------------

/** Schreibt `pruefergebnis.json` unter `wurzel`; `scripts/ci-ergebnisse.mjs` (Issue #2371) liest diese Form. */
export function ergebnisSchreiben(wurzel, { job, stand, pruefungen }) {
  const pfad = join(wurzel, ERGEBNIS_PFAD);
  mkdirSync(dirname(pfad), { recursive: true });
  const inhalt = { job, stand, pruefungen: pruefungen.map(({ kommando, urteil }) => ({ kommando, urteil })) };
  writeFileSync(pfad, `${JSON.stringify(inhalt, null, 2)}\n`);
}

function berichtsblock(pruefungen) {
  return [
    BERICHT_KOPF,
    ...pruefungen.map((p) => `gelaufen: ${p.kommando} → ${p.urteil}`),
    ...pruefungen.filter((p) => p.urteil === 'rot').map((p) => `Verursacher (${p.kommando}): ${p.ursache}`),
  ].join('\n');
}

/** Was vor der ersten Pruefung feststehen muss; wirft mit Grund. */
function vorbereiten(argv, { wurzel, git }) {
  const [job] = argv;
  if (!Object.hasOwn(JOBS, job ?? '')) {
    throw new Error(`Unbekannter Job '${job ?? ''}'. Erlaubt: ${Object.keys(JOBS).join(', ')}.`);
  }
  // Ein liegengebliebenes Ergebnis saehe nach einem Abbruch aus wie das dieses Laufs.
  if (JOBS[job].board) rmSync(join(wurzel, ERGEBNIS_PFAD), { force: true });
  const kommandos = kommandosLesen(wurzel);
  const befunde = musterBefunde(job, kommandos);
  if (befunde.length > 0) throw new Error(`${CONFIG_PFAD} passt nicht zum Job.\n${befunde.join('\n')}`);
  if (!JOBS[job].board) return { job, stand: null, kommandos: jobPruefungen(job, kommandos) };

  const kopf = git('rev-parse', 'HEAD');
  const stand = kopf.status === 0 ? kopf.stdout.trim() : '';
  if (stand === '') throw new Error('Der Commit von HEAD ist nicht auflösbar — ohne ihn gehört das Ergebnis zu keinem Stand.');
  return { job, stand, kommandos: jobPruefungen(job, kommandos) };
}

/**
 * Faehrt einen Job und liefert den Exit-Code. `umgebung` speist in Tests `wurzel`, `ausgabe`
 * (Schreiben), `git` (wie `spawnSync`) und `starte` (Prozessstart, Form wie `starten`) ein.
 */
export async function laufen(argv, umgebung = {}) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const log = protokoll(umgebung.ausgabe ?? ((text) => process.stdout.write(text)));
  const git = umgebung.git ?? ((...args) => spawnSync('git', args, { cwd: wurzel, encoding: 'utf-8' }));
  const starte = umgebung.starte ?? starten;

  let auftrag;
  try {
    auftrag = vorbereiten(argv, { wurzel, git });
  } catch (err) {
    log.zeile(`${err.message}\nGeprüft wurde deshalb nichts.`);
    return 1;
  }

  const pruefungen = [];
  for (const kommando of auftrag.kommandos) {
    pruefungen.push(await pruefungFahren(kommando, { wurzel, starte, log }));
  }

  let rot = pruefungen.some((p) => p.urteil === 'rot');
  if (JOBS[auftrag.job].board) {
    try {
      ergebnisSchreiben(wurzel, { ...auftrag, pruefungen });
    } catch (err) {
      log.zeile(`${ERGEBNIS_PFAD} ließ sich nicht schreiben: ${err.message} — der Lauf ist rot, sein Ergebnis fehlte sonst im Bericht.`);
      rot = true;
    }
  }
  // Das Kit wertet den letzten Block: Danach schreibt der Treiber nichts mehr.
  log.zeile(berichtsblock(pruefungen));
  return rot ? 1 : 0;
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = await laufen(process.argv.slice(2));
}
