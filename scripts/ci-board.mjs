#!/usr/bin/env node
/**
 * ci-board.mjs — Liegezeit und Karten der vollen Pruefung im Build-Dienst (Issue #2384).
 *
 * Nutzung: node scripts/ci-board.mjs <ordner> [abdeckung|vollauf]
 *
 * `<ordner>` ist das Ziel von `actions/download-artifact`, darin je Artefakt ein Unterordner
 * `pruefergebnis-<job>`. Ohne zweites Argument startet es der Job `board` in pruefung.yml fuer alle Pruefungen.
 * Mit ihm starten es die Jobs `backend` und `mutation` in ci.yml fuer genau eine (Issue #2424): Sie laufen nur
 * nach einer gruenen Messung weiter, darum gilt die Pruefung als gruen, und das Artefakt traegt kein
 * `pruefergebnis.json`. Fehlt sein Ordner, ist der Lauf rot.
 *
 * Die Pruefungen starten Code fremder Abhaengigkeiten (Maven-Plugins, npm-Pakete, Tests), und der
 * liest jede Umgebung, die sein Lauf hat. Darum bekommt kein Job mit einer Pruefung das Board-Token.
 * Nur ein Job, der dieses Skript startet, hat es, und fuer ihn gilt:
 *
 * 1. Er fuehrt nur versionierte Skripte aus, die allein eingebaute Module von Node nutzen. Er
 *    installiert, baut und testet nichts.
 * 2. Aus den Artefakten kommen nur Daten. Sie koennen von einer manipulierten Abhaengigkeit stammen,
 *    darum geht nichts ungeprueft ans Board: Jede Stelle nennt eine versionierte Quelldatei der
 *    geprueften Seite, Text ist einzeilig und begrenzt, und ein Eintrag wird aus den geprueften
 *    Feldern neu gebaut. Passt etwas nicht, ist die Pruefung rot und schreibt keine Karte. Freien
 *    Text uebernimmt keine Karte: Die Ersetzung einer Mutationsstelle wird durch `ERSETZUNG_FEST`
 *    ersetzt (Issue #2427), die einer Abdeckungsluecke muss einer der beiden festen Wortlaute sein.
 * 3. Das Urteil ist dasselbe wie lokal: Liegezeit und Karten laufen ueber die Funktionen der beiden
 *    Treiber. Eine ueberfaellige Karte und ein Board-Fehler sind rot. Nach einem Board-Ausfall oder nach der
 *    Gesamtfrist fragt der Lauf das Board nicht erneut (`ausfallHuelle`, Plan #2434, E3). Die Gesamtfrist ist
 *    360 Sekunden; `CI_BOARD_GESAMTFRIST_MS` setzt sie anders, in ci.yml auf 30 Minuten (Issue #2523).
 *
 * 4. Eine behaltene Pruefung (Issue #2419, Plan #2414) bekommt keine neue Karte, ihr Eintrag reist mit Commit,
 *    Quote und Karten seiner Messung weiter. Die Frist der Karten gilt trotzdem: Ist sie verletzt, sind
 *    alle behaltenen Pruefungen des betroffenen Skripts rot, und das ist ein Urteil dieses Laufs (E6). Die
 *    Pruefjobs koennen das nicht pruefen, sie kennen das Board nicht. Gefragt wird je Skript einmal.
 *
 * Sein eigenes Artefakt traegt das Gesamtergebnis; `scripts/ci-ergebnisse.mjs` liest es. Fehlt das
 * Ergebnis eines Jobs, ist der Lauf rot, aber ohne Zeile `Verursacher`: Die Ursache liegt dort.
 */
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, realpathSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  SPERRSCHWELLE_GEAENDERT,
  SPERRSCHWELLE_GESAMT,
  durchlassInhalt,
  kartenSchreiben as abdeckungSchreiben,
  liegezeitPruefen as abdeckungLiegezeit,
} from './abdeckungspruefung.mjs';
import { BOARD_JOB, PRUEFUNGEN, durchlassLesen, messCommit, urteileLesen } from './ci-ergebnisse.mjs';
import { berichtsblock, ergebnisSchreiben } from './ci-pruefung.mjs';
import { ERSETZUNG_FEST } from './mutationskarten.mjs';
import {
  BOARD_AUSFALL_ZUSATZ,
  SPERRSCHWELLE,
  kartenProzess,
  kartenSchreiben as mutationSchreiben,
  liegezeitPruefen as mutationLiegezeit,
} from './mutationspruefung.mjs';

