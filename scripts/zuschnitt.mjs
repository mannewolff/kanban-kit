#!/usr/bin/env node
/**
 * zuschnitt.mjs — kanban-kit für eine Firma zuschneiden (Issue #2529, #2531, Plan #2527).
 *
 * Nutzung:
 *   node scripts/zuschnitt.mjs kopie <zielordner> [<commit>]   frische Kopie eines Commits, sonst HEAD
 *   node scripts/zuschnitt.mjs zuschneiden                     in der Kopie: Teile abwählen, entfernen
 *   node scripts/zuschnitt.mjs probe                           Zuschnitt zur Probe (noch nicht gebaut)
 *
 * Das Werkzeug arbeitet immer an dem Projekt, in dem es selbst liegt, gleich aus welchem Ordner es
 * aufgerufen wird. `zuschneiden` lehnt alles außer einer frischen Kopie ab (`zuschnitt/kopie.mjs`).
 * Danach kommen Auswahl, Übersicht und Bestätigung (`zuschnitt/auswahl.mjs`) und erst dann der Schnitt.
 * Dessen erste Änderung ist `NICHT-UEBERGABEFAEHIG.md` im Wurzelordner der Kopie. Solange die Prüfungen
 * der Kopie nicht gebaut sind, bleibt sie auch nach einem gelungenen Schnitt, und der Exit ist 1.
 *
 * Exit 0 heißt: getan, was verlangt war. Jede Ablehnung und alles noch nicht Gebaute endet mit Exit 1.
 */
import { realpathSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';

import { auswaehlen } from './zuschnitt/auswahl.mjs';
import { Ablehnung, KENNZEICHEN, frischePruefen, kopieErstellen } from './zuschnitt/kopie.mjs';
import { schneiden } from './zuschnitt/schnitt.mjs';
import { TEILE } from './zuschnitt/teile.mjs';

const WURZEL = fileURLToPath(new URL('..', import.meta.url));
const HOECHSTENS_GENANNT = 20;
const GEBRAUCH = `Gebrauch:
  node scripts/zuschnitt.mjs kopie <zielordner> [<commit>]
  node scripts/zuschnitt.mjs zuschneiden
  node scripts/zuschnitt.mjs probe`;

function kopie(zielordner, commit) {
  const ergebnis = kopieErstellen({ wurzel: WURZEL, zielordner, commit });
  console.log(`Kopie von ${ergebnis.commit} mit ${ergebnis.anzahl} Dateien erstellt: ${ergebnis.ziel}`);
  return 0;
}

function frischeVerlangen() {
  const gruende = frischePruefen(WURZEL);
  if (gruende.length > 0) {
    const weitere = gruende.length - HOECHSTENS_GENANNT;
    throw new Ablehnung([
      `${WURZEL} ist keine frische Kopie. Es wurde nichts verändert.`,
      ...gruende.slice(0, HOECHSTENS_GENANNT).map((grund) => `- ${grund}`),
      ...(weitere > 0 ? [`- und ${weitere} weitere`] : []),
    ].join('\n'));
  }
}

/** Die Auswahl im Terminal; `null` ohne Bestätigung. */
async function auswahlErfragen() {
  const eingabe = createInterface({ input: process.stdin });
  const zeilen = eingabe[Symbol.asyncIterator]();
  try {
    return await auswaehlen({
      teile: TEILE,
      lesen: async () => {
        const { done, value } = await zeilen.next();
        return done ? null : value.trim();
      },
      schreiben: (text) => console.log(text),
    });
  } finally {
    eingabe.close();
  }
}

/** Schreibt das Kennzeichen sofort auf die Platte, damit es auch einen Stromausfall übersteht. */
function kennzeichnen(...absaetze) {
  const text = ['# Diese Kopie ist nicht übergabefähig', ...absaetze].join('\n\n');
  writeFileSync(join(WURZEL, KENNZEICHEN), `${text}\n`, { flush: true });
}

async function zuschneiden() {
  frischeVerlangen();
  const abgewaehlt = await auswahlErfragen();
  if (abgewaehlt === null) throw new Ablehnung('Abgebrochen. Es wurde nichts verändert.');

  const vonVorn = 'Verwende sie nicht weiter und beginne mit einer neuen frischen Kopie.';
  kennzeichnen('Der Zuschnitt hat begonnen und ist nicht zu Ende gelaufen.', vonVorn);
  try {
    schneiden({ ordner: WURZEL, teile: TEILE, abgewaehlt });
  } catch (fehler) {
    kennzeichnen('Der Zuschnitt ist gescheitert:', fehler.message, vonVorn);
    console.error(`Der Zuschnitt ist gescheitert. ${KENNZEICHEN} kennzeichnet die Kopie. ${vonVorn}`);
    throw fehler;
  }
  const ungeprueft = 'Die Teile sind entfernt, aber die Prüfungen der Kopie sind noch nicht gebaut.';
  kennzeichnen(ungeprueft);
  console.error(`${ungeprueft} Darum bleibt ${KENNZEICHEN} in der Kopie.`);
  return 1;
}

async function laufen([kommando, ...args]) {
  if (kommando === 'kopie' && args[0] && args.length <= 2) return kopie(...args);
  if (kommando === 'zuschneiden' && args.length === 0) return zuschneiden();
  if (kommando === 'probe' && args.length === 0) {
    console.error('„probe“ ist noch nicht gebaut.');
    return 1;
  }
  console.error(GEBRAUCH);
  return 1;
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  try {
    process.exitCode = await laufen(process.argv.slice(2));
  } catch (fehler) {
    console.error(fehler instanceof Ablehnung ? fehler.message : `Unerwarteter Fehler: ${fehler.stack}`);
    process.exitCode = 1;
  }
}
