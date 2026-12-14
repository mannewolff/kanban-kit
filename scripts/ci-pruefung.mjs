#!/usr/bin/env node
/**
 * ci-pruefung.mjs — Treiber der vollen Pruefung im Build-Dienst (Issue #2368, Plan #2363).
 *
 * Nutzung: node scripts/ci-pruefung.mjs <paket|frontend|backend|mutation-backend|mutation-frontend>
 *          node scripts/ci-pruefung.mjs <entscheidung|gedaechtnis>
 *
 * Gestartet wird er von .github/workflows/pruefung.yml (Issue #2370).
 *
 * Im Build-Dienst laufen dieselben Pruefungen wie lokal bei `push main`, aber ohne das Kit: Es ist
 * nicht versioniert. Der Treiber liest die Kommandos aus `buildChecks` der versionierten Einstellung
 * und faehrt je Job eine Teilmenge nacheinander (E2, E4).
 *
 * 1. Rot ist ein Exit-Code ungleich 0, ein Startfehler und bei Maven ein Fehlermerkmal am
 *    Zeilenanfang. Nach einem Rot laeuft die Teilmenge zu Ende, wiederholt wird nichts (E3).
 * 2. Das Letzte im Protokoll ist der Block `Fuer den Abschlussbericht:`. Das Kit liest je Job nur den
 *    letzten Block; eine Pruefung, die selbst einen ausgibt, steht immer davor.
 * 3. Die Jobs mit `ergebnis` legen `pruefergebnis/pruefergebnis.json` ab, auch bei Rot: `job`, `stand`
 *    (voller Commit von HEAD) und `pruefungen` mit `kommando` und `urteil`. Der Workflow laedt den
 *    Ordner hoch (E12).
 * 4. Kein Job bekommt hier das Board-Token (Issue #2384): Jede Pruefung startet Code fremder
 *    Abhaengigkeiten, und der erbt die Umgebung. Liegezeit und Karten uebernimmt danach der Job
 *    `board` mit `scripts/ci-board.mjs` aus den abgelegten Ergebnissen.
 * 5. Bei SIGINT und SIGTERM (Abbruch des Laufs bei GitHub, Issue #2416) beendet der Treiber die laufende
 *    Pruefung samt allen Prozessen, die sie gestartet hat, spaetestens nach 3 Sekunden mit SIGKILL, und
 *    startet keine weitere. Ergebnis und Berichtsblock nennen dann nur die zu Ende gelaufenen
 *    Pruefungen; eine Zeile vor dem Block nennt das Signal und die uebrigen. Der Exit-Code ist 1. Das
 *    Signal kommt nur an, wenn der Schritt im Workflow ihn mit `exec node` startet.
 *
 * Passen Einstellung und Jobs nicht zusammen, laeuft nichts und der Exit-Code ist 1: Eine Pruefung,
 * die niemand faehrt, darf nicht wie eine gruene aussehen.
 *
 * Die beiden Unterkommandos pruefen nichts, sie lesen nur bei GitHub und enden immer mit 0:
 * `entscheidung` nennt die erwartete Dauer (E15), `gedaechtnis` holt das Gedaechtnis des letzten
 * Vollaufs auf `main` (E11). Was fehlt, sagen sie; es sperrt das Veroeffentlichen nicht.
 */
import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const BERICHT_KOPF = 'Fuer den Abschlussbericht:';
export const ERGEBNIS_PFAD = 'pruefergebnis/pruefergebnis.json';
/** Wo `mutationspruefung.mjs` das Gedaechtnis des Backend-Vollaufs liest und schreibt. */
export const GEDAECHTNIS_PFAD = '.claude/mutationsvollauf-backend.json';

