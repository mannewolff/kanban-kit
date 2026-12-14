import { act, renderHook, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { boardsApi, type Board } from '../api/boards'
import { ApiError } from '../api/client'
import { dashboardApi, type AgingWip, type BoardDashboardKpis, type BoardFlow, type CodeAnalysisView, type DeliveryView, type EpicForecast } from '../api/dashboard'
import { epicsApi, type Epic } from '../api/epics'
import { nightRunsApi, type NightRunModels, type NightRunRework, type NightRunView } from '../api/nightRuns'
import { publishOrdersApi, type PublishOrder } from '../api/publishOrders'
import { vorhabenKostenApi, type VorhabenKostenView } from '../api/vorhabenKosten'
import { useLeitstandDaten } from './useLeitstandDaten'

vi.mock('../api/boards', () => ({ boardsApi: { get: vi.fn() } }))
vi.mock('../api/dashboard', () => ({ dashboardApi: { get: vi.fn(), flow: vi.fn(), aging: vi.fn(), epicForecast: vi.fn(), delivery: vi.fn(), codeAnalysis: vi.fn() } }))
vi.mock('../api/epics', () => ({ epicsApi: { list: vi.fn() } }))
vi.mock('../api/nightRuns', () => ({ nightRunsApi: { list: vi.fn(), errorClassCounts: vi.fn(), rework: vi.fn(), models: vi.fn() } }))
vi.mock('../api/publishOrders', () => ({ publishOrdersApi: { listByBoard: vi.fn() } }))
vi.mock('../api/vorhabenKosten', () => ({ vorhabenKostenApi: { jeBoard: vi.fn() } }))

const m = {
  board: boardsApi.get as ReturnType<typeof vi.fn>,
  kpis: dashboardApi.get as ReturnType<typeof vi.fn>,
  fluss: dashboardApi.flow as ReturnType<typeof vi.fn>,
  alter: dashboardApi.aging as ReturnType<typeof vi.fn>,
  prognose: dashboardApi.epicForecast as ReturnType<typeof vi.fn>,
  auslieferung: dashboardApi.delivery as ReturnType<typeof vi.fn>,
  codeanalyse: dashboardApi.codeAnalysis as ReturnType<typeof vi.fn>,
  epics: epicsApi.list as ReturnType<typeof vi.fn>,
  laeufe: nightRunsApi.list as ReturnType<typeof vi.fn>,
  klassen: nightRunsApi.errorClassCounts as ReturnType<typeof vi.fn>,
  nacharbeit: nightRunsApi.rework as ReturnType<typeof vi.fn>,
  modelle: nightRunsApi.models as ReturnType<typeof vi.fn>,
  kosten: vorhabenKostenApi.jeBoard as ReturnType<typeof vi.fn>,
  veroeffentlichung: publishOrdersApi.listByBoard as ReturnType<typeof vi.fn>,
}

const board = (extra: Partial<Board> = {}): Board => ({
  id: 1,
  projectId: 5,
  name: 'Entwicklung',
  createdAt: '2026-09-01T00:00:00Z',
  columns: [],
  ...extra,
})

const kpis = (): BoardDashboardKpis => ({
  columnDwell: [],
  throughput: [{ weekStart: '2026-06-01T09:00:00Z', doneCount: 10 }],
  avgLeadTimeSeconds: 276_480,
  leadTimeSampleCount: 86,
  avgImplementationSeconds: 53_280,
  implementationSampleCount: 61,
  implementationWeekly: [],
  outliers: [],
})

const fluss = (): BoardFlow => ({
  days: [{ date: '2026-10-15', known: true, backlog: 4, ready: 2, inProgress: 1, inReview: 3, done: 5 }],
  dataSince: null,
})

const prognose = (): EpicForecast => ({
  throughputDays: 12,
  epics: [
    {
      id: 42,
      number: 1782,
      title: 'Leitstand-Prognose',
      state: 'FORECAST',
      total: 14,
      finished: 2,
      open: 12,
      p50: '2026-10-21',
      p85: '2026-10-24',
      earliest: false,
      pendingDocuments: [],
      otherEpicsSharing: 0,
    },
  ],
})

const alter = (): AgingWip => ({
  ready: { comparisonCount: 0, thresholdSeconds: null, cards: [] },
  inProgress: { comparisonCount: 0, thresholdSeconds: null, cards: [] },
  inReview: {
    comparisonCount: 6,
    thresholdSeconds: 86_400,
    cards: [{ id: 3, number: 1712, title: 'Endpunkt', ageSeconds: 172_800, ageIsMinimum: false, overThreshold: true }],
  },
})

const auslieferung = (): DeliveryView => ({
  hasReports: true,
  dataSince: null,
  deploymentCount: 4,
  leadTimeMedianSeconds: 7200,
  changeFailurePercent: 20,
  timeToRestoreMedianSeconds: null,
  outageSince: null,
  weeks: [{ weekStart: '2026-10-10T12:00:00Z', successCount: 4, failureCount: 1 }],
})

const codeanalyse = (): CodeAnalysisView => ({
  hasMeasurements: true,
  dataSince: null,
  weeks: [
    {
      weekStart: '2026-11-23T00:00:00Z',
      countingMeasurements: 0,
      cards: null,
      before: null,
      final: null,
      reductionPercent: null,
      notCounting: [{ reason: 'no-measurement', count: 1 }],
    },
  ],
})

const epic = (id: number, title: string): Epic => ({
  id,
  number: id,
  title,
  description: null,
  shortcode: null,
  done: 1,
  total: 3,
  memberNumbers: [],
  rootNumbers: [],
  requirementCardNumber: null,
})

const lauf = (id: number, startedAt: string): NightRunView => ({
  id,
  startedAt,
  mode: 'CHAIN',
  durationMs: 15_120_000,
  processedCount: 3,
  skippedCount: 0,
  unparsedCount: 0,
  unparsedSample: null,
  createdAt: startedAt,
  origin: 'TOKEN',
  tokenName: 'kette',
  complete: true,
  updatedAt: null,
  usage: null,
  noWorkReason: null,
  abortReason: null,
  budget: null,
  releasePreparation: null,
  outcome: { abortReason: null, verdict: 'SUCCEEDED', decisiveItem: null, noWorkReason: null },
  items: [],
})

const nacharbeit = (): NightRunRework => ({
  dataSince: '2026-07-01T22:00:00Z',
  runsInPeriod: true,
  packages: { dataSince: '2026-07-01T22:00:00Z', affected: 2, processed: 14, cards: [] },
  documents: { dataSince: '2026-07-01T22:00:00Z', affected: 1, processed: 6, cards: [] },
  weeks: [],
})

const modelle = (): NightRunModels => ({
  dataSince: '2026-08-01T22:00:00Z',
  lastTwelveWeeks: true,
  withoutModel: 0,
  attemptsInPeriod: 0,
  stages: [],
})

const kosten = (): VorhabenKostenView[] => [
  {
    epicId: 42,
    number: 1782,
    archiviert: false,
    laufend: {
      hatDokumentOderPaket: true,
      bisher: 4,
      unvollstaendig: false,
      voraussage: { art: 'PAKETE', typisch: 16, unten: 12, oben: 24, paketzahl: 8, ohneStufe: 0 },
      zuWenigDaten: null,
    },
    abschluss: null,
  },
]

const auftrag = (teil: Partial<PublishOrder> = {}): PublishOrder => ({
  id: '42',
  runId: 'lauf-a',
  commit: '3f2c1a9e7b55',
  mergeProduction: false,
  requestedAt: '2026-12-11T20:00:00Z',
  expiresAt: '2999-12-31T00:00:00Z',
  state: 'open',
  reason: null,
  text: null,
  confirmation: null,
  creatorAccess: 'KIT',
  projectId: 5,
  projectName: 'Leitstand',
  boardId: 1,
  boardName: 'Produkt',
  ...teil,
})

/** Ein Versprechen, das der Test von Hand einlöst — für die Zustände vor der Antwort. */
function offen<T>() {
  let einloesen: (wert: T) => void = () => undefined
  let ablehnen: (fehler: unknown) => void = () => undefined
  const versprechen = new Promise<T>((resolve, reject) => {
    einloesen = resolve
    ablehnen = reject
  })
  return { versprechen, einloesen: (wert: T) => einloesen(wert), ablehnen: (fehler: unknown) => ablehnen(fehler) }
}

beforeEach(() => {
  vi.clearAllMocks()
  m.board.mockResolvedValue(board())
  m.kpis.mockResolvedValue(kpis())
  m.fluss.mockResolvedValue(fluss())
  m.alter.mockResolvedValue(alter())
  m.prognose.mockResolvedValue(prognose())
  m.auslieferung.mockResolvedValue(auslieferung())
  m.codeanalyse.mockResolvedValue(codeanalyse())
  m.epics.mockResolvedValue([epic(1, 'Nachtlauf-Auswertung')])
  m.laeufe.mockResolvedValue([lauf(1, '2026-09-10T21:00:00Z'), lauf(3, '2026-09-14T21:10:00Z')])
  m.klassen.mockResolvedValue({ CHECKS_RED: 11 })
  m.nacharbeit.mockResolvedValue(nacharbeit())
  m.modelle.mockResolvedValue(modelle())
  m.kosten.mockResolvedValue(kosten())
  m.veroeffentlichung.mockResolvedValue([auftrag()])
})

describe('useLeitstandDaten — Board-ID', () => {
  it('lädt Board, Kennzahlen und Vorhaben zu einer gültigen ID', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.validId).toBe(true)
    expect(result.current.board).toEqual({ art: 'laedt' })
    await waitFor(() => expect(result.current.board).toEqual({ art: 'da', wert: board() }))
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
    expect(result.current.epics).toEqual({ art: 'da', wert: [epic(1, 'Nachtlauf-Auswertung')] })
    expect(m.board).toHaveBeenCalledWith(7)
    expect(m.kpis).toHaveBeenCalledWith(7)
    expect(m.epics).toHaveBeenCalledWith(7)
  })

  it.each([
    ['keine ID', undefined],
    ['eine leere ID', ''],
    ['eine nicht-numerische ID', 'abc'],
    ['die Null', '0'],
    ['eine negative ID', '-3'],
  ])('meldet %s als ungültig und ruft nichts ab', (_name, boardId) => {
    const { result } = renderHook(() => useLeitstandDaten(boardId))
    expect(result.current.validId).toBe(false)
    expect(result.current.board).toEqual({ art: 'laedt' })
    expect(m.board).not.toHaveBeenCalled()
    expect(m.kpis).not.toHaveBeenCalled()
    expect(m.epics).not.toHaveBeenCalled()
    expect(m.laeufe).not.toHaveBeenCalled()
    expect(m.nacharbeit).not.toHaveBeenCalled()
    expect(m.modelle).not.toHaveBeenCalled()
    expect(m.fluss).not.toHaveBeenCalled()
    expect(m.alter).not.toHaveBeenCalled()
    expect(m.prognose).not.toHaveBeenCalled()
    expect(m.auslieferung).not.toHaveBeenCalled()
    expect(m.codeanalyse).not.toHaveBeenCalled()
    expect(m.veroeffentlichung).not.toHaveBeenCalled()
  })

  it('lädt zu einer neuen Board-ID neu und beginnt dabei wieder beim Laden', async () => {
    const zweites = offen<Board>()
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.board).toEqual({ art: 'da', wert: board() }))

    m.board.mockReturnValue(zweites.versprechen)
    rerender('8')
    expect(result.current.board).toEqual({ art: 'laedt' })
    expect(m.board).toHaveBeenLastCalledWith(8)
    expect(m.kpis).toHaveBeenLastCalledWith(8)
    expect(m.epics).toHaveBeenLastCalledWith(8)
    expect(m.kosten).toHaveBeenLastCalledWith(8)

    await act(async () => {
      zweites.einloesen(board({ id: 8, name: 'Zweites' }))
    })
    expect(result.current.board).toEqual({ art: 'da', wert: board({ id: 8, name: 'Zweites' }) })
  })

  it('verwirft eine Antwort, die erst nach dem Wechsel der Board-ID eintrifft', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })

    m.board.mockResolvedValue(board({ id: 8, name: 'Zweites' }))
    rerender('8')
    await waitFor(() => expect(result.current.board).toEqual({ art: 'da', wert: board({ id: 8, name: 'Zweites' }) }))

    await act(async () => {
      erstes.einloesen(board({ id: 7, name: 'Erstes' }))
    })
    expect(result.current.board).toEqual({ art: 'da', wert: board({ id: 8, name: 'Zweites' }) })
  })

  it('verwirft auch einen Fehler, der erst nach dem Wechsel der Board-ID eintrifft', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })

    m.board.mockResolvedValue(board({ id: 8, name: 'Zweites' }))
    rerender('8')
    await waitFor(() => expect(result.current.board).toEqual({ art: 'da', wert: board({ id: 8, name: 'Zweites' }) }))

    await act(async () => {
      erstes.ablehnen(new Error('Netz'))
    })
    expect(result.current.board).toEqual({ art: 'da', wert: board({ id: 8, name: 'Zweites' }) })
  })
})

