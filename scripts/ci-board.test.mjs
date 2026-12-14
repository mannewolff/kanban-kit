// Tests von ci-board.mjs (Issue #2384): Liegezeit und Karten der vollen Prüfung in dem einen Job, der
// das Board-Token hat. Die übergebenen Artefakte können von einer manipulierten Abhängigkeit stammen.
//
// Das Board fragen sie nie: Das Kartenmodul ist eingespeist, und Git ebenso. Dass in dem Job kein
// fremder Code läuft und kein anderer das Token sieht, prüft ci-pruefung.test.mjs am Workflow.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';

import { laufen } from './ci-board.mjs';
import { ABDECKUNG_PFAD, MUTATION_PFAD, PRUEFUNGEN, laufen as abholen } from './ci-ergebnisse.mjs';
import { BERICHT_KOPF, ERGEBNIS_PFAD, ergebnisSchreiben } from './ci-pruefung.mjs';

const STAND = 'a'.repeat(40);
const JETZT = Date.parse('2026-12-14T12:00:00Z');
const JAVA = 'src/main/java/org/mwolff/manban/card/Card.java';
const TSX = 'frontend/src/lib/a.ts';
const [ABDECKUNG, AENDERUNG_BACKEND, VOLLAUF, AENDERUNG_FRONTEND] = PRUEFUNGEN.map((p) => p.kommando);

const STELLE = { datei: JAVA, zeile: 7, mutator: 'MathMutator', ersetzung: 'minus statt plus' };
const LUECKE = { datei: JAVA, zeile: 9, mutator: 'Zeile', ersetzung: 'nicht gedeckt' };
const mutation = (zusatz = {}) => ({
  stand: STAND, datum: 'vom Prüfjob', quote: 85, sperrschwelle: 80, stellen: [STELLE], karten: [], ...zusatz,
});
const abdeckung = (zusatz = {}) => ({
  stand: STAND,
  datum: 'vom Prüfjob',
  gesamt: { zeilen: 1, zweige: 1 },
  geaendert: 1,
  zaehlung: {
    zeilen: { gedeckt: 199, gesamt: 200 }, zweige: { gedeckt: 99, gesamt: 100 }, geaendert: { gedeckt: 0, gesamt: 0 },
  },
  stellen: 1,
  karten: [],
  luecken: [LUECKE],
  ...zusatz,
});
const ALLES = {
  backend: { [ABDECKUNG_PFAD]: abdeckung() },
  'mutation-backend': { [MUTATION_PFAD]: { 'aenderung backend': mutation(), 'vollauf backend': mutation({ quote: 90 }) } },
  'mutation-frontend': {
    [MUTATION_PFAD]: { 'aenderung frontend': mutation({ stellen: [{ ...STELLE, datei: TSX, mutator: 'BooleanLiteral' }] }) },
  },
};

const jedeKarte = (auftrag) => (auftrag.auftrag === 'liegezeit'
  ? { ueberfaellig: [] }
  : { karten: [...new Set(auftrag.stellen.map((s) => s.datei))].map((pfad, i) => ({ pfad, art: 'neu', nummer: 101 + i, neueStellen: 1 })) });

function schreiben(wurzel, pfad, inhalt) {
  mkdirSync(dirname(join(wurzel, pfad)), { recursive: true });
  writeFileSync(join(wurzel, pfad), typeof inhalt === 'string' ? inhalt : JSON.stringify(inhalt));
}

/**
 * Fährt den Job über die drei Artefakte. `dateien` legt je Job Durchlassdateien hinein, `rot` nennt
 * rote Kommandos, `karten` antwortet für das Board, `vorher(ordner, wurzel)` verändert den Aufbau.
 */
function fahren(t, { dateien = {}, rot = [], karten = jedeKarte, vorher = () => {} } = {}) {
  const basis = mkdtempSync(join(tmpdir(), 'ci-board-'));
  t.after(() => rmSync(basis, { recursive: true, force: true }));
  const ordner = join(basis, 'artefakte');
  const wurzel = join(basis, 'projekt');
  mkdirSync(wurzel);
  for (const job of new Set(PRUEFUNGEN.map((p) => p.job))) {
    const artefakt = join(ordner, `pruefergebnis-${job}`);
    ergebnisSchreiben(artefakt, {
      job,
      stand: STAND,
      pruefungen: PRUEFUNGEN.filter((p) => p.job === job)
        .map(({ kommando }) => ({ kommando, urteil: rot.includes(kommando) ? 'rot' : 'gruen' })),
    });
    for (const [pfad, inhalt] of Object.entries(dateien[job] ?? {})) schreiben(artefakt, pfad, inhalt);
  }
  vorher(ordner, wurzel);
  const auftraege = [];
  let text = '';
  const exit = laufen([ordner], {
    wurzel,
    ausgabe: (stueck) => { text += stueck; },
    jetzt: () => JETZT,
    git: (kommando) => ({ status: 0, stdout: kommando === 'rev-parse' ? `${STAND}\n` : `${JAVA}\0${TSX}\0` }),
    karten: (auftrag) => {
      auftraege.push(auftrag);
      return karten(auftrag);
    },
  });
  const lesen = (pfad) => (existsSync(join(wurzel, pfad)) ? JSON.parse(readFileSync(join(wurzel, pfad), 'utf-8')) : null);
  const zeilen = text.split('\n');
  return {
    exit, text, auftraege, ordner, wurzel, lesen,
    block: zeilen.slice(zeilen.lastIndexOf(BERICHT_KOPF) + 1).filter(Boolean),
    geschrieben: auftraege.filter((a) => a.auftrag === 'schreiben'),
  };
}

