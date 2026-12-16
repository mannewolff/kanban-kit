import { GRUND_UNBEKANNT, serverBefund } from '../test/befund'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { boardsApi } from '../api/boards'
import { cardsApi, type Card } from '../api/cards'
import { ApiError } from '../api/client'
import { dashboardApi, type AgingWip, type BoardDashboardKpis, type BoardFlow, type DeliveryView, type EpicForecastEntry } from '../api/dashboard'
import { epicsApi, type Epic } from '../api/epics'
import { nightRunsApi, type NightRunItemView, type NightRunModels, type NightRunRework, type NightRunView } from '../api/nightRuns'
import { projectsApi } from '../api/projects'
import { publishOrdersApi, type PublishOrder } from '../api/publishOrders'
import { vorhabenKostenApi } from '../api/vorhabenKosten'
import { nightRunUsageApi, type VerbrauchGesamt, type VerbrauchKennzahlen, type VerbrauchZeitraum } from '../api/nightRunUsage'
import { TabletQuerProvider } from '../lib/tabletQuer'
import { setzeMedien } from '../test/setup'
import { LeitstandPage } from './LeitstandPage'
import { renderMitSprache } from '../i18n/renderMitSprache'

vi.mock('../api/boards', () => ({ boardsApi: { get: vi.fn() } }))
vi.mock('../api/cards', () => ({ cardsApi: { byNumber: vi.fn() } }))
vi.mock('../api/dashboard', () => ({ dashboardApi: { get: vi.fn(), implementationTime: vi.fn(), flow: vi.fn(), aging: vi.fn(), epicForecast: vi.fn(), delivery: vi.fn(), codeAnalysis: vi.fn() } }))
vi.mock('../api/epics', () => ({ epicsApi: { list: vi.fn() } }))
vi.mock('../api/projects', () => ({ projectsApi: { list: vi.fn() } }))
vi.mock('../api/nightRuns', () => ({ nightRunsApi: { list: vi.fn(), errorClassCounts: vi.fn(), rework: vi.fn(), models: vi.fn() } }))
vi.mock('../api/publishOrders', () => ({ publishOrdersApi: { listByBoard: vi.fn(), confirm: vi.fn() } }))
vi.mock('../api/vorhabenKosten', () => ({ vorhabenKostenApi: { jeBoard: vi.fn() } }))
vi.mock('../api/nightRunUsage', async (original) => ({
  ...(await original<typeof import('../api/nightRunUsage')>()),
  nightRunUsageApi: { period: vi.fn(), total: vi.fn(), budget: vi.fn() },
}))

const mNotify = vi.fn()
// Vorschau-Zustand der „Ansicht als XY“ (Plan #1914, E16); außer im eigenen Block ohne Vorschau.
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../auth/AuthContext', () => ({ useAuth: () => ({ vorschau: auth.vorschau }) }))
vi.mock('../components/SnackbarProvider', () => ({ useSnackbar: () => mNotify }))

// Der Kartendialog ist eigenständig getestet; hier zählt, mit welcher Karte er geöffnet wird.
vi.mock('../components/CardDetailModal', () => ({
  CardDetailModal: ({ card, canEdit, onClose }: Readonly<{ card: Card; canEdit: boolean; onClose: () => void }>) => (
    <div data-testid="karten-detail" data-can-edit={String(canEdit)}>
      <span>{card.title}</span>
      <button type="button" onClick={onClose}>
        Detail schließen
      </button>
    </div>
  ),
}))

const m = {
  board: boardsApi.get as ReturnType<typeof vi.fn>,
  kpis: dashboardApi.get as ReturnType<typeof vi.fn>,
  implementierung: dashboardApi.implementationTime as ReturnType<typeof vi.fn>,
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
  karteNachNummer: cardsApi.byNumber as ReturnType<typeof vi.fn>,
  kosten: vorhabenKostenApi.jeBoard as ReturnType<typeof vi.fn>,
  veroeffentlichung: publishOrdersApi.listByBoard as ReturnType<typeof vi.fn>,
  bestaetigen: publishOrdersApi.confirm as ReturnType<typeof vi.fn>,
  verbrauch: nightRunUsageApi.period as ReturnType<typeof vi.fn>,
  lebenszeit: nightRunUsageApi.total as ReturnType<typeof vi.fn>,
  budget: nightRunUsageApi.budget as ReturnType<typeof vi.fn>,
  projekte: projectsApi.list as ReturnType<typeof vi.fn>,
}

const karte = (title: string): Card => ({
  derivedFrom: null,
  id: 9,
  boardId: 1,
  columnId: 5,
  number: 42,
  title,
  description: null,
  excerpt: null,
  positionInColumn: 0,
  archived: false,
  movedToDoneAt: null,
  dependencies: [],
  type: 'CARD',
  parentId: null,
  shortcode: null,
  assignees: [],
  dueDate: null,
  labels: [],
  status: null,
  canSetStatus: false,
  herkunft: null,
})

const kpis = (extra: Partial<BoardDashboardKpis> = {}): BoardDashboardKpis => ({
  columnDwell: [{ columnId: 1, columnName: 'Ready', avgDwellSeconds: 7200, sampleCount: 3 }],
  throughput: [
    { weekStart: '2026-06-01T09:00:00Z', doneCount: 10 },
    { weekStart: '2026-06-08T09:00:00Z', doneCount: 12 },
  ],
  avgLeadTimeSeconds: 276_480,
  leadTimeSampleCount: 86,
  avgImplementationSeconds: 53_280,
  implementationSampleCount: 61,
  implementationWeekly: [],
  outliers: [{ cardId: 9, number: 846, title: 'Kartenverlauf als Zeitstrahl', columnName: 'Review', dwellSeconds: 14 * 86_400 }],
  ...extra,
})

const paket = (nummer: number, state: NightRunItemView['state'], extra: Partial<NightRunItemView> = {}): NightRunItemView => ({
  id: nummer,
  cardNumber: nummer,
  title: `Paket ${nummer}`,
  state,
  errorClass: null,
  durationMs: 1_122_000,
  commitHash: null,
  excerpt: null,
  usage: null,
  stages: [],
  stuck: null,
  estimatedSavedMs: null,
  concurrency: null,
  ...extra,
})

const lauf = (extra: Partial<NightRunView> = {}): NightRunView => {
  const basis: NightRunView = {
  id: 3,
  startedAt: '2026-09-14T21:10:00Z',
  mode: 'CHAIN',
  durationMs: 15_120_000,
  processedCount: 3,
  skippedCount: 0,
  unparsedCount: 0,
  unparsedSample: null,
  createdAt: '2026-09-15T01:22:00Z',
  origin: 'TOKEN',
  tokenName: 'kette',
  complete: true,
  updatedAt: null,
  usage: { costUsd: 12.4, inputTokens: null, outputTokens: null, cachedInputTokens: null, modelDurationMs: null, turns: null },
  noWorkReason: null,
  abortReason: null,
  budget: null,
  releasePreparation: null,
  items: [
    paket(917, 'GREEN', { commitHash: '9489421abcdef' }),
    paket(922, 'RED', { errorClass: 'CHECKS_RED', excerpt: '2 Tests rot in BoardViewTest' }),
    paket(925, 'YELLOW', { errorClass: 'AWAITING_DECISION' }),
    paket(930, 'GREY', { durationMs: null }),
  ],
    outcome: { abortReason: null, verdict: 'SUCCEEDED', decisiveItem: null, noWorkReason: null },
    ...extra,
  }
  // Der Befund kommt aus dem Szenario, nicht aus der Vorgabe: Ein Lauf mit rotem Paket traegt sonst
  // einen Befund, der etwas anderes sagt als seine eigenen Pakete (Issue #1081).
  return { ...basis, outcome: extra.outcome ?? serverBefund(basis) }
}

const epic = (id: number, title: string, done: number, total: number, memberNumbers: number[] = []): Epic => ({
  id,
  number: id,
  title,
  description: null,
  shortcode: null,
  done,
  total,
  memberNumbers,
  rootNumbers: [],
  requirementCardNumber: null,
})

/** Ein Vorhaben der Prognose (Issue #1829); nach der neuen Zählung, nicht nach `listEpics`. */
const vorhersage = (id: number, title: string, finished: number, total: number, teil: Partial<EpicForecastEntry> = {}): EpicForecastEntry => ({
  id,
  number: id,
  title,
  state: finished < total ? 'FORECAST' : 'ALL_DONE',
  total,
  finished,
  open: total - finished,
  p50: finished < total ? '2026-10-21' : null,
  p85: finished < total ? '2026-10-24' : null,
  earliest: false,
  pendingDocuments: [],
  otherEpicsSharing: 0,
  ...teil,
})

const angaben = (costUsd: number | null, inputTokens: number | null = 4_820_000, outputTokens: number | null = 186_000, cachedInputTokens: number | null = 3_660_000) => ({
  costUsd,
  inputTokens,
  outputTokens,
  cachedInputTokens,
  cachedInputSharePercent: null,
})

/**
 * Der Gattungs-Split der Antwort (Issue #1016). Der Leitstand liest weiterhin die Gesamtsumme; die
 * Fixtures führen den Split, weil die Antwort ihn trägt — der Nachtlauf-Anteil ist hier die ganze
 * Summe, der Sitzungs-Anteil leer.
 */
const jeGattung = (gesamt: ReturnType<typeof angaben>) => ({
  night: { total: gesamt, cardShare: angaben(null), remainder: angaben(null) },
  interactive: { total: angaben(null), cardShare: angaben(null), remainder: angaben(null) },
})

const kennzahlen = (extra: Partial<VerbrauchKennzahlen> = {}): VerbrauchKennzahlen => ({
  type: 'DAY',
  firstDay: '2026-09-14',
  lastDay: '2026-09-14',
  from: '',
  to: '',
  coverage: 'COMPLETE',
  noRuns: false,
  runCount: 1,
  nightRunCount: 1,
  interactiveRunCount: 0,
  durationMs: 1,
  cardCount: 9,
  usage: { total: angaben(12.4), cardShare: angaben(null), remainder: angaben(null) },
  usageByKind: jeGattung(angaben(12.4)),
  interactiveUsageSince: null,
  brakes: { count: 0, withoutTimeCount: 0, savedMs: 0 },
  ...extra,
})

const nacht = (night: string, outputTokens: number | null) => ({
  night,
  runCount: 1,
  cardCount: 9,
  usage: { total: angaben(10, 1, outputTokens, 1), cardShare: angaben(null), remainder: angaben(null) },
  usageByKind: jeGattung(angaben(10, 1, outputTokens, 1)),
  aborted: false,
})

const zeitraum = (extra: Partial<VerbrauchZeitraum> = {}): VerbrauchZeitraum => ({
  current: kennzahlen(),
  previous: kennzahlen({
    usage: { total: angaben(14.1), cardShare: angaben(null), remainder: angaben(null) },
    usageByKind: jeGattung(angaben(14.1)),
  }),
  nights: [nacht('2026-09-14', 186_000)],
  epics: [],
  withoutEpic: null,
  stages: [],
  ...extra,
})

