#!/usr/bin/env node
/**
 * ci-board.mjs — Liegezeit und Karten der vollen Pruefung im Build-Dienst (Issue #2384).
 *
 * Nutzung: node scripts/ci-board.mjs <ordner>
 *
 * `<ordner>` ist das Ziel von `actions/download-artifact`, darin je Artefakt ein Unterordner
 * `pruefergebnis-<job>`. Gestartet wird das Skript nur vom Job `board` in pruefung.yml.
 *
 * Die Pruefungen starten Code fremder Abhaengigkeiten (Maven-Plugins, npm-Pakete, Tests), und der
 * liest jede Umgebung, die sein Lauf hat. Darum bekommt kein Job mit einer Pruefung das Board-Token.
 * Es gibt nur diesen einen Job damit, und fuer ihn gilt:
 *
 * 1. Er fuehrt nur versionierte Skripte aus, die allein eingebaute Module von Node nutzen. Er
 *    installiert, baut und testet nichts.
 * 2. Aus den Artefakten kommen nur Daten. Sie koennen von einer manipulierten Abhaengigkeit stammen,
 *    darum geht nichts ungeprueft ans Board: Jede Stelle nennt eine versionierte Quelldatei der
 *    geprueften Seite, Text ist einzeilig und begrenzt, und ein Eintrag wird aus den geprueften
 *    Feldern neu gebaut. Passt etwas nicht, ist die Pruefung rot und schreibt keine Karte.
 * 3. Das Urteil ist dasselbe wie lokal: Liegezeit und Karten laufen ueber die Funktionen der beiden
 *    Treiber. Eine ueberfaellige Karte und ein Board-Fehler sind rot.
 *
 * Sein eigenes Artefakt traegt das Gesamtergebnis; `scripts/ci-ergebnisse.mjs` liest es. Fehlt das
 * Ergebnis eines Jobs, ist der Lauf rot, aber ohne Zeile `Verursacher`: Die Ursache liegt dort.
 */
import { spawnSync } from 'node:child_process';
import { mkdirSync, realpathSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  SPERRSCHWELLE_GEAENDERT,
  SPERRSCHWELLE_GESAMT,
  durchlassInhalt,
  kartenSchreiben as abdeckungSchreiben,
  liegezeitPruefen as abdeckungLiegezeit,
} from './abdeckungspruefung.mjs';
import { BOARD_JOB, PRUEFUNGEN, durchlassLesen, urteileLesen } from './ci-ergebnisse.mjs';
import { berichtsblock, ergebnisSchreiben } from './ci-pruefung.mjs';
import {
  SPERRSCHWELLE,
  kartenProzess,
  kartenSchreiben as mutationSchreiben,
  liegezeitPruefen as mutationLiegezeit,
} from './mutationspruefung.mjs';

const STELLEN_HOECHSTENS = 5000;
const ERSETZUNG_LAENGE = 2000;
const QUELLORDNER = { backend: 'src/main/java/', frontend: 'frontend/src/' };
/** Die beiden Wortlaute der Abdeckungspruefung (`lueckenStellen`); andere gibt es nicht. */
const LUECKEN = new Map([['Zeile', 'nicht gedeckt'], ['Zweig', 'nicht vollständig gedeckt']]);
const STEUERZEICHEN = /\p{Cc}+/gu;

/** Eine Zeile ohne Steuerzeichen: Fremder Text darf im Protokoll keine eigene Zeile beginnen. */
const einzeilig = (text) => String(text).replaceAll(/\s+/g, ' ').replaceAll(STEUERZEICHEN, '').trim();

// --- Pruefung der uebergebenen Daten --------------------------------------------

function verlangen(bedingung, grund) {
  if (!bedingung) throw new Error(`Übergabe abgewiesen — ${grund}`);
}

const istAnzahl = (wert) => Number.isSafeInteger(wert) && wert >= 0;

/** Eine Stelle aus ihren geprueften Feldern; wirft mit Grund. */
function stellePruefen(stelle, nr, { pruefung, bestand }) {
  const { datei, zeile, mutator } = stelle;
  const wo = `Stelle ${nr + 1}`;
  verlangen(typeof datei === 'string' && datei.startsWith(QUELLORDNER[pruefung.seite]) && bestand.has(datei),
    `${wo} nennt keine versionierte Quelldatei unter ${QUELLORDNER[pruefung.seite]}`);
  verlangen(istAnzahl(zeile), `${wo} hat keine Zeilennummer`);
  verlangen(typeof mutator === 'string' && /^[\w$-]{1,100}$/.test(mutator), `${wo} hat keinen gültigen Mutator`);
  verlangen(typeof stelle.ersetzung === 'string', `${wo} hat keine Ersetzung`);
  const ersetzung = einzeilig(stelle.ersetzung);
  verlangen(ersetzung.length <= ERSETZUNG_LAENGE, `${wo} hat eine Ersetzung über ${ERSETZUNG_LAENGE} Zeichen`);
  if (pruefung.art === 'abdeckung') {
    verlangen(LUECKEN.get(mutator) === ersetzung, `${wo} nennt keine Abdeckungslücke`);
  }
  return { datei, zeile, mutator, ersetzung };
}