describe('useLeitstandDaten — Läufe am Projekt des Boards', () => {
  it('holt Läufe und Fehlerklassen erst, wenn das Projekt bekannt ist', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.projectId).toBeNull()
    expect(m.laeufe).not.toHaveBeenCalled()
    expect(m.klassen).not.toHaveBeenCalled()

    await act(async () => {
      erstes.einloesen(board({ projectId: 42 }))
    })
    expect(result.current.projectId).toBe(42)
    await waitFor(() => expect(m.laeufe).toHaveBeenCalledWith(42))
    expect(m.klassen).toHaveBeenCalledWith(42)
    await waitFor(() => expect(result.current.klassen).toEqual({ art: 'da', wert: { CHECKS_RED: 11 } }))
  })

  it('leitet Liste, jüngsten Lauf und Vorhaben-Liste aus den geladenen Zuständen ab', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.liste).toBeNull()
    expect(result.current.juengster).toBeNull()
    expect(result.current.epicListe).toEqual([])

    await waitFor(() => expect(result.current.liste).toHaveLength(2))
    expect(result.current.juengster).toEqual(lauf(3, '2026-09-14T21:10:00Z'))
    expect(result.current.epicListe).toEqual([epic(1, 'Nachtlauf-Auswertung')])
  })

  it('lässt den jüngsten Lauf ohne aufbewahrten Run offen, die Liste aber leer statt fehlend', async () => {
    m.laeufe.mockResolvedValue([])
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.liste).toEqual([]))
    expect(result.current.juengster).toBeNull()
  })
})