/** Die Lebenszeit-Summe der Verbrauchs-Kacheln (Issue #1014, #1017). */
const lebenszeit = (): VerbrauchGesamt => ({
  runCount: 12,
  nightRunCount: 9,
  interactiveRunCount: 3,
  cardCount: 30,
  usage: { total: angaben(150), cardShare: angaben(null), remainder: angaben(null) },
  usageByKind: jeGattung(angaben(150)),
  oldestRetainedRunStart: '2026-08-01T00:00:00Z',
  interactiveUsageSince: null,
  brakes: { count: 0, withoutTimeCount: 0, savedMs: 0 },
})

/** Die Antwort der Platte „Nacharbeit“ (Issue #1760); der Verlauf ist in `NacharbeitPlatte.test.tsx` geprüft. */
const nacharbeit = (): NightRunRework => ({
  dataSince: '2026-07-01T22:00:00Z',
  runsInPeriod: true,
  packages: { dataSince: '2026-07-01T22:00:00Z', affected: 1, processed: 14, cards: [{ number: 1712, title: 'Endpunkt bereitstellen', count: 2 }] },
  documents: { dataSince: '2026-07-01T22:00:00Z', affected: 0, processed: 6, cards: [] },
  weeks: [],
})

/** Die Antwort der Platte „Modelle“ (Issue #1949); die Tabellen sind in `ModellePlatte.test.tsx` geprüft. */
const modelle = (): NightRunModels => ({
  dataSince: '2026-07-01T22:00:00Z',
  lastTwelveWeeks: true,
  withoutModel: 0,
  attemptsInPeriod: 3,
  stages: (['PLAN', 'REVIEW', 'PAKETE', 'ABDECKUNG', 'UMSETZUNG'] as const).map((stage) => ({
    stage,
    rows:
      stage === 'REVIEW'
        ? [{ model: 'claude-opus-5-5', effort: null, attempts: 3, succeeded: 3, enoughData: false, costMedianUsd: 1.25, costFrom: 3, modelTimeMedianMs: 30_000, modelTimeFrom: 3 }]
        : [],
  })),
})

/** Die Antwort der Platte „Fluss“ (Issue #1778); Bänder und Anzeige sind in `FlussPlatte.test.tsx` geprüft. */
const fluss = (): BoardFlow => ({
  days: [
    { date: '2026-10-14', known: true, backlog: 4, ready: 2, inProgress: 1, inReview: 2, done: 3 },
    { date: '2026-10-15', known: true, backlog: 4, ready: 2, inProgress: 1, inReview: 3, done: 5 },
  ],
  dataSince: null,
})

/** Die Antwort der Platte „Alter in Arbeit“ (Issue #1778); Ready ist leer. */
const alter = (): AgingWip => ({
  ready: { comparisonCount: 0, thresholdSeconds: null, cards: [] },
  inProgress: {
    comparisonCount: 2,
    thresholdSeconds: null,
    cards: [{ id: 4, number: 1720, title: 'Port anlegen', ageSeconds: 7_200, ageIsMinimum: false, overThreshold: false }],
  },
  inReview: {
    comparisonCount: 6,
    thresholdSeconds: 86_400,
    cards: [{ id: 3, number: 1712, title: 'Endpunkt bereitstellen', ageSeconds: 172_800, ageIsMinimum: false, overThreshold: true }],
  },
})

/** Die Antwort der Platte „Auslieferung“ (Issue #1836). */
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

/** Ein Eintrag der Platte „Veröffentlichung“ (Issue #2326); die Anzeige ist in `VeroeffentlichungPlatte.test.tsx` geprüft. */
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

function renderPage(pfad = '/boards/1/leitstand') {
  return render(
    <TabletQuerProvider>
      <MemoryRouter initialEntries={[pfad]}>
        <Routes>
          <Route path="/boards/:boardId/leitstand" element={<LeitstandPage />} />
          <Route path="/boards/leitstand" element={<LeitstandPage />} />
        </Routes>
      </MemoryRouter>
    </TabletQuerProvider>,
  )
}

beforeEach(() => {
  vi.clearAllMocks()
  m.board.mockResolvedValue({ id: 1, name: 'Entwicklung', projectId: 5, columns: [] })
  m.projekte.mockResolvedValue([])
  // Ohne Verbrauchsrecht liefert der Abruf null (Issue #2006): Die Platte „Vorhaben“ bleibt ohne Kostenzeile.
  m.kosten.mockResolvedValue(null)
  m.kpis.mockResolvedValue(kpis())
  m.implementierung.mockResolvedValue({ avgImplementationSeconds: 5400, implementationSampleCount: 4 })
  m.epics.mockResolvedValue([epic(1, 'Nachtlauf-Auswertung', 7, 9, [917]), epic(2, 'Erledigt', 3, 3)])
  m.laeufe.mockResolvedValue([lauf({ id: 1, startedAt: '2026-09-10T21:00:00Z', items: [paket(1, 'GREEN')] }), lauf()])
  m.klassen.mockResolvedValue({ CHECKS_RED: 11, AWAITING_DECISION: 7 })
  m.verbrauch.mockResolvedValue(zeitraum())
  m.lebenszeit.mockResolvedValue(lebenszeit())
  m.budget.mockResolvedValue({
    budgetUsd: 100,
    editable: true,
    monthFirstDay: '2026-10-01',
    spentUsd: 40,
    percent: 40,
    warning: 'NONE',
    forecastUsd: 124,
    tooEarly: false,
    exceedDate: '2026-10-25',
    coverage: 'COMPLETE',
  })
  m.nacharbeit.mockResolvedValue(nacharbeit())
  m.modelle.mockResolvedValue(modelle())
  m.fluss.mockResolvedValue(fluss())
  m.alter.mockResolvedValue(alter())
  m.auslieferung.mockResolvedValue(auslieferung())
  m.codeanalyse.mockResolvedValue({ hasMeasurements: false, dataSince: null, weeks: [] })
  m.veroeffentlichung.mockResolvedValue([])
  m.prognose.mockResolvedValue({ throughputDays: 20, epics: [vorhersage(1, 'Nachtlauf-Auswertung', 7, 9), vorhersage(2, 'Erledigt', 3, 3)] })
})

describe('LeitstandPage (#979)', () => {
  it('lehnt eine ungültige Board-ID ab', () => {
    renderPage('/boards/abc/leitstand')
    expect(screen.getByRole('alert')).toHaveTextContent('Ungültige Board-ID.')
  })

  it('behandelt einen fehlenden Board-Parameter als ungültig', () => {
    renderPage('/boards/leitstand')
    expect(screen.getByRole('alert')).toHaveTextContent('Ungültige Board-ID.')
  })

  it('zeigt im Laufband den jüngsten Lauf mit Titel, letztem Vorgang, Zeit und Kosten', async () => {
    renderPage()
    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(within(band).getByTestId('laufband-titel')).toHaveTextContent('Kette abgeschlossen — 4 Vorgänge')
    expect(band).toHaveTextContent('#930 Paket 930 · Beginn')
    expect(band).toHaveTextContent('252 min')
    expect(band).toHaveTextContent('12,40 $')
    expect(within(band).getAllByTestId('led-zinnob')).toHaveLength(1)
  })

  it('lässt im Laufband die Kosten weg, wenn sie nicht gemessen wurden, und pulsiert bei laufender Kette', async () => {
    m.laeufe.mockResolvedValue([lauf({ usage: null, complete: false, items: [] })])
    renderPage()
    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(band).toHaveTextContent('Kette läuft')
    expect(band).not.toHaveTextContent('Kosten')
    expect(within(band).getByTestId('led-stahl')).toBeInTheDocument()
  })

  it('zeigt die Kennzahl-Kacheln mit Wert, Einheit, Delta und Datenbasis', async () => {
    renderPage()
    const durchsatz = await screen.findByRole('article', { name: 'Durchsatz · Woche' })
    expect(durchsatz).toHaveTextContent('12Karten')
    expect(durchsatz).toHaveTextContent('▲ 20 %')
    expect(durchsatz).toHaveTextContent('2 Wochen')
    expect(within(durchsatz).getByTestId('funke')).toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'Durchlaufzeit' })).toHaveTextContent('3,2Tage')
    expect(screen.getByRole('article', { name: 'Implementierungszeit' })).toHaveTextContent('14,8Stunden')
    expect(screen.getByRole('article', { name: 'Implementierungszeit' })).toHaveTextContent('61 Karten')
    // Genau diese vier Kacheln — die abgelöste Kennzahl steht nicht mehr daneben. Die
    // Nachtlauf-Kachel hängt an der längeren Kette Board → Läufe und kommt nach den Kennzahlen;
    // ohne das Warten hinge die Vollständigkeitsprüfung am Zufall der Auflösungsreihenfolge.
    await waitFor(() =>
      expect(within(screen.getByRole('region', { name: 'Kennzahlen' })).getAllByRole('article').map((k) => k.getAttribute('aria-label'))).toEqual([
        'Durchsatz · Woche',
        'Durchlaufzeit',
        'Implementierungszeit',
        'Run · grün',
      ]),
    )
  })

  it('zeigt ohne Datenbasis einen Leerwert statt einer Null', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        avgLeadTimeSeconds: null,
        leadTimeSampleCount: 0,
        avgImplementationSeconds: null,
        implementationSampleCount: 0,
        throughput: [{ weekStart: '2026-06-01T09:00:00Z', doneCount: 0 }],
      }),
    )
    renderPage()
    const lead = await screen.findByRole('article', { name: 'Durchlaufzeit' })
    expect(lead).toHaveTextContent('—keine Datenbasis')
    expect(screen.getByRole('article', { name: 'Implementierungszeit' })).toHaveTextContent('—keine Datenbasis')
    expect(screen.getByRole('article', { name: 'Durchsatz · Woche' })).toHaveTextContent('—keine Datenbasis')
    expect(screen.getByRole('region', { name: 'Durchsatz' })).toHaveTextContent('Noch keine abgeschlossene Karte in den letzten Wochen.')
  })

  it('meldet Laden und Fehler der Kennzahlen', async () => {
    let ablehnen: (e: unknown) => void = () => undefined
    m.kpis.mockReturnValue(new Promise((_, reject) => (ablehnen = reject)))
    renderPage()
    expect(screen.getByText('Kennzahlen werden geladen …')).toBeInTheDocument()
    ablehnen(new Error('kaputt'))
    expect(await screen.findByText('Kennzahlen konnten nicht geladen werden.')).toBeInTheDocument()
  })

  it('rechnet die Nachtlauf-Kachel über alle aufbewahrten Pakete ohne graue', async () => {
    renderPage()
    const kachel = await screen.findByRole('article', { name: 'Run · grün' })
    expect(kachel).toHaveTextContent('50%')
    expect(within(kachel).getByRole('img', { name: '2 grün, 1 gelb, 1 rot' })).toBeInTheDocument()
    expect(kachel).toHaveTextContent('letzte 4 Pakete')
  })

  it('nennt ein einzelnes Paket in der Nachtlauf-Kachel und zeigt ohne bewertetes Paket keinen Balken', async () => {
    m.laeufe.mockResolvedValue([lauf({ items: [paket(1, 'GREEN')] })])
    const { unmount } = renderPage()
    expect(await screen.findByRole('article', { name: 'Run · grün' })).toHaveTextContent('letztes Paket')
    unmount()

    m.laeufe.mockResolvedValue([lauf({ items: [paket(1, 'GREY')] })])
    renderPage()
    const kachel = await screen.findByRole('article', { name: 'Run · grün' })
    expect(kachel).toHaveTextContent('keine Datenbasis')
    expect(within(kachel).queryByRole('img')).not.toBeInTheDocument()
  })

  it('lässt ohne Recht auf die Läufe alles Lauf-Bezogene still weg und behält die Board-Kennzahlen', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('article', { name: 'Durchlaufzeit' })).toBeInTheDocument()
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Jüngster Run' })).not.toBeInTheDocument()
    expect(screen.queryByRole('article', { name: 'Run · grün' })).not.toBeInTheDocument()
    expect(screen.queryByText('Verbrauch')).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Abbruchgründe' })).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(m.verbrauch).not.toHaveBeenCalled()
  })

  it('lässt auch bei einem anderen Fehler der Läufe die Lauf-Bereiche weg', async () => {
    m.laeufe.mockRejectedValue(new Error('Netz'))
    renderPage()
    expect(await screen.findByRole('article', { name: 'Durchlaufzeit' })).toBeInTheDocument()
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: /Letzter Run/ })).not.toBeInTheDocument()
  })

  it('zeigt ohne aufbewahrten Run weder Laufband noch Letzten Lauf', async () => {
    m.laeufe.mockResolvedValue([])
    renderPage()
    expect(await screen.findByRole('article', { name: 'Run · grün' })).toHaveTextContent('keine Datenbasis')
    expect(screen.queryByRole('region', { name: 'Jüngster Run' })).not.toBeInTheDocument()
  })

  it('verarbeitet eine verspätete Antwort nach dem Verlassen der Seite nicht mehr', async () => {
    let liefern: (wert: BoardDashboardKpis) => void = () => undefined
    m.kpis.mockReturnValue(new Promise((resolve) => (liefern = resolve)))
    const { unmount } = renderPage()
    unmount()
    liefern(kpis())
    await Promise.resolve()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })

  it('nennt den Board-Namen in der unsichtbaren Überschrift', async () => {
    renderPage()
    expect(screen.getByRole('heading', { level: 1, name: 'Leitstand' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { level: 1, name: 'Leitstand Entwicklung' })).toBeInTheDocument()
  })
})