const CONFIG_PFAD = '.claude/workflow.config.json';
const URSACHE_LAENGE = 500;
const ABBRUCHSIGNALE = ['SIGINT', 'SIGTERM'];
/** GitHub beendet wenige Sekunden nach dem ersten Signal hart; bis dahin muss der Block stehen. */
const ABBRUCH_FRIST_MS = 3000;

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
    ergebnis: false,
    muster: [
      /^mvn .*-Dit\.test=OpenApiIT verify$/,
      /^node --test cli\//,
      /^node --test scripts\//,
      /^node scripts\/mutationspruefung\.mjs zuordnung frontend$/,
      /^node scripts\/mutationspruefung\.mjs zuordnung backend$/,
    ],
  },
  frontend: {
    ergebnis: false,
    muster: [
      /^npm --prefix frontend run build$/,
      /^npm --prefix frontend run lint$/,
      /^npm --prefix frontend run test:coverage$/,
      /^npm --prefix docs-site .*run build$/,
    ],
  },
  backend: {
    ergebnis: true,
    muster: [/^mvn verify$/, /^node scripts\/abdeckungspruefung\.mjs$/],
  },
  'mutation-backend': {
    ergebnis: true,
    muster: [
      /^node scripts\/mutationspruefung\.mjs aenderung backend$/,
      /^node scripts\/mutationspruefung\.mjs vollauf backend$/,
    ],
  },
  'mutation-frontend': {
    ergebnis: true,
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
const TREIBER_GRUND = /unterschritten|Board-Fehler|^Überfällige Karten|nicht prüfbar|Geprüft wurde deshalb nichts|fehlt oder ist nicht lesbar|^Übergabe an den Job board gescheitert|ohne zuordenbare Quelle/i;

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
 *
 * Das Kommando laeuft in einer eigenen Prozessgruppe. Loest der Aufrufer `abbruch` (AbortSignal) aus,
 * endet die ganze Gruppe: erst mit SIGTERM, nach der Frist mit SIGKILL. Auf Ausgabe, die dann noch
 * jemand offen haelt, wartet `starten` nicht.
 */
export function starten(kommando, { cwd, empfange, abbruch }) {
  return new Promise((fertig) => {
    const kind = spawn(kommando, { cwd, shell: true, detached: true, stdio: ['ignore', 'pipe', 'pipe'] });
    let frist;
    const gruppeBeenden = (signal) => {
      try {
        process.kill(-kind.pid, signal);
      } catch {
        // Die Gruppe gibt es nicht mehr (ESRCH, auf macOS auch EPERM); der Abschluss geht weiter.
      }
    };
    const hartBeenden = () => {
      gruppeBeenden('SIGKILL');
      for (const kanal of [kind.stdout, kind.stderr]) kanal.destroy();
      kind.unref();
      enden({ code: null, signal: 'SIGKILL', fehler: null });
    };
    const abbrechen = () => {
      frist = setTimeout(hartBeenden, ABBRUCH_FRIST_MS);
      gruppeBeenden('SIGTERM');
    };
    const enden = (ende) => {
      clearTimeout(frist);
      abbruch?.removeEventListener('abort', abbrechen);
      fertig(ende);
    };
    abbruch?.addEventListener('abort', abbrechen, { once: true });
    for (const kanal of ['stdout', 'stderr']) {
      kind[kanal].setEncoding('utf-8');
      kind[kanal].on('data', (text) => empfange(kanal, text));
    }
    kind.on('error', (fehler) => enden({ code: null, signal: null, fehler }));
    kind.on('close', (code, signal) => {
      // Ein Enkelprozess ohne offene Ausgabe kann das SIGTERM ueberlebt haben.
      if (abbruch?.aborted) gruppeBeenden('SIGKILL');
      enden({ code, signal, fehler: null });
    });
  });
}

/**
 * Schreibt fortlaufend und weiss, ob die letzte Zeile beendet ist — der Block braucht den Zeilenanfang.
 * Nach `schluss` schreibt es nichts mehr, auch keine verspaetete Ausgabe einer abgebrochenen Pruefung.
 */
function protokoll(ausgabe) {
  let offen = false;
  let beendet = false;
  const schreibe = (text) => {
    if (text === '' || beendet) return;
    ausgabe(text);
    offen = !text.endsWith('\n');
  };
  const zeile = (text) => schreibe(`${offen ? '\n' : ''}${text}\n`);
  const schluss = (text) => {
    zeile(text);
    beendet = true;
  };
  return { schreibe, zeile, schluss };
}

async function pruefungFahren(kommando, { wurzel, starte, log, abbruch }) {
  // Je Kanal getrennt: Ein Stueck stderr mitten in einer Zeile von stdout verdeckte sonst ein Merkmal.
  const gesammelt = { stdout: [], stderr: [] };
  log.zeile(`$ ${kommando}`);
  const ende = await starte(kommando, {
    cwd: wurzel,
    abbruch,
    empfange: (kanal, text) => {
      gesammelt[kanal].push(text);
      log.schreibe(text);
    },
  });
  return urteilen(kommando, ende, { stdout: gesammelt.stdout.join(''), stderr: gesammelt.stderr.join('') });
}

/**
 * Faehrt die Kommandos nacheinander und liefert die Pruefungen mit Urteil. Die beim Abbruch laufende
 * hat keines, gleich mit welchem Exit-Code sie endet: Zu Ende geprueft hat sie nicht.
 */
async function pruefungenFahren(kommandos, umgebung) {
  const pruefungen = [];
  for (const kommando of kommandos) {
    const pruefung = await pruefungFahren(kommando, umgebung);
    if (umgebung.abbruch.aborted) break;
    pruefungen.push(pruefung);
  }
  return pruefungen;
}

/** Faehrt `tun(abbruch)`; das erste Abbruchsignal von `signale` loest `abbruch` aus, weitere tun nichts. */
async function mitAbbruch(signale, tun) {
  const abbruch = new AbortController();
  const behandeln = (signal) => abbruch.abort(signal);
  for (const signal of ABBRUCHSIGNALE) signale.on(signal, behandeln);
  try {
    return await tun(abbruch.signal);
  } finally {
    for (const signal of ABBRUCHSIGNALE) signale.off(signal, behandeln);
  }
}

// --- Ergebnis -----------------------------------------------------------------

/** Schreibt `pruefergebnis.json` unter `wurzel`; `ci-board.mjs` und `ci-ergebnisse.mjs` lesen diese Form. */
export function ergebnisSchreiben(wurzel, { job, stand, pruefungen }) {
  const pfad = join(wurzel, ERGEBNIS_PFAD);
  mkdirSync(dirname(pfad), { recursive: true });
  const inhalt = { job, stand, pruefungen: pruefungen.map(({ kommando, urteil }) => ({ kommando, urteil })) };
  writeFileSync(pfad, `${JSON.stringify(inhalt, null, 2)}\n`);
}

export function berichtsblock(pruefungen) {
  return [
    BERICHT_KOPF,
    ...pruefungen.map((p) => `gelaufen: ${p.kommando} → ${p.urteil}`),
    ...pruefungen.filter((p) => p.urteil === 'rot').map((p) => `Verursacher (${p.kommando}): ${p.ursache}`),
  ].join('\n');
}

// --- Unterkommandos ohne Pruefung ----------------------------------------------

const WORKFLOW = 'pruefung.yml';
const GEDAECHTNIS_ARTEFAKT = 'mutationsvollauf-backend';
const GH_FRIST_MS = 120_000;

/** Ein Aufruf von `gh`; wirft mit der ersten Zeile der Meldung, wenn er scheitert. */
function ghLesen(gh, ...args) {
  const { status, stdout, stderr, error } = gh(...args);
  if (error || status !== 0) {
    const grund = error?.message ?? (String(stderr ?? '').trim().split('\n')[0] || `Exit-Code ${status}`);
    throw new Error(`GitHub antwortet nicht: ${grund}`);
  }
  return stdout;
}

/** Das Repository des Laufs; ohne Angabe riete `gh` es aus den Remotes. */
function repository(env) {
  if (!env.GITHUB_REPOSITORY) throw new Error('GITHUB_REPOSITORY ist nicht gesetzt');
  return env.GITHUB_REPOSITORY;
}

/** Laufzeit in ms oder `NaN`. */
const laufzeit = (lauf) => Date.parse(lauf.updatedAt) - Date.parse(lauf.startedAt);

/**
 * Die Laufzeit des juengsten gruenen Laufs als Zeile, die das Kit im Job `entscheidung` liest (E15).
 * Ein Neustart der roten Jobs zaehlt nicht: Seine Startzeit ist die des Neustarts, gemessen waere
 * nur der Rest.
 */
function dauerNennen({ gh, env }) {
  const laeufe = JSON.parse(ghLesen(
    gh, 'run', 'list', '--repo', repository(env), '--workflow', WORKFLOW,
    '--status', 'success', '--event', 'push', '--limit', '20', '--json', 'attempt,startedAt,updatedAt',
  ));
  const [juengster] = laeufe
    .filter((l) => l.attempt === 1 && laufzeit(l) > 0)
    .sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt));
  if (!juengster) throw new Error(`noch kein grüner Lauf von ${WORKFLOW}`);
  return `Erwartete Dauer: ${Math.max(1, Math.round(laufzeit(juengster) / 60_000))} min`;
}