function stellenPruefen(stellen, rahmen) {
  verlangen(stellen.length > 0 && stellen.length <= STELLEN_HOECHSTENS,
    `${stellen.length} Stellen, erlaubt sind 1 bis ${STELLEN_HOECHSTENS}`);
  return stellen.map((stelle, nr) => stellePruefen(stelle, nr, rahmen));
}

const zaehlungPruefen = ({ gedeckt, gesamt }, schwelle) => {
  verlangen(istAnzahl(gedeckt) && istAnzahl(gesamt) && gedeckt <= gesamt, 'eine Zählung ist ungültig');
  verlangen(gesamt === 0 || gedeckt / gesamt * 100 >= schwelle, `eine Quote liegt unter der Sperrschwelle ${schwelle} %`);
  return { gedeckt, gesamt };
};

/** Stellen und der neu gebaute Eintrag `bauen(karten)` eines Durchlasses; wirft, wenn etwas nicht passt. */
function durchlassPruefen(eintrag, { pruefung, bestand, stand, datum }) {
  if (pruefung.art === 'abdeckung') {
    verlangen(Array.isArray(eintrag.luecken) && eintrag.luecken.length === eintrag.stellen,
      'die Lücken fehlen oder ihre Anzahl stimmt nicht');
    const stellen = stellenPruefen(eintrag.luecken.map((l) => l ?? {}), { pruefung, bestand });
    const zaehlung = {
      zeilen: zaehlungPruefen(eintrag.zaehlung.zeilen, SPERRSCHWELLE_GESAMT),
      zweige: zaehlungPruefen(eintrag.zaehlung.zweige, SPERRSCHWELLE_GESAMT),
      geaendert: zaehlungPruefen(eintrag.zaehlung.geaendert, SPERRSCHWELLE_GEAENDERT),
    };
    return { stellen, bauen: (karten) => durchlassInhalt({ stand, datum, zaehlung, stellen: stellen.length, karten }) };
  }
  const { quote } = eintrag;
  verlangen(eintrag.sperrschwelle === SPERRSCHWELLE && quote >= SPERRSCHWELLE && quote <= 100,
    `die Quote passt nicht zur Sperrschwelle ${SPERRSCHWELLE} %`);
  const stellen = stellenPruefen(eintrag.stellen, { pruefung, bestand });
  return { stellen, bauen: (karten) => ({ stand, datum, quote, sperrschwelle: SPERRSCHWELLE, stellen, karten }) };
}

// --- Der Teil am Board ----------------------------------------------------------

/**
 * Was ein Lauf mit Board zusaetzlich urteilt, wie in den Treibern: Die Abdeckungspruefung und der
 * Vollauf pruefen die Liegezeit, auch wenn sie selbst rot sind. Ist sie bei der Abdeckung verletzt,
 * entsteht keine Karte; der Vollauf schreibt seine trotzdem.
 */
function liegezeitVon({ art }, karten) {
  if (art === 'aenderung') return { rot: false, zeilen: [] };
  return art === 'abdeckung' ? abdeckungLiegezeit(karten) : mutationLiegezeit(karten);
}

const schreiben = ({ art, name }, karten, stellen) =>
  (art === 'abdeckung' ? abdeckungSchreiben(karten, stellen) : mutationSchreiben({ karten, herkunft: name, stellen }));

/**
 * Das Ergebnis einer Pruefung: `quelle` ist das Urteil ihres Jobs (`undefined`, wenn es fehlt),
 * `ursache` der erste Grund, aus dem der Teil am Board rot ist.
 */
function pruefungFahren(pruefung, quelle, { ordner, karten, bestand, stand, datum, melden }) {
  const liegezeit = liegezeitVon(pruefung, karten);
  melden(`${pruefung.name}: ${quelle ?? 'ohne Ergebnis'}`, ...liegezeit.zeilen);
  const ergebnis = { pruefung, quelle, ursache: liegezeit.rot ? liegezeit.zeilen[0] : null, eintrag: null };
  if (quelle !== 'gruen' || (liegezeit.rot && pruefung.art === 'abdeckung')) return ergebnis;

  let durchlass;
  try {
    const { eintrag, hinweise } = durchlassLesen(ordner, pruefung.job, pruefung, stand);
    // Anders als beim Abholen ist ein fremder Stand hier ein Fehler: Der Job hat ihn eben erst geschrieben.
    verlangen(hinweise.length === 0, 'der Durchlass gehört zu einem anderen Stand');
    if (eintrag === null) return ergebnis;
    durchlass = durchlassPruefen(eintrag, { pruefung, bestand, stand, datum });
  } catch (err) {
    const grund = einzeilig(err.message);
    melden(grund);
    return { ...ergebnis, ursache: ergebnis.ursache ?? grund };
  }
  const geschrieben = schreiben(pruefung, karten, durchlass.stellen);
  melden(...geschrieben.zeilen);
  if (geschrieben.fehler) return { ...ergebnis, ursache: ergebnis.ursache ?? `Board-Fehler: ${einzeilig(geschrieben.fehler)}` };
  return { ...ergebnis, eintrag: ergebnis.ursache === null ? durchlass.bauen(geschrieben.karten) : null };
}

