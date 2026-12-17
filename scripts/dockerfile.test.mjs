import { test } from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

// Haelt das Dockerfile gegen .mvn/maven.config (Issue #2466): Maven liest die Datei aus dem
// Projektverzeichnis. Jede Baustufe, die Maven aufruft, muss sie vorher hineinkopieren, sonst
// greifen die Wiederholungen bei 429/503 aus Issue #2462 im Container-Bau nicht.

const HIER = dirname(fileURLToPath(import.meta.url));
const WURZEL = join(HIER, '..');
const dockerfile = readFileSync(join(WURZEL, 'Dockerfile'), 'utf-8');

/** Zerlegt das Dockerfile in Baustufen: je `FROM` eine Liste ihrer Anweisungszeilen. */
function baustufen(text) {
  const stufen = [];
  for (const roh of text.split('\n')) {
    const zeile = roh.trim();
    if (zeile === '' || zeile.startsWith('#')) continue;
    if (/^FROM\s/i.test(zeile)) {
      const name = /\sAS\s+(\S+)\s*$/i.exec(zeile)?.[1] ?? `#${stufen.length}`;
      stufen.push({ name, zeilen: [] });
      continue;
    }
    stufen.at(-1)?.zeilen.push(zeile);
  }
  return stufen;
}

/** Stufen, die Maven aufrufen, ohne `.mvn` vorher hineinzukopieren. */
function stufenOhneMavenConfig(text) {
  const fehlend = [];
  for (const stufe of baustufen(text)) {
    let kopiert = false;
    for (const zeile of stufe.zeilen) {
      if (/^COPY\s+(?:--\S+\s+)*\.mvn\/?\s/i.test(zeile)) kopiert = true;
      if (/^RUN\s.*\bmvn\b/i.test(zeile) && !kopiert) {
        fehlend.push(stufe.name);
        break;
      }
    }
  }
  return fehlend;
}

test('stufenOhneMavenConfig meldet eine Maven-Stufe ohne COPY .mvn', () => {
  const text = 'FROM maven AS backend\nCOPY pom.xml ./\nRUN mvn package\n';
  assert.deepEqual(stufenOhneMavenConfig(text), ['backend']);
});

test('stufenOhneMavenConfig meldet ein COPY .mvn erst nach dem Maven-Aufruf', () => {
  const text = 'FROM maven AS backend\nRUN mvn package\nCOPY .mvn/ ./.mvn/\n';
  assert.deepEqual(stufenOhneMavenConfig(text), ['backend']);
});

test('stufenOhneMavenConfig laesst Stufen mit COPY .mvn vor Maven und ohne Maven aus', () => {
  const text = [
    'FROM node AS frontend',
    'RUN npm ci',
    'FROM maven AS backend',
    '# RUN mvn im Kommentar zaehlt nicht',
    'COPY .mvn/ ./.mvn/',
    'RUN mvn -q package',
  ].join('\n');
  assert.deepEqual(stufenOhneMavenConfig(text), []);
});

test('Dockerfile kopiert .mvn in jede Baustufe vor dem Maven-Aufruf', () => {
  assert.ok(existsSync(join(WURZEL, '.mvn', 'maven.config')), '.mvn/maven.config fehlt');
  assert.ok(
    baustufen(dockerfile).some((stufe) => stufe.zeilen.some((z) => /^RUN\s.*\bmvn\b/i.test(z))),
    'Dockerfile ruft Maven in keiner Baustufe auf',
  );
  assert.deepEqual(stufenOhneMavenConfig(dockerfile), []);
});

test('.dockerignore schliesst .mvn nicht aus', () => {
  const muster = readFileSync(join(WURZEL, '.dockerignore'), 'utf-8')
    .split('\n')
    .map((z) => z.trim())
    .filter((z) => z !== '' && !z.startsWith('#') && !z.startsWith('!'));
  for (const m of muster) {
    assert.ok(!/^(?:\*\*\/)?\.mvn(?:\/.*)?$/.test(m) && m !== '.*', `.dockerignore schliesst .mvn aus: ${m}`);
  }
});
