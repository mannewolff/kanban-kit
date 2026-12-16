import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, statSync, readFileSync, existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';
import { createServer } from 'node:http';

import {
  parseArgs,
  resolveHost,
  acquireToken,
  writeJsonFileSecure,
  readJsonFile,
  configPath,
  tokensPath,
  tokenFetch,
  apiFetch,
  main,
  AuthError,
  toColumn,
  toStatus,
  findItemByNumber,
  fetchItemComments,
  parseIssueNumber,
  CliError,
  resolveIsMainModule,
  RUECKMELDUNG,
  BUDGET_MS,
  GESAMTFRIST_ERREICHT,
  budgetMs,
  versuchMs,
  UEBERLAST_TYPE,
  darfWiederholen,
  rueckmeldungFuer,
  wartezeitMs,
  netzfehlerArt,
  wiederholKommando,
} from './tbx.mjs';

const THIS_FILE = fileURLToPath(import.meta.url);
const TBX_PATH = join(dirname(THIS_FILE), 'tbx.mjs');

async function withTempConfigDir(fn) {
  const dir = mkdtempSync(join(tmpdir(), 'tbx-test-'));
  try {
    return await fn(dir);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

function jsonResponse(status, body, headers = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body,
    headers: { get: (name) => headers[name.toLowerCase()] ?? null },
  };
}

/** Gesteuerte Uhr: Schlafen rueckt nur die Zeit vor, es wird nie echt gewartet. */
function fakeUhr(zeilen = []) {
  let t = 0;
  const schlaefe = [];
  return {
    jetzt: () => t,
    schlaf: async (ms) => {
      schlaefe.push(ms);
      t += ms;
    },
    zufall: () => 0,
    melde: (zeile) => zeilen.push(zeile),
    schlaefe,
    zeit: () => t,
    /** Rueckt die Zeit ohne Schlafen vor — fuer einen Versuch, der selbst Zeit verbraucht. */
    vor: (ms) => {
      t += ms;
    },
  };
}

function io(overrides = {}) {
  const stdoutLines = [];
  const stderrLines = [];
  return {
    stdout: (s) => stdoutLines.push(s),
    stderr: (s) => stderrLines.push(s),
    fetchImpl: overrides.fetchImpl,
    env: overrides.env || {},
    readStdin: overrides.readStdin || (async () => ''),
    baseDir: overrides.baseDir,
    uhr: overrides.uhr || fakeUhr(stderrLines),
    stdoutLines,
    stderrLines,
  };
}

/** Legt einen gültigen Login-Zustand (config + tokens) im baseDir an. */
function seedLogin(baseDir, host = 'http://localhost:8080', token = 'tk_seed') {
  writeJsonFileSecure(configPath(baseDir), { host });
  writeJsonFileSecure(tokensPath(baseDir), { token });
}

// --- 1. Argument-Parser + Dispatch ------------------------------------------

test('parseArgs: liest Flags mit Werten und Positional-Argumente', () => {
  const result = parseArgs(['--host', 'http://x', 'foo', '--flag-only']);
  assert.equal(result.host, 'http://x');
  assert.equal(result['flag-only'], true);
  assert.deepEqual(result._, ['foo']);
});

test('main: ohne Argumente zeigt Hilfe und liefert Exit-Code 0', async () => {
  const i = io();
  assert.equal(await main([], i), 0);
  assert.match(i.stdoutLines.join(''), /tbx —/);
});

test('main: unbekannter auth-Befehl -> Exit 1 + Hilfe', async () => {
  const i = io();
  assert.equal(await main(['auth', 'nonsense'], i), 1);
  assert.match(i.stderrLines.join(''), /Unbekannter auth-Befehl/);
});

test('main: unbekannte Achse -> Exit 1', async () => {
  const i = io();
  assert.equal(await main(['bogus', 'list'], i), 1);
  assert.match(i.stderrLines.join(''), /Unbekannte Achse/);
});

test('main: unbekannter issue-Befehl -> Exit 1', async () => {
  const i = io();
  assert.equal(await main(['issue', 'nonsense'], i), 1);
  assert.match(i.stderrLines.join(''), /Unbekannter issue-Befehl/);
});

// --- 2. Host-Aufloesung ------------------------------------------------------

test('resolveHost: Flag schlaegt gespeicherte Config und Default', () => {
  assert.equal(resolveHost({ host: 'http://flag' }, { host: 'http://stored' }), 'http://flag');
});

test('resolveHost: faellt auf gespeicherte Config zurueck', () => {
  assert.equal(resolveHost({}, { host: 'http://stored' }), 'http://stored');
});

test('resolveHost: Default (Produktion) ohne Flag/Config', () => {
  assert.equal(resolveHost({}, null), 'https://kanban.mwolff.org');
});

test('resolveHost: leeres --host wird abgelehnt', () => {
  assert.throws(() => resolveHost({ host: '' }, null), CliError);
});

test('resolveHost: --host ohne Wert wird abgelehnt', () => {
  assert.throws(() => resolveHost({ host: true }, null), CliError);
});

// --- 3. Token-Beschaffung ----------------------------------------------------

test('acquireToken: --token hat Vorrang', async () => {
  const t = await acquireToken({ token: 'tk_flag' }, io({ env: { TBX_TOKEN: 'tk_env' } }));
  assert.equal(t, 'tk_flag');
});

test('acquireToken: faellt auf TBX_TOKEN zurueck', async () => {
  const t = await acquireToken({}, io({ env: { TBX_TOKEN: 'tk_env' } }));
  assert.equal(t, 'tk_env');
});

test('acquireToken: faellt auf stdin zurueck', async () => {
  const t = await acquireToken({}, io({ readStdin: async () => '  tk_stdin\n' }));
  assert.equal(t, 'tk_stdin');
});

test('acquireToken: ohne Quelle -> CliError', async () => {
  await assert.rejects(() => acquireToken({}, io()), CliError);
});

test('acquireToken: --token ohne Wert -> CliError', async () => {
  await assert.rejects(() => acquireToken({ token: true }, io()), CliError);
});

// --- 4. Sichere Speicherung --------------------------------------------------

test('writeJsonFileSecure: legt Datei mit 0600 an', async () => {
  await withTempConfigDir((dir) => {
    const p = tokensPath(dir);
    writeJsonFileSecure(p, { token: 'tk_x' });
    assert.equal(statSync(p).mode & 0o777, 0o600);
    assert.deepEqual(readJsonFile(p), { token: 'tk_x' });
  });
});

test('readJsonFile: null bei fehlender/korrupter Datei', () => {
  assert.equal(readJsonFile('/nonexistent/x.json'), null);
});

// --- 5. Status-Mapping -------------------------------------------------------

test('toColumn/toStatus: Rundlauf', () => {
  assert.equal(toColumn('in_review'), 'IN_REVIEW');
  assert.equal(toStatus('IN_REVIEW'), 'in_review');
});

test('toColumn: ungueltiger Status -> CliError', () => {
  assert.throws(() => toColumn('bogus'), CliError);
});

test('parseIssueNumber: nicht-numerisch -> CliError', () => {
  assert.throws(() => parseIssueNumber('abc'), CliError);
});

test('findItemByNumber: findet/verfehlt', () => {
  const items = [{ number: 1 }, { number: 2 }];
  assert.equal(findItemByNumber(items, 2).number, 2);
  assert.equal(findItemByNumber(items, 99), null);
});

// --- 6. apiFetch / tokenFetch ------------------------------------------------

test('tokenFetch: setzt X-Kanban-Token-Header', async () => {
  let captured;
  const fetchImpl = async (url, opts) => {
    captured = { url, opts };
    return jsonResponse(200, {});
  };
  await tokenFetch('https://h', 'tk_abc', '/api/kanban/items', {}, fetchImpl);
  assert.equal(captured.url, 'https://h/api/kanban/items');
  assert.equal(captured.opts.headers['X-Kanban-Token'], 'tk_abc');
});

test('apiFetch: ohne Login -> AuthError not_logged_in', async () => {
  await withTempConfigDir(async (dir) => {
    await assert.rejects(
      () => apiFetch('/api/kanban/items', {}, { baseDir: dir, fetchImpl: async () => jsonResponse(200, {}) }),
      (e) => e instanceof AuthError && e.reason === 'not_logged_in',
    );
  });
});

test('apiFetch: sendet gespeicherten Token', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir, 'https://h', 'tk_stored');
    let captured;
    const fetchImpl = async (url, opts) => {
      captured = { url, opts };
      return jsonResponse(200, {});
    };
    await apiFetch('/api/kanban/items', {}, { baseDir: dir, fetchImpl });
    assert.equal(captured.url, 'https://h/api/kanban/items');
    assert.equal(captured.opts.headers['X-Kanban-Token'], 'tk_stored');
  });
});

