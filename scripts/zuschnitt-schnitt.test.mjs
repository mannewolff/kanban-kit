/**
 * Tests zu `scripts/zuschnitt/schnitt.mjs` (Issue #2530, Plan #2527): Teile entfernen, Marker
 * auflösen, Ersatzdateien legen, Regeln anwenden — je Test an einem kleinen Beispielbaum.
 */
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import {
  chmodSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, symlinkSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';

import { Ablehnung } from './zuschnitt/kopie.mjs';
import { schneiden } from './zuschnitt/schnitt.mjs';

const ERSATZ = 'scripts/zuschnitt/ersatz';

let basis;
before(() => { basis = mkdtempSync(join(tmpdir(), 'zuschnitt-schnitt-')); });
after(() => rmSync(basis, { recursive: true, force: true }));

function baum(dateien) {
  const ordner = mkdtempSync(join(basis, 'baum-'));
  for (const [pfad, inhalt] of Object.entries(dateien)) {
    mkdirSync(dirname(join(ordner, pfad)), { recursive: true });
    writeFileSync(join(ordner, pfad), inhalt);
  }
  return ordner;
}

const teil = (kennung, angaben = {}) => ({ kennung, abwaehlbar: true, pfade: [], ...angaben });
const genau = (text) => text.replace(/[\\^$.*+?()[\]{}|]/g, String.raw`\$&`);
const lesen = (ordner, pfad) => readFileSync(join(ordner, pfad), 'utf-8');

/** Alle Dateien des Ordners mit Rechten und Inhalt. */
function abbild(ordner) {
  return readdirSync(ordner, { recursive: true }).sort()
    .filter((pfad) => lstatSync(join(ordner, pfad)).isFile())
    .map((pfad) => [pfad, lstatSync(join(ordner, pfad)).mode & 0o777, readFileSync(join(ordner, pfad)).toString('base64')]);
}

/** Schneidet einen Baum aus einer Datei und gibt ihren neuen Inhalt zurück. */
function geschnitten(pfad, inhalt, abgewaehlt, teile = [teil('a'), teil('b')]) {
  const ordner = baum({ [pfad]: inhalt });
  schneiden({ ordner, teile, abgewaehlt });
  return lesen(ordner, pfad);
}

/** Der Schnitt muss mit einer Ablehnung enden, deren Meldung alle Muster trifft. */
function scheitert({ dateien, teile = [teil('a')], abgewaehlt = ['a'] }, ...muster) {
  const ordner = baum(dateien);
  assert.throws(() => schneiden({ ordner, teile, abgewaehlt }), (fehler) => {
    assert.ok(fehler instanceof Ablehnung, fehler.stack);
    for (const m of muster) assert.match(fehler.message, m);
    return true;
  });
}

// --- Marker -----------------------------------------------------------------------------------

const FORMEN = [
  ['//', 'A.java', (text) => `// ${text}`],
  ['// in TypeScript', 'a.ts', (text) => `// ${text}`],
  ['#', 'a.yml', (text) => `# ${text}`],
  ['# in .env.example', '.env.example', (text) => `# ${text}`],
  ['# im Dockerfile', 'backup/Dockerfile', (text) => `# ${text}`],
  ['# in .properties', 'a.properties', (text) => `# ${text}`],
  ['/* … */', 'a.css', (text) => `/* ${text} */`],
  ['{/* … */} in JSX', 'a.tsx', (text) => `{/* ${text} */}`],
  ['<!-- … --> in Markdown', 'a.md', (text) => `<!-- ${text} -->`],
  ['<!-- … --> in HTML', 'a.html', (text) => `<!-- ${text} -->`],
  ['<!-- … --> in XML', 'a.xml', (text) => `<!-- ${text} -->`],
];

for (const [name, pfad, k] of FORMEN) {
  const ohneStatt = ['vorher', `  ${k('zuschnitt:anfang a')}`, '  drin', `  ${k('zuschnitt:ende')}`, 'nachher', ''].join('\n');
  const mitStatt = [
    'vorher', `  ${k('zuschnitt:anfang a')}`, '  drin', `  ${k('zuschnitt:statt')}`,
    `  ${k('neu')}`, '', `    ${k('  tiefer')}`, `  ${k('zuschnitt:ende')}`, 'nachher', '',
  ].join('\n');

  test(`Marker ${name}: abgewählt fällt der Block weg`, () => {
    assert.equal(geschnitten(pfad, ohneStatt, ['a']), 'vorher\nnachher\n');
  });
  test(`Marker ${name}: behalten bleibt der Block`, () => {
    assert.equal(geschnitten(pfad, ohneStatt, []), 'vorher\n  drin\nnachher\n');
  });
  test(`Marker ${name}: abgewählt werden die Zeilen nach statt aktiv, mit ihrer Einrückung`, () => {
    assert.equal(geschnitten(pfad, mitStatt, ['a']), 'vorher\n  neu\n\n      tiefer\nnachher\n');
  });
  test(`Marker ${name}: behalten fällt der statt-Teil weg`, () => {
    assert.equal(geschnitten(pfad, mitStatt, []), 'vorher\n  drin\nnachher\n');
  });
}

test('Aktiviert wird genau eine Kommentarebene', () => {
  const inhalt = '// zuschnitt:anfang a\n// zuschnitt:statt\n//eng\n//\n// // Kommentar\n/* block */\n// zuschnitt:ende\n';
  assert.equal(geschnitten('a.ts', inhalt, ['a']), 'eng\n\n// Kommentar\nblock\n');
});

test('Blöcke verschiedener Teile lassen sich schachteln', () => {
  const inhalt = [
    '# zuschnitt:anfang a', 'a1', '# zuschnitt:anfang b', 'b', '# zuschnitt:statt', '# statt-b', '# zuschnitt:ende', 'a2',
    '# zuschnitt:ende', 'rest', '',
  ].join('\n');
  assert.equal(geschnitten('a.yml', inhalt, []), 'a1\nb\na2\nrest\n');
  assert.equal(geschnitten('a.yml', inhalt, ['b']), 'a1\nstatt-b\na2\nrest\n');
  assert.equal(geschnitten('a.yml', inhalt, ['a']), 'rest\n');
  assert.equal(geschnitten('a.yml', inhalt, ['a', 'b']), 'rest\n');
});

test('Ein Block im statt-Teil trägt je Ebene ein Kommentarzeichen', () => {
  const inhalt = [
    '# zuschnitt:anfang a', 'a', '# zuschnitt:statt', '# zuschnitt:anfang b', '# mit-b', '# zuschnitt:statt', '# # ohne-b',
    '# zuschnitt:ende', '# zuschnitt:ende', '',
  ].join('\n');
  assert.equal(geschnitten('a.yml', inhalt, []), 'a\n');
  assert.equal(geschnitten('a.yml', inhalt, ['a']), 'mit-b\n');
  assert.equal(geschnitten('a.yml', inhalt, ['a', 'b']), 'ohne-b\n');
});

test('Zeilenenden, Umlaute und Ausführbarkeit bleiben in einer markierten Datei erhalten', () => {
  const ordner = baum({ 'start.sh': '﻿grün à\r\n# zuschnitt:anfang a\r\nweg\r\n# zuschnitt:statt\r\n# für\r\n# zuschnitt:ende\r\nohne Ende' });
  chmodSync(join(ordner, 'start.sh'), 0o755);
  schneiden({ ordner, teile: [teil('a')], abgewaehlt: ['a'] });
  assert.equal(lesen(ordner, 'start.sh'), '﻿grün à\r\nfür\r\nohne Ende');
  assert.equal(lstatSync(join(ordner, 'start.sh')).mode & 0o777, 0o755);
});

test('Ein nicht abwählbarer Teil fällt auch ohne Wahl weg', () => {
  const teile = [teil('a', { abwaehlbar: false, pfade: ['weg.txt'] })];
  const ordner = baum({ 'weg.txt': 'x', 'a.yml': '# zuschnitt:anfang a\nweg\n# zuschnitt:ende\nrest\n' });
  schneiden({ ordner, teile, abgewaehlt: [] });
  assert.deepEqual(readdirSync(ordner), ['a.yml']);
  assert.equal(lesen(ordner, 'a.yml'), 'rest\n');
});

const markerFehler = [
  ['Marker ohne Ende', 'a.yml', 'x\n# zuschnitt:anfang a\ny\n', /a\.yml:2: .*ohne Ende/],
  ['Ende ohne Anfang', 'a.yml', 'x\n\n# zuschnitt:ende\n', /a\.yml:3: .*ohne Anfang/],
  ['statt ohne Anfang', 'a.yml', '# zuschnitt:statt\n', /a\.yml:1: .*ohne Anfang/],
  ['zweites statt', 'a.yml', '# zuschnitt:anfang a\n# zuschnitt:statt\n# zuschnitt:statt\n# zuschnitt:ende\n', /a\.yml:3: .*zweites/],
  ['unbekannter Teil', 'a.yml', 'x\n# zuschnitt:anfang gitlap\n# zuschnitt:ende\n', /a\.yml:2: .*unbekannter Teil.*gitlap/i],
  ['derselbe Teil in sich geschachtelt', 'a.yml', '# zuschnitt:anfang a\n# zuschnitt:anfang a\n# zuschnitt:ende\n# zuschnitt:ende\n', /a\.yml:2: .*schon offen/],
  ['statt in *.test.*', 'src/a.test.tsx', '// zuschnitt:anfang a\n// zuschnitt:statt\n// zuschnitt:ende\n', /src\/a\.test\.tsx:2: .*Testdatei/],
  ['statt in *Test.java', 'ATest.java', '// zuschnitt:anfang a\n// zuschnitt:statt\n// zuschnitt:ende\n', /ATest\.java:2: .*Testdatei/],
  ['statt in *IT.java', 'AIT.java', '// zuschnitt:anfang a\n// zuschnitt:statt\n// zuschnitt:ende\n', /AIT\.java:2: .*Testdatei/],
  ['Zeile nach statt ohne Kommentarzeichen', 'a.yml', '# zuschnitt:anfang a\n# zuschnitt:statt\naktiv\n# zuschnitt:ende\n', /a\.yml:3: .*nicht auskommentiert/],
  ['Zeile nach statt mit zwei Kommentaren', 'a.css', '/* zuschnitt:anfang a */\n/* zuschnitt:statt */\n/* a */ b /* c */\n/* zuschnitt:ende */\n', /a\.css:3: .*nicht auskommentiert/],
  ['Marker hinter Code', 'a.ts', 'los(); // zuschnitt:anfang a\n', /a\.ts:1: .*nicht lesbar/],
  ['Marker mit Tippfehler', 'a.ts', '// zuschnitt:anfag a\n', /a\.ts:1: .*nicht lesbar/],
  ['Marker in der Kommentarform einer anderen Dateiart', 'a.md', '# zuschnitt:anfang a\n', /a\.md:1: .*nicht lesbar/],
  ['Marker in einer Dateiart ohne bekannte Kommentarform', 'a.sql', '-- zuschnitt:anfang a\n', /a\.sql:1: .*nicht lesbar/],
  ['Marker in einer Datei, die kein UTF-8 ist', 'a.yml', Buffer.from('# zuschnitt:anfang a\n\xFC\n', 'latin1'), /a\.yml: .*UTF-8/],
];
for (const [name, pfad, inhalt, muster] of markerFehler) {
  for (const abgewaehlt of [['a'], []]) {
    test(`Fehler: ${name}, Teil ${abgewaehlt.length ? 'abgewählt' : 'behalten'}`, () => {
      scheitert({ dateien: { [pfad]: inhalt }, abgewaehlt }, /^Marker auflösen: /, muster);
    });
  }
}

// --- Pfade ------------------------------------------------------------------------------------

test('Dateien, Ordner und Muster fallen weg, leere Ordner mit ihnen', () => {
  const ordner = baum({
    'a.txt': '', 'b.txt': '', 'docs/entwurf-1.html': '', 'docs/entwurf-2.html': '', 'docs/bleibt.html': '',
    'docs/tief/entwurf-3.html': '', 'weg/x/y.txt': '', 'weg/.versteckt': '', 'wegweiser/z.txt': '', 'nur/eins.md': '',
  });
  schneiden({ ordner, teile: [teil('a', { pfade: ['a.txt', 'docs/entwurf-*.html', 'weg/', 'nur/*.md'] })], abgewaehlt: ['a'] });
  assert.deepEqual(abbild(ordner).map(([pfad]) => pfad), ['b.txt', 'docs/bleibt.html', 'docs/tief/entwurf-3.html', 'wegweiser/z.txt']);
  assert.equal(existsSync(join(ordner, 'weg')), false);
  assert.equal(existsSync(join(ordner, 'nur')), false);
});

test('Ein Pfad mit Ausnahmen lässt genau diese stehen', () => {
  const ordner = baum({ 's/a.mjs': '', 's/bleibt.mjs': '', 's/daten/weg/x': '', 's/daten/bleibt/y': '' });
  schneiden({ ordner, teile: [teil('a', { pfade: [{ pfad: 's/', ausser: ['s/bleibt.mjs', 's/daten/bleibt/'] }] })], abgewaehlt: ['a'] });
  assert.deepEqual(abbild(ordner).map(([pfad]) => pfad), ['s/bleibt.mjs', 's/daten/bleibt/y']);
});

test('Ein Verweis fällt selbst weg, nicht sein Ziel', () => {
  const ordner = baum({ 'ziel/datei': 'x' });
  symlinkSync('ziel', join(ordner, 'verweis'));
  schneiden({ ordner, teile: [teil('a', { pfade: ['verweis'] })], abgewaehlt: ['a'] });
  assert.deepEqual(readdirSync(ordner), ['ziel']);
  assert.equal(lesen(ordner, 'ziel/datei'), 'x');
});

test('Zwei Teile dürfen dieselbe Datei nennen', () => {
  const ordner = baum({ 'x/1': '', 'rest': '' });
  schneiden({ ordner, teile: [teil('a', { pfade: ['x/'] }), teil('b', { pfade: ['x/1'] })], abgewaehlt: ['a', 'b'] });
  assert.deepEqual(readdirSync(ordner), ['rest']);
});

test('Marker in einer Datei, die wegfällt, werden nicht geprüft', () => {
  const ordner = baum({ 'weg.yml': '# zuschnitt:ende\n', 'rest': '' });
  schneiden({ ordner, teile: [teil('a', { pfade: ['weg.yml'] })], abgewaehlt: ['a'] });
  assert.deepEqual(readdirSync(ordner), ['rest']);
});

test('Ein behaltener Teil verliert weder Dateien noch Einträge und bekommt keinen Ersatz', () => {
  const ordner = baum({ 'a.txt': 'GitLab\n' });
  const regeln = [{ art: 'zeilen', datei: 'a.txt', muster: /GitLab/ }];
  schneiden({ ordner, teile: [teil('a', { pfade: ['a.txt'], ersatz: [{ von: 'fehlt', nach: 'b' }], regeln })], abgewaehlt: [] });
  assert.equal(lesen(ordner, 'a.txt'), 'GitLab\n');
});

test('Fehler: Pfad, Muster, Ordner oder Ausnahme ohne Treffer', () => {
  const dateien = { 'docs/a.md': '', 'Gross.md': '' };
  for (const pfad of ['fehlt.md', 'docs/*.html', 'fehlt/', 'docs', 'gross.md', '*.txt']) {
    scheitert({ dateien, teile: [teil('a', { pfade: [pfad] })] }, /^Pfade löschen: /, /ohne Treffer/, /Teil „a“/, new RegExp(genau(pfad)));
  }
  scheitert({ dateien, teile: [teil('a', { pfade: [{ pfad: 'docs/', ausser: ['docs/b.md'] }] })] }, /docs\/b\.md: .*ohne Treffer/);
});

test('Fehler: unbekannter Teil in der Abwahl, und nichts wird verändert', () => {
  const ordner = baum({ 'a.txt': 'x' });
  const teile = [teil('a', { pfade: ['a.txt'] })];
  assert.throws(() => schneiden({ ordner, teile, abgewaehlt: ['a', 'gitlap'] }), /unbekannter Teil.*gitlap/i);
  assert.equal(lesen(ordner, 'a.txt'), 'x');
});

// --- Ersatzdateien ----------------------------------------------------------------------------

test('Ersatzdateien liegen an ihrem Zielpfad, auch unter anderem Namen, und überleben das Werkzeug', () => {
  const ordner = baum({
    'db/V75__alt.sql': 'alt', 'db/V76__x.sql': 'alt',
    [`${ERSATZ}/V75__neu.sql`]: 'neu 75', [`${ERSATZ}/V76.sql`]: 'neu 76', [`${ERSATZ}/start.sh`]: '#!/bin/sh\n',
  });
  chmodSync(join(ordner, ERSATZ, 'start.sh'), 0o755);
  const teile = [
    teil('a', {
      pfade: ['db/V75__alt.sql'],
      ersatz: [
        { von: 'V75__neu.sql', nach: 'db/V75__neu.sql' }, { von: 'V76.sql', nach: 'db/V76__x.sql' },
        { von: 'start.sh', nach: 'neuer/ordner/start.sh' },
      ],
    }),
    teil('werkzeug', { abwaehlbar: false, pfade: ['scripts/zuschnitt/'] }),
  ];
  schneiden({ ordner, teile, abgewaehlt: ['a'] });
  assert.deepEqual(abbild(ordner).map(([pfad]) => pfad), ['db/V75__neu.sql', 'db/V76__x.sql', 'neuer/ordner/start.sh']);
  assert.equal(lesen(ordner, 'db/V75__neu.sql'), 'neu 75');
  assert.equal(lesen(ordner, 'db/V76__x.sql'), 'neu 76');
  assert.equal(lstatSync(join(ordner, 'neuer/ordner/start.sh')).mode & 0o111, 0o111);
});

test('Fehler: Ersatzdatei fehlt, und nichts wird verändert', () => {
  const ordner = baum({ 'a.txt': 'x' });
  const teile = [teil('a', { pfade: ['a.txt'], ersatz: [{ von: 'V75.sql', nach: 'db/V75.sql' }] })];
  assert.throws(() => schneiden({ ordner, teile, abgewaehlt: ['a'] }), /^Error: Ersatzdateien legen: scripts\/zuschnitt\/ersatz\/V75\.sql: .*fehlt/);
  assert.equal(lesen(ordner, 'a.txt'), 'x');
});

// --- Regeln -----------------------------------------------------------------------------------

/** Wendet Regeln auf eine Datei an und gibt ihren neuen Inhalt zurück. */
const geregelt = (datei, inhalt, ...regeln) => geschnitten(datei, inhalt, ['a'], [teil('a', { regeln: regeln.map((r) => ({ datei, ...r })) })]);

const PAKET = '{\n  "name": "x",\n  "scripts": {\n    "test": "t",\n    "lint": "eslint src stryker",\n    "test:mutation": "stryker run"\n  }\n}\n';

test('JSON: Schlüssel entfernen und ersetzen', () => {
  assert.equal(
    geregelt('package.json', PAKET,
      { art: 'json', stelle: ['scripts', 'test:mutation'] },
      { art: 'json', stelle: ['scripts', 'lint'], durch: 'eslint src' }),
    '{\n  "name": "x",\n  "scripts": {\n    "test": "t",\n    "lint": "eslint src"\n  }\n}\n',
  );
  assert.equal(geregelt('a.json', '{"a": 1, "b": 2}', { art: 'json', stelle: ['a'] }), '{"b": 2}');
  assert.equal(geregelt('a.json', '{\n  "a": 1\n}\n', { art: 'json', stelle: ['a'] }), '{}\n');
});

test('JSON: Listeneintrag entfernen und ersetzen', () => {
  const inhalt = '{\n  "include": ["src", "vite.config.ts", "mutation.ts"],\n\n  "zahl": 1.0\n}\n';
  assert.equal(
    geregelt('tsconfig.json', inhalt, { art: 'json', stelle: ['include'], eintrag: 'mutation.ts' }),
    '{\n  "include": ["src", "vite.config.ts"],\n\n  "zahl": 1.0\n}\n',
  );
  assert.equal(
    geregelt('tsconfig.json', inhalt, { art: 'json', stelle: ['include'], eintrag: /\.ts$/, durch: 'x' }),
    '{\n  "include": ["src", "x", "x"],\n\n  "zahl": 1.0\n}\n',
  );
});

test('JSON: Listeneinträge nach Feldwert entfernen und ersetzen', () => {
  const inhalt = '{\n  "ops" : [ {\n    "pfad" : "/x/1"\n  }, {\n    "pfad" : "/x/2"\n  }, {\n    "pfad" : "/y",\n    "text" : "\\u00e4 ] } \\" ,"\n  } ]\n}\n';
  assert.equal(
    geregelt('a.json', inhalt, { art: 'json', stelle: ['ops'], feld: 'pfad', eintrag: /^\/x\// }),
    '{\n  "ops" : [ {\n    "pfad" : "/y",\n    "text" : "\\u00e4 ] } \\" ,"\n  } ]\n}\n',
  );
  assert.equal(
    geregelt('a.json', inhalt, { art: 'json', stelle: ['ops'], feld: 'pfad', eintrag: '/y' }),
    '{\n  "ops" : [ {\n    "pfad" : "/x/1"\n  }, {\n    "pfad" : "/x/2"\n  } ]\n}\n',
  );
  assert.equal(
    geregelt('a.json', '[{"n":1},{"n":"z"},3]', { art: 'json', stelle: [], feld: 'n', eintrag: 'z', durch: null }),
    '[{"n":1},null,3]',
  );
});

test('JSON-Dateien behalten Einrückung und Zeilenende', () => {
  const inhalt = '{\r\n\t"a": {\r\n\t\t"weg": true,\r\n\t\t"alt": 1\r\n\t}\r\n}';
  assert.equal(
    geregelt('a.json', inhalt, { art: 'json', stelle: ['a', 'weg'] }, { art: 'json', stelle: ['a', 'alt'], durch: { neu: [1] } }),
    '{\r\n\t"a": {\r\n\t\t"alt": {\r\n\t\t\t"neu": [\r\n\t\t\t\t1\r\n\t\t\t]\r\n\t\t}\r\n\t}\r\n}',
  );
});

test('Zeilen nach Muster fallen weg, auch in einer Tabelle', () => {
  const inhalt = '| Name | Zweck |\r\n|---|---|\r\n| `SECRET` | GitLab |\r\n| `PORT` | Netz |\r\n';
  assert.equal(
    geregelt('docs/betrieb.md', inhalt, { art: 'zeilen', muster: /^\| `SECRET` .*\|$/g }),
    '| Name | Zweck |\r\n|---|---|\r\n| `PORT` | Netz |\r\n',
  );
});

const VERLAUF = [
  '# Changelog', '', 'Einleitung', '',
  '## [3.0] – x', '', '- GitLab eins', '- bleibt', '',
  '## [2.0] – x', '', '### Neu', '', '- GitLab zwei', '', '### Behoben', '', '- bleibt auch', '',
  '## [1.0] – x', '', '### Neu', '', '- GitLab drei', '',
].join('\n');

test('Änderungsverlauf: Zeilen und Abschnitte ohne verbleibende Zeile fallen weg', () => {
  assert.equal(geregelt('CHANGELOG.md', VERLAUF, { art: 'verlauf', muster: /gitlab/i }), [
    '# Changelog', '', 'Einleitung', '', '## [3.0] – x', '', '- bleibt', '',
    '## [2.0] – x', '', '### Behoben', '', '- bleibt auch', '',
  ].join('\n'));
});

test('Änderungsverlauf: ohne Treffer bleibt die Datei, wie sie ist', () => {
  assert.equal(geregelt('CHANGELOG.md', VERLAUF, { art: 'verlauf', muster: /nirgends/ }), VERLAUF);
});

test('Fehler: Regel ohne Treffer', () => {
  const dateien = { 'a.json': '{"liste": ["x"], "wert": 1}', 'a.md': 'x\n' };
  const ohneTreffer = [
    { art: 'json', datei: 'a.json', stelle: ['fehlt'] },
    { art: 'json', datei: 'a.json', stelle: ['fehlt', 'tiefer'] },
    { art: 'json', datei: 'a.json', stelle: ['wert', 'tiefer'], durch: 1 },
    { art: 'json', datei: 'a.json', stelle: ['liste'], eintrag: 'y' },
    { art: 'json', datei: 'a.json', stelle: ['liste'], feld: 'name', eintrag: 'x' },
    { art: 'json', datei: 'a.json', stelle: ['wert'], eintrag: 'x' },
    { art: 'zeilen', datei: 'a.md', muster: /y/ },
  ];
  for (const regel of ohneTreffer) {
    scheitert({ dateien, teile: [teil('a', { regeln: [regel] })] }, /^Regeln anwenden: /, new RegExp(`${genau(regel.datei)}: .*ohne Treffer`), /Teil „a“/);
  }
});

test('Fehler: Regel auf eine fehlende Datei, unlesbares JSON oder mit unbekannter Art', () => {
  const mit = (regel) => ({ dateien: { 'a.json': '{\n  "a": 1,\n}\n' }, teile: [teil('a', { regeln: [regel] })] });
  scheitert(mit({ art: 'zeilen', datei: 'fehlt.md', muster: /x/ }), /fehlt\.md: .*gibt es nicht/);
  scheitert(mit({ art: 'verlauf', datei: 'CHANGELOG.md', muster: /x/ }), /CHANGELOG\.md: .*gibt es nicht/);
  scheitert(mit({ art: 'json', datei: 'a.json', stelle: ['a'] }), /a\.json: .*kein gültiges JSON/);
  scheitert(mit({ art: 'zeile', datei: 'a.json', muster: /x/ }), /a\.json: .*unbekannte Art „zeile“/);
});

// --- Ganzer Baum ------------------------------------------------------------------------------

const GANZER_BAUM = {
  'weg/x.txt': 'x',
  'code.ts': '// zuschnitt:anfang a\nweg();\n// zuschnitt:statt\n// neu();\n// zuschnitt:ende\n',
  'p.json': PAKET,
  'CHANGELOG.md': VERLAUF,
  'bild.bin': Buffer.concat([Buffer.from([0, 13, 10, 255, 10]), Buffer.from('zuschnitt:anfang nirgends')]),
  'latin.txt': Buffer.from('gr\xFCn\r\nohne Ende', 'latin1'),
  'leer.txt': '',
  'text.md': '# Zuschnitt: nur ein Wort  \r\n\n\n',
  [`${ERSATZ}/neu.txt`]: 'neu',
};
const GANZE_TEILE = [
  teil('a', {
    pfade: ['weg/'],
    ersatz: [{ von: 'neu.txt', nach: 'weg/neu.txt' }],
    regeln: [
      { art: 'json', datei: 'p.json', stelle: ['scripts', 'test:mutation'] },
      { art: 'verlauf', datei: 'CHANGELOG.md', muster: /gitlab/i },
    ],
  }),
  teil('werkzeug', { abwaehlbar: false, pfade: ['scripts/zuschnitt/'] }),
];

test('Zwei Läufe auf demselben Baum ergeben Datei für Datei dasselbe', () => {
  const [eins, zwei] = [baum(GANZER_BAUM), baum(GANZER_BAUM)];
  for (const ordner of [eins, zwei]) schneiden({ ordner, teile: GANZE_TEILE, abgewaehlt: ['a'] });
  assert.deepEqual(abbild(eins), abbild(zwei));
  assert.equal(lesen(eins, 'weg/neu.txt'), 'neu');
  assert.equal(lesen(eins, 'code.ts'), 'neu();\n');
});

test('Dateien, die keine Regel trifft, bleiben Byte für Byte gleich, auch Binärdateien', () => {
  const ordner = baum(GANZER_BAUM);
  const unberuehrt = ['bild.bin', 'latin.txt', 'leer.txt', 'text.md'];
  const nur = (eintraege) => eintraege.filter(([pfad]) => unberuehrt.includes(pfad));
  const vorher = nur(abbild(ordner));
  schneiden({ ordner, teile: GANZE_TEILE, abgewaehlt: ['a'] });
  assert.equal(vorher.length, unberuehrt.length);
  assert.deepEqual(nur(abbild(ordner)), vorher);
});

test('Schnitt: ein Fehler des Dateisystems nennt Schritt und Stelle', () => {
  scheitert({
    dateien: { 'README.md': 'x\n', [`${ERSATZ}/neu.md`]: 'neu\n' },
    teile: [teil('a', { ersatz: [{ von: 'neu.md', nach: 'README.md/neu.md' }] })],
  }, /^Ersatzdateien legen: /, /README\.md/);
});