/** Die Pruefungen, die ci.yml einzeln uebergibt, unter dem Wort der Kommandozeile. */
const EINZELN = new Map(PRUEFUNGEN.filter((p) => ['abdeckung', 'vollauf'].includes(p.art)).map((p) => [p.art, p]));

/**
 * Was eine Stelle der Mutationspruefung an Stelle der gemeldeten Ersetzung traegt (Issue #2427). Der
 * Wortlaut steht im Kartenmodul, weil dessen Dublettenpruefung ihn kennen muss (Issue #2444).
 */
export { ERSETZUNG_FEST };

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
    return { datei, zeile, mutator, ersetzung };
  }
  // Nur Gepruefte und Festes: Die gemeldete Ersetzung wird nicht weitergegeben (Issue #2427).
  return { datei, zeile, mutator, ersetzung: ERSETZUNG_FEST };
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

const zaehlungenPruefen = ({ zeilen, zweige, geaendert }) => ({
  zeilen: zaehlungPruefen(zeilen, SPERRSCHWELLE_GESAMT),
  zweige: zaehlungPruefen(zweige, SPERRSCHWELLE_GESAMT),
  geaendert: zaehlungPruefen(geaendert, SPERRSCHWELLE_GEAENDERT),
});

/** Stellen und der neu gebaute Eintrag `bauen(karten)` eines Durchlasses; wirft, wenn etwas nicht passt. */
function durchlassPruefen(eintrag, { pruefung, bestand, stand, datum }) {
  if (pruefung.art === 'abdeckung') {
    verlangen(Array.isArray(eintrag.luecken) && eintrag.luecken.length === eintrag.stellen,
      'die Lücken fehlen oder ihre Anzahl stimmt nicht');
    const stellen = stellenPruefen(eintrag.luecken.map((l) => l ?? {}), { pruefung, bestand });
    const zaehlung = zaehlungenPruefen(eintrag.zaehlung);
    return { stellen, bauen: (karten) => durchlassInhalt({ stand, datum, zaehlung, stellen: stellen.length, karten }) };
  }
  const { quote } = eintrag;
  verlangen(eintrag.sperrschwelle === SPERRSCHWELLE && quote >= SPERRSCHWELLE && quote <= 100,
    `die Quote passt nicht zur Sperrschwelle ${SPERRSCHWELLE} %`);
  const stellen = stellenPruefen(eintrag.stellen, { pruefung, bestand });
  return { stellen, bauen: (karten) => ({ stand, datum, quote, sperrschwelle: SPERRSCHWELLE, stellen, karten }) };
}

function kartePruefen({ pfad, art, nummer, neueStellen }, nr, { pruefung, bestand }) {
  const wo = `Karte ${nr + 1}`;
  verlangen(typeof pfad === 'string' && pfad.startsWith(QUELLORDNER[pruefung.seite]) && bestand.has(pfad),
    `${wo} nennt keine versionierte Quelldatei unter ${QUELLORDNER[pruefung.seite]}`);
  verlangen(['neu', 'ergaenzt'].includes(art) && istAnzahl(nummer) && nummer > 0 && istAnzahl(neueStellen), `${wo} ist ungültig`);
  return { pfad, art, nummer, neueStellen };
}

/**
 * Der Eintrag einer behaltenen Pruefung, neu gebaut und mit den Karten seiner Messung; wirft, wenn etwas
 * nicht passt. Die Luecken der Abdeckung stehen nicht mehr darin, nur ihre Anzahl.
 */