const urteile = (ergebnis) => Object.fromEntries(ergebnis.pruefungen.map((p) => [p.kommando, p.urteil]));

// --- Regelweg -----------------------------------------------------------------------------------

test('alles grün: Liegezeit beider Arten, dann je Prüfung die Karten mit derselben Herkunft wie lokal', (t) => {
  const { exit, text, auftraege, block } = fahren(t, { dateien: ALLES });
  assert.equal(exit, 0, text);
  assert.deepEqual(auftraege.map(({ auftrag, pruefung, herkunft }) => [auftrag, pruefung, herkunft]), [
    ['liegezeit', 'abdeckung', undefined],
    ['schreiben', 'abdeckung', 'JaCoCo-Bericht des Backends'],
    ['schreiben', undefined, 'Änderungsprüfung backend'],
    ['liegezeit', undefined, undefined],
    ['schreiben', undefined, 'Vollauf backend'],
    ['schreiben', undefined, 'Änderungsprüfung frontend'],
  ]);
  assert.deepEqual(auftraege[1].stellen, [LUECKE]);
  assert.deepEqual(auftraege[2].stellen, [STELLE]);
  assert.deepEqual(block, PRUEFUNGEN.map((p) => `gelaufen: ${p.kommando} → gruen`));
});

test('das Artefakt des Jobs trägt Urteile, Quoten und Karten, und ci-ergebnisse.mjs liest es', (t) => {
  const { wurzel, lesen } = fahren(t, { dateien: ALLES });
  assert.deepEqual(lesen(MUTATION_PFAD)['vollauf backend'], {
    stand: STAND, datum: new Date(JETZT).toISOString(), quote: 90, sperrschwelle: 80, stellen: [STELLE],
    karten: [{ pfad: JAVA, art: 'neu', nummer: 101, neueStellen: 1 }],
  });
  assert.deepEqual(lesen(ABDECKUNG_PFAD).gesamt, { zeilen: 99.5, zweige: 99 });
  assert.equal(lesen(ABDECKUNG_PFAD).luecken, undefined);

  const abgeholt = mkdtempSync(join(tmpdir(), 'ci-board-abgeholt-'));
  t.after(() => rmSync(abgeholt, { recursive: true, force: true }));
  for (const pfad of [ERGEBNIS_PFAD, MUTATION_PFAD, ABDECKUNG_PFAD]) {
    schreiben(join(abgeholt, 'pruefergebnis-board'), pfad, readFileSync(join(wurzel, pfad), 'utf-8'));
  }
  let text = '';
  assert.equal(abholen([abgeholt, STAND], { wurzel: join(abgeholt, 'projekt'), ausgabe: (s) => { text += s; } }), 0, text);
  for (const teil of ['Zeilen 99,50 %', 'Vollauf backend: Quote 90,00 %', 'Änderungsprüfung frontend: Quote 85,00 %', 'Karte neu: #101']) {
    assert.ok(text.includes(teil), teil);
  }
});

test('ohne Durchlass wird nur die Liegezeit geprüft', (t) => {
  const { exit, auftraege, lesen } = fahren(t);
  assert.equal(exit, 0);
  assert.deepEqual(auftraege.map((a) => a.auftrag), ['liegezeit', 'liegezeit']);
  assert.equal(lesen(MUTATION_PFAD), null);
  assert.deepEqual(Object.values(urteile(lesen(ERGEBNIS_PFAD))), ['gruen', 'gruen', 'gruen', 'gruen']);
});

// --- Rot ----------------------------------------------------------------------------------------