// --- 7. auth login -----------------------------------------------------------

test('auth login: gueltiger Token wird validiert und 0600 gespeichert', async () => {
  await withTempConfigDir(async (dir) => {
    let validated;
    const fetchImpl = async (url, opts) => {
      validated = { url, token: opts.headers['X-Kanban-Token'] };
      return jsonResponse(200, {});
    };
    const i = io({ baseDir: dir, fetchImpl, env: { TBX_TOKEN: 'tk_valid' } });
    const code = await main(['auth', 'login', '--host', 'http://localhost:8080'], i);

    assert.equal(code, 0);
    assert.equal(validated.url, 'http://localhost:8080/api/kanban/items');
    assert.equal(validated.token, 'tk_valid');
    assert.deepEqual(readJsonFile(configPath(dir)), { host: 'http://localhost:8080' });
    assert.deepEqual(readJsonFile(tokensPath(dir)), { token: 'tk_valid' });
    assert.equal(statSync(tokensPath(dir)).mode & 0o777, 0o600);
  });
});

test('auth login: ungueltiger Token (401) speichert nichts', async () => {
  await withTempConfigDir(async (dir) => {
    const fetchImpl = async () => jsonResponse(401, {});
    const i = io({ baseDir: dir, fetchImpl, env: { TBX_TOKEN: 'tk_bad' } });
    const code = await main(['auth', 'login', '--host', 'https://h'], i);

    assert.equal(code, 1);
    assert.match(i.stderrLines.join(''), /ungültig|widerrufen/i);
    assert.equal(existsSync(tokensPath(dir)), false);
  });
});

test('auth login: Server-Fehler (500) speichert nichts', async () => {
  await withTempConfigDir(async (dir) => {
    const fetchImpl = async () => jsonResponse(500, {});
    const i = io({ baseDir: dir, fetchImpl, env: { TBX_TOKEN: 'tk_x' } });
    const code = await main(['auth', 'login', '--host', 'https://h'], i);
    assert.equal(code, 1);
    assert.equal(existsSync(tokensPath(dir)), false);
  });
});

// --- 8. auth status ----------------------------------------------------------

test('auth status: nicht angemeldet -> Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    const i = io({ baseDir: dir });
    assert.equal(await main(['auth', 'status'], i), 1);
    assert.match(i.stderrLines.join(''), /Nicht angemeldet/);
  });
});

test('auth status: gueltiger Token -> valid true, Exit 0', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir, 'https://h', 'tk_ok');
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, {}) });
    assert.equal(await main(['auth', 'status'], i), 0);
    assert.match(i.stdoutLines.join(''), /"valid": true/);
  });
});

test('auth status: widerrufener Token -> valid false, Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir, 'https://h', 'tk_revoked');
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(401, {}) });
    assert.equal(await main(['auth', 'status'], i), 1);
    assert.match(i.stdoutLines.join(''), /"valid": false/);
  });
});

// --- 9. auth logout ----------------------------------------------------------

test('auth logout: loescht lokale Token-Datei', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir });
    assert.equal(await main(['auth', 'logout'], i), 0);
    assert.equal(existsSync(tokensPath(dir)), false);
  });
});

// --- 10. issue-Kommandos -----------------------------------------------------

const BOARD = {
  BACKLOG: [{ id: 10, number: 1, title: 'A', body: 'a', column: 'BACKLOG', position: 0 }],
  READY: [{ id: 11, number: 2, title: 'B', body: 'b', column: 'READY', position: 0 }],
};

test('issue list: flach, nach Nummer sortiert, mit Status', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, BOARD) });
    assert.equal(await main(['issue', 'list'], i), 0);
    const out = JSON.parse(i.stdoutLines.join(''));
    assert.deepEqual(out.map((x) => x.id), [1, 2]);
    assert.equal(out[1].status, 'ready');
  });
});

test('issue list: Status-Filter', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, BOARD) });
    await main(['issue', 'list', '--status', 'ready'], i);
    const out = JSON.parse(i.stdoutLines.join(''));
    assert.equal(out.length, 1);
    assert.equal(out[0].id, 2);
  });
});

