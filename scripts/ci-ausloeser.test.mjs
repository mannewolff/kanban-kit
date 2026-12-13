// Strukturtest der Auslöser und des Board-Zugangs aller Workflows (Issue #2367, Plan #2363, E1, E5,
// E6, E7, E14). Er liest jede Datei unter .github/workflows/, auch künftige, und rechnet ihre
// Bedingungen für die Läufe nach, die GitHub startet: Wer springt an, und wer sieht das Board-Secret?
//
// Der Test läuft auch im CI-Job `bezug`, also ohne `npm ci`, ohne vollen Verlauf und ohne die
// installierte Kopie des Kits. Darum liest er das YAML der Workflows selbst. Was er nicht lesen oder
// auswerten kann, ist ein Befund und kein Freibrief.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';

const ORDNER = new URL('../.github/workflows/', import.meta.url);
const REPO = 'mannewolff/kanban-kit';

// --- YAML, soweit Workflows es brauchen ---------------------------------------------------------

/** Ein Skalar ohne Anführungszeichen und Kommentar; Formen, die YAML anders liest, werfen. */
function skalar(roh) {
  const zitat = /^(?:'((?:[^']|'')*)'|"([^"\\]*)")\s*(?:#.*)?$/.exec(roh);
  if (zitat) return zitat[1]?.replaceAll("''", "'") ?? zitat[2];
  const wert = roh.replace(/(^|\s)#.*$/, '').trim();
  if (/^[&*{[|>!%@`"']/.test(wert)) throw new Error(`nicht lesbar: ${roh}`);
  return wert;
}

function yamlLesen(text) {
  const zeilen = text.split(/\r?\n/);
  let i = 0;
  const einzug = (z) => z.length - z.trimStart().length;
  /** Überspringt Leerzeilen und Kommentare, liefert den Einzug der nächsten Zeile. */
  const weiter = () => {
    while (i < zeilen.length && /^\s*(#.*)?$/.test(zeilen[i])) i += 1;
    return i < zeilen.length ? einzug(zeilen[i]) : -1;
  };
  const istPunkt = () => zeilen[i].trimStart().startsWith('- ');

  function wert(roh, tiefe) {
    if (/^(#.*)?$/.test(roh)) {
      const naechste = weiter();
      if (naechste > tiefe || (naechste === tiefe && istPunkt())) return istPunkt() ? liste(naechste) : abbildung(naechste);
      return null;
    }
    if (/^[|>][+-]?$/.test(roh)) {
      const block = [];
      for (; i < zeilen.length && (!zeilen[i].trim() || einzug(zeilen[i]) > tiefe); i += 1) block.push(zeilen[i].trim());
      return block.join(roh.startsWith('>') ? ' ' : '\n').trim();
    }
    const klammer = /^\[(.*)\]\s*(?:#.*)?$/.exec(roh);
    if (klammer) return klammer[1].split(',').map((e) => skalar(e.trim())).filter(Boolean);
    return skalar(roh);
  }

  function abbildung(tiefe) {
    const obj = {};
    while (weiter() === tiefe && !istPunkt()) {
      const treffer = /^(["']?)([\w.-]+)\1\s*:(?:\s+(.*))?$/.exec(zeilen[i].trim());
      if (!treffer) throw new Error(`nicht lesbar: ${zeilen[i]}`);
      i += 1;
      obj[treffer[2]] = wert(treffer[3] ?? '', tiefe);
    }
    if (weiter() > tiefe) throw new Error(`nicht lesbar: ${zeilen[i]}`);
    return obj;
  }

  function liste(tiefe) {
    const eintraege = [];
    while (weiter() === tiefe && istPunkt()) {
      const rest = zeilen[i].slice(tiefe + 2);
      if (/^(["']?)[\w.-]+\1\s*:(\s|$)/.test(rest)) {
        zeilen[i] = ' '.repeat(tiefe + 2) + rest;
        eintraege.push(abbildung(tiefe + 2));
      } else {
        i += 1;
        eintraege.push(wert(rest.trim(), tiefe));
      }
    }
    return eintraege;
  }

  const baum = weiter() < 0 ? {} : abbildung(0);
  if (weiter() >= 0) throw new Error(`nicht lesbar: ${zeilen[i]}`);
  return baum;
}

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

/** Stellen, an denen ein Lauf das Board-Secret sieht, der es nach E5 nicht sehen darf. */
function tokenBefunde(baum) {
  return boardStellen(baum).flatMap(({ pfad, text }) => {
    if (text === 'inherit') return [`${pfad}: reicht jedes Secret weiter`];
    try {
      return Object.entries(OHNE_TOKEN).filter(([, lauf]) => bekommtToken(text, lauf)).map(([fall]) => `${pfad}: ${fall}`);
    } catch (err) {
      return [`${pfad}: ${err.message}`];
    }
  });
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
  // pruefung.yml kommt mit Issue #2370 dazu (E1).
  for (const zweig of PRUEFZWEIGE) assert.deepEqual(auf(zweig).filter((d) => d !== 'pruefung.yml'), [], zweig);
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

test('Gegenprobe: eine Stelle ohne tragende Bedingung macht den Test rot', () => {
  const mit = (wert) => yamlLesen(`on: push\njobs:\n  a:\n    steps:\n      - run: x\n        env:\n          T: ${wert}`);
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

test('die sieben Job-Namen, die das Ruleset von production verlangt, stehen in ci.yml', () => {
  const namen = Object.values(CI.jobs).flatMap((job) =>
    (job.strategy?.matrix.include ?? [{}]).map((zeile) => job.name.replace('${{ matrix.name }}', zeile.name)));
  assert.deepEqual(namen.sort(), [
    'Abbild bauen (Anwendungs-Abbild)',
    'Abbild bauen (Sicherungs-Abbild)',
    'Backend (PIT Mutation, Sperrschwelle 80 %)',
    'Backend (mvn verify)',
    'Bezugsquellen (anonym beziehbar)',
    'Frontend (npm build)',
    'Sicherheit',
  ]);
});
