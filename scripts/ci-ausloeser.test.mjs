// Strukturtest der Auslöser und des Board-Zugangs aller Workflows (Issue #2367, Plan #2363, E1, E5,
// E6, E7, E14). Er liest jede Datei unter .github/workflows/, auch künftige, und rechnet ihre
// Bedingungen für die Läufe nach, die GitHub startet: Wer springt an, und wer sieht das Board-Secret?
//
// Der Test läuft auch im CI-Job `bezug`, also ohne `npm ci`, ohne vollen Verlauf und ohne die
// installierte Kopie des Kits. Was er nicht lesen oder auswerten kann, ist ein Befund und kein
// Freibrief.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';

import { yamlLesen } from './workflow-yaml.mjs';

const ORDNER = new URL('../.github/workflows/', import.meta.url);
const REPO = 'mannewolff/kanban-kit';

// --- Ausdrücke von GitHub Actions ---------------------------------------------------------------

/** `==` wie bei GitHub: Zeichenketten ohne Groß-/Kleinschreibung, Ungleiches als Zahl. */
function gleich(a, b) {
  if (typeof a === 'string' && typeof b === 'string') return a.toLowerCase() === b.toLowerCase();
  return typeof a === typeof b ? a === b : Number(a) === Number(b);
}

const FUNKTIONEN = {
  startsWith: (_, text, praefix) => String(text ?? '').toLowerCase().startsWith(String(praefix ?? '').toLowerCase()),
  always: () => true,
  success: (lauf) => !lauf.rot,
  failure: (lauf) => Boolean(lauf.rot),
  cancelled: () => false,
};

/** Der Wert eines Ausdrucks in `lauf` (`github`, `secrets`, `rot`). Unbekanntes wirft. */
function auswerten(ausdruck, lauf) {
  const zeichen = [];
  const muster = /\s*(?:(&&|\|\||==|!=|[!(),])|'((?:[^']|'')*)'|([A-Za-z_][\w-]*(?:\.[A-Za-z_][\w-]*)*))/y;
  const text = ausdruck.trim();
  while (muster.lastIndex < text.length) {
    const ab = muster.lastIndex;
    const t = muster.exec(text);
    if (!t) throw new Error(`Ausdruck nicht auswertbar: ${text.slice(ab)}`);
    zeichen.push({ op: t[1], text: t[2]?.replaceAll("''", "'"), name: t[3] });
  }
  const nimm = (op) => (zeichen[0]?.op === op ? zeichen.shift() : null);
  const erwarte = (op) => { if (!nimm(op)) throw new Error(`Ausdruck nicht auswertbar, ${op} fehlt: ${text}`); };

  function primaer() {
    if (nimm('!')) return !primaer();
    if (nimm('(')) {
      const innen = oder();
      erwarte(')');
      return innen;
    }
    const t = zeichen.shift();
    if (t?.text !== undefined) return t.text;
    if (!t?.name) throw new Error(`Ausdruck nicht auswertbar: ${text}`);
    if (nimm('(')) {
      const argumente = [];
      while (!nimm(')')) {
        if (argumente.length) erwarte(',');
        argumente.push(oder());
      }
      if (!Object.hasOwn(FUNKTIONEN, t.name)) throw new Error(`Funktion unbekannt: ${t.name}`);
      return FUNKTIONEN[t.name](lauf, ...argumente);
    }
    if (t.name === 'true' || t.name === 'false') return t.name === 'true';
    const [wurzel, ...pfad] = t.name.split('.');
    if (wurzel !== 'github' && wurzel !== 'secrets') throw new Error(`Kontext unbekannt: ${t.name}`);
    // GitHub liest auch die Namen ohne Rücksicht auf Groß- und Kleinschreibung.
    return pfad.reduce((o, name) =>
      Object.entries(o ?? {}).find(([k]) => k.toLowerCase() === name.toLowerCase())?.[1] ?? null, lauf[wurzel]);
  }
  function vergleich() {
    const links = primaer();
    if (nimm('==')) return gleich(links, primaer());
    if (nimm('!=')) return !gleich(links, primaer());
    return links;
  }
  function und() {
    let links = vergleich();
    while (nimm('&&')) {
      const rechts = vergleich();
      links = links && rechts;
    }
    return links;
  }
  function oder() {
    let links = und();
    while (nimm('||')) {
      const rechts = und();
      links = links || rechts;
    }
    return links;
  }
  const ergebnis = oder();
  if (zeichen.length) throw new Error(`Ausdruck nicht auswertbar: ${text}`);
  return ergebnis;
}