/**
 * Ob das Artefakt aus einem Lauf dieses Repositorys ueber einen veroeffentlichten Stand stammt (E11).
 * Der Zweigname genuegt nicht: Auch der Zweig eines Forks kann `main` heissen.
 */
function vertrauenswuerdig(artefakt, git) {
  const lauf = artefakt.workflow_run;
  return artefakt.name === GEDAECHTNIS_ARTEFAKT && !artefakt.expired
    && Boolean(lauf?.head_sha) && Boolean(lauf.repository_id) && lauf.head_repository_id === lauf.repository_id
    && git('merge-base', '--is-ancestor', lauf.head_sha, 'origin/main').status === 0;
}

/** Laedt das juengste passende Gedaechtnis des Vollaufs an seinen Ort. */
function gedaechtnisHolen({ wurzel, gh, git, env }) {
  const repo = repository(env);
  const { artifacts } = JSON.parse(
    ghLesen(gh, 'api', `repos/${repo}/actions/artifacts?name=${GEDAECHTNIS_ARTEFAKT}&per_page=100`),
  );
  const artefakt = artifacts
    .sort((a, b) => Date.parse(b.created_at) - Date.parse(a.created_at))
    .find((a) => vertrauenswuerdig(a, git));
  if (!artefakt) throw new Error(`kein Artefakt ${GEDAECHTNIS_ARTEFAKT} aus einem Lauf dieses Repositorys über origin/main`);

  const { id, head_sha: commit } = artefakt.workflow_run;
  const ordner = mkdtempSync(join(tmpdir(), 'gedaechtnis-'));
  try {
    ghLesen(gh, 'run', 'download', String(id), '--repo', repo, '--name', GEDAECHTNIS_ARTEFAKT, '--dir', ordner);
    const inhalt = readFileSync(join(ordner, basename(GEDAECHTNIS_PFAD)), 'utf-8');
    JSON.parse(inhalt);
    mkdirSync(join(wurzel, dirname(GEDAECHTNIS_PFAD)), { recursive: true });
    writeFileSync(join(wurzel, GEDAECHTNIS_PFAD), inhalt);
  } finally {
    rmSync(ordner, { recursive: true, force: true });
  }
  return `Gedächtnis des Vollaufs geladen: Commit ${commit}, Lauf ${id}.`;
}

