#!/usr/bin/env node
/**
 * ci-ergebnisse.mjs — holt die Ergebnisse der vollen Pruefung im Build-Dienst in die lokalen Dateien
 * und in den Abschlussbericht von `push main` (Issue #2371, Plan #2363, E12).
 *
 * Nutzung: node scripts/ci-ergebnisse.mjs <ordner> <commit>
 *
 * `<ordner>` ist das Ziel von `gh run download`, darin je Artefakt ein Unterordner
 * `pruefergebnis-<job>`; `<commit>` ist der volle veroeffentlichte Commit. GitHub ruft das Skript nicht
 * selbst auf: Die Abschirmung der Sitzung laesst `gh` nur als eigenen Aufruf durch.
 *
 * 1. Pflicht sind die Artefakte der fuenf Pruefjobs und des Jobs `board`, je mit `pruefergebnis.json` zu
 *    genau diesem Commit. Die Pruefjobs sagen, was behalten wurde und was neu lief; `board` fasst die
 *    Urteile zusammen und kennt als einziger die Karten (Issue #2384). Fehlt etwas oder ist eine Datei
 *    nicht lesbar, ist der Exit-Code 1, geschrieben wird nichts und eine Quote erscheint nicht.
 * 2. Eine fehlende Durchlassdatei heisst „nichts durchgelassen“: Sie entsteht nur, wenn eine Pruefung
 *    Stellen durchlaesst.
 * 3. Der Eintrag einer behaltenen Pruefung (Plan #2414) gehoert zum Commit ihrer Messung, jeder andere zum
 *    veroeffentlichten. Ein Eintrag zu einem weiteren Stand wird ausgelassen und genannt. Das gilt auch
 *    fuer das Gedaechtnis: Bricht der Vollauf ab, liegt im Artefakt noch das geladene vom letzten Mal.
 *    Nennt ein Artefakt eine Pruefung behalten, aber ohne Lauf oder vollen Commit, ist der Exit-Code 1.
 * 4. Der Block nennt vor den Quoten, was behalten wurde und was neu lief, je mit Grund.
 * 5. Die Schreibziele stehen fest hier, nie kommt eines aus einem Artefakt.
 */
