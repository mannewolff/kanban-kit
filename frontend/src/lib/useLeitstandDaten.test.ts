import { act, renderHook, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { boardsApi, type Board } from '../api/boards'
import { ApiError } from '../api/client'
import { dashboardApi, type BoardDashboardKpis, type BoardFlow, type CodeAnalysisView, type DeliveryView } from '../api/dashboard'
import { epicsApi, type Epic } from '../api/epics'
import { nightRunsApi, type NightRunModels, type NightRunView } from '../api/nightRuns'
import { publishOrdersApi, type PublishOrder, type StandingConsentState } from '../api/publishOrders'
import { useLeitstandDaten } from './useLeitstandDaten'

vi.mock('../api/boards', () => ({ boardsApi: { get: vi.fn() } }))
vi.mock('../api/dashboard', () => ({ dashboardApi: { get: vi.fn(), flow: vi.fn(), delivery: vi.fn(), codeAnalysis: vi.fn() } }))
vi.mock('../api/epics', () => ({ epicsApi: { list: vi.fn() } }))
vi.mock('../api/nightRuns', () => ({ nightRunsApi: { list: vi.fn(), errorClassCounts: vi.fn(), models: vi.fn() } }))
vi.mock('../api/publishOrders', () => ({ publishOrdersApi: { listByBoard: vi.fn(), getStandingConsent: vi.fn() } }))

const m = {
  board: boardsApi.get as ReturnType<typeof vi.fn>,
  kpis: dashboardApi.get as ReturnType<typeof vi.fn>,
  fluss: dashboardApi.flow as ReturnType<typeof vi.fn>,
  auslieferung: dashboardApi.delivery as ReturnType<typeof vi.fn>,
  codeanalyse: dashboardApi.codeAnalysis as ReturnType<typeof vi.fn>,
  epics: epicsApi.list as ReturnType<typeof vi.fn>,
  laeufe: nightRunsApi.list as ReturnType<typeof vi.fn>,
  klassen: nightRunsApi.errorClassCounts as ReturnType<typeof vi.fn>,
  modelle: nightRunsApi.models as ReturnType<typeof vi.fn>,
  veroeffentlichung: publishOrdersApi.listByBoard as ReturnType<typeof vi.fn>,
  zustimmung: publishOrdersApi.getStandingConsent as ReturnType<typeof vi.fn>,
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
  analysisSince: null,
  weeks: [
    {
      weekStart: '2026-11-23T00:00:00Z',
      countingMeasurements: 0,
      cards: null,
      before: null,
      final: null,
      reductionPercent: null,
      notCounting: [{ reason: 'no-measurement', count: 1 }],
      mixed: false,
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

const modelle = (): NightRunModels => ({
  dataSince: '2026-08-01T22:00:00Z',
  lastTwelveWeeks: true,
  withoutModel: 0,
  attemptsInPeriod: 0,
  stages: [],
})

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

const zustimmung = (teil: Partial<StandingConsentState> = {}): StandingConsentState => ({
  approversDefined: true,
  consent: null,
  available: true,
  mayConsent: true,
  mayRevoke: false,
  history: [],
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
  m.auslieferung.mockResolvedValue(auslieferung())
  m.codeanalyse.mockResolvedValue(codeanalyse())
  m.epics.mockResolvedValue([epic(1, 'Nachtlauf-Auswertung')])
  m.laeufe.mockResolvedValue([lauf(1, '2026-09-10T21:00:00Z'), lauf(3, '2026-09-14T21:10:00Z')])
  m.modelle.mockResolvedValue(modelle())
  m.veroeffentlichung.mockResolvedValue([auftrag()])
  m.zustimmung.mockResolvedValue(zustimmung())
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
    expect(m.modelle).not.toHaveBeenCalled()
    expect(m.fluss).not.toHaveBeenCalled()
    expect(m.auslieferung).not.toHaveBeenCalled()
    expect(m.codeanalyse).not.toHaveBeenCalled()
    expect(m.veroeffentlichung).not.toHaveBeenCalled()
    expect(m.zustimmung).not.toHaveBeenCalled()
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
  it('holt die Läufe erst, wenn das Projekt bekannt ist', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.projectId).toBeNull()
    expect(m.laeufe).not.toHaveBeenCalled()

    await act(async () => {
      erstes.einloesen(board({ projectId: 42 }))
    })
    expect(result.current.projectId).toBe(42)
    await waitFor(() => expect(m.laeufe).toHaveBeenCalledWith(42))
  })

  /** Die Platte „Abbruchgründe“ ist entfallen (Issue #2454): Der Leitstand fragt die Häufigkeiten nicht mehr ab. */
  it('fragt die Häufigkeit der Fehlerklassen nicht mehr ab', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.liste).not.toBeNull())
    expect(m.klassen).not.toHaveBeenCalled()
    expect(result.current).not.toHaveProperty('klassen')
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
    ['404 ohne Sonderregel als Fehler', new ApiError(404, 'Not Found'), { art: 'fehler' }],
    ['einen anderen Fehler als Fehler', new Error('Netz'), { art: 'fehler' }],
  ])('deutet %s, ohne die Kennzahlen zu berühren', async (_name, fehler, erwartet) => {
    m.modelle.mockRejectedValue(fehler)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.modelle).toEqual(erwartet))
    await waitFor(() => expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() }))
  })
})