describe('useLeitstandDaten — Nacharbeit (Issue #1760)', () => {
  it('lädt die Nacharbeit zum Board, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.nacharbeit).toEqual({ art: 'laedt' })
    expect(m.nacharbeit).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.nacharbeit).toEqual({ art: 'da', wert: nacharbeit() }))
  })

  it('lädt zu einer neuen Board-ID die Nacharbeit neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.nacharbeit.art).toBe('da'))
    rerender('8')
    expect(m.nacharbeit).toHaveBeenLastCalledWith(8)
  })

  it.each([
    ['403 als „ohne Recht"', new ApiError(403, 'Forbidden'), { art: 'ohneRecht' }],
    ['404 ohne Sonderregel als Fehler', new ApiError(404, 'Not Found'), { art: 'fehler' }],
    ['einen anderen Fehler als Fehler', new Error('Netz'), { art: 'fehler' }],
  ])('deutet %s', async (_name, fehler, erwartet) => {
    m.nacharbeit.mockRejectedValue(fehler)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.nacharbeit).toEqual(erwartet))
  })
})

describe('useLeitstandDaten — Modelle (Issue #1949)', () => {
  it('lädt den Modellvergleich zum Board, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.modelle).toEqual({ art: 'laedt' })
    expect(m.modelle).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.modelle).toEqual({ art: 'da', wert: modelle() }))
  })

  it('lädt zu einer neuen Board-ID den Modellvergleich neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.modelle.art).toBe('da'))
    rerender('8')
    expect(m.modelle).toHaveBeenLastCalledWith(8)
  })

  it.each([
    ['403 als „ohne Recht"', new ApiError(403, 'Forbidden'), { art: 'ohneRecht' }],
    ['einen anderen Fehler als Fehler', new Error('Netz'), { art: 'fehler' }],
  ])('deutet %s, ohne die Nacharbeit zu berühren', async (_name, fehler, erwartet) => {
    m.modelle.mockRejectedValue(fehler)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.modelle).toEqual(erwartet))
    expect(result.current.nacharbeit).toEqual({ art: 'da', wert: nacharbeit() })
  })
})