const AUSDRUCK = /\$\{\{([\s\S]*?)\}\}/g;
const einsetzen = (text, lauf) => text.replaceAll(AUSDRUCK, (_, a) => String(auswerten(a, lauf) ?? ''));
const ohneHuelle = (bedingung) => bedingung.trim().replace(/^\$\{\{([\s\S]*)\}\}$/, '$1').trim();

// --- Die Läufe, gegen die geprüft wird ----------------------------------------------------------

const push = (zweig) => ({ ereignis: 'push', zweig, github: {
  event_name: 'push', ref: `refs/heads/${zweig}`, ref_name: zweig, head_ref: '', base_ref: '', repository: REPO, event: {},
} });
const vonHand = (zweig) => ({ ...push(zweig), ereignis: 'workflow_dispatch', github: { ...push(zweig).github, event_name: 'workflow_dispatch' } });
const pullRequest = (quelle, ziel, kopf = REPO) => ({ ereignis: 'pull_request', zweig: quelle, github: {
  event_name: 'pull_request', ref: 'refs/pull/7/merge', ref_name: '7/merge', head_ref: quelle, base_ref: ziel, repository: REPO,
  event: { pull_request: { head: { ref: quelle, repo: kopf && { full_name: kopf } } } },
} });

const PUSH_MAIN = push('main');
const RELEASE_PR = pullRequest('main', 'production');
const PRUEFZWEIGE = ['kit-pruefung', 'kit-pruefung-manne', 'kit-pruefung-mac-mini-2'];
const UEBERTRAGUNG = PRUEFZWEIGE.map((zweig) => `transfer/${zweig}`);

/** Pull Requests, die das Board nie sehen (E5). */
const FREMDE_PRS = {
  'Fork nach main': pullRequest('verbesserung', 'main', 'fremd/kanban-kit'),
  'Fork, dessen Zweig main heißt, nach production': pullRequest('main', 'production', 'fremd/kanban-kit'),
  'gelöschter Fork nach production': pullRequest('main', 'production', null),
  'Hotfix-Zweig nach production': pullRequest('hotfix/2367-fix', 'production'),
  'Aktualisierungs-Bot nach main': pullRequest('renovate/postgres-16.x', 'main'),
  'beliebiger Zweig nach main': pullRequest('irgendwas', 'main'),
  'beliebiger Zweig nach production': pullRequest('irgendwas', 'production'),
  'main in einen beliebigen Zweig': pullRequest('main', 'irgendwas'),
};
const OHNE_TOKEN = {
  ...FREMDE_PRS,
  'Push auf einen beliebigen Zweig': push('irgendwas'),
  'Push auf den Übertragungszweig': push(UEBERTRAGUNG[1]),
  'Push auf einen Zweig, der nur ähnlich heißt': push('kit-pruefungen'),
  'Start von Hand auf einem beliebigen Zweig': vonHand('irgendwas'),
};

// --- Auslöser -----------------------------------------------------------------------------------

/** Die Ereignisse unter `on:` mit ihren Filtern, gleich in welcher Schreibweise. */
function ereignisse(baum) {
  if (typeof baum.on === 'string') return { [baum.on]: null };
  if (Array.isArray(baum.on)) return Object.fromEntries(baum.on.map((name) => [name, null]));
  if (!baum.on) throw new Error('on: fehlt');
  return baum.on;
}

/** Trifft die Musterliste den Zweig? Das spätere Muster gewinnt, ein führendes `!` nimmt aus. */
function trifft(muster, zweig) {
  return [muster].flat().reduce((bisher, m) => {
    const roh = m.replace(/^!/, '');
    if (/[?+[\]]/.test(roh)) throw new Error(`Zweigmuster nicht lesbar: ${m}`);
    const quelle = roh.replaceAll(/[.^${}()|\\]/g, String.raw`\$&`).replaceAll(/\*\*|\*/g, (s) => (s === '**' ? '.*' : '[^/]*'));
    return new RegExp(`^${quelle}$`).test(zweig) ? !m.startsWith('!') : bisher;
  }, false);
}

