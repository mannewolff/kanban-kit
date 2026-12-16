import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  nightRunsApi,
  type NightRunModels,
  type NightRunRework,
  type NightRunSubmission,
  type ReleasePreparationView,
  type RunnerJetzt,
  type Wartegruende,
} from './nightRuns'

function spyFetch(body = '{}') {
  return vi.spyOn(globalThis, 'fetch').mockResolvedValue({
    ok: true,
    status: 200,
    statusText: 'OK',
    text: () => Promise.resolve(body),
  } as Response)
}

function lastCall(fetchSpy: ReturnType<typeof spyFetch>) {
  const [url, init] = fetchSpy.mock.calls[fetchSpy.mock.calls.length - 1]
  return { url, method: init?.method, body: init?.body }
}

const lauf: NightRunSubmission = {
  startedAt: '2026-08-31T22:00:00Z',
  mode: 'IMPLEMENTATION',
  durationMs: 1234,
  processedCount: 1,
  skippedCount: 0,
  unparsedCount: 0,
  items: [
    {
      cardNumber: 721,
      title: 'Persistenz',
      state: 'RED',
      errorClass: 'CHECKS_RED',
      excerpt: 'mvn verify rot',
    },
  ],
}

afterEach(() => vi.restoreAllMocks())

describe('nightRunsApi', () => {
  it('submit ruft POST /api/projects/{id}/night-runs mit den Laeufen', async () => {
    const f = spyFetch(JSON.stringify([{ startedAt: '2026-08-31T22:00:00Z', created: true }]))
    const ergebnis = await nightRunsApi.submit(4, [lauf])
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ runs: [lauf] })
    expect(ergebnis).toEqual([{ startedAt: '2026-08-31T22:00:00Z', created: true }])
  })

  it('list ruft GET /api/projects/{id}/night-runs und liefert die geparste Antwort', async () => {
    const f = spyFetch(
      JSON.stringify([
        {
          id: 11,
          startedAt: '2026-08-31T22:00:00Z',
          mode: 'IMPLEMENTATION',
          durationMs: 1234,
          processedCount: 1,
          skippedCount: 0,
          unparsedCount: 0,
          createdAt: '2026-09-01T06:00:00Z',
          items: [{ id: 21, cardNumber: 721, title: 'Persistenz', state: 'GREEN' }],
        },
      ]),
    )
    const laeufe = await nightRunsApi.list(4)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs')
    expect(c.method).toBeUndefined()
    expect(laeufe).toHaveLength(1)
    expect(laeufe[0].items[0].cardNumber).toBe(721)
  })

  it('submit traegt die Angaben eines festgefahrenen Pakets mit (Issue #1551)', async () => {
    const festgefahren: NightRunSubmission = {
      ...lauf,
      items: [
        {
          cardNumber: 722,
          title: 'Festgefahren',
          state: 'RED',
          errorClass: 'STUCK',
          durationMs: 1_200_000,
          stuck: { check: 'mvn verify', attempts: 3, sessionLimitMs: 3_600_000 },
        },
      ],
    }
    const f = spyFetch('[]')

    await nightRunsApi.submit(4, [festgefahren])

    const gesendet = JSON.parse(String(lastCall(f).body)) as { runs: NightRunSubmission[] }
    expect(gesendet.runs[0].items[0].stuck).toEqual({
      check: 'mvn verify',
      attempts: 3,
      sessionLimitMs: 3_600_000,
    })
  })

  it('submit traegt die drei Angaben einer gleichzeitigen Nacht flach am Paket mit (Issue #1878)', async () => {
    const gleichzeitig: NightRunSubmission = {
      ...lauf,
      items: [
        { cardNumber: 722, title: 'Gleichzeitig', state: 'GREEN', concurrent: true, checkWaitMs: 776_000, deferredAtMerge: true },
        { cardNumber: 723, title: 'Uebergangen', state: 'GREY', concurrent: false, deferredAtMerge: false },
      ],
    }
    const f = spyFetch('[]')

    await nightRunsApi.submit(4, [gleichzeitig])

    const gesendet = JSON.parse(String(lastCall(f).body)) as { runs: NightRunSubmission[] }
    expect(gesendet.runs[0].items[0]).toMatchObject({ concurrent: true, checkWaitMs: 776_000, deferredAtMerge: true })
    expect(gesendet.runs[0].items[1]).toMatchObject({ concurrent: false, deferredAtMerge: false })
    expect(gesendet.runs[0].items[1]).not.toHaveProperty('checkWaitMs')
  })

  it('list liefert Angaben und geschaetzte gesparte Zeit eines festgefahrenen Pakets (Issue #1551)', async () => {
    const stuck = { check: 'mvn verify', error: null, attempts: 3, sessionLimitMs: 3_600_000, sessionId: null }
    spyFetch(
      JSON.stringify([
        {
          id: 12,
          startedAt: '2026-10-09T22:00:00Z',
          mode: 'IMPLEMENTATION',
          items: [
            { id: 31, cardNumber: 722, state: 'RED', errorClass: 'STUCK', stuck, estimatedSavedMs: 2_400_000 },
            { id: 32, cardNumber: 723, state: 'GREEN', errorClass: null, stuck: null, estimatedSavedMs: null },
          ],
        },
      ]),
    )

    const [festgefahren] = await nightRunsApi.list(4)

    expect(festgefahren.items[0].stuck).toEqual(stuck)
    expect(festgefahren.items[0].estimatedSavedMs).toBe(2_400_000)
    expect(festgefahren.items[1].stuck).toBeNull()
    expect(festgefahren.items[1].estimatedSavedMs).toBeNull()
  })

  it('errorClassCounts ruft GET /api/projects/{id}/night-runs/error-class-counts', async () => {
    const f = spyFetch(JSON.stringify({ CHECKS_RED: 2 }))
    const zahlen = await nightRunsApi.errorClassCounts(4)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs/error-class-counts')
    expect(c.method).toBeUndefined()
    expect(zahlen.CHECKS_RED).toBe(2)
  })

  it('anlaeufeDerKarte ruft GET /api/projects/{id}/night-runs/items?cardNumber={n}', async () => {
    const f = spyFetch(
      JSON.stringify([
        {
          startedAt: '2026-09-02T22:00:00Z',
          mode: 'CHAIN',
          kind: 'NIGHT',
          state: 'GREEN',
          errorClass: null,
          durationMs: 1000,
          commitHash: null,
          usage: null,
        },
      ]),
    )
    const anlaeufe = await nightRunsApi.anlaeufeDerKarte(4, 968)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs/items?cardNumber=968')
    expect(c.method).toBeUndefined()
    expect(anlaeufe[0].usage).toBeNull()
    expect(anlaeufe[0].kind).toBe('NIGHT')
  })

  it('progress ruft GET /api/projects/{id}/night-runs/{runId}/progress', async () => {
    const f = spyFetch(
      JSON.stringify({
        zuordnung: 'OK',
        ketten: [],
        pakete: [{ karte: { number: 1376, title: 'API', boardId: 3 }, zustand: 'IN_UMSETZUNG' }],
        unbekannt: [],
        unbekanntOhneAusweis: false,
        offeneFragen: [],
      }),
    )
    const fortschritt = await nightRunsApi.progress(4, 77)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs/77/progress')
    expect(c.method).toBeUndefined()
    expect(fortschritt.pakete[0].zustand).toBe('IN_UMSETZUNG')
  })

  it('kettenstand ruft GET /api/cards/{cardId}/night-chain und liefert den Stand (Issue #1453)', async () => {
    const f = spyFetch(
      JSON.stringify({
        ziel: 'UMSETZUNG',
        pruefer: 2,
        zielErreicht: false,
        grenze: null,
        stationen: [{ station: 'REVIEW', zustand: 'LAEUFT', text: 'läuft (2 Prüfer)', grund: null }],
        uebernommen: true,
        planReviewVorhanden: false,
        lauf: '2026-10-05T01:00:00Z',
      }),
    )
    const stand = await nightRunsApi.kettenstand(812)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/812/night-chain')
    expect(c.method).toBeUndefined()
    expect(stand.stationen[0]).toEqual({
      station: 'REVIEW',
      zustand: 'LAEUFT',
      text: 'läuft (2 Prüfer)',
      grund: null,
    })
    expect(stand.uebernommen).toBe(true)
  })

  it('heuteNacht ruft GET /api/projects/{id}/night-runs/tonight und liefert die Karten (Issue #1455)', async () => {
    const karte = {
      number: 1420,
      title: '[Fachlich] Export als CSV',
      boardName: 'Entwicklung',
      start: 'FACHPLAN',
      ziel: 'UMSETZUNG',
      pruefer: 2,
    }
    const f = spyFetch(JSON.stringify([karte]))
    const karten = await nightRunsApi.heuteNacht(4)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs/tonight')
    expect(c.method).toBeUndefined()
    expect(karten).toEqual([karte])
  })

  it('jetzt ruft GET /api/projects/{id}/night-runs/now und liefert die Lage des Runners (Issue #1729)', async () => {
    const lage: RunnerJetzt = {
      state: 'AKTIV',
      runs: [
        {
          runId: 312,
          mode: 'CHAIN',
          startedAt: '2026-10-13T22:39:12Z',
          tokenName: 'runner',
          lastReportAt: '2026-10-13T23:05:00Z',
          state: 'LAEUFT',
          stages: [
            {
              cardNumber: 1665,
              stage: 'VORBEREITUNG',
              startedAt: '2026-10-13T22:41:07Z',
              deadline: null,
              step: 'WAITING_FOR_IMPLEMENTATION',
              holdsImplementation: true,
            },
          ],
          lastStage: null,
        },
      ],
      lastRun: {
        runId: 311,
        mode: 'IMPLEMENTATION',
        startedAt: '2026-10-13T22:39:12Z',
        endedAt: '2026-10-13T22:39:14Z',
        outcome: 'NO_WORK',
        noWorkReason: 'Umsetzung belegt',
      },
    }
    const f = spyFetch(JSON.stringify(lage))
    const antwort = await nightRunsApi.jetzt(4)
    const c = lastCall(f)
    expect(c.url).toBe('/api/projects/4/night-runs/now')
    expect(c.method).toBeUndefined()
    expect(antwort).toEqual(lage)
  })

  it('wartegrund ruft GET /api/cards/{id}/night-wait und liefert die Gründe (Issue #1730)', async () => {
    const gruende: Wartegruende = {
      runReasons: [{ code: 'BELEGT', since: null, stage: 'VORBEREITUNG', runMode: 'CHAIN', cardNumber: 1665 }],
      cardReasons: [{ code: 'DEPENDENCY', kind: null, cardNumbers: [1698], paths: [], text: 'Abhaengigkeit' }],
      packagesAhead: null,
      notes: [{ code: 'NICHT_BEWERTET', assessedAt: null }],
      startable: false,
    }
    const f = spyFetch(JSON.stringify(gruende))
    const antwort = await nightRunsApi.wartegrund(77)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/77/night-wait')
    expect(c.method).toBeUndefined()
    expect(antwort).toEqual(gruende)
  })

  it('list liefert die Morgenmeldung eines Laufs und null ohne Meldung (Issue #1458)', async () => {
    const meldung: ReleasePreparationView = {
      result: 'RED',
      commitHash: 'b2ae30f6',
      version: '1.4.0',
      redCheck: 'mvn verify',
      pending: [],
      receivedAt: '2026-10-06T05:12:00Z',
      cards: [
        { number: 1449, title: 'Stufenleiste' },
        { number: 9999, title: null },
      ],
      redCards: [{ number: 1449, title: 'Stufenleiste' }],
    }
    spyFetch(
      JSON.stringify([
        { id: 11, items: [], releasePreparation: meldung },
        { id: 12, items: [], releasePreparation: null },
      ]),
    )
    const laeufe = await nightRunsApi.list(4)
    expect(laeufe[0].releasePreparation).toEqual(meldung)
    expect(laeufe[1].releasePreparation).toBeNull()
  })

  it('progress reicht einen Fehler des Servers durch', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue({
      ok: false,
      status: 404,
      statusText: 'Not Found',
      text: () => Promise.resolve(JSON.stringify({ detail: 'Lauf nicht gefunden' })),
    } as Response)
    await expect(nightRunsApi.progress(4, 77)).rejects.toMatchObject({
      status: 404,
      detail: 'Lauf nicht gefunden',
    })
  })

  it('rework ruft GET /api/boards/{boardId}/night-run-rework und liefert den typisierten Aufbau', async () => {
    const antwort: NightRunRework = {
      dataSince: '2026-08-01T22:00:00Z',
      runsInPeriod: true,
      packages: { dataSince: '2026-08-01T22:00:00Z', affected: 1, processed: 14, cards: [{ number: 1712, title: 'Endpunkt', count: 2 }] },
      documents: { dataSince: '2026-10-01T22:00:00Z', affected: 0, processed: 6, cards: [] },
      weeks: [
        {
          weekStart: '2026-10-08T06:00:00Z',
          packages: { state: 'QUOTE', affected: 1, processed: 14 },
          documents: { state: 'KEINE_DATEN', affected: 0, processed: 0 },
        },
      ],
    }
    const f = spyFetch(JSON.stringify(antwort))
    const ergebnis = await nightRunsApi.rework(9)
    const c = lastCall(f)
    expect(c.url).toBe('/api/boards/9/night-run-rework')
    expect(c.method).toBeUndefined()
    expect(ergebnis).toEqual(antwort)
  })

  it('models ruft GET /api/boards/{boardId}/night-run-models und liefert den typisierten Aufbau', async () => {
    const antwort: NightRunModels = {
      dataSince: '2026-08-01T22:00:00Z',
      lastTwelveWeeks: false,
      withoutModel: 3,
      attemptsInPeriod: 12,
      stages: [
        {
          stage: 'REVIEW',
          rows: [
            {
              model: 'claude-opus-5-5',
              effort: 'medium',
              attempts: 12,
              succeeded: 9,
              enoughData: true,
              costMedianUsd: 1.25,
              costFrom: 9,
              modelTimeMedianMs: 95000,
              modelTimeFrom: 12,
              packageDurationMedianMs: null,
              packageDurationFrom: 0,
              packages: 0,
            },
          ],
        },
        {
          stage: 'UMSETZUNG',
          rows: [
            {
              model: 'claude-opus-5-5',
              effort: null,
              attempts: 14,
              succeeded: 11,
              enoughData: true,
              costMedianUsd: 2.5,
              costFrom: 14,
              modelTimeMedianMs: 180000,
              modelTimeFrom: 14,
              packageDurationMedianMs: 1500000,
              packageDurationFrom: 9,
              packages: 12,
            },
          ],
        },
      ],
    }
    const f = spyFetch(JSON.stringify(antwort))
    const ergebnis = await nightRunsApi.models(9)
    const c = lastCall(f)
    expect(c.url).toBe('/api/boards/9/night-run-models')
    expect(c.method).toBeUndefined()
    expect(ergebnis).toEqual(antwort)
  })
})