describe('useLeitstandDaten — Fluss und Alter in Arbeit (Issue #1778)', () => {
  it('lädt Fluss und Alter zum Board neben den Kennzahlen, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.fluss).toEqual({ art: 'laedt' })
    expect(result.current.alter).toEqual({ art: 'laedt' })
    expect(m.fluss).toHaveBeenCalledWith(7)
    expect(m.alter).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() }))
    await waitFor(() => expect(result.current.alter).toEqual({ art: 'da', wert: alter() }))
  })

  it('lädt zu einer neuen Board-ID Fluss und Alter neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.alter.art).toBe('da'))
    rerender('8')
    expect(m.fluss).toHaveBeenLastCalledWith(8)
    expect(m.alter).toHaveBeenLastCalledWith(8)
  })

  it('lässt bei einem Fehler des Flusses die übrigen Abrufe stehen', async () => {
    m.fluss.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.alter).toEqual({ art: 'da', wert: alter() }))
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })

  it('deutet 403 beim Alter als „ohne Recht" und lässt Fluss und Kennzahlen stehen', async () => {
    m.alter.mockRejectedValue(new ApiError(403, 'Forbidden'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.alter).toEqual({ art: 'ohneRecht' }))
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() }))
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })
})

describe('useLeitstandDaten — Kosten je Vorhaben (Issue #2006)', () => {
  it('lädt die Kosten neben der Prognose sofort zum Board', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.kosten).toEqual({ art: 'da', wert: kosten() }))
    expect(m.kosten).toHaveBeenCalledWith(7)
    expect(result.current.prognose).toEqual({ art: 'da', wert: prognose() })
  })

  it('übernimmt bei 403 das null des Abrufs, ohne die Prognose zu berühren', async () => {
    m.kosten.mockResolvedValue(null)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.kosten).toEqual({ art: 'da', wert: null }))
    expect(result.current.prognose).toEqual({ art: 'da', wert: prognose() })
  })

  it('ruft die Kosten ohne gültige ID nicht ab', () => {
    renderHook(() => useLeitstandDaten('abc'))
    expect(m.kosten).not.toHaveBeenCalled()
  })
})