/** Je Unterkommando, was es tut und womit es beginnt, wenn daraus nichts wird. */
const UNTERKOMMANDOS = {
  entscheidung: { fahre: dauerNennen, sonst: 'Dauer noch unbekannt' },
  gedaechtnis: { fahre: gedaechtnisHolen, sonst: 'Kein Gedächtnis des Vollaufs geladen' },
};

function unterkommandoFahren({ fahre, sonst }, umgebung) {
  try {
    return fahre(umgebung);
  } catch (err) {
    return `${sonst} — ${err.message}`;
  }
}

// --- Ablauf ---------------------------------------------------------------------

/** Was vor der ersten Pruefung feststehen muss; wirft mit Grund. */
function vorbereiten(argv, { wurzel, git }) {
  const [job] = argv;
  if (!Object.hasOwn(JOBS, job ?? '')) {
    throw new Error(`Unbekannter Job '${job ?? ''}'. Erlaubt: ${[...Object.keys(JOBS), ...Object.keys(UNTERKOMMANDOS)].join(', ')}.`);
  }
  // Ein liegengebliebenes Ergebnis saehe nach einem Abbruch aus wie das dieses Laufs.
  if (JOBS[job].ergebnis) rmSync(join(wurzel, ERGEBNIS_PFAD), { force: true });
  const kommandos = kommandosLesen(wurzel);
  const befunde = musterBefunde(job, kommandos);
  if (befunde.length > 0) throw new Error(`${CONFIG_PFAD} passt nicht zum Job.\n${befunde.join('\n')}`);
  if (!JOBS[job].ergebnis) return { job, stand: null, kommandos: jobPruefungen(job, kommandos) };

  const kopf = git('rev-parse', 'HEAD');
  const stand = kopf.status === 0 ? kopf.stdout.trim() : '';
  if (stand === '') throw new Error('Der Commit von HEAD ist nicht auflösbar — ohne ihn gehört das Ergebnis zu keinem Stand.');
  return { job, stand, kommandos: jobPruefungen(job, kommandos) };
}