describe('useLeitstandDaten — Fluss (Issue #1778)', () => {
  it('lädt den Fluss zum Board neben den Kennzahlen, ohne auf das Projekt zu warten', async () => {
    const erstes = offen<Board>()
    m.board.mockReturnValue(erstes.versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.fluss).toEqual({ art: 'laedt' })
    expect(m.fluss).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() }))
  })

  it('lädt zu einer neuen Board-ID den Fluss neu', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.fluss.art).toBe('da'))
    rerender('8')
    expect(m.fluss).toHaveBeenLastCalledWith(8)
  })

  it('lässt bei einem Fehler des Flusses die übrigen Abrufe stehen', async () => {
    m.fluss.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() }))
  })
})

describe('useLeitstandDaten — Fehler', () => {
  it('deutet 403 als „ohne Recht"', async () => {
    m.modelle.mockRejectedValue(new ApiError(403, 'Forbidden'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.modelle).toEqual({ art: 'ohneRecht' }))
  })

  it('deutet jeden anderen Fehler als Fehler', async () => {
    m.modelle.mockRejectedValue(new ApiError(500, 'Kaputt'))
    m.kpis.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.kpis).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.modelle).toEqual({ art: 'fehler' }))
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

  it('deutet 403 vorschau-verborgen bei Läufen und Modellen als „vorschauVerborgen“', async () => {
    m.laeufe.mockRejectedValue(verborgen())
    m.modelle.mockRejectedValue(verborgen())
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.laeufeVerborgen).toBe(true))
    await waitFor(() => expect(result.current.modelle).toEqual({ art: 'vorschauVerborgen' }))
    expect(result.current.liste).toBeNull()
    expect(result.current.juengster).toBeNull()
    // Was der Admin selbst sehen darf, bleibt.
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })

  it('anderer 403 behält das bisherige Verhalten: still „ohne Recht“, kein Hinweis', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden', undefined, undefined, 'vorschau-nur-lesend'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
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
    await waitFor(() => expect(result.current.fluss).toEqual({ art: 'da', wert: fluss() }))
    expect(result.current.kpis).toEqual({ art: 'da', wert: kpis() })
  })
})

