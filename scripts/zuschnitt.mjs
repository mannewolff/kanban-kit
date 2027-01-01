#!/usr/bin/env node
/**
 * zuschnitt.mjs — kanban-kit für eine Firma zuschneiden (Issue #2529, Plan #2527).
 *
 * Nutzung:
 *   node scripts/zuschnitt.mjs kopie <zielordner> [<commit>]   frische Kopie eines Commits, sonst HEAD
 *   node scripts/zuschnitt.mjs zuschneiden                     in der Kopie: Teile abwählen, entfernen
 *   node scripts/zuschnitt.mjs probe                           Zuschnitt zur Probe (noch nicht gebaut)
 *
 * Das Werkzeug arbeitet immer an dem Projekt, in dem es selbst liegt, gleich aus welchem Ordner es
 * aufgerufen wird. `zuschneiden` lehnt alles außer einer frischen Kopie ab (`zuschnitt/kopie.mjs`).
 * Exit 0 heißt: getan, was verlangt war. Jede Ablehnung und alles noch nicht Gebaute endet mit Exit 1.
 */
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { Ablehnung, frischePruefen, kopieErstellen } from './zuschnitt/kopie.mjs';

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

function zuschneiden() {
  const gruende = frischePruefen(WURZEL);
  if (gruende.length > 0) {
    const weitere = gruende.length - HOECHSTENS_GENANNT;
    throw new Ablehnung([
      `${WURZEL} ist keine frische Kopie. Es wurde nichts verändert.`,
      ...gruende.slice(0, HOECHSTENS_GENANNT).map((grund) => `- ${grund}`),
      ...(weitere > 0 ? [`- und ${weitere} weitere`] : []),
    ].join('\n'));
  }
  console.error('Die Kopie ist frisch. Die Auswahl der Teile ist noch nicht gebaut, es wurde nichts verändert.');
  return 1;
}

function laufen([kommando, ...args]) {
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
    process.exitCode = laufen(process.argv.slice(2));
  } catch (fehler) {
    console.error(fehler instanceof Ablehnung ? fehler.message : `Unerwarteter Fehler: ${fehler.stack}`);
    process.exitCode = 1;
  }
}