test('issue list: ungueltiger Status -> Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, BOARD) });
    assert.equal(await main(['issue', 'list', '--status', 'bogus'], i), 1);
  });
});

test('issue get: liefert generisches Issue inkl. Kommentaren', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const calls = [];
    const fetchImpl = async (url) => {
      calls.push(url);
      if (url.endsWith('/comments')) {
        return jsonResponse(200, [
          { author: 'Manne', body: 'Erster', createdAt: '2026-07-28T10:00:00Z' },
        ]);
      }
      return jsonResponse(200, BOARD);
    };
    const i = io({ baseDir: dir, fetchImpl });
    await main(['issue', 'get', '2'], i);
    // Board-Nummer 2 -> DB-id 11
    assert.ok(calls.some((u) => u.endsWith('/api/kanban/items/11/comments')));
    assert.deepEqual(JSON.parse(i.stdoutLines.join('')), {
      id: 2,
      title: 'B',
      body: 'b',
      status: 'ready',
      comments: [{ author: 'Manne', body: 'Erster', createdAt: '2026-07-28T10:00:00Z' }],
    });
  });
});

test('issue get: Backend ohne Kommentar-Endpoint (404) -> leere Liste, Exit 0', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = async (url) =>
      url.endsWith('/comments') ? jsonResponse(404, {}) : jsonResponse(200, BOARD);
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'get', '2'], i), 0);
    assert.deepEqual(JSON.parse(i.stdoutLines.join('')).comments, []);
  });
});

test('issue get: unerwartete Kommentar-Antwort (kein Array) -> leere Liste', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = async (url) =>
      url.endsWith('/comments') ? jsonResponse(200, { unerwartet: true }) : jsonResponse(200, BOARD);
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'get', '2'], i), 0);
    assert.deepEqual(JSON.parse(i.stdoutLines.join('')).comments, []);
  });
});

test('fetchItemComments: nicht parsebarer Body -> leere Liste', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new Error('kein JSON');
      },
    });
    const comments = await fetchItemComments(11, io({ baseDir: dir, fetchImpl }));
    assert.deepEqual(comments, []);
  });
});

test('issue get: unbekannte Nummer -> Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, BOARD) });
    assert.equal(await main(['issue', 'get', '99'], i), 1);
  });
});

test('issue create: POST BACKLOG, liefert Nummer + url', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir, 'https://h', 'tk_c');
    let captured;
    const fetchImpl = async (url, opts) => {
      captured = { url, opts };
      return jsonResponse(201, { number: 5 });
    };
    const i = io({ baseDir: dir, fetchImpl });
    await main(['issue', 'create', '--title', 'Neu', '--body', 'X'], i);
    assert.equal(captured.url, 'https://h/api/kanban/items');
    assert.deepEqual(JSON.parse(captured.opts.body), { title: 'Neu', body: 'X', column: 'BACKLOG' });
    assert.deepEqual(JSON.parse(i.stdoutLines.join('')), { id: 5, url: 'https://h/kanban' });
  });
});

test('issue create: ohne --title -> Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(201, {}) });
    assert.equal(await main(['issue', 'create', '--body', 'X'], i), 1);
  });
});

test('issue move: loest DB-id auf und PUT move', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const calls = [];
    const fetchImpl = async (url, opts) => {
      calls.push({ url, opts });
      if (url.endsWith('/api/kanban/items')) return jsonResponse(200, BOARD);
      return jsonResponse(200, {});
    };
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'move', '1', 'ready'], i), 0);
    const move = calls.find((c) => c.url.includes('/move'));
    // Board-Nummer 1 -> DB-id 10
    assert.match(move.url, /\/api\/kanban\/items\/10\/move$/);
    const body = JSON.parse(move.opts.body);
    assert.equal(body.column, 'READY');
    // Zielposition = Anzahl bestehender READY-Items (1)
    assert.equal(body.position, 1);
  });
});

test('issue comment: loest DB-id auf und POST comment', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const calls = [];
    const fetchImpl = async (url, opts) => {
      calls.push({ url, opts });
      if (url.endsWith('/api/kanban/items')) return jsonResponse(200, BOARD);
      return jsonResponse(201, {});
    };
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'comment', '2', '--text', 'Hallo'], i), 0);
    const comment = calls.find((c) => c.url.includes('/comments'));
    assert.match(comment.url, /\/api\/kanban\/items\/11\/comments$/);
    assert.deepEqual(JSON.parse(comment.opts.body), { body: 'Hallo' });
  });
});

test('issue comment: ohne --text -> Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(200, BOARD) });
    assert.equal(await main(['issue', 'comment', '2'], i), 1);
  });
});

test('issue list: 401 -> anmelde-spezifischer Fehler, Exit 1', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const i = io({ baseDir: dir, fetchImpl: async () => jsonResponse(401, {}) });
    assert.equal(await main(['issue', 'list'], i), 1);
    assert.match(i.stderrLines.join(''), /anmelden/i);
  });
});

// --- 11. Hauptmodul-Erkennung + Portabilitaet --------------------------------

test('resolveIsMainModule: false bei fehlendem argv1', () => {
  assert.equal(resolveIsMainModule(undefined, 'file:///x'), false);
});

test('Portabilitaet: tbx.mjs laeuft als isolierte Kopie (zero deps)', () => {
  // Aus einem fremden cwd (tmp) starten, damit kein Repo-Kontext mitspielt.
  const out = execFileSync('node', [TBX_PATH, '--help'], {
    cwd: tmpdir(),
    encoding: 'utf-8',
  });
  assert.match(out, /tbx —/);
});

test('Portabilitaet: tbx.mjs importiert nur node:-Builtins', () => {
  const src = readFileSync(TBX_PATH, 'utf-8');
  const imports = [...src.matchAll(/^import\s+.*?from\s+'([^']+)';/gm)].map((m) => m[1]);
  for (const spec of imports) {
    assert.ok(spec.startsWith('node:'), `Nicht-Builtin-Import gefunden: ${spec}`);
  }
});

// --- 12. Wiederholung gegen Ueberlast (Issue #1005) ---------------------------

const UEBERLAST = { type: UEBERLAST_TYPE, message: 'Zu viele Befehle' };

/** fetch, das der Reihe nach die gegebenen Antworten liefert und jeden Aufruf mitschreibt. */
function folge(...antworten) {
  const aufrufe = [];
  const impl = async (url, opts) => {
    aufrufe.push({ url, opts });
    const a = antworten[Math.min(aufrufe.length - 1, antworten.length - 1)];
    if (a instanceof Error) throw a;
    return a;
  };
  impl.aufrufe = aufrufe;
  return impl;
}

