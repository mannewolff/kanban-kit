// Strukturtest der Workflows mit Rechten oder Secrets (Issue #2292, #2430): Jede eingebundene Action
// ist an einen vollen Commit-SHA gebunden, nicht an einen Tag. Der Job `abbilder` traegt `packages: write`,
// `id-token: write` und `attestations: write`; ein Tag — auch ein voller Versions-Tag wie `v4.6.0` —
// kann vom Eigentuemer des Action-Repositorys jederzeit auf anderen Code verschoben werden, und
// dieser liefe dann ohne Aenderung an diesem Repository mit genau diesen Rechten.
//
// sonarqube.yml (Issue #2430): Derselbe Job fuehrt nach den Actions das lokale Skript
// `scripts/sync-sonar-issues-to-board.mjs` mit `SONAR_TOKEN` und `KANBAN_SONAR_TOKEN` aus. Eine Action,
// deren Tag der Angreifer verschiebt, laeuft im selben Arbeitsverzeichnis davor und koennte das
// Skript umschreiben und darueber beide Secrets abgreifen.
//
// Der Test stellt den Angriff nach: Ein Modell der Aufloesung von `uses: <repo>@<ref>` (ein SHA
// trifft genau seinen Commit, ein Tag zeigt dorthin, wohin das Action-Repository ihn gerade
// stellt) wird vor und nach dem Verschieben aller Tags durch den Angreifer befragt. Gebunden ist
// eine Fundstelle erst, wenn sie in beiden Lagen denselben Commit laedt.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const workflowPfad = (name) => fileURLToPath(new URL(`../.github/workflows/${name}`, import.meta.url));
const RELEASE_YML = workflowPfad('release-images.yml');
const SONAR_YML = workflowPfad('sonarqube.yml');

const SHA = /^[0-9a-f]{40}$/;
const VERSIONSKOMMENTAR = /^#\s*v\d+\.\d+\.\d+\s*$/;