/** Legt das Ergebnis ab, schreibt den Berichtsblock und liefert den Exit-Code. */
function abschliessen(auftrag, pruefungen, { wurzel, log, abbruch }) {
  let rot = abbruch.aborted || pruefungen.some((p) => p.urteil === 'rot');
  if (JOBS[auftrag.job].ergebnis) {
    try {
      ergebnisSchreiben(wurzel, { ...auftrag, pruefungen });
    } catch (err) {
      log.zeile(`${ERGEBNIS_PFAD} ließ sich nicht schreiben: ${err.message} — der Lauf ist rot, sein Ergebnis fehlte sonst im Bericht.`);
      rot = true;
    }
  }
  if (abbruch.aborted) {
    log.zeile(`Abgebrochen durch ${abbruch.reason} — ohne Urteil: ${auftrag.kommandos.slice(pruefungen.length).join(' | ')}`);
  }
  // Das Kit wertet den letzten Block: Danach schreibt der Treiber nichts mehr.
  log.schluss(berichtsblock(pruefungen));
  return rot ? 1 : 0;
}

/**
 * Faehrt einen Job und liefert den Exit-Code. `umgebung` speist in Tests `wurzel`, `ausgabe`
 * (Schreiben), `git` und `gh` (wie `spawnSync`), `env`, `starte` (Prozessstart, Form wie `starten`)
 * und `signale` (Quelle der Abbruchsignale, Form wie `process`) ein.
 */
export async function laufen(argv, umgebung = {}) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const log = protokoll(umgebung.ausgabe ?? ((text) => process.stdout.write(text)));
  const git = umgebung.git ?? ((...args) => spawnSync('git', args, { cwd: wurzel, encoding: 'utf-8' }));
  const starte = umgebung.starte ?? starten;

  if (Object.hasOwn(UNTERKOMMANDOS, argv[0] ?? '')) {
    const gh = umgebung.gh ?? ((...args) => spawnSync('gh', args, { cwd: wurzel, encoding: 'utf-8', timeout: GH_FRIST_MS }));
    log.zeile(unterkommandoFahren(UNTERKOMMANDOS[argv[0]], { wurzel, gh, git, env: umgebung.env ?? process.env }));
    return 0;
  }

  let auftrag;
  try {
    auftrag = vorbereiten(argv, { wurzel, git });
  } catch (err) {
    log.zeile(`${err.message}\nGeprüft wurde deshalb nichts.`);
    return 1;
  }

  return mitAbbruch(umgebung.signale ?? process, async (abbruch) => {
    const pruefungen = await pruefungenFahren(auftrag.kommandos, { wurzel, starte, log, abbruch });
    return abschliessen(auftrag, pruefungen, { wurzel, log, abbruch });
  });
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = await laufen(process.argv.slice(2));
}