describe('useLeitstandDaten — Fehler', () => {
  it('deutet 403 als „ohne Recht"', async () => {
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.klassen).toEqual({ art: 'ohneRecht' }))
  })

  it('deutet jeden anderen Fehler als Fehler', async () => {
    m.klassen.mockRejectedValue(new ApiError(500, 'Kaputt'))
    m.kpis.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.kpis).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.klassen).toEqual({ art: 'fehler' }))
  })

  it('lässt Liste und Vorhaben-Liste leer, wenn Läufe und Vorhaben ausfallen', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.epics.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.epics).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(result.current.liste).toBeNull()
    expect(result.current.juengster).toBeNull()
    expect(result.current.epicListe).toEqual([])
  })

  it('verarbeitet eine verspätete Antwort nach dem Verlassen der Seite nicht mehr', async () => {
    const spaet = offen<BoardDashboardKpis>()
    m.kpis.mockReturnValue(spaet.versprechen)
    const { result, unmount } = renderHook(() => useLeitstandDaten('7'))
    unmount()
    await act(async () => {
      spaet.einloesen(kpis())
    })
    expect(result.current.kpis).toEqual({ art: 'laedt' })
  })
})

describe('useLeitstandDaten — Ansicht als XY (Issue #1928, Plan #1914 E16)', () => {
  const verborgen = () => new ApiError(403, 'Forbidden', undefined, undefined, 'vorschau-verborgen')

  it('deutet 403 vorschau-verborgen bei Läufen, Fehlerklassen und Nacharbeit als „vorschauVerborgen“', async () => {
    m.laeufe.mockRejectedValue(verborgen())
    m.klassen.mockRejectedValue(verborgen())
    m.nacharbeit.mockRejectedValue(verborgen())
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.laeufeVerborgen).toBe(true))
    await waitFor(() => expect(result.current.klassen).toEqual({ art: 'vorschauVerborgen' }))
    await waitFor(() => expect(result.current.nacharbeit).toEqual({ art: 'vorschauVerborgen' }))
    expect(result.current.liste).toBeNull()
    expect(result.current.juengster).toBeNull()
    // Was der Admin selbst sehen darf, bleibt.
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })

  it('anderer 403 behält das bisherige Verhalten: still „ohne Recht“, kein Hinweis', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden', undefined, undefined, 'vorschau-nur-lesend'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.klassen).toEqual({ art: 'ohneRecht' }))
    await waitFor(() => expect(result.current.nacharbeit).toEqual({ art: 'ohneRecht' }))
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(result.current.laeufeVerborgen).toBe(false)
    expect(result.current.liste).toBeNull()
  })

  it('meldet geladene Läufe nicht als verborgen', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.liste).not.toBeNull())
    expect(result.current.laeufeVerborgen).toBe(false)
  })
})