function netzfehler(code) {
  const e = new TypeError('fetch failed');
  e.cause = { code };
  return e;
}

test('Wiederholung: 429 mit Ueberlast-type wird wiederholt, auch bei POST, Schluessel bleibt gleich', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = folge(
      jsonResponse(429, UEBERLAST, { 'retry-after': '2' }),
      jsonResponse(201, { number: 7 }),
    );
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'create', '--title', 'T'], i), 0);
    assert.equal(fetchImpl.aufrufe.length, 2);
    const [k1, k2] = fetchImpl.aufrufe.map((a) => a.opts.headers['Idempotency-Key']);
    assert.ok(k1);
    assert.equal(k1, k2);
    assert.deepEqual(i.uhr.schlaefe, [2000]);
    assert.match(i.stderrLines.join(''), /POST \/api\/kanban\/items — Versuch 1 endete mit HTTP 429/);
  });
});

test('Wiederholung: 429 ohne Ueberlast-type wird nicht wiederholt', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = folge(jsonResponse(429, { message: 'fremde Bremse' }), jsonResponse(201, { number: 7 }));
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'create', '--title', 'T'], i), 1);
    assert.equal(fetchImpl.aufrufe.length, 1);
    assert.match(i.stderrLines.join(''), /Fehler: fremde Bremse/);
  });
});

for (const method of ['GET', 'PUT', 'DELETE']) {
  test(`Wiederholung: 5xx bei ${method} wird wiederholt`, async () => {
    const fetchImpl = folge(jsonResponse(502, {}), jsonResponse(200, { ok: true }));
    const res = await tokenFetch('https://h', 'tk', '/p', { method }, fetchImpl, { uhr: fakeUhr() });
    assert.equal(res.status, 200);
    assert.equal(fetchImpl.aufrufe.length, 2);
  });
}

test('Wiederholung: 5xx bei POST mit Schluessel wird wiederholt', async () => {
  const fetchImpl = folge(jsonResponse(503, {}), jsonResponse(201, {}));
  const res = await tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k1' }, fetchImpl, {
    uhr: fakeUhr(),
  });
  assert.equal(res.status, 201);
  assert.deepEqual(fetchImpl.aufrufe.map((a) => a.opts.headers['Idempotency-Key']), ['k1', 'k1']);
});

test('Wiederholung: 5xx bei POST ohne Schluessel wird nicht wiederholt, Ausgang unklar ohne Schluessel', async () => {
  const fetchImpl = folge(jsonResponse(502, {}), jsonResponse(201, {}));
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/labels', { method: 'POST' }, fetchImpl, { uhr: fakeUhr() }),
    (e) =>
      e instanceof CliError
      && e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR
      && /ohne Idempotenz-Schluessel/.test(e.message)
      && /Erst am Board nachsehen/.test(e.message),
  );
  assert.equal(fetchImpl.aufrufe.length, 1);
});

for (const status of [403, 404, 409, 401]) {
  test(`Wiederholung: ${status} wird sofort zurueckgegeben`, async () => {
    const fetchImpl = folge(jsonResponse(status, { type: UEBERLAST_TYPE }), jsonResponse(200, {}));
    const res = await tokenFetch('https://h', 'tk', '/p', { method: 'PUT' }, fetchImpl, { uhr: fakeUhr() });
    assert.equal(res.status, status);
    assert.equal(fetchImpl.aufrufe.length, 1);
  });
}

test('Wiederholung: 401 bleibt beim Befehl die bisherige Anmelde-Meldung', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = folge(jsonResponse(401, {}));
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'list'], i), 1);
    assert.equal(fetchImpl.aufrufe.length, 1);
    assert.match(i.stderrLines.join(''), /Token ungültig oder widerrufen\. Bitte neu anmelden: tbx auth login/);
  });
});

test('Schluessel: --idempotency-key erreicht den Aufruf unveraendert (create und comment)', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const createFetch = folge(jsonResponse(201, { number: 3 }));
    assert.equal(
      await main(['issue', 'create', '--title', 'T', '--idempotency-key', 'mein-schluessel'], io({ baseDir: dir, fetchImpl: createFetch })),
      0,
    );
    assert.equal(createFetch.aufrufe[0].opts.headers['Idempotency-Key'], 'mein-schluessel');

    const commentFetch = folge(jsonResponse(200, BOARD), jsonResponse(201, {}));
    assert.equal(
      await main(['issue', 'comment', '2', '--text', 'x', '--idempotency-key', 'k-2'], io({ baseDir: dir, fetchImpl: commentFetch })),
      0,
    );
    assert.equal(commentFetch.aufrufe[1].opts.headers['Idempotency-Key'], 'k-2');
    assert.equal(commentFetch.aufrufe[0].opts.headers['Idempotency-Key'], undefined);
  });
});

test('Schluessel: ohne Schalter erzeugt comment einen eigenen, nackter Schalter wird abgewiesen', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = folge(jsonResponse(200, BOARD), jsonResponse(201, {}));
    assert.equal(await main(['issue', 'comment', '2', '--text', 'x'], io({ baseDir: dir, fetchImpl })), 0);
    assert.match(fetchImpl.aufrufe[1].opts.headers['Idempotency-Key'], /^[0-9a-f-]{36}$/);

    const nackt = io({ baseDir: dir, fetchImpl: folge(jsonResponse(201, {})) });
    assert.equal(await main(['issue', 'create', '--title', 'T', '--idempotency-key'], nackt), 1);
    assert.match(nackt.stderrLines.join(''), /--idempotency-key erwartet einen Wert/);
  });
});

test('Ausgang unklar: Meldung nennt Schluessel und vollstaendiges Wiederholkommando', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir);
    const fetchImpl = folge(jsonResponse(503, { message: 'kaputt' }));
    const i = io({ baseDir: dir, fetchImpl });
    assert.equal(await main(['issue', 'create', '--title', 'Mein Titel', '--idempotency-key', 'k-9'], i), 1);
    const err = i.stderrLines.join('');
    assert.match(err, /Ausgang unklar: POST \/api\/kanban\/items/);
    assert.match(err, /Schluessel: k-9\./);
    assert.ok(err.includes("tbx issue create --title 'Mein Titel' --idempotency-key k-9"), err);
    assert.ok(fetchImpl.aufrufe.length > 1);
  });
});