describe('useLeitstandDaten — Codeanalyse (Issue #2278, #2502)', () => {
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
    await waitFor(() => expect(result.current.auslieferung.art).toBe('da'))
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

describe('useLeitstandDaten — dauerhafte Zustimmung (Issue #2485)', () => {
  it('ruft ohne gültige Board-ID auch beim Neuladen nichts ab', async () => {
    const { result } = renderHook(() => useLeitstandDaten('abc'))
    await act(() => result.current.zustimmungNeuLaden())
    expect(m.zustimmung).not.toHaveBeenCalled()
    expect(result.current.zustimmung).toEqual({ art: 'laedt' })
    expect(result.current.boardId).toBeNull()
  })

  it('lädt den Stand sofort mit der Board-ID, ohne auf das Projekt zu warten', async () => {
    m.board.mockReturnValue(offen<Board>().versprechen)
    const { result } = renderHook(() => useLeitstandDaten('7'))
    expect(result.current.boardId).toBe(7)
    expect(result.current.zustimmung).toEqual({ art: 'laedt' })
    expect(m.zustimmung).toHaveBeenCalledWith(7)
    await waitFor(() => expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung() }))
  })

  it('deutet einen Fehler als Fehler und lässt die Aufträge stehen', async () => {
    m.zustimmung.mockRejectedValue(new Error('Netz'))
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.zustimmung).toEqual({ art: 'fehler' }))
    await waitFor(() => expect(result.current.veroeffentlichung).toEqual({ art: 'da', wert: [auftrag()] }))
  })

  it('lädt auf Wunsch neu und behält den alten Stand bis zur Antwort', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.zustimmung.art).toBe('da'))
    const zweite = offen<StandingConsentState>()
    m.zustimmung.mockReturnValue(zweite.versprechen)

    let fertig: Promise<void> = Promise.resolve()
    act(() => {
      fertig = result.current.zustimmungNeuLaden()
    })
    expect(m.zustimmung).toHaveBeenCalledTimes(2)
    expect(m.zustimmung).toHaveBeenLastCalledWith(7)
    // Die Aufträge lädt das Neuladen der Zustimmung nicht mit.
    expect(m.veroeffentlichung).toHaveBeenCalledTimes(1)
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung() })

    await act(async () => {
      zweite.einloesen(zustimmung({ mayConsent: false }))
      await fertig
    })
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung({ mayConsent: false }) })
  })

  it('reicht einen Fehler beim Neuladen weiter und behält den alten Stand', async () => {
    const { result } = renderHook(() => useLeitstandDaten('7'))
    await waitFor(() => expect(result.current.zustimmung.art).toBe('da'))
    m.zustimmung.mockRejectedValue(new Error('Netz'))
    await act(async () => {
      await expect(result.current.zustimmungNeuLaden()).rejects.toThrow('Netz')
    })
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung() })
  })

  it('verwirft ein Neuladen, das erst nach dem Wechsel der Board-ID antwortet', async () => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.zustimmung.art).toBe('da'))
    const spaet = offen<StandingConsentState>()
    m.zustimmung.mockReturnValueOnce(spaet.versprechen)
    let fertig: Promise<void> = Promise.resolve()
    act(() => {
      fertig = result.current.zustimmungNeuLaden()
    })

    m.zustimmung.mockResolvedValue(zustimmung({ available: false }))
    rerender('8')
    expect(result.current.boardId).toBe(8)
    await waitFor(() => expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung({ available: false }) }))
    await act(async () => {
      spaet.einloesen(zustimmung({ mayRevoke: true }))
      await fertig
    })
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung({ available: false }) })
  })

  /** Beide Fälle ließen Board 8 auf den Stand vor seinem eigenen Neuladen zurückfallen (Issue #2492). */
  it.each([
    ['vor dem Wechsel begann und danach antwortet', true],
    ['erst nach dem Wechsel aus dem alten Board heraus beginnt', false],
  ])('behält den neu geladenen Stand des neuen Boards, wenn ein Neuladen des alten %s', async (_name, vorDemWechsel) => {
    const { result, rerender } = renderHook((boardId: string) => useLeitstandDaten(boardId), { initialProps: '7' })
    await waitFor(() => expect(result.current.zustimmung.art).toBe('da'))
    const spaet = offen<StandingConsentState>()
    const neuLadenVonSieben = result.current.zustimmungNeuLaden
    let fertig: Promise<void> = Promise.resolve()
    const altesNeuladenBeginnen = () => {
      m.zustimmung.mockReturnValueOnce(spaet.versprechen)
      act(() => {
        fertig = neuLadenVonSieben()
      })
      expect(m.zustimmung).toHaveBeenLastCalledWith(7)
    }
    if (vorDemWechsel) altesNeuladenBeginnen()

    m.zustimmung.mockResolvedValue(zustimmung({ mayRevoke: true }))
    rerender('8')
    await waitFor(() => expect(result.current.zustimmung).toEqual({ art: 'da', wert: zustimmung({ mayRevoke: true }) }))
    const widerrufen = zustimmung({ mayRevoke: false, mayConsent: false })
    m.zustimmung.mockResolvedValue(widerrufen)
    await act(() => result.current.zustimmungNeuLaden())
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: widerrufen })

    if (!vorDemWechsel) altesNeuladenBeginnen()
    await act(async () => {
      spaet.einloesen(zustimmung({ available: false }))
      await fertig
    })
    expect(result.current.zustimmung).toEqual({ art: 'da', wert: widerrufen })
  })
})