/** Springt der Workflow auf einen Push nach `zweig` an? Pfadfilter und Job-Bedingungen zählen nicht. */
function pushTrifft(baum, zweig) {
  const on = ereignisse(baum);
  if (!Object.hasOwn(on, 'push')) return false;
  const filter = on.push ?? {};
  if (filter.branches) return trifft(filter.branches, zweig);
  if (filter['branches-ignore']) return !trifft(filter['branches-ignore'], zweig);
  return !filter.tags && !filter['tags-ignore'];
}

const laeuft = (job, lauf) => job.if === undefined || Boolean(auswerten(ohneHuelle(job.if), lauf));

/** Ereignisse ohne Bezug zum Übertragungszweig. Ein weiteres gehört hierher oder nach `laeufe`. */
const HARMLOS = new Set(['push', 'pull_request', 'pull_request_target', 'workflow_dispatch', 'schedule']);

/** Wodurch ein Workflow auf den Übertragungszweig `zweig` anspringt; leer, wenn gar nicht. */
function anspringen(baum, zweig) {
  const on = Object.keys(ereignisse(baum));
  const out = on.filter((name) => !HARMLOS.has(name)).map((name) => `Ereignis ${name} ungeprüft`);
  if (pushTrifft(baum, zweig)) out.push('push');
  const jobs = Object.entries(baum.jobs);
  const laeufe = [
    vonHand(zweig), pullRequest(zweig, 'main'), pullRequest(zweig, 'production'), pullRequest(zweig, 'main', 'fremd/kanban-kit'),
  ];
  for (const lauf of laeufe) {
    const name = on.find((e) => e === lauf.ereignis || e === `${lauf.ereignis}_target`);
    if (!name) continue;
    for (const [job, inhalt] of jobs) if (laeuft(inhalt, lauf)) out.push(`${name}: Job ${job}`);
  }
  return [...new Set(out)];
}

// --- Board-Secret -------------------------------------------------------------------------------

/** Jeder Text im Baum mit seinem Pfad. */
function texte(knoten, pfad = []) {
  if (typeof knoten === 'string') return [{ pfad: pfad.join('.'), text: knoten }];
  return Object.entries(knoten ?? {}).flatMap(([k, v]) => texte(v, [...pfad, v?.name ?? k]));
}

/** Ein Zugriff auf `secrets`, der nicht eindeutig ein anderes Secret nennt. */
const BOARD_SECRET = /\bsecrets\b(?!\.(?!KANBAN_KIT_TOKEN\b)\w)/i;

const boardStellen = (baum) => texte(baum).filter(({ pfad, text }) =>
  [...text.matchAll(AUSDRUCK)].some(([, a]) => BOARD_SECRET.test(a)) || (/\.secrets$/.test(pfad) && text === 'inherit'));

const bekommtToken = (text, lauf) =>
  einsetzen(text, { ...lauf, secrets: { KANBAN_KIT_TOKEN: 'board-zugang' } }).includes('board-zugang');

/** Ereignisse, deren Läufe oben modelliert sind oder nur auf dem Hauptzweig entstehen. */
const TOKEN_EREIGNISSE = new Set(['push', 'pull_request', 'workflow_dispatch', 'schedule']);

/** Startet GitHub den Workflow für `lauf`? Filter eines Pull Requests zählen nicht, das ist die strengere Lesart. */
const entsteht = (baum, lauf) =>
  (lauf.ereignis === 'push' ? pushTrifft(baum, lauf.zweig) : Object.hasOwn(ereignisse(baum), lauf.ereignis));

/**
 * Stellen, an denen ein Lauf das Board-Secret sieht, der es nach E5 nicht sehen darf. Erlaubt sind
 * Haupt- und Prüfzweig. Begrenzen kann eine Bedingung an der Stelle oder der Auslöser selbst, wie in
 * pruefung.yml; ein Ereignis, das hier niemand nachrechnet, begrenzt nichts.
 */