function behaltenenPruefen(eintrag, { pruefung, bestand, stand }) {
  const { datum, zaehlung, stellen } = eintrag;
  verlangen(typeof datum === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z$/.test(datum), 'das Datum ist ungültig');
  verlangen(eintrag.karten.length > 0 && eintrag.karten.length <= STELLEN_HOECHSTENS, 'die Karten der Messung fehlen');
  const karten = eintrag.karten.map((karte, nr) => kartePruefen(karte, nr, { pruefung, bestand }));
  if (pruefung.art !== 'abdeckung') return durchlassPruefen(eintrag, { pruefung, bestand, stand, datum }).bauen(karten);
  verlangen(istAnzahl(stellen) && stellen > 0, 'die Anzahl der Lücken ist ungültig');
  return durchlassInhalt({ stand, datum, zaehlung: zaehlungenPruefen(zaehlung), stellen, karten });
}

// --- Der Teil am Board ----------------------------------------------------------

/** Die Vorgabe der Gesamtfrist eines Laufs fuer das Warten auf das Board (Plan #2434, E3). */
const GESAMTFRIST_MS = 360_000;

/** Die Umgebungsvariable, die die Gesamtfrist in Millisekunden setzt (Issue #2523). */
export const GESAMTFRIST_VARIABLE = 'CI_BOARD_GESAMTFRIST_MS';

/**
 * Die geltende Gesamtfrist (Issue #2523): `CI_BOARD_GESAMTFRIST_MS` setzt sie in Millisekunden, es gilt
 * nur eine ganze Zahl ueber 0; ohne die Variable oder bei jedem anderen Wert gelten 360 Sekunden, wie
 * `budgetMs` in `cli/tbx.mjs` fuer `TBX_BUDGET_MS`. ci.yml setzt 30 Minuten, pruefung.yml nichts.
 */
export function gesamtfristMs(env = process.env) {
  const gesetzt = Number(String(env?.[GESAMTFRIST_VARIABLE] ?? '').trim());
  if (Number.isSafeInteger(gesetzt) && gesetzt > 0) return gesetzt;
  return GESAMTFRIST_MS;
}

/**
 * Umhuellt das Kartenmodul (Plan #2434, E3): Hat ein Auftrag mit `boardAusfall: true` geendet (E10) oder
 * ist seit dem ersten Auftrag des Laufs mehr als `fristMs` vergangen, beantwortet sie jeden weiteren
 * Auftrag sofort als Board-Ausfall, ohne das Board zu fragen. Gemessen wird die verstrichene Zeit mit
 * der eingespeisten Uhr vor jedem Auftrag. Sonst warteten bis zu sechs Auftraege je ihr volles Budget.
 *
 * Auch ein laufender Auftrag endet mit der Frist (Issue #2443): Er bekommt ihr Ende als `{ frist }` im
 * zweiten Argument, und das Kartenmodul reicht es bis zu jeder Board-Anfrage durch. Sonst bekaeme jede
 * seiner Anfragen ein eigenes volles Budget, und ein einziger Auftrag ueberschritte die Frist um Minuten.
 */
export function ausfallHuelle(karten, { jetzt = Date.now, fristMs = GESAMTFRIST_MS } = {}) {
  let beginn = null;
  let ausgefallen = false;
  return (auftrag) => {
    const nun = jetzt();
    beginn ??= nun;
    if (ausgefallen) {
      return { fehler: 'Board nicht erreichbar — nach einem Ausfall in diesem Lauf nicht erneut gefragt', boardAusfall: true };
    }
    if (nun - beginn > fristMs) {
      return {
        fehler: `Board nicht erreichbar — Gesamtfrist von ${fristMs / 1000} Sekunden in diesem Lauf überschritten, nicht erneut gefragt`,
        boardAusfall: true,
      };
    }
    const antwort = karten(auftrag, { frist: beginn + fristMs });
    ausgefallen = antwort?.boardAusfall === true;
    return antwort;
  };
}

/**
 * Was ein Lauf mit Board zusaetzlich urteilt, wie in den Treibern: Die Abdeckungspruefung und der
 * Vollauf pruefen die Liegezeit, auch wenn sie selbst rot sind. Ist sie bei der Abdeckung verletzt,
 * entsteht keine Karte; der Vollauf schreibt seine trotzdem. Eine neu gelaufene Aenderungspruefung prueft
 * sie nicht, eine behaltene schon (E6).
 */