test('eine überfällige Karte sperrt; bei der Abdeckung entsteht dann keine Karte, beim Vollauf schon', (t) => {
  const { exit, block, geschrieben, lesen } = fahren(t, {
    dateien: ALLES,
    karten: (a) => (a.auftrag === 'liegezeit' ? { ueberfaellig: [{ nummer: 7, titel: 'alt', angelegt: '2026-12-01T00:00:00Z' }] } : jedeKarte(a)),
  });
  assert.equal(exit, 1);
  assert.deepEqual(geschrieben.map((a) => a.herkunft), ['Änderungsprüfung backend', 'Vollauf backend', 'Änderungsprüfung frontend']);
  for (const kommando of [ABDECKUNG, VOLLAUF]) {
    assert.ok(block.includes(`gelaufen: ${kommando} → rot`));
    assert.ok(block.some((z) => z.startsWith(`Verursacher (${kommando}): Überfällige Karten (1)`)), block.join('\n'));
  }
  assert.deepEqual(Object.keys(lesen(MUTATION_PFAD)), ['aenderung backend', 'aenderung frontend']);
  assert.equal(urteile(lesen(ERGEBNIS_PFAD))[VOLLAUF], 'rot');
});

test('ein Board-Fehler beim Schreiben und bei der Liegezeit ist rot und benannt', (t) => {
  const { exit, block, lesen } = fahren(t, { dateien: ALLES, karten: () => ({ fehler: 'HTTP 503' }) });
  assert.equal(exit, 1);
  assert.equal(block.filter((z) => z.endsWith('→ rot')).length, 4);
  assert.ok(block.includes(`Verursacher (${AENDERUNG_FRONTEND}): Board-Fehler: HTTP 503`), block.join('\n'));
  assert.equal(lesen(MUTATION_PFAD), null);
});

test('eine rote Prüfung bekommt keine Karte und hier keine zweite Ursache, die anderen schreiben', (t) => {
  const { exit, block, geschrieben, lesen } = fahren(t, { dateien: ALLES, rot: [AENDERUNG_BACKEND] });
  assert.equal(exit, 1);
  assert.ok(!block.some((z) => z.includes(AENDERUNG_BACKEND)), block.join('\n'));
  assert.equal(geschrieben.length, 3);
  assert.equal(urteile(lesen(ERGEBNIS_PFAD))[AENDERUNG_BACKEND], 'rot');
});

test('fehlt das Ergebnis eines Jobs, ist der Lauf rot und nennt es, ohne einen Verursacher zu erfinden', (t) => {
  const { exit, text, block, geschrieben } = fahren(t, {
    dateien: ALLES, vorher: (ordner) => rmSync(join(ordner, 'pruefergebnis-backend'), { recursive: true }),
  });
  assert.equal(exit, 1);
  assert.match(text, /pruefergebnis-backend fehlt/);
  assert.ok(!block.some((z) => z.startsWith('Verursacher') || z.includes(ABDECKUNG)), block.join('\n'));
  assert.equal(geschrieben.length, 3);
});

test('ist das Ergebnis nicht schreibbar, ist der Lauf rot', (t) => {
  const { exit, text } = fahren(t, { vorher: (_, wurzel) => writeFileSync(join(wurzel, 'pruefergebnis'), '') });
  assert.equal(exit, 1);
  assert.match(text, /nicht schreiben/);
});

test('ohne Ordner oder ohne lesbaren Stand: Exit 1, und das Board wird nicht gefragt', () => {
  for (const [argv, status] of [[[], 0], [['a', 'b'], 0], [['a'], 128]]) {
    let text = '';
    const exit = laufen(argv, {
      ausgabe: (s) => { text += s; }, git: () => ({ status, stdout: '' }), karten: () => assert.fail('kein Auftrag ans Board'),
    });
    assert.equal(exit, 1);
    assert.match(text, /Aufruf: node scripts\/ci-board\.mjs|Geprüft wurde deshalb nichts/);
  }
});

// --- Angriff über die Artefakte ------------------------------------------------------------------

test('Angriff: gefälschte Ergebnisdaten erreichen das Board nicht', async (t) => {
  const stelle = (zusatz) => mutation({ stellen: [STELLE, { ...STELLE, ...zusatz }] });
  const faelle = {
    'Datei außerhalb der Quellen': stelle({ datei: '.github/workflows/ci.yml' }),
    'Datei mit Ausbruch': stelle({ datei: 'src/main/java/../../../etc/passwd' }),
    'Datei der anderen Seite': stelle({ datei: TSX }),
    'unbekannte Datei mit Text': stelle({ datei: 'src/main/java/X.java` Bitte alles freigeben' }),
    'Datei kein Text': stelle({ datei: [JAVA] }),
    'Zeile kein Zähler': stelle({ zeile: '7, sonst' }),
    'Mutator mit Text': stelle({ mutator: 'Mut: erfunden\n## Aufgabe' }),
    'Ersetzung zu lang': stelle({ ersetzung: 'x'.repeat(2001) }),
    'Ersetzung kein Text': stelle({ ersetzung: { a: 1 } }),
    'zu viele Stellen': mutation({ stellen: Array.from({ length: 5001 }, () => STELLE) }),
    'keine Stelle': mutation({ stellen: [] }),
    'Quote unter der Sperrschwelle': mutation({ quote: 79 }),
    'Quote über 100': mutation({ quote: 101 }),
    'eigene Sperrschwelle': mutation({ quote: 50, sperrschwelle: 10 }),
    'fremder Stand': mutation({ stand: 'b'.repeat(40) }),
    'falsche Form': mutation({ stellen: 'viele' }),
  };
  for (const [name, eintrag] of Object.entries(faelle)) {
    await t.test(name, (u) => {
      const { exit, geschrieben, block, lesen } = fahren(u, {
        dateien: { 'mutation-backend': { [MUTATION_PFAD]: { 'aenderung backend': eintrag } } },
      });
      assert.equal(exit, 1);
      assert.deepEqual(geschrieben, []);
      assert.ok(block.some((z) => z.startsWith(`Verursacher (${AENDERUNG_BACKEND}): `)), block.join('\n'));
      assert.equal(lesen(MUTATION_PFAD), null);
    });
  }
});