describe('useLeitstandDaten — Prognose der Vorhaben (Issue #1828)', () => {
  it('lädt die Prognose sofort mit der Board-ID wie den Fluss, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.prognose).toEqual({ art: 'laedt' })
    expect(m.prognose).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.prognose).toEqual({ art: 'da', wert: prognose() }))
  })

  it('lädt zu einer neuen Board-ID die Prognose neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.prognose.art).toBe('da'))
    rerender('8')
    expect(m.prognose).toHaveBeenLastCalledWith(8)
  })

  it('lässt bei einem Fehler der Prognose die übrigen Abrufe stehen', async () => {
    m.prognose.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.prognose).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() }))
  })
})

describe('useLeitstandDaten — Auslieferung (Issue #1836)', () => {
  it('lädt die Auslieferung sofort mit der Board-ID, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.auslieferung).toEqual({ art: 'laedt' })
    expect(m.auslieferung).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.auslieferung).toEqual({ art: 'da', wert: auslieferung() }))
  })

  it('lädt zu einer neuen Board-ID die Auslieferung neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.auslieferung.art).toBe('da'))
    rerender('8')
    expect(m.auslieferung).toHaveBeenLastCalledWith(8)
  })

  it.each([
    ['403 als „ohne Recht"', new ApiError(403, 'Forbidden'), { art: 'ohneRecht' }],
    ['einen anderen Fehler als Fehler', new Error('Netz'), { art: 'fehler' }],
  ])('deutet %s und lässt die übrigen Abrufe stehen', async (_name, fehler, erwartet) => {
    m.auslieferung.mockRejectedValue(fehler)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.auslieferung).toEqual(erwartet))
    await waitFor(() => expect(result.current.alter).toEqual({ art: 'da', wert: alter() }))
    expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() })
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })
})