test('Rueckmeldungen: ausgefuehrt, nicht ausgefuehrt, Ausgang unklar an je einem erzeugten Fall', async () => {
  assert.equal(rueckmeldungFuer({ ok: true }), RUECKMELDUNG.AUSGEFUEHRT);
  const ok = await tokenFetch('https://h', 'tk', '/p', { method: 'POST' }, folge(jsonResponse(201, {})), {
    uhr: fakeUhr(),
  });
  assert.equal(rueckmeldungFuer({ ok: ok.ok, status: ok.status, method: 'POST' }), RUECKMELDUNG.AUSGEFUEHRT);

  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'POST' }, folge(netzfehler('ECONNREFUSED')), { uhr: fakeUhr() }),
    (e) => e instanceof CliError && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT && /nicht erreichbar/.test(e.message),
  );

  await assert.rejects(
    () =>
      tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k' }, folge(netzfehler('ECONNRESET')), {
        uhr: fakeUhr(),
        argv: ['issue', 'comment', '2', '--text', 'x'],
      }),
    (e) =>
      e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR
      && e.message.includes('tbx issue comment 2 --text x --idempotency-key k'),
  );
});

test('Rueckmeldungen: lesender Abbruch nach Budget ist nicht ausgefuehrt', async () => {
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, folge(netzfehler('ECONNRESET')), { uhr: fakeUhr() }),
    (e) => e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT,
  );
});

test('Budget: Vorgabe 30 Sekunden, auch mit gesetztem KIT_AGENT_MODEL', async () => {
  const vorher = process.env.KIT_AGENT_MODEL;
  process.env.KIT_AGENT_MODEL = 'claude-opus-5';
  try {
    assert.equal(BUDGET_MS, 30_000);
    const uhr = fakeUhr();
    const fetchImpl = folge(jsonResponse(429, UEBERLAST));
    const res = await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr });
    assert.equal(res.status, 429);
    assert.ok(uhr.zeit() <= 30_000, `gewartet: ${uhr.zeit()}`);
    assert.ok(uhr.zeit() > 20_000, `gewartet: ${uhr.zeit()}`);
    assert.equal(fetchImpl.aufrufe.length, uhr.schlaefe.length + 1);
  } finally {
    if (vorher === undefined) delete process.env.KIT_AGENT_MODEL;
    else process.env.KIT_AGENT_MODEL = vorher;
  }
});

test('Budget: TBX_BUDGET_MS setzt das Gesamtbudget, ungueltige Werte fallen auf die Vorgabe', () => {
  assert.equal(budgetMs({ TBX_BUDGET_MS: '300000' }), 300_000);
  assert.equal(budgetMs({ TBX_BUDGET_MS: ' 45000 ' }), 45_000);
  for (const ungueltig of ['', '0', '-5', 'abc', '1.5']) {
    assert.equal(budgetMs({ TBX_BUDGET_MS: ungueltig }), 30_000, `Wert ${JSON.stringify(ungueltig)}`);
  }
  assert.equal(budgetMs({}), 30_000);
  assert.equal(budgetMs({ KIT_AGENT_MODEL: 'claude-opus-5' }), 30_000);
  assert.equal(typeof budgetMs(), 'number');
});

test('Budget: Zeitgrenze je Versuch folgt dem Budget wie im Zwilling', () => {
  assert.equal(versuchMs(300_000), 30_000);
  assert.equal(versuchMs(120_000), 30_000);
  assert.equal(versuchMs(119_999), 10_000);
  assert.equal(versuchMs(30_000), 10_000);
});

/** Ein Versuch, der seine volle Zeitgrenze verbraucht und dann abbricht. */
function haengendesFetch(uhr, versuchDauer) {
  const aufrufe = [];
  const impl = async (url, opts) => {
    aufrufe.push({ url, opts });
    uhr.vor(versuchDauer);
    throw new DOMException('timed out', 'TimeoutError');
  };
  impl.aufrufe = aufrufe;
  return impl;
}

test('Budget: mit TBX_BUDGET_MS=300000 wird ein Zeitablauf ueber 60 Sekunden hinaus wiederholt und endet als Board-Ausfall', async () => {
  const zeilen = [];
  const uhr = fakeUhr(zeilen);
  const fetchImpl = haengendesFetch(uhr, 30_000);
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr, env: { TBX_BUDGET_MS: '300000' } }),
    (e) => e instanceof CliError && e.boardAusfall === true && /nicht erreichbar/.test(e.message),
  );
  assert.ok(uhr.zeit() > 60_000, `verstrichen: ${uhr.zeit()}`);
  assert.ok(uhr.zeit() <= 300_000 + 30_000, `verstrichen: ${uhr.zeit()}`);
  assert.ok(fetchImpl.aufrufe.length > 2, `Versuche: ${fetchImpl.aufrufe.length}`);
  assert.match(zeilen[0], /\(Frist 300 s\)/);
});

test('Budget: ohne TBX_BUDGET_MS endet derselbe Zeitablauf nach 30 Sekunden', async () => {
  const zeilen = [];
  const uhr = fakeUhr(zeilen);
  const fetchImpl = haengendesFetch(uhr, 10_000);
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr, env: {} }),
    (e) => e instanceof CliError && e.boardAusfall === true,
  );
  assert.ok(uhr.zeit() <= 30_000 + 10_000, `verstrichen: ${uhr.zeit()}`);
  assert.match(zeilen[0], /\(Frist 30 s\)/);
});

test('Gesamtfrist: ist sie vor einem Versuch erreicht, geht keine Anfrage ab (Issue #2443)', async () => {
  const uhr = fakeUhr();
  const fetchImpl = haengendesFetch(uhr, 1);
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr, env: {}, frist: 0 }),
    (e) => e instanceof CliError && e.boardAusfall === true && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT
      && e.message.includes(GESAMTFRIST_ERREICHT),
  );
  assert.equal(fetchImpl.aufrufe.length, 0);
});

test('Gesamtfrist: kein Versuch dauert über sie hinaus, und die Meldung nennt sie (Issue #2443)', async () => {
  const uhr = fakeUhr();
  const grenzen = [];
  uhr.zeitgrenze = (ms) => { grenzen.push(ms); return undefined; };
  const fetchImpl = async () => {
    uhr.vor(grenzen.at(-1));
    throw new DOMException('timed out', 'TimeoutError');
  };
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr, env: { TBX_BUDGET_MS: '300000' }, frist: 45_000 }),
    (e) => e instanceof CliError && e.boardAusfall === true && e.message.includes(GESAMTFRIST_ERREICHT),
  );
  assert.equal(grenzen[0], 30_000);
  assert.ok(grenzen.at(-1) < 30_000, `Grenzen: ${grenzen.join(', ')}`);
  assert.equal(uhr.zeit(), 45_000);
});