function liegezeitVon({ art }, behalten, liegezeit) {
  if (art === 'aenderung' && !behalten) return { rot: false, zeilen: [] };
  return art === 'abdeckung' ? liegezeit.abdeckung() : liegezeit.mutation();
}

/** Fragt erst beim ersten Aufruf und danach nicht wieder. */
function einmal(frage) {
  let antwort;
  return () => (antwort ??= frage());
}

const schreiben = ({ art, name }, karten, stellen) =>
  (art === 'abdeckung' ? abdeckungSchreiben(karten, stellen) : mutationSchreiben({ karten, herkunft: name, stellen }));

/**
 * Das Ergebnis einer Pruefung: `quelle` ist sie im Ergebnis ihres Jobs (`undefined`, wenn es fehlt),
 * `ursache` der erste Grund, aus dem der Teil am Board rot ist.
 */
function pruefungFahren(pruefung, quelle, { ordner, karten, bestand, stand, datum, liegezeit, melden }) {
  const behalten = quelle?.behalten === true;
  const frist = liegezeitVon(pruefung, behalten, liegezeit);
  melden(`${pruefung.name}: ${quelle?.urteil ?? 'ohne Ergebnis'}${behalten ? `, behalten aus Lauf ${quelle.lauf}` : ''}`, ...frist.zeilen);
  const ergebnis = { pruefung, quelle, ursache: frist.rot ? frist.zeilen[0] : null, eintrag: null };
  if (quelle?.urteil !== 'gruen' || (frist.rot && (behalten || pruefung.art === 'abdeckung'))) return ergebnis;

  let durchlass;
  try {
    const messStand = messCommit(quelle, stand);
    const { eintrag, hinweise } = durchlassLesen(ordner, pruefung.job, pruefung, messStand);
    // Anders als beim Abholen ist ein fremder Stand hier ein Fehler: Der Job hat ihn eben erst geschrieben.
    verlangen(hinweise.length === 0, 'der Durchlass gehört zu einem anderen Stand');
    if (eintrag === null) return ergebnis;
    if (behalten) return { ...ergebnis, eintrag: behaltenenPruefen(eintrag, { pruefung, bestand, stand: messStand }) };
    durchlass = durchlassPruefen(eintrag, { pruefung, bestand, stand, datum });
  } catch (err) {
    const grund = einzeilig(err.message);
    melden(grund);
    return { ...ergebnis, ursache: ergebnis.ursache ?? grund };
  }
  const geschrieben = schreiben(pruefung, karten, durchlass.stellen);
  melden(...geschrieben.zeilen);
  if (geschrieben.fehler) {
    const zusatz = geschrieben.boardAusfall === true ? ` ${BOARD_AUSFALL_ZUSATZ}` : '';
    return { ...ergebnis, ursache: ergebnis.ursache ?? `Board-Fehler: ${einzeilig(geschrieben.fehler)}${zusatz}` };
  }
  return { ...ergebnis, eintrag: ergebnis.ursache === null ? durchlass.bauen(geschrieben.karten) : null };
}

// --- Ablauf ---------------------------------------------------------------------

/** Je Job seine Pruefungen mit Urteil und Herkunft; ein fehlendes Ergebnis wird gemeldet und bleibt `null`. */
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