/** Alle `uses:`-Fundstellen mit Zeilennummer, Repository, Ref und Kommentar dahinter. */
function aktionsBezuege(yaml) {
  const bezuege = [];
  yaml.split('\n').forEach((zeile, index) => {
    const treffer = /^\s*(?:-\s+)?uses:\s*([^\s@#]+)@([^\s#]+)\s*(#.*)?$/.exec(zeile);
    if (treffer) {
      bezuege.push({ zeile: index + 1, repo: treffer[1], ref: treffer[2], kommentar: treffer[3] ?? '' });
    }
  });
  return bezuege;
}

/**
 * Modell der Aufloesung durch den Actions-Runner: Ein voller SHA laedt genau diesen Commit,
 * jeder andere Ref (Tag, Branch) den Commit, auf den das Action-Repository ihn gerade stellt.
 */
function aufloesen({ repo, ref }, actionRepos) {
  if (SHA.test(ref)) return ref;
  const ziel = actionRepos[repo]?.[ref];
  assert.ok(ziel, `${repo}@${ref} ist im Modell nicht bekannt`);
  return ziel;
}

/** Ausgangslage: Jeder Ref zeigt auf einen redlichen Commit; ein SHA-Ref auf sich selbst. */
function redlicheRepos(bezuege) {
  const repos = {};
  for (const { repo, ref } of bezuege) {
    repos[repo] ??= {};
    repos[repo][ref] = SHA.test(ref) ? ref : 'a'.repeat(40);
  }
  return repos;
}

/** Der Angreifer kontrolliert jedes Action-Repository und stellt jeden Ref auf seinen Commit. */
const BOESER_COMMIT = 'b'.repeat(40);
function tagsVerschoben(repos) {
  return Object.fromEntries(
    Object.entries(repos).map(([repo, refs]) => [
      repo,
      Object.fromEntries(Object.keys(refs).map((ref) => [ref, BOESER_COMMIT])),
    ]),
  );
}

/** Fundstellen, die nach dem Verschieben der Tags anderen Code laden als davor. */
function verschiebbar(bezuege) {
  const vorher = redlicheRepos(bezuege);
  const nachher = tagsVerschoben(vorher);
  return bezuege.filter((b) => aufloesen(b, vorher) !== aufloesen(b, nachher));
}

/** Formbefunde: kein voller SHA oder kein Versionskommentar, an dem man die Fassung erkennt. */
function befunde(yaml) {
  return befundeAus(aktionsBezuege(yaml));
}

function befundeAus(bezuege) {
  const out = [];
  for (const b of bezuege) {
    if (!SHA.test(b.ref)) out.push(`Zeile ${b.zeile}: ${b.repo}@${b.ref} ist kein voller Commit-SHA`);
    else if (!VERSIONSKOMMENTAR.test(b.kommentar)) {
      out.push(`Zeile ${b.zeile}: ${b.repo}@${b.ref} ohne Versionskommentar "# vX.Y.Z"`);
    }
  }
  return out;
}

const release = readFileSync(RELEASE_YML, 'utf-8');
const sonar = readFileSync(SONAR_YML, 'utf-8');

test('Nachstellung: ein verschobener Tag laedt im Modell anderen Code (Gegenprobe des Angriffs)', () => {
  const ungebunden = aktionsBezuege(
    '      - name: An ghcr.io anmelden\n        uses: docker/login-action@v4.6.0\n',
  );
  assert.equal(ungebunden.length, 1);
  assert.deepEqual(
    verschiebbar(ungebunden).map((b) => `${b.repo}@${b.ref}`),
    ['docker/login-action@v4.6.0'],
  );
  const gebunden = aktionsBezuege(
    '        uses: docker/login-action@dbcb813823bdd20940b903addbd779551569679f # v4.6.0\n',
  );
  assert.deepEqual(verschiebbar(gebunden), []);
});

test('release-images.yml bindet Actions ueberhaupt ein (sonst liefe die Pruefung leer)', () => {
  const bezuege = aktionsBezuege(release);
  assert.ok(bezuege.length >= 10, `nur ${bezuege.length} uses-Zeilen gefunden`);
  const repos = new Set(bezuege.map((b) => b.repo));
  assert.ok(repos.has('docker/login-action'));
  assert.ok(repos.has('docker/build-push-action'));
});

test('Angriff: verschobene Tags aller Action-Repositorys aendern den Code des Release-Laufs nicht', () => {
  const offen = verschiebbar(aktionsBezuege(release)).map((b) => `Zeile ${b.zeile}: ${b.repo}@${b.ref}`);
  assert.deepEqual(offen, [], `diese Fundstellen laden nach einem verschobenen Tag fremden Code:\n${offen.join('\n')}`);
});

test('jede Action in release-images.yml traegt vollen Commit-SHA und Versionskommentar', () => {
  assert.deepEqual(befunde(release), []);
});

test('befunde erkennt Tag, Kurz-SHA und fehlenden Versionskommentar', () => {
  const yaml = [
    '      - uses: actions/checkout@v7.0.1',
    '        uses: docker/login-action@dbcb813 # v4.6.0',
    '        uses: docker/build-push-action@c3c9e263c25d99ce0380d002d59b67737d91b0dc',
    '        uses: actions/setup-node@820762786026740c76f36085b0efc47a31fe5020 # v7.0.0',
  ].join('\n');
  assert.deepEqual(befunde(yaml), [
    'Zeile 1: actions/checkout@v7.0.1 ist kein voller Commit-SHA',
    'Zeile 2: docker/login-action@dbcb813 ist kein voller Commit-SHA',
    'Zeile 3: docker/build-push-action@c3c9e263c25d99ce0380d002d59b67737d91b0dc ohne Versionskommentar "# vX.Y.Z"',
  ]);
});

test('sonarqube.yml bindet Actions vor dem Schritt mit den Board- und Sonar-Secrets ein', () => {
  const zeilen = sonar.split('\n');
  const secretSchritt = zeilen.findIndex((z) => z.includes('KANBAN_SONAR_TOKEN: ${{ secrets.KANBAN_SONAR_TOKEN }}'));
  assert.ok(secretSchritt > 0, 'Schritt mit KANBAN_SONAR_TOKEN nicht gefunden');
  assert.ok(sonar.includes('run: node scripts/sync-sonar-issues-to-board.mjs'));
  const davor = aktionsBezuege(sonar).filter((b) => b.zeile - 1 < secretSchritt);
  const repos = new Set(davor.map((b) => b.repo));
  for (const repo of ['actions/checkout', 'actions/setup-java', 'actions/setup-node']) {
    assert.ok(repos.has(repo), `${repo} fehlt vor dem Secret-Schritt — die Pruefung liefe leer`);
  }
});

test('Angriff: verschobene Tags aendern den Code vor dem Sonar-Synchronisationsskript nicht', () => {
  const offen = verschiebbar(aktionsBezuege(sonar)).map((b) => `Zeile ${b.zeile}: ${b.repo}@${b.ref}`);
  assert.deepEqual(
    offen,
    [],
    `diese Fundstellen laden nach einem verschobenen Tag fremden Code vor SONAR_TOKEN und KANBAN_SONAR_TOKEN:\n${offen.join('\n')}`,
  );
});

test('jede Action in sonarqube.yml traegt vollen Commit-SHA und Versionskommentar', () => {
  assert.deepEqual(befunde(sonar), []);
});

// ci.yml und pruefung.yml (Issue #2442): Die Jobs mit `KANBAN_KIT_TOKEN` — in ci.yml `backend` und
// `mutation`, in pruefung.yml `board` — fuehren nach Checkout, Node-Einrichtung und Artefakt-Download
// `scripts/ci-board.mjs` mit `TBX_TOKEN` aus. Eine Action, deren Tag der Angreifer verschiebt, laeuft
// auf demselben Runner davor und koennte das Board-Skript umschreiben und darueber das Token
// abgreifen. Die Tests hier pruefen gezielt die Jobs, die das Secret lesen, und dass dort die Actions
// vor dem Board-Skript stehen. Die Messjobs ohne Secret sind seit Issue #2525 ebenso gebunden: Ihre
// Artefakte prueft zwar der Board-Job (Issue #2384), aber ein verschobener Tag koennte die Messung
// selbst faelschen. Das deckt die Pruefung ueber alle Workflow-Dateien am Ende dieser Datei ab.
const CI_YML = workflowPfad('ci.yml');
const PRUEFUNG_YML = workflowPfad('pruefung.yml');
const BOARD_SECRET = 'secrets.KANBAN_KIT_TOKEN';

/** Die Jobs unter `jobs:`, je mit Name und ihren Zeilen samt Zeilennummer der Datei. */
function jobs(yaml) {
  const zeilen = yaml.split('\n');
  const start = zeilen.findIndex((z) => /^jobs:\s*$/.test(z));
  assert.ok(start >= 0, 'kein Abschnitt jobs: gefunden');
  const out = [];
  for (let i = start + 1; i < zeilen.length; i++) {
    if (/^\S/.test(zeilen[i])) break;
    const kopf = /^ {2}([A-Za-z0-9_-]+):\s*$/.exec(zeilen[i]);
    if (kopf) out.push({ name: kopf[1], zeilen: [] });
    else if (out.length > 0) out.at(-1).zeilen.push({ nr: i + 1, text: zeilen[i] });
  }
  return out;
}

/** `uses:`-Fundstellen eines Jobs mit den Zeilennummern der ganzen Datei. */
function jobBezuege(job) {
  return job.zeilen.flatMap(({ nr, text }) => aktionsBezuege(text).map((b) => ({ ...b, zeile: nr })));
}

function secretJobs(yaml) {
  return jobs(yaml).filter((job) => job.zeilen.some(({ text }) => text.includes(BOARD_SECRET)));
}

const ci = readFileSync(CI_YML, 'utf-8');
const pruefung = readFileSync(PRUEFUNG_YML, 'utf-8');

test('jobs grenzt die Jobs ab und ordnet Zeilennummern der Datei zu', () => {
  const yaml = [
    'on: push',
    'jobs:',
    '  a:',
    '    steps:',
    '      - uses: actions/checkout@v4',
    '  b:',
    '    env:',
    `      T: \${{ ${BOARD_SECRET} }}`,
    '    steps:',
    '      - uses: actions/setup-node@v4',
  ].join('\n');
  assert.deepEqual(jobs(yaml).map((j) => j.name), ['a', 'b']);
  assert.deepEqual(secretJobs(yaml).map((j) => j.name), ['b']);
  assert.deepEqual(
    secretJobs(yaml).flatMap(jobBezuege).map((b) => `${b.zeile}: ${b.repo}@${b.ref}`),
    ['10: actions/setup-node@v4'],
  );
});

for (const [datei, yaml, erwartet] of [
  ['ci.yml', ci, ['backend', 'mutation']],
  ['pruefung.yml', pruefung, ['board']],
]) {
  test(`${datei}: die Jobs mit dem Board-Token binden Actions vor dem Board-Skript ein`, () => {
    const mitSecret = secretJobs(yaml);
    assert.deepEqual(mitSecret.map((j) => j.name), erwartet);
    for (const job of mitSecret) {
      const secretZeile = job.zeilen.find(({ text }) => text.includes(BOARD_SECRET)).nr;
      assert.ok(job.zeilen.some(({ text }) => text.includes('run: node scripts/ci-board.mjs')));
      const repos = new Set(jobBezuege(job).filter((b) => b.zeile < secretZeile).map((b) => b.repo));
      for (const repo of ['actions/checkout', 'actions/setup-node', 'actions/download-artifact']) {
        assert.ok(repos.has(repo), `${datei}/${job.name}: ${repo} fehlt vor dem Secret — die Pruefung liefe leer`);
      }
    }
  });

  test(`Angriff: verschobene Tags aendern in ${datei} den Code vor dem Board-Token nicht`, () => {
    const offen = secretJobs(yaml).flatMap((job) =>
      verschiebbar(jobBezuege(job)).map((b) => `${job.name}, Zeile ${b.zeile}: ${b.repo}@${b.ref}`),
    );
    assert.deepEqual(
      offen,
      [],
      `diese Fundstellen laden nach einem verschobenen Tag fremden Code in einen Job mit TBX_TOKEN:\n${offen.join('\n')}`,
    );
  });

  test(`jede Action in den Jobs mit Board-Token in ${datei} traegt vollen Commit-SHA und Versionskommentar`, () => {
    assert.deepEqual(befundeAus(secretJobs(yaml).flatMap(jobBezuege)), []);
  });
}

// Maven-Bestand in pruefung.yml (Issue #2505): Die drei Maven-Jobs lesen kein Secret, aber
// `actions/cache/restore` laeuft in ihnen vor dem Pruefschritt und fuellt den Bestand, aus dem Maven baut.
// Verschoebe jemand ihren Tag, liefe fremder Code bei unveraendertem Projektstand und koennte die
// Ergebnisse faelschen. Die Trennung des Board-Tokens hilft dagegen nicht.
const CACHE_ACTION = 'actions/cache/restore';

/** Die Fundstellen des Cache-Schritts je Job, die vor dem Pruefschritt laufen. */
function cacheBezuege(yaml) {
  return jobs(yaml).flatMap((job) => {
    const pruefzeile = job.zeilen.find(({ text }) => text.includes(`run: exec node scripts/ci-pruefung.mjs ${job.name}`))?.nr;
    return jobBezuege(job)
      .filter((b) => b.repo === CACHE_ACTION && b.zeile < pruefzeile)
      .map((b) => ({ ...b, job: job.name }));
  });
}

test('pruefung.yml: genau die drei Maven-Jobs laden den Bestand vor ihrer Pruefung (sonst liefe die Pruefung leer)', () => {
  assert.deepEqual(cacheBezuege(pruefung).map((b) => b.job), ['paket', 'backend', 'mutation-backend']);
  const alle = aktionsBezuege(pruefung).filter((b) => b.repo.startsWith('actions/cache'));
  assert.equal(alle.length, 3, 'eine Cache-Action ausserhalb der drei Maven-Jobs bliebe ungeprueft');
});

test('Angriff: ein verschobener Tag von actions/cache aendert den Code vor den Pruefungen nicht', () => {
  const offen = verschiebbar(cacheBezuege(pruefung)).map((b) => `${b.job}, Zeile ${b.zeile}: ${b.repo}@${b.ref}`);
  assert.deepEqual(
    offen,
    [],
    `diese Fundstellen laden nach einem verschobenen Tag fremden Code vor den Pruefungen:\n${offen.join('\n')}`,
  );
});

test('actions/cache/restore traegt in pruefung.yml vollen Commit-SHA und Versionskommentar', () => {
  assert.deepEqual(befundeAus(cacheBezuege(pruefung)), []);
});

// Alle Workflow-Dateien (Issue #2525): Jede eingebundene Action in `.github/workflows` ist an einen vollen
// Commit gebunden, nicht nur in den Jobs mit Rechten oder Secrets. Wer einen Tag verschieben kann, liesse
// sonst bei unveraendertem Projektstand fremden Code im Build-Dienst laufen und koennte Pruefergebnisse
// faelschen. Die Pruefung liest den Ordner, nicht eine feste Liste: Eine kuenftige Workflow-Datei faellt
// damit ohne weiteren Test unter dieselbe Regel.
const WORKFLOW_ORDNER = fileURLToPath(new URL('../.github/workflows/', import.meta.url));

/** Alle Workflow-Dateien eines Ordners mit Namen und Inhalt, alphabetisch. */
function workflowDateien(ordner) {
  return readdirSync(ordner)
    .filter((name) => /\.ya?ml$/.test(name))
    .sort()
    .map((name) => ({ name, yaml: readFileSync(join(ordner, name), 'utf-8') }));
}

/** Bewegliche Fundstellen und Formbefunde aller Workflow-Dateien eines Ordners, je mit Dateiname. */
function ordnerBefunde(ordner) {
  return workflowDateien(ordner).flatMap(({ name, yaml }) => {
    const bezuege = aktionsBezuege(yaml);
    const beweglich = verschiebbar(bezuege).map((b) => `${name}, Zeile ${b.zeile}: ${b.repo}@${b.ref} ist verschiebbar`);
    return [...beweglich, ...befundeAus(bezuege).map((f) => `${name}, ${f}`)];
  });
}

test('alle Workflow-Dateien: Dateien und uses-Zeilen gefunden (sonst liefe die Pruefung leer)', () => {
  const dateien = workflowDateien(WORKFLOW_ORDNER);
  const namen = dateien.map((d) => d.name);
  for (const name of ['bezug.yml', 'ci.yml', 'pruefung.yml', 'release-images.yml', 'sonarqube.yml']) {
    assert.ok(namen.includes(name), `${name} fehlt in .github/workflows`);
  }
  const anzahl = dateien.reduce((summe, d) => summe + aktionsBezuege(d.yaml).length, 0);
  assert.ok(anzahl >= 70, `nur ${anzahl} uses-Zeilen in ${dateien.length} Workflow-Dateien gefunden`);
});

test('Angriff: verschobene Tags aendern in keiner Workflow-Datei den geladenen Code', () => {
  const offen = ordnerBefunde(WORKFLOW_ORDNER);
  assert.deepEqual(offen, [], `diese Fundstellen sind nicht an einen vollen Commit mit Versionskommentar gebunden:\n${offen.join('\n')}`);
});

test('eine bewegliche Einbindung in einer beliebigen weiteren Workflow-Datei wird gemeldet', () => {
  const ordner = mkdtempSync(join(tmpdir(), 'workflows-'));
  try {
    writeFileSync(
      join(ordner, 'gebunden.yml'),
      'jobs:\n  a:\n    steps:\n      - uses: actions/checkout@11d5960a326750d5838078e36cf38b85af677262 # v4.4.0\n',
    );
    writeFileSync(join(ordner, 'neu.yaml'), 'jobs:\n  a:\n    steps:\n      - uses: actions/setup-node@v4\n');
    writeFileSync(join(ordner, 'notiz.md'), '- uses: actions/checkout@v4\n');
    assert.deepEqual(ordnerBefunde(ordner), [
      'neu.yaml, Zeile 4: actions/setup-node@v4 ist verschiebbar',
      'neu.yaml, Zeile 4: actions/setup-node@v4 ist kein voller Commit-SHA',
    ]);
  } finally {
    rmSync(ordner, { recursive: true, force: true });
  }
});