import { mkdirSync, readFileSync, realpathSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

import { durchlassZeilen as abdeckungsZeilen } from './abdeckungspruefung.mjs';
import { einzeilig } from './ci-behalten.mjs';
import { ERGEBNIS_PFAD, GEDAECHTNIS_PFAD, JOBS } from './ci-pruefung.mjs';
import { DURCHLASS_KOPF, durchlassZeilen as mutationsZeilen, pruefungsName } from './mutationspruefung.mjs';

/** Der Job, der Liegezeit und Karten uebernimmt; sein Artefakt traegt das Gesamtergebnis. */
export const BOARD_JOB = 'board';
const GROESSE_HOECHSTENS = 50 * 1024 * 1024;
const COMMIT = /^[0-9a-f]{40}$/;

const AUFRUF = 'Aufruf: node scripts/ci-ergebnisse.mjs <ordner> <commit> — <ordner> ist das Ziel von '
  + '`gh run download`, <commit> der volle veröffentlichte Commit (40 Zeichen).';
export const MUTATION_PFAD = '.claude/mutationsdurchlass.json';
export const ABDECKUNG_PFAD = '.claude/abdeckungsdurchlass.json';

// --- Form der Dateien -----------------------------------------------------------

const istObjekt = (wert) => typeof wert === 'object' && wert !== null && !Array.isArray(wert);
const istListe = (wert) => Array.isArray(wert) && wert.every(istObjekt);
const istZaehlung = (wert) => istObjekt(wert) && Number.isFinite(wert.gedeckt) && Number.isFinite(wert.gesamt);

const istMutationsEintrag = (e) => Number.isFinite(e.quote) && Number.isFinite(e.sperrschwelle)
  && istListe(e.stellen) && istListe(e.karten);
const istAbdeckungsEintrag = (e) => istObjekt(e.zaehlung)
  && ['zeilen', 'zweige', 'geaendert'].every((name) => istZaehlung(e.zaehlung[name]))
  && Number.isFinite(e.stellen) && istListe(e.karten);

// --- Pruefungen -----------------------------------------------------------------

function mutation(kommando, seite) {
  return {
    job: `mutation-${seite}`,
    art: kommando,
    seite,
    kommando: `node scripts/mutationspruefung.mjs ${kommando} ${seite}`,
    name: pruefungsName(kommando, seite),
    pfad: MUTATION_PFAD,
    schluessel: `${kommando} ${seite}`,
    passt: istMutationsEintrag,
    zeilen: (eintrag) => mutationsZeilen({ ...eintrag, kommando, seite }),
  };
}

/** Die Pruefungen, die Luecken durchlassen koennen, in der Reihenfolge des Berichts; `job` faehrt sie. */
export const PRUEFUNGEN = [
  {
    job: 'backend',
    art: 'abdeckung',
    seite: 'backend',
    kommando: 'node scripts/abdeckungspruefung.mjs',
    name: 'Abdeckungsprüfung backend',
    pfad: ABDECKUNG_PFAD,
    schluessel: null,
    passt: istAbdeckungsEintrag,
    zeilen: abdeckungsZeilen,
  },
  mutation('aenderung', 'backend'),
  mutation('vollauf', 'backend'),
  mutation('aenderung', 'frontend'),
];

// --- Lesen ----------------------------------------------------------------------

/**
 * Der Pfad, wenn dort eine gewoehnliche Datei des Artefakts liegt. Ein Artefakt kann aus einem Job mit
 * fremdem Code stammen (Issue #2384): Eine Verknuepfung fuehrte sonst aus dem Ordner heraus, etwa zur
 * Umgebung dieses Prozesses, und der Anfang der Datei stuende in der Fehlermeldung.
 */
function artefaktDatei(ordner, name) {
  const pfad = realpathSync(join(ordner, name));
  if (pfad !== join(realpathSync(ordner), normalize(name))) throw new Error('eine Verknüpfung');
  const { size } = statSync(pfad);
  if (size > GROESSE_HOECHSTENS) throw new Error(`größer als ${GROESSE_HOECHSTENS / 1024 / 1024} MiB`);
  return pfad;
}

/**
 * Der Inhalt einer Datei aus einem Artefakt; `undefined`, wenn sie fehlt. Wirft, wenn sie nicht
 * lesbar oder kein Objekt ist.
 */
function artefaktLesen(ordner, job, pfad) {
  const name = `pruefergebnis-${job}/${pfad}`;
  let inhalt;
  try {
    inhalt = JSON.parse(readFileSync(artefaktDatei(ordner, name), 'utf-8'));
  } catch (err) {
    if (err.code === 'ENOENT') return undefined;
    throw new Error(`${name} ist nicht lesbar: ${err.message}`);
  }
  if (!istObjekt(inhalt)) throw new Error(`${name} ist nicht lesbar: kein JSON-Objekt`);
  return inhalt;
}

/** Ob Lauf und Commit einer behaltenen Pruefung feststehen; ohne sie gehoerte ihre Messung zu keinem Stand. */
const istHerkunft = ({ lauf, commit }) => typeof lauf === 'string' && /^\d+$/.test(lauf)
  && typeof commit === 'string' && COMMIT.test(commit);

/**
 * Je Kommando eines Jobs seine Pruefung aus `pruefergebnis.json`; wirft, wenn das Ergebnis fehlt oder nicht
 * passt. `erwartet` nennt die Kommandos, als Text oder als Muster; zu jedem muss ein Urteil da sein.
 */
export function urteileLesen(ordner, job, commit, erwartet) {
  const name = `pruefergebnis-${job}/${ERGEBNIS_PFAD}`;
  const ergebnis = artefaktLesen(ordner, job, ERGEBNIS_PFAD);
  if (ergebnis === undefined) {
    throw new Error(`Das Pflicht-Artefakt pruefergebnis-${job} fehlt oder ist unvollständig: ${name} fehlt.`);
  }
  if (ergebnis.stand !== commit) {
    throw new Error(`${name} gehört zu einem anderen Stand: ${ergebnis.stand ?? 'ohne Stand'} statt ${commit}.`);
  }
  const pruefungen = istListe(ergebnis.pruefungen) ? ergebnis.pruefungen : [];
  const gefunden = erwartet.map((muster) => pruefungen.find((p) => ['gruen', 'rot'].includes(p.urteil)
    && (typeof muster === 'string' ? p.kommando === muster : muster.test(p.kommando))));
  const fehlend = erwartet.filter((_, nr) => gefunden[nr] === undefined);
  if (ergebnis.job !== job || fehlend.length > 0) {
    throw new Error(`${name} hat nicht die erwartete Form: ${ergebnis.job === job
      ? `kein Urteil zu ${fehlend.join(', ')}`
      : `Job '${ergebnis.job}'`}.`);
  }
  const ohne = gefunden.find((p) => p.behalten === true && !istHerkunft(p));
  if (ohne) throw new Error(`${name} nennt '${einzeilig(ohne.kommando)}' behalten, aber ohne Lauf oder vollen Commit der Messung.`);
  return new Map(gefunden.map((p) => [p.kommando, p]));
}

/** Der Commit, zu dem Durchlass und Gedaechtnis einer Pruefung gehoeren. */
export const messCommit = (messung, commit) => (messung?.behalten === true ? messung.commit : commit);

const standText = (inhalt) => (inhalt?.stand ? `gehört zu Stand ${inhalt.stand}` : 'ohne Stand');

/**
 * Der Durchlass einer Pruefung aus dem Artefakt von `job` zum Commit, sonst `eintrag: null` und bei
 * einem fremden Stand ein Hinweis.
 */
export function durchlassLesen(ordner, job, pruefung, commit) {
  const datei = artefaktLesen(ordner, job, pruefung.pfad);
  const eintrag = pruefung.schluessel === null ? datei : datei?.[pruefung.schluessel];
  if (eintrag === undefined) return { eintrag: null, hinweise: [] };
  if (eintrag?.stand !== commit) {
    return { eintrag: null, hinweise: [`Ausgelassen: ${pruefung.name} — der Eintrag ${standText(eintrag)}.`] };
  }
  if (!pruefung.passt(eintrag)) {
    throw new Error(`pruefergebnis-${job}/${pruefung.pfad} hat nicht die erwartete Form (${pruefung.name}).`);
  }
  return { eintrag, hinweise: [] };
}

/** Das Gedaechtnis des Backend-Vollaufs zum Commit; ohne ein passendes bleibt das lokale. */
function gedaechtnisLesen(ordner, commit) {
  const job = 'mutation-backend';
  const inhalt = artefaktLesen(ordner, job, GEDAECHTNIS_PFAD);
  if (inhalt === undefined) return { inhalt: null, hinweise: ['Gedächtnis des Vollaufs: fehlt im Artefakt, das lokale bleibt.'] };
  if (inhalt.stand !== commit) {
    return { inhalt: null, hinweise: [`Ausgelassen: Gedächtnis des Vollaufs — es ${standText(inhalt)}, das lokale bleibt.`] };
  }
  if (!istListe(inhalt.mutanten)) {
    throw new Error(`pruefergebnis-${job}/${GEDAECHTNIS_PFAD} hat nicht die erwartete Form.`);
  }
  return { inhalt, hinweise: [] };
}

/**
 * Was die fuenf Pruefjobs behalten und was sie gefahren haben. Was der Job `board` trotzdem rot urteilt,
 * gilt nicht als behalten.
 */
function herkunftLesen(jobs, urteile) {
  return jobs.flatMap((job) => [...job.values()]).map((p) => {
    const { kommando, lauf } = p;
    if (p.behalten === true && urteile.get(kommando)?.urteil === 'rot') return { kommando, behalten: false, grund: 'rot im Job board' };
    return { kommando, lauf, behalten: p.behalten === true, grund: einzeilig(p.grund ?? '') || 'ohne Grund' };
  });
}

/** Liest alles und sammelt jeden Mangel, damit ein Aufruf sie alle nennt. */
function allesLesen(ordner, commit) {
  const maengel = [];
  const versuche = (lies) => {
    try {
      return lies();
    } catch (err) {
      maengel.push(err.message);
      return null;
    }
  };
  const urteile = versuche(() => urteileLesen(ordner, BOARD_JOB, commit, PRUEFUNGEN.map((p) => p.kommando)));
  const jobs = Object.keys(JOBS).map((job) => versuche(() => urteileLesen(ordner, job, commit, JOBS[job].muster)));
  const standVon = (kommando) => messCommit(urteile?.get(kommando), commit);
  const ergebnisse = PRUEFUNGEN.map((pruefung) => ({
    pruefung,
    messung: urteile?.get(pruefung.kommando),
    ...versuche(() => durchlassLesen(ordner, BOARD_JOB, pruefung, standVon(pruefung.kommando))),
  }));
  const vollauf = PRUEFUNGEN.find((p) => p.art === 'vollauf').kommando;
  const gedaechtnis = versuche(() => gedaechtnisLesen(ordner, standVon(vollauf)));
  return { maengel: [...new Set(maengel)], ergebnisse, gedaechtnis, herkunft: maengel.length > 0 ? [] : herkunftLesen(jobs, urteile) };
}

// --- Schreiben ------------------------------------------------------------------

/** Die lokale Datei; wie im Mutationstreiber gilt eine fehlende oder unlesbare als leer. */
function lokalLesen(wurzel, pfad) {
  try {
    const inhalt = JSON.parse(readFileSync(join(wurzel, pfad), 'utf-8'));
    return istObjekt(inhalt) ? inhalt : {};
  } catch {
    return {};
  }
}

/** Was wohin geschrieben wird: Pfad und Inhalt je Ziel, zu dem es etwas Neues gibt. */
function schreibauftraege(wurzel, ergebnisse, gedaechtnis) {
  const neu = ergebnisse.filter((e) => e.eintrag !== null);
  const mutationen = neu.filter((e) => e.pruefung.pfad === MUTATION_PFAD).map((e) => [e.pruefung.schluessel, e.eintrag]);
  const abdeckung = neu.find((e) => e.pruefung.pfad === ABDECKUNG_PFAD);
  return [
    ...(mutationen.length > 0
      ? [[MUTATION_PFAD, { ...lokalLesen(wurzel, MUTATION_PFAD), ...Object.fromEntries(mutationen) }]]
      : []),
    ...(abdeckung ? [[ABDECKUNG_PFAD, abdeckung.eintrag]] : []),
    ...(gedaechtnis.inhalt ? [[GEDAECHTNIS_PFAD, gedaechtnis.inhalt]] : []),
  ];
}

function schreiben(wurzel, auftraege) {
  for (const [pfad, inhalt] of auftraege) {
    try {
      mkdirSync(join(wurzel, dirname(pfad)), { recursive: true });
      writeFileSync(join(wurzel, pfad), `${JSON.stringify(inhalt, null, 2)}\n`);
    } catch (err) {
      throw new Error(`${pfad} ließ sich nicht schreiben: ${err.message}`);
    }
  }
}

// --- Ablauf ---------------------------------------------------------------------

/** „Behalten“ und „Neu gelaufen“ fuer den Bericht; lief alles aus demselben Grund neu, genuegt eine Zeile. */
function herkunftsZeilen(herkunft) {
  const behalten = herkunft.filter((p) => p.behalten);
  const neu = herkunft.filter((p) => !p.behalten);
  if (behalten.length === 0 && new Set(neu.map((p) => p.grund)).size === 1) {
    return [`- Neu gelaufen: alle ${neu.length} Prüfungen — ${neu[0].grund}`];
  }
  return [
    ...behalten.map((p) => `- Behalten: ${einzeilig(p.kommando)} — Lauf ${p.lauf} — ${p.grund}`),
    ...neu.map((p) => `- Neu gelaufen: ${einzeilig(p.kommando)} — ${p.grund}`),
  ];
}

function berichtsZeilen({ pruefung, messung, eintrag }) {
  const zeilen = eintrag === null
    ? [`- ${pruefung.name}: ${messung.urteil === 'rot' ? 'rot im Build-Dienst, kein Durchlass' : 'nichts durchgelassen'}`]
    : pruefung.zeilen(eintrag);
  return messung.behalten === true ? zeilen.map((z) => `${z} — behalten, gemessen in Lauf ${messung.lauf}`) : zeilen;
}

/** Liefert den Exit-Code. `umgebung` speist in Tests `wurzel` (Projekt) und `ausgabe` (Schreiben) ein. */
export function laufen(argv, umgebung = {}) {
  const wurzel = umgebung.wurzel ?? process.cwd();
  const ausgabe = umgebung.ausgabe ?? ((text) => process.stdout.write(text));
  const ende = (code, zeilen) => {
    ausgabe(`${zeilen.join('\n')}\n`);
    return code;
  };

  const [ordner, commit] = argv;
  if (argv.length !== 2 || !COMMIT.test(commit)) return ende(1, [AUFRUF]);

  const { maengel, ergebnisse, gedaechtnis, herkunft } = allesLesen(ordner, commit);
  if (maengel.length > 0) return ende(1, [...maengel, 'Übernommen wurde deshalb nichts.']);

  const auftraege = schreibauftraege(wurzel, ergebnisse, gedaechtnis);
  try {
    schreiben(wurzel, auftraege);
  } catch (err) {
    return ende(1, [err.message]);
  }
  return ende(0, [
    ...auftraege.map(([pfad]) => `Übernommen: ${pfad}`),
    ...ergebnisse.flatMap((e) => e.hinweise),
    ...gedaechtnis.hinweise,
    DURCHLASS_KOPF,
    ...herkunftsZeilen(herkunft),
    ...ergebnisse.flatMap(berichtsZeilen),
  ]);
}

const direktAufgerufen = process.argv[1]
  && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
if (direktAufgerufen) {
  process.exitCode = laufen(process.argv.slice(2));
}