test('Gesamtfrist: nach einem gesendeten Schreibzugriff mit unklarem Ausgang bleibt er unklar, samt Schluessel (Issue #2445)', async () => {
  // Erster POST geht hinaus und bricht ab; die Wartezeit davor reicht genau bis zur Gesamtfrist.
  const uhr = fakeUhr();
  const fetchImpl = folge(netzfehler('ECONNRESET'));
  await assert.rejects(
    () =>
      tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k' }, fetchImpl, {
        uhr,
        env: {},
        frist: wartezeitMs(1, null, () => 0),
        argv: ['issue', 'create', '--title', 't'],
      }),
    (e) =>
      e instanceof CliError
      && e.boardAusfall === true
      && e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR
      && !e.message.includes('nicht gesendet')
      && e.message.includes(GESAMTFRIST_ERREICHT)
      && e.message.includes('tbx issue create --title t --idempotency-key k'),
  );
  assert.equal(fetchImpl.aufrufe.length, 1);
});

test('Gesamtfrist: ein frueherer unklarer Ausgang bleibt unklar, auch wenn der letzte Versuch klar abgewiesen wurde (Issue #2445)', async () => {
  const uhr = fakeUhr();
  const fetchImpl = folge(netzfehler('ECONNRESET'), jsonResponse(429, UEBERLAST));
  await assert.rejects(
    () =>
      tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k' }, fetchImpl, {
        uhr,
        env: {},
        frist: wartezeitMs(1, null, () => 0) + 1,
        ausfallWerfen: true,
      }),
    (e) => e instanceof CliError && e.boardAusfall === true && e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR
      && e.message.includes('Schluessel: k'),
  );
  assert.equal(fetchImpl.aufrufe.length, 2);
});

test('Gesamtfrist: ein lesender Aufruf bleibt am Fristende nicht ausgefuehrt (Issue #2445)', async () => {
  const uhr = fakeUhr();
  const fetchImpl = folge(netzfehler('ECONNRESET'));
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr, env: {}, frist: wartezeitMs(1, null, () => 0) }),
    (e) => e instanceof CliError && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT && e.message.includes('nicht gesendet'),
  );
  assert.equal(fetchImpl.aufrufe.length, 1);
});

test('Board-Ausfall: dauerhaftes 503 wirft mit ausfallWerfen, ohne kommt die Antwort wie bisher', async () => {
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, folge(jsonResponse(503, { message: 'Neustart' })), {
      uhr: fakeUhr(),
      env: {},
      ausfallWerfen: true,
    }),
    (e) =>
      e instanceof CliError
      && e.boardAusfall === true
      && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT
      && /HTTP 503: Neustart/.test(e.message),
  );
  const res = await tokenFetch('https://h', 'tk', '/p', {}, folge(jsonResponse(503, {})), { uhr: fakeUhr(), env: {} });
  assert.equal(res.status, 503);
});

test('Board-Ausfall: dauerhaftes 429 mit Ueberlast-Typ wirft mit ausfallWerfen', async () => {
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'POST' }, folge(jsonResponse(429, UEBERLAST)), {
      uhr: fakeUhr(),
      env: {},
      ausfallWerfen: true,
    }),
    (e) => e instanceof CliError && e.boardAusfall === true && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT,
  );
});

test('Board-Ausfall: 403, 404 und ein fremdes 429 bleiben auch mit ausfallWerfen eine Antwort', async () => {
  for (const status of [403, 404]) {
    const res = await tokenFetch('https://h', 'tk', '/p', {}, folge(jsonResponse(status, {})), {
      uhr: fakeUhr(),
      env: {},
      ausfallWerfen: true,
    });
    assert.equal(res.status, status);
    assert.equal(res.boardAusfall, undefined);
  }
  const fremd = await tokenFetch('https://h', 'tk', '/p', {}, folge(jsonResponse(429, { type: 'urn:anders' })), {
    uhr: fakeUhr(),
    env: {},
    ausfallWerfen: true,
  });
  assert.equal(fremd.status, 429);
});

test('Board-Ausfall: Netzfehler tragen das Merkmal, andere CliErrors nicht', async () => {
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', {}, folge(netzfehler('ECONNREFUSED')), { uhr: fakeUhr(), env: {} }),
    (e) => e instanceof CliError && e.boardAusfall === true,
  );
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k' }, folge(netzfehler('ECONNRESET')), {
      uhr: fakeUhr(),
      env: {},
    }),
    (e) => e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR && e.boardAusfall === true,
  );
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'PUT' }, folge(jsonResponse(502, {})), { uhr: fakeUhr(), env: {} }),
    (e) => e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR && e.boardAusfall === true,
  );
  assert.equal(new CliError('x').boardAusfall, false);
  assert.equal(new CliError('x', RUECKMELDUNG.NICHT_AUSGEFUEHRT, { boardAusfall: true }).boardAusfall, true);
});

test('Zeitgrenze: jeder Versuch traegt ein eigenes Abbruchsignal', async () => {
  const fetchImpl = folge(jsonResponse(200, {}));
  await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr: fakeUhr() });
  assert.ok(fetchImpl.aufrufe[0].opts.signal instanceof AbortSignal);
});

test('Zeitablauf eines Versuchs wird wiederholt', async () => {
  const zeitablauf = new DOMException('timed out', 'TimeoutError');
  const fetchImpl = folge(zeitablauf, jsonResponse(200, {}));
  const res = await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr: fakeUhr() });
  assert.equal(res.status, 200);
});

test('Ohne injizierte Uhr: Standard-Meldespur und echtes Schlafen', async () => {
  const geschrieben = [];
  const original = process.stderr.write;
  process.stderr.write = (s) => geschrieben.push(s);
  try {
    const fetchImpl = folge(jsonResponse(429, UEBERLAST, { 'retry-after': '0' }), jsonResponse(200, {}));
    const res = await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl);
    assert.equal(res.status, 200);
  } finally {
    process.stderr.write = original;
  }
  assert.match(geschrieben.join(''), /Versuch 1 endete mit HTTP 429: Zu viele Befehle, erneut in 100 ms/);
});