function tokenBefunde(baum) {
  const stellen = boardStellen(baum);
  const on = ereignisse(baum);
  const fremd = stellen.length ? Object.keys(on).filter((e) => !TOKEN_EREIGNISSE.has(e)) : [];
  if (stellen.length && (on.push?.tags || on.push?.['tags-ignore'])) fremd.push('push eines Tags');
  const laeufe = Object.entries(OHNE_TOKEN).filter(([, lauf]) => entsteht(baum, lauf));
  return [...fremd.map((e) => `Ereignis ${e} ungeprüft`), ...stellen.flatMap(({ pfad, text }) => {
    if (text === 'inherit') return [`${pfad}: reicht jedes Secret weiter`];
    try {
      return laeufe.filter(([, lauf]) => bekommtToken(text, lauf)).map(([fall]) => `${pfad}: ${fall}`);
    } catch (err) {
      return [`${pfad}: ${err.message}`];
    }
  })];
}

// --- Bestand ------------------------------------------------------------------------------------

const WORKFLOWS = readdirSync(ORDNER).filter((d) => /\.ya?ml$/.test(d)).sort()
  .map((datei) => ({ datei, text: readFileSync(new URL(datei, ORDNER), 'utf8') }))
  .map((w) => ({ ...w, baum: yamlLesen(w.text) }));
const baumVon = (datei) => WORKFLOWS.find((w) => w.datei === datei).baum;
const CI = baumVon('ci.yml');
const schritt = (job, name) => CI.jobs[job].steps.find((s) => s.name?.startsWith(name));
const TREIBER_SCHRITTE = [schritt('backend', 'Abdeckungsprüfung'), schritt('mutation', 'Mutationsprüfung')];

test('Szenario: Fertige Karten warten auf die volle Prüfung', () => {
  for (const { datei, baum } of WORKFLOWS) {
    for (const zweig of UEBERTRAGUNG) assert.deepEqual(anspringen(baum, zweig), [], `${datei} auf ${zweig}`);
  }
});

test('Gegenprobe: jeder Weg auf den Übertragungszweig fällt auf', () => {
  const mit = (on, bedingung = '') => yamlLesen(`on:\n${on}\njobs:\n  a:\n    runs-on: x\n${bedingung}`);
  const faelle = [
    [mit('  push:'), 'push'],
    [mit('  push:\n    branches-ignore: [main, production]'), 'push'],
    [mit("  push:\n    branches:\n      - 'transfer/**'"), 'push'],
    [mit('  create:'), 'Ereignis create ungeprüft'],
    [mit('  workflow_dispatch:'), 'workflow_dispatch: Job a'],
    [mit('  pull_request:'), 'pull_request: Job a'],
    [mit('  pull_request_target:'), 'pull_request_target: Job a'],
    [mit('  pull_request:', "    if: github.event_name == 'pull_request' || !startsWith(github.head_ref, 'transfer/')"), 'pull_request: Job a'],
  ];
  for (const [baum, befund] of faelle) assert.deepEqual(anspringen(baum, UEBERTRAGUNG[0]), [befund]);
  assert.deepEqual(anspringen(yamlLesen('on: push\njobs:\n  a:\n    runs-on: x'), UEBERTRAGUNG[0]), ['push']);
});

test('die Ausnahme steht als reine Und-Bedingung, so wie das Kit sie liest', () => {
  const verlangt = {
    'ci.yml': "!startsWith(github.head_ref, 'transfer/')",
    'sonarqube.yml': "github.ref == 'refs/heads/main'",
    'bezug.yml': "github.ref == 'refs/heads/main'",
  };
  for (const [datei, glied] of Object.entries(verlangt)) {
    for (const [name, job] of Object.entries(baumVon(datei).jobs)) {
      const bedingung = ohneHuelle(job.if ?? '');
      assert.ok(!bedingung.includes('||') && bedingung.split('&&').some((g) => g.trim() === glied), `${datei}, Job ${name}: ${bedingung}`);
    }
  }
});

test('die gewollten Läufe springen weiter an', () => {
  for (const lauf of [PUSH_MAIN, RELEASE_PR, ...Object.values(FREMDE_PRS)]) {
    for (const [name, job] of Object.entries(CI.jobs)) assert.ok(laeuft(job, lauf), `ci.yml, Job ${name}`);
  }
  for (const datei of ['sonarqube.yml', 'bezug.yml']) {
    for (const job of Object.values(baumVon(datei).jobs)) assert.ok(laeuft(job, vonHand('main')), datei);
  }
  assert.ok(laeuft(baumVon('sonarqube.yml').jobs.sonarqube, PUSH_MAIN));
});