/** Wie `quellenLesen` fuer eine einzelne Pruefung, deren gruene Messung der Workflow schon verlangt hat. */
function einzelneQuelle(ordner, { job, kommando }, melden) {
  if (existsSync(join(ordner, `pruefergebnis-${job}`))) return new Map([[job, new Map([[kommando, { kommando, urteil: 'gruen' }]])]]);
  melden(`Das Ergebnis der Messung fehlt: pruefergebnis-${job}.`);
  return new Map([[job, null]]);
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

const istRot = ({ quelle, ursache }) => quelle?.urteil !== 'gruen' || ursache !== null;

/** Die Pruefung im Ergebnis dieses Jobs. Nur ein behaltenes Gruen gehoert zum Lauf seiner Messung. */
function urteilVon(ergebnis, { stand, lauf }) {
  const { pruefung: { kommando }, quelle } = ergebnis;
  const rot = istRot(ergebnis);
  const behalten = !rot && quelle.behalten === true;
  return {
    kommando,
    urteil: rot ? 'rot' : 'gruen',
    lauf: behalten ? quelle.lauf : lauf,
    commit: behalten ? quelle.commit : stand,
    behalten,
  };
}

function ablegen(wurzel, stand, ergebnisse, urteile) {
  for (const [pfad, inhalt] of Object.entries(durchlassdateien(ergebnisse))) {
    mkdirSync(join(wurzel, dirname(pfad)), { recursive: true });
    writeFileSync(join(wurzel, pfad), `${JSON.stringify(inhalt, null, 2)}\n`);
  }
  ergebnisSchreiben(wurzel, { job: BOARD_JOB, stand, pruefungen: urteile });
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
 * (wie `spawnSync`), `karten` (Kartenmodul), `env` und `jetzt` (Uhr) ein.
 */
export function laufen(argv, umgebung = {}) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const ausgabe = umgebung.ausgabe ?? ((text) => process.stdout.write(text));
  const git = umgebung.git
    ?? ((...args) => spawnSync('git', args, { cwd: wurzel, encoding: 'utf-8', maxBuffer: 64 * 1024 * 1024 }));
  const jetzt = umgebung.jetzt ?? Date.now;
  const env = umgebung.env ?? process.env;
  const karten = ausfallHuelle(umgebung.karten ?? kartenProzess(wurzel), { jetzt, fristMs: gesamtfristMs(env) });
  const datum = new Date(jetzt()).toISOString();
  const melden = (...zeilen) => { if (zeilen.length > 0) ausgabe(`${zeilen.join('\n')}\n`); };

  const [ordner, wort] = argv;
  const einzelne = EINZELN.get(wort);
  if (argv.length < 1 || argv.length > 2 || (wort !== undefined && !einzelne)) {
    melden(`Aufruf: node scripts/ci-board.mjs <ordner> [${[...EINZELN.keys()].join('|')}] — <ordner> enthält die Artefakte pruefergebnis-<job>.`);
    return 1;
  }
  let grundlage;
  try {
    grundlage = standUndBestand(git);
  } catch (err) {
    melden(`${err.message} Geprüft wurde deshalb nichts.`);
    return 1;
  }

  const quellen = einzelne ? einzelneQuelle(ordner, einzelne, melden) : quellenLesen(ordner, grundlage.stand, melden);
  const liegezeit = { abdeckung: einmal(() => abdeckungLiegezeit(karten)), mutation: einmal(() => mutationLiegezeit(karten)) };
  // Nacheinander: Aenderungspruefung und Vollauf schreiben Karten zu denselben Dateien.
  const ergebnisse = (einzelne ? [einzelne] : PRUEFUNGEN).map((pruefung) => pruefungFahren(
    pruefung, quellen.get(pruefung.job)?.get(pruefung.kommando), { ...grundlage, ordner, karten, datum, liegezeit, melden },
  ));
  const lauf = env.GITHUB_RUN_ID ?? null;
  const urteile = ergebnisse.map((e) => urteilVon(e, { stand: grundlage.stand, lauf }));
  let rot = ergebnisse.some(istRot);
  try {
    ablegen(wurzel, grundlage.stand, ergebnisse, urteile);
  } catch (err) {
    melden(`Das Ergebnis ließ sich nicht schreiben: ${err.message} — der Lauf ist rot, es fehlte sonst im Bericht.`);
    rot = true;
  }
  // Das Rot einer Pruefung nennt schon ihr eigener Job; hier steht nur, was dieser Job geurteilt hat.
  const eigene = urteile.map((u, nr) => ({ ...u, ursache: ergebnisse[nr].ursache }))
    .filter((u) => u.ursache !== null || u.urteil === 'gruen');
  melden(berichtsblock(eigene));
  return rot ? 1 : 0;
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = laufen(process.argv.slice(2));
}