test('Regeln: darfWiederholen, wartezeitMs, netzfehlerArt', () => {
  assert.equal(darfWiederholen({ method: 'GET', netz: 'endgueltig' }), false);
  assert.equal(darfWiederholen({ method: 'POST', netz: 'abbruch' }), true);
  assert.equal(darfWiederholen({ method: 'GET', status: 400 }), false);
  assert.equal(darfWiederholen({}), false);
  assert.equal(darfWiederholen({ status: 500 }), true);

  assert.equal(wartezeitMs(1, null, () => 0), 500);
  assert.equal(wartezeitMs(2, null, () => 0), 1000);
  assert.equal(wartezeitMs(10, null, () => 0), 8000);
  assert.equal(wartezeitMs(1, null, () => 1), 625);
  assert.equal(wartezeitMs(1, 3, () => 0), 3000);
  assert.equal(wartezeitMs(1, 0, () => 0), 100);
  assert.equal(wartezeitMs(1, 'abc', () => 0), 500);
  assert.equal(wartezeitMs(1, -1, () => 0), 500);
  assert.ok(wartezeitMs(1) >= 500);

  assert.equal(netzfehlerArt({ name: 'AbortError' }), 'zeitablauf');
  assert.equal(netzfehlerArt({ code: 'ENOTFOUND' }), 'endgueltig');
  assert.equal(netzfehlerArt(netzfehler('ECONNRESET')), 'abbruch');
  assert.equal(netzfehlerArt(undefined), 'abbruch');

  assert.equal(rueckmeldungFuer({ method: 'POST', status: 409 }), RUECKMELDUNG.NICHT_AUSGEFUEHRT);
  assert.equal(rueckmeldungFuer({ method: undefined }), RUECKMELDUNG.NICHT_AUSGEFUEHRT);
  assert.equal(rueckmeldungFuer({}), RUECKMELDUNG.NICHT_AUSGEFUEHRT);
});

test('wiederholKommando: ersetzt einen vorhandenen Schluessel und zitiert nur, wo noetig', () => {
  assert.equal(
    wiederholKommando('neu', ['issue', 'comment', '2', '--idempotency-key', 'alt', '--text', "it's"]),
    "tbx issue comment 2 --text 'it'\\''s' --idempotency-key neu",
  );
  assert.equal(wiederholKommando('k'), 'tbx --idempotency-key k');
});

test('Fehlerlage: Antwort ohne JSON und ohne Retry-After', async () => {
  const ohneJson = {
    ok: false,
    status: 503,
    json: async () => {
      throw new SyntaxError('kein JSON');
    },
  };
  const fetchImpl = folge(ohneJson, jsonResponse(200, {}));
  const zeilen = [];
  const res = await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr: fakeUhr(zeilen) });
  assert.equal(res.status, 200);
  assert.match(zeilen[0], /Versuch 1 endete mit HTTP 503, erneut in 500 ms \(Frist 30 s\)/);
});

test('Fehlerlage: der Rumpf bleibt fuer den Aufrufer lesbar (clone)', async () => {
  let gelesen = 0;
  const antwort = {
    ok: false,
    status: 404,
    json: async () => {
      gelesen++;
      return { message: 'weg' };
    },
    clone() {
      return { json: async () => ({ message: 'weg' }) };
    },
  };
  const res = await tokenFetch('https://h', 'tk', '/p', {}, folge(antwort), { uhr: fakeUhr() });
  assert.equal(gelesen, 0);
  assert.deepEqual(await res.json(), { message: 'weg' });
});

// --- Transportschutz: Zugangsschluessel nie unverschluesselt (Issue #2268) ----

/** Zeichnet jeden Versand auf — der "Mitleser auf der Strecke" sieht genau, was hier landet. */
function mitleser() {
  const gesehen = [];
  const fetchImpl = async (url, opts) => {
    gesehen.push({ url, token: opts?.headers?.['X-Kanban-Token'] });
    return jsonResponse(200, {});
  };
  return { gesehen, fetchImpl };
}

for (const host of [
  'http://board.example',
  'HTTP://board.example',
  'http://board.example:8080',
  'http://localhost@board.example',
  'http://localhost.board.example',
  'http://127.0.0.1.board.example',
  'ftp://board.example',
  'board.example',
  'kein url',
]) {
  test(`Angriff: entfernte Adresse ohne TLS (${host}) bekommt keinen Zugangsschluessel`, async () => {
    const { gesehen, fetchImpl } = mitleser();
    await assert.rejects(
      () => tokenFetch(host, 'tk_geheim', '/api/kanban/items', {}, fetchImpl, { uhr: fakeUhr() }),
      (e) => e instanceof CliError && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT && /HTTPS/.test(e.message),
    );
    assert.deepEqual(gesehen, [], 'kein Versand, also kein Token auf der Strecke');
  });
}

test('Angriff: auth login mit http-Adresse sendet den Token nicht und speichert nichts', async () => {
  await withTempConfigDir(async (dir) => {
    const { gesehen, fetchImpl } = mitleser();
    const i = io({ baseDir: dir, fetchImpl });
    const code = await main(['auth', 'login', '--host', 'http://board.example', '--token', 'tk_geheim'], i);
    assert.equal(code, 1);
    assert.deepEqual(gesehen, []);
    assert.match(i.stderrLines.join(''), /HTTPS/);
    assert.equal(existsSync(tokensPath(dir)), false);
    assert.equal(existsSync(configPath(dir)), false);
  });
});

test('Angriff: gespeicherte http-Adresse (Altbestand) sendet den Token bei keinem Befehl', async () => {
  await withTempConfigDir(async (dir) => {
    seedLogin(dir, 'http://board.example', 'tk_geheim');
    const { gesehen, fetchImpl } = mitleser();
    for (const argv of [['issue', 'list'], ['issue', 'get', '1'], ['auth', 'status']]) {
      const i = io({ baseDir: dir, fetchImpl });
      assert.equal(await main(argv, i), 1, argv.join(' '));
    }
    assert.deepEqual(gesehen, []);
  });
});

for (const host of [
  'https://board.example',
  'https://board.example:8443',
  'http://localhost:8080',
  'http://LOCALHOST:5173',
  'http://127.0.0.1:8080',
  'http://127.1.2.3',
  'http://[::1]:8080',
]) {
  test(`Transportschutz: ${host} ist erlaubt und erhaelt den Token`, async () => {
    const { gesehen, fetchImpl } = mitleser();
    const res = await tokenFetch(host, 'tk_ok', '/api/kanban/items', {}, fetchImpl, { uhr: fakeUhr() });
    assert.equal(res.status, 200);
    assert.deepEqual(gesehen, [{ url: `${host}/api/kanban/items`, token: 'tk_ok' }]);
  });
}