test('auf main und den Prüfzweig springen nur die vorgesehenen Workflows an', () => {
  const auf = (zweig) => WORKFLOWS.filter((w) => pushTrifft(w.baum, zweig)).map((w) => w.datei);
  assert.deepEqual(auf('main'), ['ci.yml', 'sonarqube.yml']);
  for (const zweig of PRUEFZWEIGE) assert.deepEqual(auf(zweig), ['pruefung.yml'], zweig);
});

test('kein Lauf außerhalb von Haupt- und Prüfzweig sieht das Board-Secret', () => {
  for (const { datei, text, baum } of WORKFLOWS) {
    assert.deepEqual(tokenBefunde(baum), [], datei);
    const imText = text.split('\n').filter((z) => !/^\s*#/.test(z) && /KANBAN_KIT_TOKEN/i.test(z)).length;
    assert.equal(boardStellen(baum).length, imText, `${datei}: nicht jede Stelle mit dem Secret wurde gelesen`);
  }
});

test('in ci.yml steht das Board-Secret an genau zwei Schritten, für Push auf main und Release-PR', () => {
  const stellen = boardStellen(CI);
  assert.deepEqual(stellen.map((s) => s.pfad), TREIBER_SCHRITTE.map((s, i) =>
    `jobs.${[CI.jobs.backend, CI.jobs.mutation][i].name}.steps.${s.name}.env.TBX_TOKEN`));
  for (const { pfad, text } of stellen) {
    for (const lauf of [PUSH_MAIN, RELEASE_PR]) assert.equal(bekommtToken(text, lauf), true, pfad);
  }
});

test('in pruefung.yml begrenzt der Auslöser das Board-Secret: jeder Lauf auf dem Prüfzweig bekommt es', () => {
  const stellen = boardStellen(baumVon('pruefung.yml'));
  // Nur der Job, der keinen fremden Code startet (Issue #2384).
  assert.deepEqual(stellen.map((s) => s.pfad), ['jobs.board.steps.Liegezeit und Karten.env.TBX_TOKEN']);
  for (const { pfad, text } of stellen) {
    for (const zweig of PRUEFZWEIGE) assert.equal(bekommtToken(text, push(zweig)), true, `${pfad} auf ${zweig}`);
  }
});

test('Gegenprobe: ein weiterer Auslöser neben dem Prüfzweig macht den Test rot', () => {
  const mit = (on) => tokenBefunde(yamlLesen(
    `on:\n${on}\njobs:\n  a:\n    steps:\n      - run: x\n        env:\n          T: \${{ secrets.KANBAN_KIT_TOKEN }}`,
  ));
  const stelle = 'jobs.a.steps.0.env.T';
  const nurPruefzweig = "  push:\n    branches: [kit-pruefung, 'kit-pruefung-*']";
  assert.deepEqual(mit(nurPruefzweig), []);
  assert.deepEqual(mit("  push:\n    branches: ['kit-pruefung*']"), [`${stelle}: Push auf einen Zweig, der nur ähnlich heißt`]);
  assert.deepEqual(mit("  push:\n    branches: [kit-pruefung, 'transfer/**']"), [`${stelle}: Push auf den Übertragungszweig`]);
  assert.deepEqual(mit(`${nurPruefzweig}\n  workflow_dispatch:`), [`${stelle}: Start von Hand auf einem beliebigen Zweig`]);
  assert.deepEqual(mit(`${nurPruefzweig}\n  pull_request:`), Object.keys(FREMDE_PRS).map((fall) => `${stelle}: ${fall}`));
  assert.deepEqual(mit(`${nurPruefzweig}\n  pull_request_target:`), ['Ereignis pull_request_target ungeprüft']);
  assert.deepEqual(mit("  push:\n    tags: ['v*']"), ['Ereignis push eines Tags ungeprüft']);
});

test('Gegenprobe: eine Stelle ohne tragende Bedingung macht den Test rot', () => {
  const mit = (wert) => yamlLesen(`on: [push, pull_request, workflow_dispatch]\njobs:\n  a:\n    steps:\n      - run: x\n        env:\n          T: ${wert}`);
  const alle = Object.keys(OHNE_TOKEN).map((fall) => `jobs.a.steps.0.env.T: ${fall}`);
  assert.deepEqual(tokenBefunde(mit('${{ secrets.KANBAN_KIT_TOKEN }}')), alle);
  assert.deepEqual(tokenBefunde(mit('${{ secrets.kanban_kit_token }}')), alle);
  // Ohne Vergleich des Kopf-Repositorys käme der Fork durch, dessen Zweig main heißt.
  assert.deepEqual(
    tokenBefunde(mit("${{ github.head_ref == 'main' && github.base_ref == 'production' && secrets.KANBAN_KIT_TOKEN || '' }}")),
    ['jobs.a.steps.0.env.T: Fork, dessen Zweig main heißt, nach production', 'jobs.a.steps.0.env.T: gelöschter Fork nach production'],
  );
  // `env` kann ein früherer Schritt über GITHUB_ENV setzen, auch Code aus dem Pull Request.
  assert.deepEqual(tokenBefunde(mit("${{ env.MIT_BOARD == 'true' && secrets.KANBAN_KIT_TOKEN || '' }}")),
    ['jobs.a.steps.0.env.T: Kontext unbekannt: env.MIT_BOARD']);
  assert.equal(tokenBefunde(mit('${{ toJSON(secrets) }}')).length, 1);
  assert.equal(tokenBefunde(yamlLesen('on: push\njobs:\n  a:\n    uses: x\n    secrets: inherit')).length, 1);
  assert.deepEqual(tokenBefunde(mit('${{ secrets.SONAR_TOKEN }}')), []);
});

test('ohne Board-Zugang laufen die zwei Treiber benannt, sonst bleibt die Variable leer', () => {
  for (const s of TREIBER_SCHRITTE) {
    const ohneBoard = (lauf) => einsetzen(s.env.PRUEFUNG_OHNE_BOARD ?? 'fehlt', lauf);
    for (const [fall, lauf] of Object.entries(FREMDE_PRS)) assert.equal(ohneBoard(lauf), '1', `${s.name}: ${fall}`);
    for (const lauf of [PUSH_MAIN, RELEASE_PR]) assert.equal(ohneBoard(lauf), '', s.name);
  }
});

// --- Pflichtprüfungen von `production` (Issue #2383) ---------------------------------------------

const ausWurzel = (pfad) => readFileSync(new URL(`../${pfad}`, import.meta.url), 'utf8');

/** Die Prüfungen, die das Ruleset von `production` verlangt, aus seiner Definition in der Doku. */
const PFLICHT = [...ausWurzel('docs/betrieb.md').matchAll(/\{ "context": "([^"]+)" \}/g)].map(([, name]) => name).sort();

/** Die Namen, unter denen ein laufender Job sich meldet, einer je Zeile der Matrix. */
const namenVon = (job, lauf) => (job.strategy?.matrix?.include ?? [{}]).map((matrix) =>
  einsetzen(job.name.replaceAll('${{ matrix.name }}', matrix.name), lauf));

/**
 * Die Pflichtprüfungen, die ein übersprungener Job in `lauf` als bestanden meldet. GitHub wertet
 * einen übersprungenen Job als Erfolg. Ob es seinen Namen dann noch auswertet, ist nicht zugesagt,
 * darum zählen beide Lesarten: ausgewertet und wie er in der Datei steht.
 */
function ungeprueftBestanden(baum, lauf) {
  const on = ereignisse(baum);
  if (![lauf.ereignis, `${lauf.ereignis}_target`].some((e) => Object.hasOwn(on, e))) return [];
  return Object.entries(baum.jobs)
    .filter(([, job]) => !laeuft(job, lauf))
    .flatMap(([schluessel, job]) => (job.name ? [job.name, ...namenVon(job, lauf)] : [schluessel]))
    .filter((name) => PFLICHT.includes(name));
}

/** Pull Requests, deren Autor den Quellzweig so nennt, dass die Jobs in ci.yml ihn auslassen. */
const ANGRIFFE = ['transfer/angriff', 'sicherung/angriff', 'Transfer/Angriff', 'SICHERUNG/x', 'transfer/kit-pruefung-manne']
  .flatMap((quelle) => ['main', 'production'].flatMap((ziel) => [REPO, 'fremd/kanban-kit', null]
    .map((kopf) => pullRequest(quelle, ziel, kopf))));

test('Angriff: ein selbst gewählter Zweigname erfüllt keine Pflichtprüfung, ohne dass sie lief', () => {
  for (const lauf of ANGRIFFE) {
    const { head_ref: quelle, base_ref: ziel } = lauf.github;
    for (const { datei, baum } of WORKFLOWS) {
      assert.deepEqual(ungeprueftBestanden(baum, lauf), [], `${datei}: ${quelle} nach ${ziel}`);
    }
  }
});

test('Gegenprobe: ein übersprungener Job unter dem Namen einer Pflichtprüfung fällt auf', () => {
  const mit = (name) => yamlLesen(`on: pull_request\njobs:\n  a:\n    name: ${name}\n    if: \${{ !startsWith(github.head_ref, 'transfer/') }}`);
  const befunde = (name) => ungeprueftBestanden(mit(name), ANGRIFFE[0]);
  assert.deepEqual(befunde('Sicherheit').slice(0, 1), ['Sicherheit']);
  // Ein anderes Präfix als in der Bedingung des Jobs schützt nicht.
  assert.deepEqual(befunde("${{ startsWith(github.head_ref, 'sicherung/') && 'Ungeprüft – ' || '' }}Sicherheit"), ['Sicherheit']);
  assert.deepEqual(befunde("${{ startsWith(github.head_ref, 'transfer/') && 'Ungeprüft – ' || '' }}Sicherheit"), []);
});

test('jeder andere Lauf meldet genau die sieben Prüfungen, die das Ruleset von production verlangt', () => {
  assert.equal(PFLICHT.length, 7);
  for (const lauf of [PUSH_MAIN, RELEASE_PR, ...Object.values(FREMDE_PRS)]) {
    assert.deepEqual(Object.values(CI.jobs).flatMap((job) => namenVon(job, lauf)).sort(), PFLICHT);
  }
});

// --- Doku zur vollen Prüfung im Build-Dienst (Issue #2372) --------------------------------------

test('die Tabellenzeile zum Board-Secret nennt beide Workflows und die Art des Zugangs', () => {
  const zeilen = ausWurzel('docs/deployment-hostinger.md').split('\n').filter((z) => z.startsWith('| `KANBAN_KIT_TOKEN` |'));
  assert.equal(zeilen.length, 1);
  for (const teil of ['`ci.yml`', '`pruefung.yml`', '„Nur für die Prüfung im Build-Dienst“']) {
    assert.ok(zeilen[0].includes(teil), `${teil} fehlt: ${zeilen[0]}`);
  }
});

/** Die Befehle aus den Codeblöcken des Abschnitts `## push main`. */
function pushMainBefehle(releasing) {
  const abschnitt = releasing.split(/^(?=## )/m).find((a) => /^## push main\s*$/m.test(a));
  if (!abschnitt) throw new Error('RELEASING.md: Abschnitt „push main“ fehlt');
  return [...abschnitt.matchAll(/^```\w*\n([\s\S]*?)^```/gm)]
    .flatMap(([, block]) => block.split('\n').map((z) => z.trim()).filter(Boolean));
}

/**
 * Das Kit erhöht die Version auf dem Regelweg mit `release.commands`, lokal und bei `/push-main full`
 * mit dem Abschnitt aus RELEASING.md (Plan #2363, E13). Ohne Eintrag gibt es nichts zu vergleichen.
 */
function releaseBefunde(einstellung, releasing) {
  const verlangt = einstellung.release?.commands;
  if (verlangt === undefined) return [];
  const beschrieben = pushMainBefehle(releasing);
  return JSON.stringify(verlangt) === JSON.stringify(beschrieben)
    ? []
    : [`release.commands ${JSON.stringify(verlangt)}, RELEASING.md ${JSON.stringify(beschrieben)}`];
}

test('release.commands und der Abschnitt „push main“ nennen denselben Befehl', () => {
  const releasing = ausWurzel('RELEASING.md');
  assert.deepEqual(releaseBefunde(JSON.parse(ausWurzel('.claude/workflow.config.json')), releasing), []);

  // Die Einstellung trägt den Eintrag erst nach der Umstellung von Hand; die Fälle gelten vorher schon.
  const mit = (...commands) => releaseBefunde({ release: { commands } }, releasing);
  assert.deepEqual(releaseBefunde({}, releasing), []);
  assert.deepEqual(mit('node scripts/bump-version.mjs patch'), []);
  assert.equal(mit('node scripts/bump-version.mjs minor').length, 1);
  assert.equal(mit().length, 1);
});