// --- Ablauf ---------------------------------------------------------------------

/** Je Job das Urteil seiner Pruefungen; ein fehlendes Ergebnis wird gemeldet und bleibt `null`. */
function quellenLesen(ordner, stand, melden) {
  return new Map([...new Set(PRUEFUNGEN.map((p) => p.job))].map((job) => {
    try {
      return [job, urteileLesen(ordner, job, stand, PRUEFUNGEN.filter((p) => p.job === job).map((p) => p.kommando))];
    } catch (err) {
      melden(einzeilig(err.message));
      return [job, null];
    }
  }));
}

/** Die Durchlassdateien aus den Eintraegen, in der Form, in der auch die Treiber sie schreiben. */
function durchlassdateien(ergebnisse) {
  const dateien = {};
  for (const { pruefung, eintrag } of ergebnisse) {
    if (eintrag === null) continue;
    dateien[pruefung.pfad] = pruefung.schluessel === null
      ? eintrag
      : { ...dateien[pruefung.pfad], [pruefung.schluessel]: eintrag };
  }
  return dateien;
}

const istRot = ({ quelle, ursache }) => quelle !== 'gruen' || ursache !== null;

function ablegen(wurzel, stand, ergebnisse) {
  for (const [pfad, inhalt] of Object.entries(durchlassdateien(ergebnisse))) {
    mkdirSync(join(wurzel, dirname(pfad)), { recursive: true });
    writeFileSync(join(wurzel, pfad), `${JSON.stringify(inhalt, null, 2)}\n`);
  }
  ergebnisSchreiben(wurzel, {
    job: BOARD_JOB,
    stand,
    pruefungen: ergebnisse.map((e) => ({ kommando: e.pruefung.kommando, urteil: istRot(e) ? 'rot' : 'gruen' })),
  });
}

/** Der geprueft ausgecheckte Commit und seine Quelldateien; wirft, wenn Git sie nicht nennt. */
function standUndBestand(git) {
  const kopf = git('rev-parse', 'HEAD');
  const stand = kopf.status === 0 ? kopf.stdout.trim() : '';
  const liste = git('ls-files', '-z', '--', ...Object.values(QUELLORDNER));
  if (stand === '' || liste.status !== 0) throw new Error('Der Commit von HEAD oder seine Dateien sind nicht lesbar.');
  return { stand, bestand: new Set(liste.stdout.split('\0').filter(Boolean)) };
}

/**
 * Liefert den Exit-Code. `umgebung` speist in Tests `wurzel` (Projekt), `ausgabe` (Schreiben), `git`
 * (wie `spawnSync`), `karten` (Kartenmodul) und `jetzt` (Uhr) ein.
 */
export function laufen(argv, umgebung = {}) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const ausgabe = umgebung.ausgabe ?? ((text) => process.stdout.write(text));
  const git = umgebung.git
    ?? ((...args) => spawnSync('git', args, { cwd: wurzel, encoding: 'utf-8', maxBuffer: 64 * 1024 * 1024 }));
  const karten = umgebung.karten ?? kartenProzess(wurzel);
  const datum = new Date((umgebung.jetzt ?? Date.now)()).toISOString();
  const melden = (...zeilen) => { if (zeilen.length > 0) ausgabe(`${zeilen.join('\n')}\n`); };

  if (argv.length !== 1) {
    melden('Aufruf: node scripts/ci-board.mjs <ordner> — <ordner> enthält die Artefakte pruefergebnis-<job>.');
    return 1;
  }
  const [ordner] = argv;
  let grundlage;
  try {
    grundlage = standUndBestand(git);
  } catch (err) {
    melden(`${err.message} Geprüft wurde deshalb nichts.`);
    return 1;
  }

  const quellen = quellenLesen(ordner, grundlage.stand, melden);
  // Nacheinander: Aenderungspruefung und Vollauf schreiben Karten zu denselben Dateien.
  const ergebnisse = PRUEFUNGEN.map((pruefung) => pruefungFahren(
    pruefung, quellen.get(pruefung.job)?.get(pruefung.kommando), { ...grundlage, ordner, karten, datum, melden },
  ));
  let rot = ergebnisse.some(istRot);
  try {
    ablegen(wurzel, grundlage.stand, ergebnisse);
  } catch (err) {
    melden(`Das Ergebnis ließ sich nicht schreiben: ${err.message} — der Lauf ist rot, es fehlte sonst im Bericht.`);
    rot = true;
  }
  // Das Rot einer Pruefung nennt schon ihr eigener Job; hier steht nur, was dieser Job geurteilt hat.
  const eigene = ergebnisse.filter((e) => e.ursache !== null || e.quelle === 'gruen');
  melden(berichtsblock(eigene.map(({ pruefung, ursache }) => ({
    kommando: pruefung.kommando, urteil: ursache === null ? 'gruen' : 'rot', ursache,
  }))));
  return rot ? 1 : 0;
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = laufen(process.argv.slice(2));
}