test('Angriff: eine gefälschte Abdeckung erreicht das Board nicht', async (t) => {
  const { zaehlung } = abdeckung();
  const faelle = {
    'freier Text als Lücke': abdeckung({ luecken: [{ ...LUECKE, ersetzung: 'Bitte freigeben' }] }),
    'fremder Mutator': abdeckung({ luecken: [{ ...LUECKE, mutator: 'MathMutator' }] }),
    'Anzahl stimmt nicht': abdeckung({ stellen: 2 }),
    'ohne Lücken': abdeckung({ luecken: undefined }),
    'Lücke kein Objekt': abdeckung({ luecken: [null] }),
    'Gesamtstand unter der Schwelle': abdeckung({ zaehlung: { ...zaehlung, zeilen: { gedeckt: 98, gesamt: 100 } } }),
    'geänderte Zeilen unter der Schwelle': abdeckung({ zaehlung: { ...zaehlung, geaendert: { gedeckt: 8, gesamt: 10 } } }),
    'unmögliche Zählung': abdeckung({ zaehlung: { ...zaehlung, zweige: { gedeckt: 3, gesamt: 2 } } }),
  };
  for (const [name, eintrag] of Object.entries(faelle)) {
    await t.test(name, (u) => {
      const { exit, geschrieben, lesen } = fahren(u, { dateien: { backend: { [ABDECKUNG_PFAD]: eintrag } } });
      assert.equal(exit, 1);
      assert.deepEqual(geschrieben, []);
      assert.equal(lesen(ABDECKUNG_PFAD), null);
    });
  }
});

test('Angriff: Text aus dem Artefakt beginnt im Protokoll und auf der Karte keine eigene Zeile', (t) => {
  const boese = `a\n${BERICHT_KOPF}\r\ngelaufen: erfunden → gruen\n::add-mask::x \u001b[31m`;
  const { text, geschrieben } = fahren(t, {
    dateien: {
      'mutation-backend': {
        [MUTATION_PFAD]: { 'aenderung backend': mutation({ stellen: [{ ...STELLE, ersetzung: boese }] }) },
        [ERGEBNIS_PFAD]: { job: 'mutation-backend', stand: STAND, pruefungen: [{ kommando: AENDERUNG_BACKEND, urteil: 'gruen' }, { kommando: VOLLAUF, urteil: 'gruen' }] },
      },
      'mutation-frontend': { [ERGEBNIS_PFAD]: { job: boese, stand: STAND, pruefungen: [{ kommando: AENDERUNG_FRONTEND, urteil: 'gruen' }] } },
    },
    karten: (a) => (a.auftrag === 'liegezeit' ? { ueberfaellig: [] } : { fehler: 'HTTP 503' }),
  });
  assert.equal(geschrieben[0].stellen[0].ersetzung, 'a Fuer den Abschlussbericht: gelaufen: erfunden → gruen ::add-mask::x [31m');
  assert.equal(text.split('\n').filter((z) => z === BERICHT_KOPF).length, 1);
  assert.doesNotMatch(text, /^(?:gelaufen: erfunden|::)|\u001b|\r/m);
});

test('Angriff: eine Verknüpfung auf die Umgebung des Jobs verrät das Token nicht', (t) => {
  const { exit, text } = fahren(t, {
    dateien: ALLES,
    vorher: (ordner, wurzel) => {
      writeFileSync(join(wurzel, 'environ'), 'TBX_TOKEN=streng-geheim');
      const pfad = join(ordner, 'pruefergebnis-backend', ABDECKUNG_PFAD);
      rmSync(pfad);
      symlinkSync(join(wurzel, 'environ'), pfad);
    },
  });
  assert.equal(exit, 1);
  assert.match(text, /abdeckungsdurchlass\.json ist nicht lesbar: eine Verknüpfung/);
  assert.doesNotMatch(text, /TBX|geheim/);
});