describe('useLeitstandDaten — Codeanalyse (Issue #2278)', () => {
  it('lädt die Codeanalyse sofort mit der Board-ID, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.codeanalyse).toEqual({ art: 'laedt' })
    expect(m.codeanalyse).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.codeanalyse).toEqual({ art: 'da', wert: codeanalyse() }))
  })

  it('lädt zu einer neuen Board-ID die Codeanalyse neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.codeanalyse.art).toBe('da'))
    rerender('8')
    expect(m.codeanalyse).toHaveBeenLastCalledWith(8)
  })

  it.each([
    ['403 als „ohne Recht"', new ApiError(403, 'Forbidden'), { art: 'ohneRecht' }],
    ['einen anderen Fehler als Fehler', new Error('Netz'), { art: 'fehler' }],
  ])('deutet %s und lässt die Auslieferung stehen', async (_name, fehler, erwartet) => {
    m.codeanalyse.mockRejectedValue(fehler)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.codeanalyse).toEqual(erwartet))
    await waitFor(() => expect(result.current.auslieferung).toEqual({ art: 'da', wert: auslieferung() }))
  })
})

describe('useLeitstandDaten — Veröffentlichung (Issue #2326)', () => {
  it('ruft ohne gültige Board-ID auch beim Neuladen nichts ab', async () => {
    const { result } = renderHook(() => useLeitstandDaten('abc'))
    await act(() => result.current.veroeffentlichungNeuLaden())
    expect(m.veroeffentlichung).not.toHaveBeenCalled()
    expect(result.current.veroeffentlichung).toEqual({ art: 'laedt' })
  })

  it('lädt die Einträge sofort mit der Board-ID, ohne auf das Projekt zu warten', async () => {
    m.board.mockReturnValue(offen<Board>().versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.veroeffentlichung).toEqual({ art: 'laedt' })
    expect(m.veroeffentlichung).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag()] }))
  })

  it('deutet einen Fehler als Fehler und lässt die übrigen Abrufe stehen', async () => {
    m.veroeffentlichung.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.veroeffentlichung).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.codeanalyse.art).toBe('da'))
  })

  it('lädt auf Wunsch neu und behält die alten Einträge bis zur Antwort', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.veroeffentlichung.art).toBe('da'))
    const zweite = offen<PublishOrder[]>()
    m.veroeffentlichung.mockReturnValue(zweite.versprechen)

    let fertig: Promise<void> = Promise.resolve()
    act(() => {
      fertig = result.current.veroeffentlichungNeuLaden()
    })
    expect(m.veroeffentlichung).toHaveBeenCalledTimes(2)
    expect(m.veroeffentlichung).toHaveBeenLastCalledWith(7)
    expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag()] })

    await act(async () => {
      zweite.einloesen([auftrag({ state: 'confirmed' })])
      await fertig
    })
    expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag({ state: 'confirmed' })] })
  })

  it('reicht einen Fehler beim Neuladen weiter und behält die alten Einträge', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.veroeffentlichung.art).toBe('da'))
    m.veroeffentlichung.mockRejectedValue(new Error('Netz'))
    await act(async () => {
      await expect(result.current.veroeffentlichungNeuLaden()).rejects.toThrow('Netz')
    })
    expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag()] })
  })

  it('verwirft ein Neuladen, das erst nach dem Wechsel der Board-ID antwortet', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.veroeffentlichung.art).toBe('da'))
    const spaet = offen<PublishOrder[]>()
    m.veroeffentlichung.mockReturnValueOnce(spaet.versprechen)
    let fertig: Promise<void> = Promise.resolve()
    act(() => {
      fertig = result.current.veroeffentlichungNeuLaden()
    })

    m.veroeffentlichung.mockResolvedValue([auftrag({ id: '8' })])
    rerender('8')
    await waitFor(() => expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag({ id: '8' })] }))
    await act(async () => {
      spaet.einloesen([auftrag({ id: '7' })])
      await fertig
    })
    expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag({ id: '8' })] })
  })
})