describe('LeitstandPage — Strenge-Stufe des Kits (Issue #2014)', () => {
  const projekt = (id: number, strictness: 'light' | 'normal' | 'strict' | null) => ({
    id,
    name: `P${id}`,
    role: 'OWNER',
    createdAt: '2026-10-01T00:00:00Z',
    strictness,
  })

  it('zeigt im Seitenkopf die Stufe des Projekts aus der Projektliste', async () => {
    m.projekte.mockResolvedValue([projekt(4, 'light'), projekt(5, 'strict')])
    renderPage()

    const kopf = await screen.findByTestId('leitstand-kopf')
    expect(within(kopf).getByTestId('strenge-marke')).toHaveTextContent('Streng')
  })

  it('zeigt keinen Kopf, solange das Projekt nie eine Stufe gemeldet hat', async () => {
    m.projekte.mockResolvedValue([projekt(5, null)])
    renderPage()

    await screen.findByRole('region', { name: 'Jüngster Run' })
    await waitFor(() => expect(m.projekte).toHaveBeenCalled())
    expect(screen.queryByTestId('leitstand-kopf')).not.toBeInTheDocument()
    expect(screen.queryByTestId('strenge-marke')).not.toBeInTheDocument()
  })

  it('lässt die Marke weg, wenn die Projektliste nicht lädt', async () => {
    m.projekte.mockRejectedValue(new Error('weg'))
    renderPage()

    await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(screen.queryByTestId('strenge-marke')).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Herkunft der Einlieferung', () => {
  it('nennt eine von der Kette gemeldete Einlieferung samt Token und Zeilen', async () => {
    renderPage()
    expect(await screen.findByText(/^Eingeliefert von der Kette um \d\d:\d\d — automatisch/)).toBeInTheDocument()
    expect(screen.getByText('Token kette')).toBeInTheDocument()
    expect(screen.getByText('4 Vorgänge · 0 ungedeutete Zeilen')).toBeInTheDocument()
  })

  it('nennt einen hochgeladenen Lauf ohne Token, einen einzelnen Vorgang und laufend mit stahlblauer LED', async () => {
    m.laeufe.mockResolvedValue([lauf({ origin: 'UPLOAD', tokenName: null, updatedAt: '2026-09-15T02:00:00Z', complete: false, items: [paket(1, 'GREEN')] })])
    renderPage()
    await screen.findByText(/^Im Browser hochgeladen um/)
    expect(screen.queryByText(/^Token /)).not.toBeInTheDocument()
    expect(screen.getByText('1 Vorgang · 0 ungedeutete Zeilen')).toBeInTheDocument()
    // Laufband, Letzter Lauf und Herkunftszeile melden den laufenden Lauf stahlblau.
    expect(screen.getAllByTestId('led-stahl')).toHaveLength(3)
    // Issue #1136: Laufband und „Letzter Lauf" zeigen dabei den Wechselblinker aus zwei Lampen.
    const band = screen.getByRole('region', { name: 'Jüngster Run' })
    expect(within(within(band).getByTestId('led-stahl')).getAllByTestId('blinker-lampe')).toHaveLength(2)
    const platte = screen.getByRole('region', { name: 'Letzter Run · Kette' })
    expect(within(platte).getAllByTestId('blinker-lampe')).toHaveLength(2)
  })
})

describe('LeitstandPage — Letzter Run', () => {
  const platte = () => screen.findByRole('region', { name: 'Letzter Run · Kette' })

  it('listet die Arbeitspakete mit Zustand, Vorhaben, Fehlerklasse, Dauer und kurzem Hash', async () => {
    renderPage()
    const letzter = await platte()
    const zeilen = within(letzter).getAllByRole('listitem')
    expect(zeilen).toHaveLength(4)
    expect(zeilen[0]).toHaveTextContent('#917Paket 917Nachtlauf-Auswertung18:42 min9489421')
    expect(zeilen[1]).toHaveTextContent('CHECKS_RED2 Tests rot in BoardViewTest')
    expect(zeilen[2]).toHaveTextContent('AWAITING_DECISION')
    expect(zeilen[3]).toHaveTextContent('#930Paket 930—')
    expect(letzter).toHaveTextContent('4 Pakete')
  })

  it('macht die Dauer je Zeile an Einheit und Beschriftung als Dauer erkennbar (#1245)', async () => {
    renderPage()
    const letzter = await platte()

    const dauer = within(letzter).getByTestId('dauer-917')
    expect(dauer).toHaveTextContent('18:42 min')
    expect(dauer).toHaveAttribute('aria-label', 'Dauer 18 min 42 s')
    expect(dauer).toHaveAttribute('title', 'Dauer 18 min 42 s')

    const ohne = within(letzter).getByTestId('dauer-930')
    expect(ohne).toHaveTextContent('—')
    expect(ohne).toHaveAttribute('aria-label', 'Dauer nicht gemessen')
  })

  it('filtert auf Abbrüche und zurück', async () => {
    renderPage()
    const letzter = await platte()
    fireEvent.click(within(letzter).getByRole('button', { name: 'Nur Abbrüche' }))
    expect(within(letzter).getAllByRole('listitem')).toHaveLength(2)
    expect(within(letzter).getByRole('button', { name: 'Nur Abbrüche' })).toHaveAttribute('aria-pressed', 'true')
    fireEvent.click(within(letzter).getByRole('button', { name: 'Alle' }))
    expect(within(letzter).getAllByRole('listitem')).toHaveLength(4)
  })

  it('sagt es, wenn der Filter nichts findet oder der Lauf noch kein Paket gemeldet hat', async () => {
    m.laeufe.mockResolvedValue([lauf({ items: [paket(1, 'GREEN')] })])
    const { unmount } = renderPage()
    const letzter = await platte()
    fireEvent.click(within(letzter).getByRole('button', { name: 'Nur Abbrüche' }))
    expect(letzter).toHaveTextContent('Kein Abbruch in diesem Run.')
    unmount()

    m.laeufe.mockResolvedValue([lauf({ items: [], complete: false })])
    renderPage()
    expect(await platte()).toHaveTextContent('Der Run hat noch kein Arbeitspaket gemeldet.')
  })

  it('öffnet die Karte über ihre Nummer im Projekt', async () => {
    m.karteNachNummer.mockResolvedValue(karte('Paket 917 im Detail'))
    renderPage()
    const letzter = await platte()
    fireEvent.click(within(letzter).getByRole('button', { name: 'Karte #917 öffnen: Paket 917' }))
    expect(await screen.findByTestId('karten-detail')).toHaveTextContent('Paket 917 im Detail')
    expect(m.karteNachNummer).toHaveBeenCalledWith(5, 917)
    fireEvent.click(screen.getByRole('button', { name: 'Detail schließen' }))
    expect(screen.queryByTestId('karten-detail')).not.toBeInTheDocument()
  })

  it('meldet eine nicht gefundene Karte als Warnung und einen anderen Fehler als Fehler', async () => {
    m.karteNachNummer.mockRejectedValueOnce(new ApiError(404, 'Not Found')).mockRejectedValueOnce(new Error('Netz'))
    renderPage()
    const letzter = await platte()
    fireEvent.click(within(letzter).getByRole('button', { name: 'Karte #917 öffnen: Paket 917' }))
    await waitFor(() => expect(mNotify).toHaveBeenCalledWith('Karte #917 nicht gefunden — gelöscht oder kein Zugriff.', 'warning'))
    fireEvent.click(within(letzter).getByRole('button', { name: 'Karte #922 öffnen: Paket 922' }))
    await waitFor(() => expect(mNotify).toHaveBeenCalledWith('Karte konnte nicht geladen werden.', 'error'))
  })
})

describe('LeitstandPage — Gleichzeitigkeit in „Letzter Run“ (Issue #1880)', () => {
  const platte = () => screen.findByRole('region', { name: 'Letzter Run · Kette' })

  it('Szenario: Ein Paket lief neben anderen und hat auf seine Prüfung gewartet', async () => {
    m.laeufe.mockResolvedValue([
      lauf({
        items: [
          paket(4711, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: 420_000, deferredAtMerge: false } }),
          paket(4713, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: 0, deferredAtMerge: false } }),
          paket(4714, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: null, deferredAtMerge: false } }),
        ],
      }),
    ])
    renderPage()
    const letzter = await platte()

    const taste = within(letzter).getByRole('button', { name: 'Karte #4711 öffnen: Paket 4711 — gleichzeitig' })
    expect(taste).toHaveTextContent('gleichzeitig')
    expect(taste).not.toHaveTextContent('Übernahme verschoben')
    expect(letzter).not.toHaveTextContent('Wartezeit')
    expect(letzter).not.toHaveTextContent('7 min 0 s')
  })

  it('Szenario: Ein Paket mit verschobener Übernahme ist als solches erkennbar', async () => {
    m.laeufe.mockResolvedValue([
      lauf({
        items: [
          paket(4712, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: 60_000, deferredAtMerge: true } }),
          paket(4715, 'GREEN', { concurrency: { concurrent: false, checkWaitMs: null, deferredAtMerge: true } }),
        ],
      }),
    ])
    renderPage()
    const letzter = await platte()

    const taste = within(letzter).getByRole('button', {
      name: 'Karte #4712 öffnen: Paket 4712 — gleichzeitig, Übernahme verschoben',
    })
    expect(taste).toHaveTextContent('gleichzeitigÜbernahme verschoben')
    expect(within(letzter).getByRole('button', { name: 'Karte #4715 öffnen: Paket 4715 — Übernahme verschoben' })).toHaveTextContent(
      'Übernahme verschoben',
    )
  })

  it('Szenario: Ein übergangenes Paket einer gleichzeitigen Nacht zeigt „nein“', async () => {
    m.laeufe.mockResolvedValue([
      lauf({
        items: [
          paket(4716, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: 1_000, deferredAtMerge: false } }),
          paket(4717, 'GREY', { concurrency: { concurrent: false, checkWaitMs: null, deferredAtMerge: false } }),
        ],
      }),
    ])
    renderPage()
    const letzter = await platte()

    const taste = within(letzter).getByRole('button', { name: 'Karte #4717 öffnen: Paket 4717' })
    expect(taste).not.toHaveTextContent('gleichzeitig')
    expect(taste).not.toHaveTextContent('Übernahme verschoben')
  })

  it('lässt die Beschriftung eines Pakets ohne Angaben unverändert', async () => {
    renderPage()
    const letzter = await platte()
    expect(within(letzter).getByRole('button', { name: 'Karte #917 öffnen: Paket 917' })).not.toHaveTextContent('gleichzeitig')
  })
})