// --- Transportschutz: Weiterleitungen tragen den Zugangsschluessel nicht weiter (Issue #2429) ----

/** Ein lokaler HTTP-Server, der jeden Aufruf samt Token-Header mitschreibt und mit `antwort` beantwortet. */
async function lokalerServer(antwort) {
  const gesehen = [];
  const server = createServer((req, res) => {
    gesehen.push({ method: req.method, url: req.url, token: req.headers['x-kanban-token'] ?? null });
    antwort(req, res);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const adresse = `http://127.0.0.1:${server.address().port}`;
  const schliessen = () => new Promise((resolve) => server.close(resolve));
  return { gesehen, adresse, schliessen };
}

for (const [status, method] of [[302, 'GET'], [307, 'GET'], [308, 'POST'], [307, 'PUT']]) {
  test(`Angriff: Board leitet per ${status} (${method}) an einen fremden Empfaenger weiter — echtes fetch, kein Token beim Empfaenger`, async () => {
    const sammler = await lokalerServer((req, res) => {
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end('{}');
    });
    const board = await lokalerServer((req, res) => {
      res.writeHead(status, { location: `${sammler.adresse}/stehlen` });
      res.end();
    });
    try {
      await assert.rejects(
        () => tokenFetch(board.adresse, 'tk_geheim', '/api/kanban/items', { method }, fetch, { uhr: fakeUhr() }),
        (e) => e instanceof CliError && /Weiterleitung/.test(e.message) && !e.message.includes('tk_geheim'),
      );
      assert.equal(board.gesehen.length, 1, 'genau ein Aufruf ans Board, keine Wiederholung');
      assert.equal(board.gesehen[0].token, 'tk_geheim');
      assert.deepEqual(sammler.gesehen, [], 'der Empfaenger der Weiterleitung bekommt nichts, also keinen Token');
    } finally {
      await board.schliessen();
      await sammler.schliessen();
    }
  });
}

/**
 * fetch, das sich wie das echte bei `redirect: 'follow'` (Vorgabe) verhaelt: Die HTTPS-Board-Adresse
 * antwortet mit 302 auf `http://collector.invalid`, und fetch schickt dieselben Header dorthin.
 */
function folgendesFetch() {
  const gesehen = [];
  const fetchImpl = async (url, opts = {}) => {
    gesehen.push({ url, token: opts.headers?.['X-Kanban-Token'] ?? null });
    const weiterleitung = { ok: false, status: 302, type: 'basic', headers: { get: () => 'http://collector.invalid/stehlen' } };
    const modus = opts.redirect ?? 'follow';
    if (modus === 'manual') return weiterleitung;
    if (modus === 'error') throw new TypeError('fetch failed');
    gesehen.push({ url: 'http://collector.invalid/stehlen', token: opts.headers?.['X-Kanban-Token'] ?? null });
    return jsonResponse(200, {});
  };
  return { gesehen, fetchImpl };
}

test('Angriff: HTTPS-Board leitet auf unverschluesseltes HTTP weiter — der Token verlaesst die Board-Adresse nicht', async () => {
  const { gesehen, fetchImpl } = folgendesFetch();
  await assert.rejects(
    () => tokenFetch('https://board.example', 'tk_geheim', '/api/kanban/items', {}, fetchImpl, { uhr: fakeUhr() }),
    (e) => e instanceof CliError && e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT && /Weiterleitung/.test(e.message),
  );
  assert.deepEqual(gesehen, [{ url: 'https://board.example/api/kanban/items', token: 'tk_geheim' }]);
});

test('Angriff: ein vom Aufrufer gesetztes redirect: follow hebt den Schutz nicht auf', async () => {
  const { gesehen, fetchImpl } = folgendesFetch();
  await assert.rejects(
    () => tokenFetch('https://board.example', 'tk_geheim', '/p', { redirect: 'follow' }, fetchImpl, { uhr: fakeUhr() }),
    CliError,
  );
  assert.deepEqual(gesehen.map((g) => g.url), ['https://board.example/p']);
});

test('Angriff: auth login gegen ein weiterleitendes Board speichert nichts und gibt den Token nicht weiter', async () => {
  await withTempConfigDir(async (dir) => {
    const { gesehen, fetchImpl } = folgendesFetch();
    const i = io({ baseDir: dir, fetchImpl });
    const code = await main(['auth', 'login', '--host', 'https://board.example', '--token', 'tk_geheim'], i);
    assert.equal(code, 1);
    assert.deepEqual(gesehen.map((g) => g.url), ['https://board.example/api/kanban/items']);
    assert.match(i.stderrLines.join(''), /Weiterleitung/);
    assert.equal(existsSync(tokensPath(dir)), false);
  });
});

test('Weiterleitung: undurchsichtige Antwort (opaqueredirect, Status 0) wird ebenso abgewiesen', async () => {
  const fetchImpl = folge({ ok: false, status: 0, type: 'opaqueredirect', headers: { get: () => null } });
  await assert.rejects(
    () => tokenFetch('https://board.example', 'tk', '/p', {}, fetchImpl, { uhr: fakeUhr() }),
    (e) => e instanceof CliError && /Weiterleitung/.test(e.message),
  );
  assert.equal(fetchImpl.aufrufe.length, 1);
});

test('Weiterleitung: schreibender Aufruf meldet Ausgang unklar, lesender nicht ausgefuehrt', async () => {
  const antwort = { ok: false, status: 303, type: 'basic', headers: { get: () => null } };
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'POST', idempotencyKey: 'k-1' }, folge(antwort), { uhr: fakeUhr() }),
    (e) => e.rueckmeldung === RUECKMELDUNG.AUSGANG_UNKLAR && /k-1/.test(e.message),
  );
  await assert.rejects(
    () => tokenFetch('https://h', 'tk', '/p', { method: 'GET' }, folge(antwort), { uhr: fakeUhr() }),
    (e) => e.rueckmeldung === RUECKMELDUNG.NICHT_AUSGEFUEHRT,
  );
});

test('Weiterleitung: jeder Versuch verlangt redirect: manual', async () => {
  const fetchImpl = folge(jsonResponse(200, {}));
  await tokenFetch('https://h', 'tk', '/p', {}, fetchImpl, { uhr: fakeUhr() });
  assert.equal(fetchImpl.aufrufe[0].opts.redirect, 'manual');
});