describe('LeitstandPage — Platten des Rumpfs', () => {
  it('zeigt die Implementierungszeit je Woche neben dem Durchsatz, eine Woche ohne Messung ohne Balken', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        implementationWeekly: [
          { weekStart: '2026-06-01T09:00:00Z', avgImplementationSeconds: 1800, sampleCount: 2 },
          { weekStart: '2026-06-08T09:00:00Z', avgImplementationSeconds: null, sampleCount: 0 },
          { weekStart: '2026-06-15T09:00:00Z', avgImplementationSeconds: 7200, sampleCount: 1 },
        ],
      }),
    )
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Implementierungszeit (Minuten)' })
    expect(platte).toHaveTextContent('Mittelwert je Woche · 3 Wochen')
    expect(within(platte).getByRole('img')).toHaveAccessibleName(
      'Implementierungszeit der letzten 3 Wochen: 30 Minuten, keine Messung, 2,0 Stunden, zuletzt 2,0 Stunden',
    )
    expect(within(platte).getAllByTestId(/^balken-/).map((b) => b.dataset.testid)).toEqual(['balken-25', 'balken-100'])
    expect(within(platte).getAllByTestId(/^balken-/).map((b) => b.getAttribute('title'))).toEqual([
      '30 Minuten · 2 Karten',
      '2,0 Stunden · 1 Karte',
    ])
    expect(within(platte).getByTestId('luecke-1')).toHaveAttribute('title', 'KW 24: keine gemessene Karte')
    // Der Wert steht sichtbar über jedem Balken, die Lücke trägt keinen (Issue #1675).
    expect(within(platte).getAllByTestId(/^wert-/).map((w) => [w.dataset.testid, w.textContent])).toEqual([
      ['wert-0', '30'],
      ['wert-2', '120'],
    ])
    expect(within(platte).getByTestId('wert-0')).toHaveAttribute('aria-hidden', 'true')
    expect(platte).toHaveTextContent('232425')
    // Der Durchsatz steht vorn, die Implementierungszeit folgt ihm.
    const durchsatz = screen.getByRole('region', { name: 'Durchsatz' })
    expect(durchsatz.compareDocumentPosition(platte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('zeigt ohne jede gemessene Woche den Leersatz der Implementierungszeit', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        implementationWeekly: Array.from({ length: 12 }, (_, i) => ({
          weekStart: `2026-06-${String(i + 1).padStart(2, '0')}T09:00:00Z`,
          avgImplementationSeconds: null,
          sampleCount: 0,
        })),
      }),
    )
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Implementierungszeit (Minuten)' })
    expect(platte).toHaveTextContent('Noch keine gemessene Implementierungszeit in den letzten Wochen.')
    expect(within(platte).queryByRole('img')).not.toBeInTheDocument()
  })

  it('zeigt beide Wochenplatten auch ohne Recht auf die Läufe', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Implementierungszeit (Minuten)' })).toBeInTheDocument()
  })

  it('zeigt den Durchsatz als Balkenwerk mit Kalenderwochen, eine leere Woche ohne Balken', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        throughput: [
          { weekStart: '2026-06-01T09:00:00Z', doneCount: 10 },
          { weekStart: '2026-06-08T09:00:00Z', doneCount: 0 },
          { weekStart: '2026-06-15T09:00:00Z', doneCount: 12 },
        ],
      }),
    )
    renderPage()
    const durchsatz = await screen.findByRole('region', { name: 'Durchsatz' })
    expect(within(durchsatz).getByRole('img')).toHaveAccessibleName('Durchsatz der letzten 3 Wochen: 10, 0, 12 Karten, zuletzt 12')
    expect(within(durchsatz).getAllByTestId(/^balken-/).map((b) => b.dataset.testid)).toEqual(['balken-83', 'balken-0', 'balken-100'])
    // Der Wert steht sichtbar über jedem Balken, auch die 0 (Issue #1675).
    expect(within(durchsatz).getAllByTestId(/^wert-/).map((w) => w.textContent)).toEqual(['10', '0', '12'])
    expect(durchsatz).toHaveTextContent('232425')
  })

  it('sortiert die Abbruchgründe nach Häufigkeit und nennt die Zahl der Runs', async () => {
    renderPage()
    const gruende = await screen.findByRole('region', { name: 'Abbruchgründe' })
    expect(within(gruende).getAllByRole('listitem').map((z) => z.textContent)).toEqual(['CHECKS_RED11', 'AWAITING_DECISION7'])
    expect(gruende).toHaveTextContent('2 Runs')
  })

  it('sagt ohne Abbruch, dass es keinen gab, und nennt einen einzelnen Lauf im Singular', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([lauf()])
    renderPage()
    const gruende = await screen.findByRole('region', { name: 'Abbruchgründe' })
    expect(gruende).toHaveTextContent('Kein Abbruch in den aufbewahrten Runs.')
    expect(gruende).toHaveTextContent('1 Run')
  })

  it('zeigt keine Platte „Liegengeblieben", auch wenn die Antwort Ausreißer führt (#983)', async () => {
    // `outliers` bleibt im Backend; im Leitstand wird die Kennzahl nicht mehr dargestellt.
    renderPage()
    await screen.findByRole('region', { name: 'Abbruchgründe' })
    expect(screen.queryByRole('region', { name: 'Liegengeblieben' })).not.toBeInTheDocument()
    expect(screen.queryByText(/Kartenverlauf als Zeitstrahl/)).not.toBeInTheDocument()
  })

  it('zeigt jedes nicht archivierte Vorhaben mit der Zählung und Prognose des neuen Abrufs (Issue #1829)', async () => {
    renderPage()
    const vorhaben = await screen.findByRole('region', { name: 'Vorhaben' })
    expect(m.prognose).toHaveBeenCalledWith(1)
    expect(within(vorhaben).getAllByRole('listitem').map((z) => z.textContent)).toEqual([
      'Nachtlauf-Auswertung7/9voraussichtlich fertig: 50 % bis 21.10.2026 · 85 % bis 24.10.2026 · 2 offene Pakete',
      'Erledigt3/3alle Pakete umgesetzt',
    ])
    expect(within(vorhaben).getByTestId('fuellung-78')).toBeInTheDocument()
    expect(within(vorhaben).getByTestId('fuellung-100')).toBeInTheDocument()
  })

  it('setzt die Kostenzeile unter das Vorhaben, wenn der Abruf Daten liefert (Issue #2006)', async () => {
    m.kosten.mockResolvedValue([
      {
        epicId: 1,
        number: 1,
        archiviert: false,
        laufend: {
          hatDokumentOderPaket: true,
          bisher: 4,
          unvollstaendig: false,
          voraussage: null,
          zuWenigDaten: 'ZU_WENIG_VORHABEN',
        },
        abschluss: null,
      },
    ])
    renderPage()
    const vorhaben = await screen.findByRole('region', { name: 'Vorhaben' })
    expect(m.kosten).toHaveBeenCalledWith(1)
    expect(await within(vorhaben).findByTestId('kosten-1')).toHaveTextContent('Noch zu wenig Daten für eine Voraussage')
  })

  it('zeigt die Platte ohne Kostenzeile, wenn der Abruf der Kosten scheitert (Issue #2006)', async () => {
    m.kosten.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    const vorhaben = await screen.findByRole('region', { name: 'Vorhaben' })
    await waitFor(() => expect(m.kosten).toHaveBeenCalled())
    expect(within(vorhaben).getByTestId('prognose-1')).toBeInTheDocument()
    expect(within(vorhaben).queryByTestId('kosten-1')).not.toBeInTheDocument()
  })

  it('zählt nach dem neuen Abruf, nicht nach der Vorhabenliste (AK 16)', async () => {
    m.epics.mockResolvedValue([epic(1, 'Nachtlauf-Auswertung', 2, 9, [917])])
    renderPage()
    const vorhaben = await screen.findByRole('region', { name: 'Vorhaben' })
    expect(vorhaben).toHaveTextContent('7/9')
    expect(vorhaben).not.toHaveTextContent('2/9')
  })

  it('sagt ohne Vorhaben, dass es keins gibt', async () => {
    m.prognose.mockResolvedValue({ throughputDays: 20, epics: [] })
    renderPage()
    expect(await screen.findByRole('region', { name: 'Vorhaben' })).toHaveTextContent('Kein offenes Vorhaben.')
  })

  it('zeigt die Platte ohne Daten des neuen Abrufs nicht, auch wenn die Vorhabenliste da ist (E14)', async () => {
    m.prognose.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Abbruchgründe' })).toBeInTheDocument()
    await waitFor(() => expect(m.prognose).toHaveBeenCalled())
    await waitFor(() => expect(m.epics).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Vorhaben' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Modelle (Issue #1949)', () => {
  it('zeigt die Platte in der rechten Spalte zwischen „Nacharbeit“ und „Vorhaben“', async () => {
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Modelle' })
    const nacharbeitPlatte = screen.getByRole('region', { name: 'Nacharbeit' })
    expect(nacharbeitPlatte.compareDocumentPosition(platte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(platte.compareDocumentPosition(screen.getByRole('region', { name: 'Vorhaben' })) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(within(platte).getByRole('table', { name: 'Prüfung' })).toHaveTextContent('zu wenig Daten')
    expect(m.modelle).toHaveBeenCalledWith(1)
  })

  it('Szenario: Ohne Recht auf die Läufe', async () => {
    // Angenommen ein Mitglied des Projekts darf die Läufe nicht sehen
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.modelle.mockRejectedValue(new ApiError(403, 'Forbidden'))

    // Wenn es den Leitstand öffnet
    renderPage()
    expect(await screen.findByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
    await waitFor(() => expect(m.modelle).toHaveBeenCalled())

    // Dann sieht es die Platte „Modelle“ nicht — die übrigen Platten bleiben
    expect(screen.queryByRole('region', { name: 'Modelle' })).not.toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Vorhaben' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: /^Implementierungszeit/ })).toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'Durchlaufzeit' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('zeigt die Platte ohne die Laufliste nicht, auch wenn der Modellvergleich da ist', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Vorhaben' })).toBeInTheDocument()
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    await waitFor(() => expect(m.modelle).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Modelle' })).not.toBeInTheDocument()
  })

  it('blendet bei einem Fehler des Abrufs nur die eigene Platte aus', async () => {
    m.modelle.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Nacharbeit' })).toBeInTheDocument()
    await waitFor(() => expect(m.modelle).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Modelle' })).not.toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Abbruchgründe' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Vorhaben' })).toBeInTheDocument()
  })
})

describe('LeitstandPage — Nacharbeit (Issue #1760)', () => {
  it('zeigt die Platte in der rechten Spalte zwischen „Abbruchgründe“ und „Vorhaben“', async () => {
    renderPage()
    const nacharbeitPlatte = await screen.findByRole('region', { name: 'Nacharbeit' })
    const gruende = screen.getByRole('region', { name: 'Abbruchgründe' })
    expect(gruende.compareDocumentPosition(nacharbeitPlatte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(nacharbeitPlatte.compareDocumentPosition(screen.getByRole('region', { name: 'Vorhaben' })) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(nacharbeitPlatte).toHaveTextContent('1 von 14')
    expect(m.nacharbeit).toHaveBeenCalledWith(1)
  })

  it('Szenario: Ohne Recht auf die Runs', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
    await waitFor(() => expect(m.nacharbeit).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Nacharbeit' })).not.toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'Durchlaufzeit' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: /^Implementierungszeit/ })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Vorhaben' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('zeigt die Platte ohne die Läufe nicht, auch wenn die Nacharbeit da ist', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Vorhaben' })).toBeInTheDocument()
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Nacharbeit' })).not.toBeInTheDocument()
  })

  it('lässt die Platte bei einem Fehler der Nacharbeit still weg und zeigt „Abbruchgründe“ weiter', async () => {
    m.nacharbeit.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Abbruchgründe' })).toBeInTheDocument()
    await waitFor(() => expect(m.nacharbeit).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Nacharbeit' })).not.toBeInTheDocument()
  })

  it('öffnet die Karte über ihre Nummer wie „Letzter Run“, nur zum Lesen', async () => {
    m.karteNachNummer.mockResolvedValue(karte('Endpunkt im Detail'))
    renderPage()
    const nacharbeitPlatte = await screen.findByRole('region', { name: 'Nacharbeit' })
    fireEvent.click(within(nacharbeitPlatte).getByRole('button', { name: 'Pakete zurückgezogen: 1 von 14 — Karten zeigen' }))
    fireEvent.click(within(nacharbeitPlatte).getByRole('button', { name: 'Karte #1712 öffnen: Endpunkt bereitstellen' }))
    expect(await screen.findByTestId('karten-detail')).toHaveTextContent('Endpunkt im Detail')
    expect(screen.getByTestId('karten-detail')).toHaveAttribute('data-can-edit', 'false')
    expect(m.karteNachNummer).toHaveBeenCalledWith(5, 1712)
  })

  it('meldet eine nicht gefundene Karte wie „Letzter Run“ als Warnung', async () => {
    m.karteNachNummer.mockRejectedValue(new ApiError(404, 'Not Found'))
    renderPage()
    const nacharbeitPlatte = await screen.findByRole('region', { name: 'Nacharbeit' })
    fireEvent.click(within(nacharbeitPlatte).getByRole('button', { name: 'Pakete zurückgezogen: 1 von 14 — Karten zeigen' }))
    fireEvent.click(within(nacharbeitPlatte).getByRole('button', { name: 'Karte #1712 öffnen: Endpunkt bereitstellen' }))
    await waitFor(() => expect(mNotify).toHaveBeenCalledWith('Karte #1712 nicht gefunden — gelöscht oder kein Zugriff.', 'warning'))
  })
})

describe('LeitstandPage — Ansicht als XY (Issue #1928, Plan #1914 E16)', () => {
  const verborgen = () => new ApiError(403, 'Forbidden', undefined, undefined, 'vorschau-verborgen')
  const HINWEIS = 'Grace sieht diesen Bereich, die Vorschau zeigt ihn nicht.'

  afterEach(() => {
    auth.vorschau = null
  })

  it('zeigt bei vorschau-verborgen den Hinweis statt der Lauf-Bereiche und an „Abbruchgründe“ und „Nacharbeit“', async () => {
    auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    m.laeufe.mockRejectedValue(verborgen())
    m.klassen.mockRejectedValue(verborgen())
    m.nacharbeit.mockRejectedValue(verborgen())
    renderPage()
    const nacharbeitPlatte = await screen.findByRole('region', { name: 'Nacharbeit' })
    expect(within(nacharbeitPlatte).getByRole('note')).toHaveTextContent(HINWEIS)
    expect(within(screen.getByRole('region', { name: 'Abbruchgründe' })).getByRole('note')).toHaveTextContent(HINWEIS)
    // Laufband, Nachtlauf-Kachel, Verbrauch und Letzter Run stehen nicht da, an ihrer Stelle ein Hinweis.
    expect(screen.getAllByRole('note')).toHaveLength(3)
    expect(screen.queryByRole('region', { name: 'Jüngster Run' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: /Letzter Run/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('article', { name: 'Run · grün' })).not.toBeInTheDocument()
    expect(m.verbrauch).not.toHaveBeenCalled()
    expect(nacharbeitPlatte).not.toHaveTextContent('von 14')
    // Was der Admin selbst sehen darf, bleibt.
    expect(screen.getByRole('article', { name: 'Durchlaufzeit' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('anderer 403 behält das bisherige Verhalten: die Lauf-Bereiche fehlen still, ohne Hinweis', async () => {
    auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
    await waitFor(() => expect(m.nacharbeit).toHaveBeenCalled())
    expect(screen.queryByRole('note')).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Nacharbeit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Abbruchgründe' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Fluss und Alter in Arbeit (Issue #1778)', () => {
  it('stellt „Fluss“ und darunter „Alter in Arbeit“ nach dem Rumpf-Raster in voller Breite (AK 12)', async () => {
    renderPage()
    const flussPlatte = await screen.findByRole('region', { name: 'Fluss' })
    const alterPlatte = await screen.findByRole('region', { name: 'Alter in Arbeit' })
    expect(m.fluss).toHaveBeenCalledWith(1)
    expect(m.alter).toHaveBeenCalledWith(1)
    for (const platte of [screen.getByRole('region', { name: 'Durchsatz' }), await screen.findByRole('region', { name: 'Vorhaben' })]) {
      expect(platte.compareDocumentPosition(flussPlatte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
      expect(platte.contains(flussPlatte)).toBe(false)
    }
    expect(flussPlatte.compareDocumentPosition(alterPlatte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    // Voller Breite: Der Abschnitt liegt neben dem Rumpf-Raster, nicht in einer seiner Spalten.
    const abschnitt = screen.getByTestId('leitstand-fluss')
    expect(abschnitt).toContainElement(flussPlatte)
    expect(abschnitt).toContainElement(alterPlatte)
    expect(abschnitt.contains(screen.getByRole('region', { name: 'Durchsatz' }))).toBe(false)
    const rumpf = screen.getByTestId('leitstand-rumpf')
    expect(rumpf).not.toContainElement(abschnitt)
    expect(rumpf.compareDocumentPosition(abschnitt) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('trägt in einer leeren Spalte ihren Leersatz (AK 13)', async () => {
    renderPage()
    const alterPlatte = await screen.findByRole('region', { name: 'Alter in Arbeit' })
    expect(within(alterPlatte).getByTestId('alter-leer-ready')).toHaveTextContent('Keine Karte in Ready')
  })

  it('öffnet die Karte über ihre Nummer wie „Letzter Run“, nur zum Lesen (AK 9)', async () => {
    m.karteNachNummer.mockResolvedValue(karte('Endpunkt im Detail'))
    renderPage()
    const alterPlatte = await screen.findByRole('region', { name: 'Alter in Arbeit' })
    fireEvent.click(within(alterPlatte).getByRole('button', { name: 'Karte #1712 öffnen: Endpunkt bereitstellen' }))
    expect(await screen.findByTestId('karten-detail')).toHaveTextContent('Endpunkt im Detail')
    expect(screen.getByTestId('karten-detail')).toHaveAttribute('data-can-edit', 'false')
    expect(m.karteNachNummer).toHaveBeenCalledWith(5, 1712)
  })

  it('zeigt beide Platten auch ohne Recht auf die Runs (AK 10)', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Fluss' })).toBeInTheDocument()
    expect(await screen.findByRole('region', { name: 'Alter in Arbeit' })).toBeInTheDocument()
  })

  it('lässt eine Platte bei einem Fehler still weg und zeigt die andere weiter', async () => {
    m.fluss.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Alter in Arbeit' })).toBeInTheDocument()
    await waitFor(() => expect(m.fluss).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Fluss' })).not.toBeInTheDocument()
  })

  it('zeigt „Fluss“ weiter, wenn „Alter in Arbeit“ ausfällt', async () => {
    m.alter.mockRejectedValue(new ApiError(500, 'Kaputt'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Fluss' })).toBeInTheDocument()
    await waitFor(() => expect(m.alter).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Alter in Arbeit' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Auslieferung (Issue #1836)', () => {
  it('stellt „Auslieferung“ nach „Alter in Arbeit“ in den Abschnitt voller Breite', async () => {
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Auslieferung' })
    const alterPlatte = await screen.findByRole('region', { name: 'Alter in Arbeit' })
    expect(m.auslieferung).toHaveBeenCalledWith(1)
    expect(alterPlatte.compareDocumentPosition(platte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(screen.getByTestId('leitstand-fluss')).toContainElement(platte)
    expect(within(platte).getAllByRole('article')).toHaveLength(4)
  })

  it('zeigt die Platte auch ohne Recht auf die Runs (AK 16)', async () => {
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.nacharbeit.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    expect(await screen.findByRole('region', { name: 'Auslieferung' })).toBeInTheDocument()
  })

  it.each([
    ['einem Fehler', new ApiError(500, 'Kaputt')],
    ['403', new ApiError(403, 'Forbidden')],
  ])('lässt die Platte bei %s still weg und die übrigen stehen', async (_name, fehler) => {
    m.auslieferung.mockRejectedValue(fehler)
    renderPage()
    expect(await screen.findByRole('region', { name: 'Alter in Arbeit' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Fluss' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
    await waitFor(() => expect(m.auslieferung).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Auslieferung' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Codeanalyse (Issue #2280)', () => {
  it('stellt „Codeanalyse“ als letzte Platte nach „Auslieferung“ in den Abschnitt voller Breite (E15)', async () => {
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Codeanalyse' })
    const auslieferungPlatte = await screen.findByRole('region', { name: 'Auslieferung' })
    expect(m.codeanalyse).toHaveBeenCalledWith(1)
    expect(auslieferungPlatte.compareDocumentPosition(platte) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    const bereich = screen.getByTestId('leitstand-fluss')
    expect(bereich).toContainElement(platte)
    // Als letzte Platte: Der letzte Bereich des Abschnitts liegt in ihr.
    expect(platte).toContainElement(within(bereich).getAllByRole('region').at(-1)!)
    expect(within(platte).getByTestId('codeanalyse-leer')).toHaveTextContent('noch keine Messung')
    // Die bisherigen Platten bleiben an ihrem Platz (AK 10).
    expect(screen.getByRole('region', { name: 'Fluss' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Alter in Arbeit' })).toBeInTheDocument()
    expect(within(auslieferungPlatte).getAllByRole('article')).toHaveLength(4)
    expect(screen.getByRole('region', { name: 'Durchsatz' })).toBeInTheDocument()
  })

  it.each([
    ['einem Fehler', new ApiError(500, 'Kaputt')],
    ['403', new ApiError(403, 'Forbidden')],
  ])('lässt die Platte bei %s still weg und die übrigen stehen', async (_name, fehler) => {
    m.codeanalyse.mockRejectedValue(fehler)
    renderPage()
    expect(await screen.findByRole('region', { name: 'Auslieferung' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Fluss' })).toBeInTheDocument()
    await waitFor(() => expect(m.codeanalyse).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Codeanalyse' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Veröffentlichung (Issue #2326)', () => {
  /** Liegt `spaeter` im Dokument hinter `frueher`? */
  const folgt = (frueher: Node, spaeter: Node) => Boolean(frueher.compareDocumentPosition(spaeter) & Node.DOCUMENT_POSITION_FOLLOWING)

  it('stellt die Platte ganz oben unter die Strenge-Marke, vor Laufband und Kennzahlen, ohne Projekt und Board am Eintrag (Issue #2448)', async () => {
    m.veroeffentlichung.mockResolvedValue([auftrag()])
    m.projekte.mockResolvedValue([{ id: 5, name: 'P5', role: 'OWNER', createdAt: '2026-10-01T00:00:00Z', strictness: 'strict' }])
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Veröffentlichung' })
    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    const kopf = await screen.findByTestId('leitstand-kopf')
    expect(m.veroeffentlichung).toHaveBeenCalledWith(1)
    expect(platte).not.toHaveTextContent('Leitstand · Produkt')
    expect(folgt(kopf, platte)).toBe(true)
    expect(folgt(platte, band)).toBe(true)
    expect(folgt(platte, screen.getByRole('region', { name: 'Kennzahlen' }))).toBe(true)
    expect(screen.getByTestId('leitstand-rumpf')).not.toContainElement(platte)
  })

  it('stellt die Platte auch ohne Recht auf die Läufe ganz oben vor die Kennzahlen (Issue #2448)', async () => {
    m.veroeffentlichung.mockResolvedValue([auftrag()])
    m.laeufe.mockRejectedValue(new ApiError(403, 'Forbidden'))
    m.klassen.mockRejectedValue(new ApiError(403, 'Forbidden'))
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Veröffentlichung' })
    await waitFor(() => expect(m.laeufe).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Jüngster Run' })).not.toBeInTheDocument()
    expect(folgt(platte, screen.getByRole('region', { name: 'Kennzahlen' }))).toBe(true)
    expect(screen.getByTestId('leitstand-rumpf')).not.toContainElement(platte)
  })

  it('bestätigt per Klick und zeigt den neu geladenen Stand', async () => {
    m.veroeffentlichung.mockResolvedValueOnce([auftrag()]).mockResolvedValue([auftrag({ state: 'confirmed' })])
    m.bestaetigen.mockResolvedValue(undefined)
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Veröffentlichung' })
    fireEvent.click(within(platte).getByRole('button', { name: /^Bestätigen/ }))
    expect(await within(platte).findByText('bestätigt')).toBeInTheDocument()
    expect(m.bestaetigen).toHaveBeenCalledWith('42')
    expect(m.veroeffentlichung).toHaveBeenCalledTimes(2)
  })

  it.each([
    ['ohne Einträge', () => m.veroeffentlichung.mockResolvedValue([])],
    ['bei einem Fehler', () => m.veroeffentlichung.mockRejectedValue(new ApiError(500, 'Kaputt'))],
  ])('zeigt %s keine Platte und lässt die übrigen stehen', async (_name, stelle) => {
    stelle()
    renderPage()
    expect(await screen.findByRole('region', { name: 'Auslieferung' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Veröffentlichung' })).not.toBeInTheDocument()
  })
})

describe('LeitstandPage — Diagrammbalken auf dem Tablet im Querformat (Plan #1707, E7)', () => {
  beforeEach(() => {
    m.kpis.mockResolvedValue(
      kpis({
        implementationWeekly: [
          { weekStart: '2026-06-01T09:00:00Z', avgImplementationSeconds: 1800, sampleCount: 2 },
          { weekStart: '2026-06-08T09:00:00Z', avgImplementationSeconds: null, sampleCount: 0 },
        ],
      }),
    )
  })

  it('öffnet an Balken und Lücke die Erklärung per Antippen', async () => {
    setzeMedien({ tabletQuer: true })
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Implementierungszeit (Minuten)' })
    const balken = within(platte).getByTestId('balken-100')
    const luecke = within(platte).getByTestId('luecke-1')
    expect(balken).not.toHaveAttribute('title')
    expect(luecke).not.toHaveAttribute('title')

    fireEvent.click(balken)
    expect(screen.getByRole('tooltip')).toHaveTextContent('30 Minuten · 2 Karten')

    fireEvent.click(balken)
    await waitFor(() => expect(screen.queryByRole('tooltip')).not.toBeInTheDocument())
    fireEvent.click(luecke)
    expect(screen.getByRole('tooltip')).toHaveTextContent('KW 24: keine gemessene Karte')
  })

  it('trägt am Desktop das native title wie heute und öffnet per Klick nichts', async () => {
    renderPage()
    const platte = await screen.findByRole('region', { name: 'Implementierungszeit (Minuten)' })

    fireEvent.click(within(platte).getByTestId('balken-100'))
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    expect(within(platte).getByTestId('balken-100')).toHaveAttribute('title', '30 Minuten · 2 Karten')
    expect(within(platte).getByTestId('luecke-1')).toHaveAttribute('title', 'KW 24: keine gemessene Karte')
  })
})

describe('LeitstandPage — Verbrauch', () => {
  const kachel = (name: string) => screen.findByRole('article', { name })

  it('zeigt die Nacht mit Eingabe-Aufteilung, Ausgabe und Kosten samt Vergleich', async () => {
    renderPage()
    const eingabe = await kachel('Eingabe-Token')
    expect(eingabe).toHaveTextContent('4,82Mio')
    expect(within(eingabe).getByRole('img')).toHaveAccessibleName('Aufteilung der Eingabe: 76 Prozent aus dem Cache gelesen, 24 Prozent frisch')
    expect(eingabe).toHaveTextContent('Cache gelesen 3,66 Mio')
    expect(eingabe).toHaveTextContent('frisch 1,16 Mio')
    expect(await kachel('Ausgabe-Token')).toHaveTextContent('186Tsd')
    expect(await kachel('Ausgabe-Token')).toHaveTextContent('21 Tsd je Vorgang')
    expect(await kachel('Ausgabe-Token')).toHaveTextContent('1 Schicht')
    const kosten = await kachel('Kosten')
    expect(kosten).toHaveTextContent('12,40$')
    expect(within(kosten).getByTestId('delta-gut')).toHaveTextContent('▼ 1,70 $')
    expect(kosten).toHaveTextContent('1,38 $ je Vorgang')
    expect(screen.getByTestId('verbrauch-umfang')).toHaveTextContent(
      'Schicht vom 14.09.2026 auf den 15.09.2026 · 1 Run · 0 Sitzungen',
    )
    expect(m.verbrauch).toHaveBeenCalledWith(5, 'DAY', 0)
  })

  it('zeigt die Budgetzeile des Projekts über dem Umschalter (Issue #1969)', async () => {
    renderPage()

    const budget = await screen.findByTestId('budgetzeile-stand')
    expect(budget.textContent?.replaceAll('\u00a0', ' ')).toContain('laufender Monat: 40 $ von 100 $ (40 %)')
    expect(m.budget).toHaveBeenCalledWith(5)
  })

  it('zeigt die Implementierungszeit des Zeitraums für dieses Board', async () => {
    renderPage()
    const verbrauch = await screen.findByRole('group', { name: 'Verbrauch des Zeitraums' })
    const kachelImpl = within(verbrauch).getByRole('article', { name: 'Implementierungszeit' })
    await waitFor(() => expect(kachelImpl).toHaveTextContent('1,5Stunden'))
    expect(m.implementierung).toHaveBeenCalledWith(1, { from: '', to: '' })
  })

  it('wechselt den Zeitraum und zeigt dort den Verlauf der Ausgabe', async () => {
    renderPage()
    await kachel('Kosten')
    m.verbrauch.mockResolvedValue(
      zeitraum({
        current: kennzahlen({ type: 'WEEK', lastDay: '2026-09-20', runCount: 3, nightRunCount: 3, usage: { total: angaben(20), cardShare: angaben(null), remainder: angaben(null) }, usageByKind: jeGattung(angaben(20)) }),
        nights: [nacht('2026-09-14', 100), nacht('2026-09-15', null), nacht('2026-09-16', 300)],
      }),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Woche' }))
    expect(screen.getByRole('button', { name: 'Woche' })).toHaveAttribute('aria-pressed', 'true')
    await waitFor(() =>
      expect(screen.getByTestId('verbrauch-umfang')).toHaveTextContent('3 Runs · 0 Sitzungen'),
    )
    expect(m.verbrauch).toHaveBeenLastCalledWith(5, 'WEEK', 0)
    const ausgabe = await kachel('Ausgabe-Token')
    expect(within(ausgabe).getByTestId('funke')).toBeInTheDocument()
    expect(ausgabe).toHaveTextContent('3 Schichten')
    expect(within(await kachel('Kosten')).getByTestId('delta-schlecht')).toHaveTextContent('▲ 5,90 $')
  })

  it('zeigt ohne Messung Leerwerte, keinen Stapel, keinen Vergleich und den Hinweis zum Zeitraum', async () => {
    m.verbrauch.mockResolvedValue(
      zeitraum({
        current: kennzahlen({ noRuns: true, runCount: 0, nightRunCount: 0, cardCount: 0, usage: { total: angaben(null, null, null, null), cardShare: angaben(null), remainder: angaben(null) }, usageByKind: jeGattung(angaben(null, null, null, null)) }),
        nights: [],
      }),
    )
    renderPage()
    const eingabe = await kachel('Eingabe-Token')
    expect(eingabe).toHaveTextContent('keine Datenbasis')
    expect(within(eingabe).queryByRole('img')).not.toBeInTheDocument()
    expect(await kachel('Kosten')).not.toHaveTextContent('je Vorgang')
    expect(await kachel('Ausgabe-Token')).toHaveTextContent('0 Schichten')
    expect(
      screen.getByText('In diesem Zeitraum hat weder ein Run noch eine Sitzung stattgefunden.'),
    ).toBeInTheDocument()
  })

  it('meldet Laden und Fehler des Verbrauchs im Bereich', async () => {
    let ablehnen: (e: unknown) => void = () => undefined
    m.verbrauch.mockReturnValue(new Promise((_, reject) => (ablehnen = reject)))
    renderPage()
    expect(await screen.findByText('Der Verbrauch wird geladen …')).toBeInTheDocument()
    ablehnen(new Error('Netz'))
    expect(await screen.findByText('Der Verbrauch konnte nicht geladen werden.')).toBeInTheDocument()
  })

  it('verarbeitet eine verspätete Verbrauchsantwort nach einem Zeitraumwechsel nicht mehr', async () => {
    let erste: (z: VerbrauchZeitraum) => void = () => undefined
    let fehler: (e: unknown) => void = () => undefined
    m.verbrauch
      .mockReturnValueOnce(new Promise((resolve) => (erste = resolve)))
      .mockReturnValueOnce(new Promise((_, reject) => (fehler = reject)))
      .mockResolvedValue(
        zeitraum({ current: kennzahlen({ type: 'MONTH', runCount: 2, nightRunCount: 2 }) }),
      )
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Woche' }))
    fireEvent.click(screen.getByRole('button', { name: 'Monat' }))
    erste(zeitraum())
    fehler(new Error('spät'))
    await waitFor(() =>
      expect(screen.getByTestId('verbrauch-umfang')).toHaveTextContent(
        'September 2026 · 2 Runs · 0 Sitzungen',
      ),
    )
    expect(screen.queryByText('Der Verbrauch konnte nicht geladen werden.')).not.toBeInTheDocument()
  })
})

/**
 * Der Lauf, der nicht anlief (Issue #1502, Plan #1498 E9): Band „Jüngster Run" und Platte „Letzter
 * Run" tragen das Wort vor dem Grund und die braune LED aus dem Befund.
 */
describe('LeitstandPage — nicht angelaufener Lauf (#1502)', () => {
  const GRUND = 'Working Tree ist nicht sauber. Bitte committen oder aufraeumen, dann neu starten.'

  it('zeigt Wort und Grund in Laufband und „Letzter Run" mit brauner LED', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([
      lauf({
        abortReason: GRUND,
        processedCount: 0,
        items: [],
        outcome: { verdict: 'NOT_STARTED', decisiveItem: null, noWorkReason: null, abortReason: GRUND },
      }),
    ])
    renderPage()

    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(band).toHaveTextContent(`nicht angelaufen — ${GRUND}`)
    expect(within(band).getByTestId('led-braun')).toBeInTheDocument()
    const platte = await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(platte).toHaveTextContent(`nicht angelaufen — ${GRUND}`)
    expect(within(platte).getByTestId('led-braun')).toBeInTheDocument()
    expect(screen.queryAllByTestId('led-zinnob')).toHaveLength(0)
  })
})

describe('LeitstandPage — Lauf ohne Arbeit (#1069)', () => {
  const GRUND = 'Kein Eintrag trug das Label kit:nightrun'
  const ohneArbeit = () => lauf({ noWorkReason: GRUND, processedCount: 0, items: [] })

  it('zeigt den juengsten Lauf ohne Arbeit in Laufband und „Letzter Run" grau mit seinem Text', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([ohneArbeit()])
    renderPage()

    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(band).toHaveTextContent(GRUND)
    const platte = await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(platte).toHaveTextContent(GRUND)
    // Seit #1121 melden beide grau statt rot: Der Lauf fand nichts zu tun, und das ist kein Mangel.
    // Die Herkunftszeile bleibt davon unberuehrt (E10) und meldet weiter gruen.
    expect(within(band).getByTestId('led-grau')).toBeInTheDocument()
    expect(within(platte).getByTestId('led-grau')).toBeInTheDocument()
    expect(screen.queryAllByTestId('led-zinnob')).toHaveLength(0)
  })

  /**
   * Der Rueckfall des Servers („Grund unbekannt") ist seit #1185 derselbe ruhige Lauf, nur mit
   * blasserer Auskunft: grau statt rot. Die Auskunft steht in der Notizzeile des Plattenkopfs, die
   * Ueberschrift bleibt „Letzter Run · <Modus>" (Plan #1181 E7).
   */
  it('meldet den Lauf ohne Arbeit mit unbekanntem Grund grau und nennt ihn in der Notiz', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([lauf({ noWorkReason: GRUND_UNBEKANNT, processedCount: 0, items: [] })])
    renderPage()

    const platte = await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(platte).toHaveTextContent(GRUND_UNBEKANNT)
    expect(within(platte).getByTestId('led-grau')).toBeInTheDocument()
    expect(within(platte).queryAllByTestId('led-zinnob')).toHaveLength(0)
  })

  /**
   * Ein Lauf, der alle Pakete zurueckstellte: Er meldet keinen Grund, der Server faellt auf den
   * Rueckfalltext zurueck — und trotzdem hat er nicht nichts gefunden. Notiz und Laufband nennen
   * deshalb keinen Grund (Plan #1181 E11).
   */
  it('nennt am Lauf mit zurueckgestellten Paketen keinen Grund in Notiz und Laufband', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([
      lauf({
        noWorkReason: GRUND_UNBEKANNT,
        processedCount: 0,
        items: [paket(917, 'GREY', { errorClass: 'DEPENDENCY_UNMET' })],
      }),
    ])
    renderPage()

    const platte = await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(platte).not.toHaveTextContent(GRUND_UNBEKANNT)
    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(band).not.toHaveTextContent(GRUND_UNBEKANNT)
    expect(band).toHaveTextContent('Kette abgeschlossen — 1 Vorgang')
  })

  // E12: Er zaehlt mit, taucht aber in keiner Zeile der Klassenliste auf -- er hat keine Klasse.
  it('zaehlt den Lauf ohne Arbeit bei den Abbruchgruenden mit, fuehrt ihn aber in keiner Zeile', async () => {
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([ohneArbeit()])
    renderPage()

    const gruende = await screen.findByRole('region', { name: 'Abbruchgründe' })
    expect(gruende).toHaveTextContent('1 Run')
    expect(gruende).toHaveTextContent('Kein Abbruch in den aufbewahrten Runs.')
    expect(within(gruende).queryAllByRole('listitem')).toHaveLength(0)
  })

  /**
   * Festgehaltenes Verhalten (E10, Nicht-Ziel): Die LED der Herkunftszeile bewertet die
   * Einlieferung, nicht den Ausgang. Ein Lauf mit rotem Paket bleibt dort gruen — wer sie auf
   * `laufMelder` umstellte, faerbte jeden solchen Lauf um.
   */
  it('laesst die LED der Herkunftszeile an einem Lauf mit rotem Paket unveraendert', async () => {
    m.laeufe.mockResolvedValue([lauf({ noWorkReason: null })])
    renderPage()

    await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(screen.getAllByTestId('led-gruen').length).toBeGreaterThanOrEqual(1)
  })
})

describe('LeitstandPage — Der verstummte Lauf (#1092)', () => {
  // Ein Lauf, dessen Runner abgeschossen wurde: `complete` bleibt `false`, der Server nennt ihn
  // seit #1091 trotzdem FAILED. Die Anzeige liest den Befund, nicht `complete`.
  const verstummt = () =>
    lauf({ complete: false, items: [], outcome: serverBefund({ complete: false, verstummt: true, items: [] }) })

  it('meldet den verstummten Lauf zinnober und ohne Puls', async () => {
    m.laeufe.mockResolvedValue([verstummt()])
    renderPage()

    const letzter = await screen.findByRole('region', { name: 'Letzter Run · Kette' })
    expect(within(letzter).getByTestId('led-zinnob')).toHaveAttribute('data-puls', 'aus')
  })

  it('nimmt dem verstummten Lauf im Laufband den Puls und nennt den Beginn', async () => {
    m.laeufe.mockResolvedValue([verstummt()])
    renderPage()

    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(within(band).getByTestId('led-zinnob')).toHaveAttribute('data-puls', 'aus')
    expect(band).toHaveTextContent('Beginn')
  })

  it('laesst den laufenden Lauf weiter stahlblau pulsieren', async () => {
    m.laeufe.mockResolvedValue([lauf({ complete: false, items: [] })])
    renderPage()

    const band = await screen.findByRole('region', { name: 'Jüngster Run' })
    expect(within(band).getByTestId('led-stahl')).toHaveAttribute('data-puls', 'an')
  })
})

/**
 * Das festgefahrene Paket (Issue #1552, Plan #1547 E18, AK 1 aus #1546): Die Paketzeile trägt die
 * Klassenmarke `STUCK` wie jede andere, darunter stehen die Angaben mit der Überschrift
 * „Festgefahren“ — unterscheidbar von den übrigen roten und gelben Ausgängen.
 */
describe('LeitstandPage — festgefahrenes Paket (#1552)', () => {
  beforeEach(() => {
    m.laeufe.mockResolvedValue([
      lauf({
        mode: 'IMPLEMENTATION',
        items: [
          paket(940, 'RED', {
            errorClass: 'STUCK',
            durationMs: 1_200_000,
            excerpt: 'festgefahren an mvn verify nach 3 Versuchen',
            stuck: { check: 'mvn verify', error: 'OpenApiIT weicht ab', attempts: 3, sessionLimitMs: 3_600_000, sessionId: null },
            estimatedSavedMs: 2_400_000,
          }),
          paket(941, 'RED', { errorClass: 'CHECKS_RED' }),
          paket(942, 'RED', { errorClass: 'TIME_BUDGET_EXCEEDED' }),
          paket(943, 'RED', { errorClass: 'HARD_ABORT' }),
          paket(944, 'YELLOW', { errorClass: 'AWAITING_DECISION' }),
        ],
      }),
    ])
  })

  it('zeigt die Klassenmarke STUCK und darunter die Angaben mit der Überschrift „Festgefahren“', async () => {
    renderPage()
    const letzter = await screen.findByRole('region', { name: 'Letzter Run · Umsetzung' })
    const [festgefahren] = within(letzter).getAllByRole('listitem')

    expect(within(festgefahren).getByText('STUCK')).toBeInTheDocument()
    const angaben = within(festgefahren).getByRole('region', { name: 'Festgefahren' })
    expect(within(angaben).getByRole('heading', { name: 'Festgefahren' })).toBeInTheDocument()
    expect(angaben).toHaveTextContent('Prüfungmvn verify')
    expect(angaben).toHaveTextContent('Versuche3')
    expect(angaben).toHaveTextContent('Laufzeit bis Abbruch20 min')
    expect(angaben).toHaveTextContent('Zeitgrenze der Sitzung1 h 0 min')
    expect(angaben).toHaveTextContent('geschätzte gesparte Zeit40 min')
  })

  it('unterscheidet das festgefahrene Paket von Prüfungen rot, Zeitbudget, hartem Abbruch und wartender Entscheidung', async () => {
    renderPage()
    const letzter = await screen.findByRole('region', { name: 'Letzter Run · Umsetzung' })
    const [festgefahren, ...andere] = within(letzter).getAllByRole('listitem')

    expect(within(letzter).getAllByRole('region', { name: 'Festgefahren' })).toHaveLength(1)
    expect(andere.map((zeile) => within(zeile).queryByRole('region', { name: 'Festgefahren' }))).toEqual([null, null, null, null])
    expect(andere.map((zeile) => zeile.textContent)).toEqual([
      expect.stringContaining('CHECKS_RED'),
      expect.stringContaining('TIME_BUDGET_EXCEEDED'),
      expect.stringContaining('HARD_ABORT'),
      expect.stringContaining('AWAITING_DECISION'),
    ])
    for (const zeile of andere) {
      expect(zeile).not.toHaveTextContent('STUCK')
    }
    expect(festgefahren).not.toHaveTextContent(/CHECKS_RED|TIME_BUDGET_EXCEEDED|HARD_ABORT|AWAITING_DECISION/)
  })

  it('lässt die Angaben auch unter dem Filter „Nur Abbrüche“ stehen', async () => {
    renderPage()
    const letzter = await screen.findByRole('region', { name: 'Letzter Run · Umsetzung' })
    fireEvent.click(within(letzter).getByRole('button', { name: 'Nur Abbrüche' }))

    expect(within(letzter).getByRole('region', { name: 'Festgefahren' })).toBeInTheDocument()
  })

  it('öffnet die Karte weiterhin über die Zeile', async () => {
    m.karteNachNummer.mockResolvedValue(karte('Paket 940 im Detail'))
    renderPage()
    const letzter = await screen.findByRole('region', { name: 'Letzter Run · Umsetzung' })
    fireEvent.click(within(letzter).getByRole('button', { name: 'Karte #940 öffnen: Paket 940' }))

    expect(await screen.findByTestId('karten-detail')).toHaveTextContent('Paket 940 im Detail')
  })
})

describe('LeitstandPage auf Englisch', () => {
  function renderEnglisch(pfad = '/boards/1/leitstand') {
    return renderMitSprache(
      <MemoryRouter initialEntries={[pfad]}>
        <Routes>
          <Route path="/boards/:boardId/leitstand" element={<LeitstandPage />} />
        </Routes>
      </MemoryRouter>,
      'en',
    )
  }

  it('lehnt eine ungültige Board-ID auf Englisch ab', () => {
    renderEnglisch('/boards/abc/leitstand')
    expect(screen.getByRole('alert')).toHaveTextContent('Invalid board ID.')
  })

  it('zeigt Überschrift, Laufband und Kacheln auf Englisch mit Dezimalpunkt und AM/PM', async () => {
    renderEnglisch()
    expect(await screen.findByRole('heading', { level: 1, name: 'Control Room Entwicklung' })).toBeInTheDocument()
    const band = await screen.findByRole('region', { name: 'Latest run' })
    expect(within(band).getByTestId('laufband-titel')).toHaveTextContent('Chain completed — 4 items')
    expect(band.textContent).toMatch(/#930 Paket 930 · Started Sep 14, 11:10\sPM/)
    expect(band).toHaveTextContent('Time252 min')
    expect(band).toHaveTextContent('Cost12.40 $')
    const durchsatz = await screen.findByRole('article', { name: 'Throughput · week' })
    expect(durchsatz).toHaveTextContent('12cards')
    expect(durchsatz).toHaveTextContent('2 weeks')
    expect(screen.getByRole('article', { name: 'Lead time' })).toHaveTextContent('3.2days')
    // Die erste Kachel dieses Namens ist die der Kennzahlen; die zweite steht im Verbrauch.
    const implementierung = screen.getAllByRole('article', { name: 'Implementation time' })[0]
    expect(implementierung).toHaveTextContent('14.8hours')
    expect(implementierung).toHaveTextContent('61 cards')
    const gruen = await screen.findByRole('article', { name: 'Run · green' })
    expect(within(gruen).getByRole('img')).toHaveAccessibleName('2 green, 1 yellow, 1 red')
    expect(gruen).toHaveTextContent('2 green1 yellow1 red')
    expect(gruen).toHaveTextContent('last 4 packages')
  })

  it('nennt Herkunft und letzten Run auf Englisch', async () => {
    renderEnglisch()
    expect(await screen.findByText(/^Delivered by the Chain at \d{1,2}:\d\d\s[AP]M — automatically/)).toBeInTheDocument()
    expect(screen.getByText('Token kette')).toBeInTheDocument()
    expect(screen.getByText('4 items · 0 uninterpreted lines')).toBeInTheDocument()
    const letzter = await screen.findByRole('region', { name: 'Last run · Chain' })
    expect(letzter).toHaveTextContent('4 packages')
    expect(within(letzter).getByTestId('dauer-917')).toHaveAttribute('aria-label', 'Duration 18 min 42 s')
    expect(within(letzter).getByRole('button', { name: 'All' })).toBeInTheDocument()
    expect(within(letzter).getByRole('button', { name: 'Open card #917: Paket 917' })).toBeInTheDocument()
  })

  it('nennt einen hochgeladenen Lauf mit einem Vorgang auf Englisch', async () => {
    m.laeufe.mockResolvedValue([lauf({ origin: 'UPLOAD', tokenName: null, complete: false, items: [paket(1, 'GREEN')] })])
    renderEnglisch()
    expect(await screen.findByText(/^Uploaded in the browser at \d{1,2}:\d\d\s[AP]M\.$/)).toBeInTheDocument()
    expect(screen.getByText('1 item · 0 uninterpreted lines')).toBeInTheDocument()
    expect(screen.getByTestId('laufband-titel')).toHaveTextContent('Chain running — item 1 of 1')
    expect(screen.getByRole('region', { name: 'Latest run' }).textContent).toMatch(/since \d{1,2}:\d\d\s[AP]M/)
    const gruen = await screen.findByRole('article', { name: 'Run · green' })
    expect(gruen).toHaveTextContent('last package')
  })

  it('nennt die Marken einer gleichzeitigen Nacht auf Englisch in Zeile und Beschriftung (Issue #1880)', async () => {
    m.laeufe.mockResolvedValue([
      lauf({ items: [paket(4712, 'GREEN', { concurrency: { concurrent: true, checkWaitMs: 60_000, deferredAtMerge: true } })] }),
    ])
    renderEnglisch()
    const letzter = await screen.findByRole('region', { name: 'Last run · Chain' })
    const taste = within(letzter).getByRole('button', { name: 'Open card #4712: Paket 4712 — concurrent, merge deferred' })
    expect(taste).toHaveTextContent('concurrentmerge deferred')
  })

  it('sagt Leerfälle des letzten Runs auf Englisch', async () => {
    m.laeufe.mockResolvedValue([lauf({ items: [paket(1, 'GREEN')] })])
    const { unmount } = renderEnglisch()
    const letzter = await screen.findByRole('region', { name: 'Last run · Chain' })
    fireEvent.click(within(letzter).getByRole('button', { name: 'Aborts only' }))
    expect(letzter).toHaveTextContent('No abort in this run.')
    unmount()

    m.laeufe.mockResolvedValue([lauf({ items: [], complete: false })])
    renderEnglisch()
    expect(await screen.findByRole('region', { name: 'Last run · Chain' })).toHaveTextContent(
      'The run has not reported a work package yet.',
    )
    expect(screen.getByTestId('laufband-titel')).toHaveTextContent('Chain running')
  })

  it('meldet eine nicht ladbare Karte auf Englisch', async () => {
    m.karteNachNummer.mockRejectedValueOnce(new ApiError(404, 'Not Found')).mockRejectedValueOnce(new Error('Netz'))
    renderEnglisch()
    const letzter = await screen.findByRole('region', { name: 'Last run · Chain' })
    fireEvent.click(within(letzter).getByRole('button', { name: 'Open card #917: Paket 917' }))
    await waitFor(() => expect(mNotify).toHaveBeenCalledWith('Card #917 not found — deleted or no access.', 'warning'))
    fireEvent.click(within(letzter).getByRole('button', { name: 'Open card #922: Paket 922' }))
    await waitFor(() => expect(mNotify).toHaveBeenCalledWith('Card could not be loaded.', 'error'))
  })

  it('meldet Laden und Fehler der Kennzahlen auf Englisch', async () => {
    let ablehnen: (e: unknown) => void = () => undefined
    m.kpis.mockReturnValue(new Promise((_, reject) => (ablehnen = reject)))
    renderEnglisch()
    expect(screen.getByText('Loading key figures …')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: 'Control Room' })).toBeInTheDocument()
    ablehnen(new Error('kaputt'))
    expect(await screen.findByText('Key figures could not be loaded.')).toBeInTheDocument()
  })

  it('zeigt die Platten des Rumpfs auf Englisch', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        implementationWeekly: [
          { weekStart: '2026-06-01T09:00:00Z', avgImplementationSeconds: 1800, sampleCount: 2 },
          { weekStart: '2026-06-08T09:00:00Z', avgImplementationSeconds: null, sampleCount: 0 },
          { weekStart: '2026-06-15T09:00:00Z', avgImplementationSeconds: 7200, sampleCount: 1 },
        ],
      }),
    )
    renderEnglisch()
    const platte = await screen.findByRole('region', { name: 'Implementation time (minutes)' })
    expect(platte).toHaveTextContent('Average per week · 3 weeks')
    expect(within(platte).getByRole('img')).toHaveAccessibleName(
      'Implementation time of the last 3 weeks: 30 minutes, no measurement, 2.0 hours, latest 2.0 hours',
    )
    expect(within(platte).getAllByTestId(/^balken-/).map((b) => b.getAttribute('title'))).toEqual([
      '30 minutes · 2 cards',
      '2.0 hours · 1 card',
    ])
    expect(within(platte).getByTestId('luecke-1')).toHaveAttribute('title', 'CW 24: no measured card')
    expect(within(platte).getAllByTestId(/^wert-/).map((w) => w.textContent)).toEqual(['30', '120'])
    const durchsatz = screen.getByRole('region', { name: 'Throughput' })
    expect(durchsatz).toHaveTextContent('completed cards per week · 2 weeks')
    expect(within(durchsatz).getByRole('img')).toHaveAccessibleName('Throughput of the last 2 weeks: 10, 12 cards, latest 12')
    expect(within(durchsatz).getAllByTestId(/^balken-/).map((b) => b.getAttribute('title'))).toEqual(['10 cards', '12 cards'])
    const gruende = await screen.findByRole('region', { name: 'Abort reasons' })
    expect(gruende).toHaveTextContent('2 runs')
    const vorhaben = screen.getByRole('region', { name: 'Epics' })
    expect(vorhaben).toHaveTextContent('open')
  })

  it('sagt die Leerzustände des Rumpfs auf Englisch', async () => {
    m.kpis.mockResolvedValue(
      kpis({
        avgLeadTimeSeconds: null,
        leadTimeSampleCount: 0,
        throughput: [{ weekStart: '2026-06-01T09:00:00Z', doneCount: 0 }],
        implementationWeekly: [{ weekStart: '2026-06-01T09:00:00Z', avgImplementationSeconds: null, sampleCount: 0 }],
      }),
    )
    m.klassen.mockResolvedValue({})
    m.laeufe.mockResolvedValue([lauf()])
    m.prognose.mockResolvedValue({ throughputDays: 0, epics: [] })
    renderEnglisch()
    expect(await screen.findByRole('article', { name: 'Lead time' })).toHaveTextContent('—no data')
    expect(screen.getByRole('region', { name: 'Throughput' })).toHaveTextContent('No completed card in the last weeks yet.')
    expect(screen.getByRole('region', { name: 'Implementation time (minutes)' })).toHaveTextContent(
      'No measured implementation time in the last weeks yet.',
    )
    const gruende = await screen.findByRole('region', { name: 'Abort reasons' })
    expect(gruende).toHaveTextContent('No abort in the retained runs.')
    expect(gruende).toHaveTextContent('1 run')
    expect(screen.getByRole('region', { name: 'Epics' })).toHaveTextContent('No open epic.')
  })

  it('zeigt den Verbrauch auf Englisch', async () => {
    renderEnglisch()
    expect(await screen.findByRole('region', { name: 'Usage' })).toBeInTheDocument()
    expect(await screen.findByRole('article', { name: 'Input tokens' })).toHaveTextContent('4.82M')
    expect(screen.getByRole('article', { name: 'Cost' })).toHaveTextContent('12.40$')
  })
})
