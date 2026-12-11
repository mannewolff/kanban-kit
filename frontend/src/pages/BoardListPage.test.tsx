import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { boardsApi } from '../api/boards'
import { cardsApi, type Card } from '../api/cards'
import { ApiError } from '../api/client'
import type { KitNamenZustand } from '../api/kitNamen'
import { labelsApi } from '../api/labels'
import { projectsApi } from '../api/projects'
import { epicsApi, type Epic } from '../api/epics'
import { membersApi } from '../api/members'
import { SnackbarProvider } from '../components/SnackbarProvider'
import { BoardListPage } from './BoardListPage'
import { renderMitSprache } from '../i18n/renderMitSprache'
import { ARCHIVED_STATUS_COLOR } from '../lib/statusColors'
import { ThemeProvider } from '@mui/material/styles'
import { cssRegel, cssRegelMit } from '../test/cssRegel'
import { theme } from '../theme'
import { de } from '../i18n/de'
import { KIT_NAMEN } from '../test/kitNamen'
import { HALTEZEIT_MS } from '../lib/fingerZiehen'
import { TabletQuerProvider } from '../lib/tabletQuer'
import { setzeMedien } from '../test/setup'

function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((r) => {
    resolve = r
  })
  return { promise, resolve }
}

// Vorschau-Zustand der „Ansicht als XY“ (Plan #1914, E15); außer im eigenen Block ohne Vorschau.
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../auth/AuthContext', () => ({
  useAuth: () => ({ user: { userId: 1, memberships: [{ projectId: 9, role: 'OWNER' }] }, vorschau: auth.vorschau }),
}))
const vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
beforeEach(() => {
  auth.vorschau = null
})
vi.mock('../api/boards', () => ({ boardsApi: { get: vi.fn() } }))
vi.mock('../api/cards', () => ({
  cardsApi: {
    list: vi.fn(),
    // Das CardDetailModal lädt die volle Beschreibung beim Öffnen nach (Issue #769).
    get: vi.fn().mockResolvedValue({ description: null }),
    move: vi.fn(),
    restore: vi.fn(),
    moveToIdeaStorage: vi.fn(),
    create: vi.fn(),
    getActivity: vi.fn().mockResolvedValue([]),
    // Der Detail-Dialog eines Vorhabens lädt seinen Herkunftsbaum nach (Issue #644).
    epicTree: vi.fn().mockResolvedValue([]),
    // Der Detail-Dialog einer Karte lädt ihren Zweig im Herkunftsbaum nach (Issue #1986).
    cardTree: vi.fn().mockResolvedValue([]),
    update: vi.fn(),
    setAssignees: vi.fn(),
    setLabels: vi.fn(),
  },
}))
vi.mock('../api/epics', () => ({ epicsApi: { list: vi.fn() } }))
// Das Namen-Register ist geladen; die Fachplan-Taste prüft auch Laden und Ladefehler (Issue #2045).
const kitNamen = vi.hoisted(() => ({ zustand: null as KitNamenZustand | null }))
beforeEach(() => {
  kitNamen.zustand = null
})
vi.mock('../api/kitNamen', async (original) => ({
  ...(await original<typeof import('../api/kitNamen')>()),
  useKitNamen: (): KitNamenZustand => kitNamen.zustand ?? { status: 'fertig', daten: KIT_NAMEN },
}))
vi.mock('../api/labels', () => ({ labelsApi: { list: vi.fn().mockResolvedValue([]) } }))
vi.mock('../api/members', () => ({ membersApi: { list: vi.fn().mockResolvedValue([]) } }))
vi.mock('../api/projects', () => ({ projectsApi: { list: vi.fn() } }))
vi.mock('../api/comments', () => ({ commentsApi: { list: vi.fn().mockResolvedValue([]), create: vi.fn(), update: vi.fn(), remove: vi.fn() } }))
vi.mock('../api/attachments', () => ({ attachmentsApi: { list: vi.fn().mockResolvedValue([]), upload: vi.fn(), remove: vi.fn(), fetchBlob: vi.fn() } }))
// BoardListPage selbst kennt keinen Editiermodus; das eingebettete CardDetailModal aber schon —
// für dessen Bearbeiten-Button laufen die Tests mit editMode=true.
vi.mock('../lib/EditModeContext', () => ({
  useEditMode: () => ({ editMode: true, setEditMode: vi.fn(), toggleEditMode: vi.fn() }),
}))

const mBoards = boardsApi as unknown as { get: ReturnType<typeof vi.fn> }
const mCards = cardsApi as unknown as {
  list: ReturnType<typeof vi.fn>
  restore: ReturnType<typeof vi.fn>
  move: ReturnType<typeof vi.fn>
  update: ReturnType<typeof vi.fn>
  moveToIdeaStorage: ReturnType<typeof vi.fn>
  create: ReturnType<typeof vi.fn>
}
const mEpics = epicsApi as unknown as { list: ReturnType<typeof vi.fn> }
const mProjects = projectsApi as unknown as { list: ReturnType<typeof vi.fn> }
const mLabels = labelsApi as unknown as { list: ReturnType<typeof vi.fn> }

const base = {
  boardId: 1, positionInColumn: 0, movedToDoneAt: null as string | null,
  dependencies: [] as number[], type: 'CARD' as const, parentId: null as number | null, shortcode: null as string | null, assignees: [] as number[], dueDate: null as string | null, labels: [] as number[],
  derivedFrom: null as number | null,
  status: null,
  canSetStatus: false,
  herkunft: null,
  // Die Listen-Antwort liefert die Beschreibung nur noch als Auszug (Issue #771); `description`
  // ist dort immer `null`. Die Fixturen tragen den Vorschautext deshalb in `excerpt`.
  excerpt: null as string | null,
}
const active: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Aufgabe', description: '# Titel\nText **fett**', excerpt: '# Titel\nText **fett**', archived: false }
const archived: Card = { ...base, id: 101, columnId: 20, number: 2, title: 'AlteKarte', description: 'x', archived: true }
// `memberNumbers: [1]` fasst die Zugehörigkeit der Karte #1: Die Zuordnung rechnet über die
// Vorhaben-Liste, nicht über `parentId` (Issue #689) — das Muster „parentId gesetzt,
// memberNumbers leer" gibt es real nicht.
const epic: Epic = { id: 7, number: 1, title: 'Mein Epic', description: null, shortcode: 'EP1', done: 0, total: 1, memberNumbers: [1], rootNumbers: [], requirementCardNumber: null }

function renderPage(cards: Card[] = [active, archived]) {
  mBoards.get.mockResolvedValue({
    id: 1, projectId: 9, name: 'B', createdAt: '',
    columns: [
      { id: 10, name: 'Backlog', position: 0, wipLimit: null },
      { id: 20, name: 'Done', position: 1, wipLimit: null },
    ],
  })
  mCards.list.mockResolvedValue(cards)
  mEpics.list.mockResolvedValue([])
  mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
  return render(
    <SnackbarProvider>
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>
    </SnackbarProvider>,
  )
}

/** Server-Ablehnung mit einer für den Nutzer formulierten Meldung in `detail` (RFC 9457). */
const serverfehler = (text: string) => new ApiError(409, 'Conflict', undefined, text)

/** Prüft den Fehler-Toast: Der Text steht dort, und der Alert trägt die Severity `error`. */
async function erwarteFehlerToast(text: string) {
  expect(await screen.findByText(text)).toBeInTheDocument()
  expect(await screen.findByRole('alert', { hidden: true })).toHaveClass('MuiAlert-filledError')
}

/**
 * Eine Liste mit genau einer Karte (`active`, Nummer 1) und dem Vorhaben `epic`, das sie über
 * `memberNumbers` führt — ohne `parentId` an der Karte (Issue #689).
 */
function renderEpicPage() {
  mBoards.get.mockResolvedValue({
    id: 1, projectId: 9, name: 'B', createdAt: '',
    columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
  })
  mCards.list.mockResolvedValue([active])
  mEpics.list.mockResolvedValue([epic])
  return render(
    <MemoryRouter initialEntries={['/boards/1/list']}>
      <Routes>
        <Route path="/boards/:boardId/list" element={<BoardListPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

/**
 * Der Hinweis, der zum Umordnen von Karten per Drag anleitet. Er spricht bewusst nicht vom
 * „Sortieren" — das heißt seit Issue #700 nur noch das Sortieren nach Spalteninhalt.
 */
const UMORDNEN_HINWEIS =
  'Kartenreihenfolge ändern: dazu genau einen Status-Filter wählen und den Archiv-Filter abwählen.'

/** Board mit genau einer Spalte: der Zustand, in dem Umordnen per Drag möglich ist. */
function einspaltigesBoard(boardId: number, projectId = 9) {
  return {
    id: boardId, projectId, name: 'B', createdAt: '',
    columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
  }
}

// Board-Reihenfolge (positionInColumn): Beta, Zebra, Anton. Weder nach Titel noch nach Nr fällt sie
// mit einer der beiden Sortierrichtungen zusammen — nur so belegt ein Test, welcher Zustand gilt.
const beta: Card = { ...base, id: 100, columnId: 10, number: 3, title: 'Beta', description: '', archived: false, positionInColumn: 0 }
const zebra: Card = { ...base, id: 101, columnId: 10, number: 1, title: 'Zebra', description: '', archived: false, positionInColumn: 1 }
const anton: Card = { ...base, id: 102, columnId: 10, number: 2, title: 'Anton', description: '', archived: false, positionInColumn: 2 }

function renderSortPage(cards: Card[] = [beta, zebra, anton], projectId = 9) {
  mBoards.get.mockImplementation((bid: number) => Promise.resolve(einspaltigesBoard(bid, projectId)))
  mCards.list.mockResolvedValue(cards)
  mEpics.list.mockResolvedValue([])
  mCards.move.mockResolvedValue({})
  return render(
    <MemoryRouter initialEntries={['/boards/1/list']}>
      <BoardWechsler />
      <Routes>
        <Route path="/boards/:boardId/list" element={<BoardListPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

/** Wechselt den Routen-Parameter, ohne die Seite neu zu montieren. */
function BoardWechsler() {
  const navigate = useNavigate()
  return <button onClick={() => navigate('/boards/2/list')}>Board wechseln</button>
}

/** Die Titel der Zeilen in ihrer angezeigten Reihenfolge. */
function zeilenTitel(): string[] {
  return screen
    .getAllByLabelText(/^Detail öffnen: /)
    .map((el) => el.getAttribute('aria-label')!.replace('Detail öffnen: ', ''))
}

function fakeStorage(): Storage {
  const map = new Map<string, string>()
  return {
    getItem: (k) => map.get(k) ?? null,
    setItem: (k, v) => void map.set(k, String(v)),
    removeItem: (k) => void map.delete(k),
    clear: () => map.clear(),
    key: (i) => [...map.keys()][i] ?? null,
    get length() { return map.size },
  }
}

describe('BoardListPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('localStorage', fakeStorage())
    // Die Bestandstests prüfen die ungruppierte Liste; die Gruppierung nach Vorhaben hat eigene Tests.
    localStorage.setItem('manban.listGruppierung', 'keine')
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
  })

  it('zeigt den Breadcrumb-Pfad ab Projekte', async () => {
    renderPage()
    expect(await screen.findByRole('link', { name: 'Projekte' })).toHaveAttribute('href', '/projects')
  })

  it('zeigt aktive Karten mit Status-Chip und Body-Vorschau, archivierte erst nach Filter', async () => {
    renderPage()
    expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
    expect(screen.getByText('Titel Text fett')).toBeInTheDocument()
    // Archivierte Karte ist per Default ausgeblendet.
    expect(screen.queryByText('AlteKarte')).not.toBeInTheDocument()

    fireEvent.click(screen.getByLabelText('Filter Archiv'))
    expect(await screen.findByText('AlteKarte')).toBeInTheDocument()
  })

  it('trägt den Status als Plakette mit LED in der Zeile, archivierte in ihrer eigenen Farbe (#980)', async () => {
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))

    const aufgabe = within(await screen.findByLabelText('Detail öffnen: Aufgabe')).getByTestId('zustand-100')
    expect(aufgabe).toHaveTextContent('Backlog')
    expect(cssRegel(within(aufgabe).getByTestId('zustand-led-100'))).toContain('background-color: var(--mb-palette-status-backlog-dot')
    const alt = within(screen.getByLabelText('Detail öffnen: AlteKarte')).getByTestId('zustand-101')
    expect(alt).toHaveTextContent('Archiv')
    expect(cssRegel(within(alt).getByTestId('zustand-led-101'))).toContain('background-color: var(--mb-palette-status-archived-dot')
    expect(cssRegel(screen.getByLabelText('Detail öffnen: Aufgabe'))).not.toContain('border-left:')
    expect(ARCHIVED_STATUS_COLOR.dot).toBe('var(--mb-palette-status-archived-dot)')
  })

  it('stellt eine archivierte Karte über die Zeilen-Aktion wieder her', async () => {
    mCards.restore.mockResolvedValue({})
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    await screen.findByText('AlteKarte')

    // Nur die archivierte Karte trägt die Wiederherstellen-Aktion.
    expect(screen.queryByLabelText('Karte Aufgabe wiederherstellen')).not.toBeInTheDocument()
    fireEvent.click(screen.getByLabelText('Karte AlteKarte wiederherstellen'))

    await waitFor(() => expect(mCards.restore).toHaveBeenCalledWith(101))
  })

  it('zeigt die Server-Meldung, wenn das Wiederherstellen scheitert, und lädt den Serverstand nach', async () => {
    mCards.restore.mockRejectedValue(serverfehler('Die Karte wurde inzwischen gelöscht.'))
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    await screen.findByText('AlteKarte')
    mCards.list.mockClear()

    fireEvent.click(screen.getByLabelText('Karte AlteKarte wiederherstellen'))

    await erwarteFehlerToast('Die Karte wurde inzwischen gelöscht.')
    // Nach einem Konflikt zeigt die Liste den Serverstand — der Nachladeschritt läuft im `finally`.
    await waitFor(() => expect(mCards.list).toHaveBeenCalled())
  })

  it('fällt beim Wiederherstellen ohne Server-Meldung auf den eigenen Text zurück', async () => {
    mCards.restore.mockRejectedValue(new TypeError('Failed to fetch'))
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    await screen.findByText('AlteKarte')

    fireEvent.click(screen.getByLabelText('Karte AlteKarte wiederherstellen'))

    await erwarteFehlerToast('Karte wiederherstellen fehlgeschlagen.')
  })

  it('zeigt die Server-Meldung, wenn ein Zeilen-Drop scheitert, und lädt den Serverstand nach', async () => {
    const first: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    const second: Card = { ...base, id: 103, columnId: 10, number: 4, title: 'Zweite', description: '', archived: false, positionInColumn: 1 }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([first, second])
    mEpics.list.mockResolvedValue([])
    mCards.move.mockRejectedValue(serverfehler('Die Karte liegt inzwischen woanders.'))
    render(
      <SnackbarProvider>
        <MemoryRouter initialEntries={['/boards/1/list']}>
          <Routes>
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
          </Routes>
        </MemoryRouter>
      </SnackbarProvider>,
    )
    await screen.findByText('Erste')
    mCards.list.mockClear()

    const dataTransfer = { setData: vi.fn() }
    fireEvent.dragStart(screen.getByText('Erste'), { dataTransfer })
    fireEvent.dragOver(screen.getByText('Zweite'), { dataTransfer })
    fireEvent.drop(screen.getByText('Zweite'), { dataTransfer })

    await erwarteFehlerToast('Die Karte liegt inzwischen woanders.')
    await waitFor(() => expect(mCards.list).toHaveBeenCalled())
  })

  it('öffnet das Detail-Modal beim Klick auf eine Zeile', async () => {
    renderPage()
    fireEvent.click(await screen.findByText('Aufgabe'))
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
  })

  it('zeigt jede aktive Karte der Spalte — es gibt keine Ideen-Zone mehr (Issue #1202)', async () => {
    renderPage([active])
    await screen.findByText('Aufgabe')

    expect(screen.queryByTestId('idea-zone')).not.toBeInTheDocument()
  })

  it('sortiert Spalten per Header-Drag um und merkt die Reihenfolge', async () => {
    renderPage()
    await screen.findByText('Aufgabe')

    // Vorher: erste Spalte ist 'Nr'.
    const before = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(before[0]).toBe('Spalte Nr')

    fireEvent.dragStart(screen.getByLabelText('Spalte Beschreibung'))
    fireEvent.dragOver(screen.getByLabelText('Spalte Nr'))
    fireEvent.drop(screen.getByLabelText('Spalte Nr'))
    fireEvent.dragEnd(screen.getByLabelText('Spalte Nr'))

    // Nachher: 'Beschreibung' steht vorne und die Reihenfolge liegt in localStorage.
    const after = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(after[0]).toBe('Spalte Beschreibung')
    expect(JSON.parse(localStorage.getItem('manban.listColumns')!)).toEqual(
      ['excerpt', 'number', 'status', 'epic', 'title'],
    )
  })

  it('merkt die Spaltenreihenfolge über einen Neu-Mount hinweg', async () => {
    const view = renderPage()
    await screen.findByText('Aufgabe')
    fireEvent.dragStart(screen.getByLabelText('Spalte Beschreibung'))
    fireEvent.dragOver(screen.getByLabelText('Spalte Nr'))
    fireEvent.drop(screen.getByLabelText('Spalte Nr'))
    view.unmount()

    renderPage()
    await screen.findByText('Aufgabe')
    const order = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(order[0]).toBe('Spalte Beschreibung')
  })

  it('gilt mit Reihenfolge und Breite auch auf einem anderen Board', async () => {
    localStorage.setItem('manban.listColumns', JSON.stringify(['excerpt', 'title', 'number', 'status', 'epic']))
    localStorage.setItem('manban.listExcerptWidth', '45')
    mBoards.get.mockResolvedValue({
      id: 2, projectId: 9, name: 'Zweites', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([active])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/2/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByText('Aufgabe')

    const order = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(order[0]).toBe('Spalte Beschreibung')
  })

  it('entfernt board-gebundene Alt-Schlüssel für Reihenfolge und Breite beim Laden', async () => {
    localStorage.setItem('manban.listColumns.1', JSON.stringify(['excerpt']))
    localStorage.setItem('manban.listExcerptWidth.7', '42')
    localStorage.setItem('manban.listFilters.1', JSON.stringify([10]))
    renderPage()
    await screen.findByText('Aufgabe')

    expect(localStorage.getItem('manban.listColumns.1')).toBeNull()
    expect(localStorage.getItem('manban.listExcerptWidth.7')).toBeNull()
    // Der Spalten-Filter bleibt bewusst board-gebunden und wird nicht angetastet.
    expect(localStorage.getItem('manban.listFilters.1')).not.toBeNull()
  })

  it('bricht nicht ab, wenn beim Aufräumen der Alt-Schlüssel localStorage wirft', async () => {
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => undefined,
      removeItem: () => { throw new Error('nope') },
      clear: () => undefined,
      key: () => 'manban.listColumns.1',
      get length() { return 1 },
    })
    renderPage()
    expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
  })

  it('verwirft eine spät auflösende Karten-Antwort der alten Board-ID nach einem ID-Wechsel', async () => {
    const boardShape = (id: number) => ({
      id, projectId: 9, name: 'B', createdAt: '',
      columns: [
        { id: 10, name: 'Backlog', position: 0, wipLimit: null },
        { id: 20, name: 'Done', position: 1, wipLimit: null },
      ],
    })
    mBoards.get.mockImplementation((id: number) => Promise.resolve(boardShape(id)))
    mEpics.list.mockResolvedValue([])

    const oldCard: Card = { ...base, id: 200, columnId: 10, number: 5, title: 'AlteAufgabe', description: 'x', archived: false }
    const newCard: Card = { ...base, id: 300, columnId: 10, number: 6, title: 'NeueAufgabe', description: 'y', archived: false }
    const dOld = deferred<Card[]>()
    const dNew = deferred<Card[]>()
    mCards.list.mockReturnValueOnce(dOld.promise).mockReturnValueOnce(dNew.promise)

    function Nav() {
      const navigate = useNavigate()
      return <button onClick={() => navigate('/boards/2/list')}>wechseln</button>
    }
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Nav />
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    // Wechsel auf Board 2, bevor die Karten von Board 1 geladen sind.
    fireEvent.click(screen.getByText('wechseln'))
    dNew.resolve([newCard])
    expect(await screen.findByText('NeueAufgabe')).toBeInTheDocument()

    // Die verspätete Antwort für Board 1 darf die Karten nicht mehr überschreiben.
    dOld.resolve([oldCard])
    expect(await screen.findByText('NeueAufgabe')).toBeInTheDocument()
    expect(screen.queryByText('AlteAufgabe')).not.toBeInTheDocument()
  })

  it('zeigt bei ungültiger Board-ID einen Fehler und ruft keine API auf', async () => {
    render(
      <MemoryRouter initialEntries={['/boards/abc/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText('Ungültige Board-ID.')).toBeInTheDocument()
    expect(mBoards.get).not.toHaveBeenCalled()
    expect(mCards.list).not.toHaveBeenCalled()
    expect(mEpics.list).not.toHaveBeenCalled()
  })

  it('verbreitert die Beschreibungs-Spalte per Resize-Drag und merkt die Breite', async () => {
    const rectSpy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
      width: 1000, height: 0, top: 0, left: 0, right: 1000, bottom: 0, x: 0, y: 0, toJSON: () => ({}),
    } as DOMRect)
    try {
      renderPage()
      await screen.findByText('Aufgabe')

      const handle = screen.getByLabelText('Beschreibung-Spalte breiter ziehen')
      // Klick auf den Griff darf nicht zum Spalten-Header durchgereicht werden (stopPropagation).
      fireEvent.click(handle)
      fireEvent.mouseDown(handle, { clientX: 500 })
      fireEvent.mouseMove(document, { clientX: 400 }) // 100px nach links → +10 %
      fireEvent.mouseUp(document)

      // Default 30 % + 10 % = 40 %, in localStorage persistiert.
      expect(localStorage.getItem('manban.listExcerptWidth')).toBe('40')
    } finally {
      rectSpy.mockRestore()
    }
  })

  it('blendet Karten einer Spalte über den Spalten-Filter aus und merkt die Auswahl', async () => {
    renderPage()
    await screen.findByText('Aufgabe')

    fireEvent.click(screen.getByLabelText('Filter Backlog'))

    await waitFor(() => expect(screen.queryByText('Aufgabe')).not.toBeInTheDocument())
    expect(JSON.parse(localStorage.getItem('manban.listFilters.1')!)).toEqual([20])
  })

  it('übernimmt eine gespeicherte Spaltenreihenfolge und ignoriert unbekannte Einträge', async () => {
    localStorage.setItem('manban.listColumns', JSON.stringify(['excerpt', 'foo', 'title']))
    renderPage()
    await screen.findByText('Aufgabe')

    const order = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(order).toEqual([
      'Spalte Beschreibung',
      'Spalte Titel',
      'Spalte Nr',
      'Spalte Status',
      'Spalte Vorhaben',
    ])
  })

  it('übernimmt einen gespeicherten Spalten-Filter aus localStorage', async () => {
    localStorage.setItem('manban.listFilters.1', JSON.stringify([20]))
    renderPage()

    // Nur Spalte 20 (Done) ist aktiv -> die aktive Karte (Spalte 10) ist ausgeblendet.
    await waitFor(() => expect(screen.queryByText('Aufgabe')).not.toBeInTheDocument())
  })

  it('fällt bei kaputtem Spalten-Filter in localStorage auf alle Spalten zurück', async () => {
    localStorage.setItem('manban.listFilters.1', 'kaputt{')
    renderPage()

    expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
  })

  it('startet trotz kaputtem localStorage bei Breite und Spaltenreihenfolge mit den Vorgaben', async () => {
    vi.stubGlobal('localStorage', {
      getItem: () => { throw new Error('storage disabled') },
      setItem: () => { throw new Error('storage disabled') },
      removeItem: () => {},
      clear: () => {},
      key: () => null,
      length: 0,
    })
    renderPage()

    expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
    const order = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(order[0]).toBe('Spalte Nr')
  })

  it('bricht das Resize-Speichern nicht ab, wenn localStorage beim Schreiben wirft', async () => {
    const rectSpy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
      width: 1000, height: 0, top: 0, left: 0, right: 1000, bottom: 0, x: 0, y: 0, toJSON: () => ({}),
    } as DOMRect)
    try {
      renderPage()
      await screen.findByText('Aufgabe')

      const handle = screen.getByLabelText('Beschreibung-Spalte breiter ziehen')
      fireEvent.dragStart(handle)
      vi.stubGlobal('localStorage', {
        getItem: () => null,
        setItem: () => { throw new Error('storage disabled') },
        removeItem: () => {},
        clear: () => {},
        key: () => null,
        length: 0,
      })
      fireEvent.mouseDown(handle, { clientX: 500 })
      fireEvent.mouseMove(document, { clientX: 400 })
      fireEvent.mouseUp(document)

      expect(screen.getByText('Aufgabe')).toBeInTheDocument()
    } finally {
      rectSpy.mockRestore()
    }
  })

  it('filtert und sortiert Spalten auch, wenn localStorage beim Schreiben wirft', async () => {
    renderPage()
    await screen.findByText('Aufgabe')

    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => { throw new Error('storage disabled') },
      removeItem: () => {},
      clear: () => {},
      key: () => null,
      length: 0,
    })

    fireEvent.click(screen.getByLabelText('Filter Backlog'))
    await waitFor(() => expect(screen.queryByText('Aufgabe')).not.toBeInTheDocument())

    fireEvent.click(screen.getByLabelText('Filter Backlog'))
    await screen.findByText('Aufgabe')

    fireEvent.dragStart(screen.getByLabelText('Spalte Beschreibung'))
    fireEvent.drop(screen.getByLabelText('Spalte Nr'))

    const after = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(after[0]).toBe('Spalte Beschreibung')
  })

  it('lädt die Rolle nach, wenn sie nicht in den Memberships steht, und blendet dann Zeilen-Aktionen aus', async () => {
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 42, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([archived])
    mProjects.list.mockResolvedValue([{ id: 42, name: 'Fremd', role: 'VIEWER', createdAt: '' }])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    await screen.findByText('AlteKarte')
    await waitFor(() => expect(mProjects.list).toHaveBeenCalled())
    expect(screen.queryByLabelText('Karte AlteKarte wiederherstellen')).not.toBeInTheDocument()
  })

  it('verschiebt eine Karte per Zeilen-Drag innerhalb derselben Spalte', async () => {
    const first: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    const second: Card = { ...base, id: 103, columnId: 10, number: 4, title: 'Zweite', description: '', archived: false, positionInColumn: 1 }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([first, second])
    mCards.move.mockResolvedValue({})
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByText('Erste')

    const dataTransfer = { setData: vi.fn() }
    fireEvent.dragStart(screen.getByText('Erste'), { dataTransfer })
    fireEvent.dragOver(screen.getByText('Zweite'), { dataTransfer })
    fireEvent.drop(screen.getByText('Zweite'), { dataTransfer })
    fireEvent.dragEnd(screen.getByText('Erste'))

    await waitFor(() => expect(mCards.move).toHaveBeenCalledWith(100, 10, 1))
  })

  it('zeigt in der Mehrspalt-Ansicht keine Ziehgriffe, aber einen Umordnen-Hinweis', async () => {
    // Default-Board: zwei Spalten (Backlog + Done), beide gefiltert-sichtbar -> nicht umsortierbar.
    renderPage()
    await screen.findByText('Aufgabe')

    expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
    expect(screen.getByText(UMORDNEN_HINWEIS)).toBeInTheDocument()
    expect(screen.getByLabelText('Detail öffnen: Aufgabe')).not.toHaveAttribute('draggable', 'true')
  })

  it('sortiert nicht per Drag, solange mehrere Spalten sichtbar sind', async () => {
    const first: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    const second: Card = { ...base, id: 103, columnId: 10, number: 4, title: 'Zweite', description: '', archived: false, positionInColumn: 1 }
    mCards.move.mockResolvedValue({})
    renderPage([first, second]) // Default-Board hat zwei Spalten -> Mehrspalt-Ansicht.
    await screen.findByText('Erste')

    const dataTransfer = { setData: vi.fn() }
    fireEvent.dragStart(screen.getByText('Erste'), { dataTransfer })
    fireEvent.dragOver(screen.getByText('Zweite'), { dataTransfer })
    fireEvent.drop(screen.getByText('Zweite'), { dataTransfer })

    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('aktiviert das Umsortieren, sobald nur noch eine Spalte gefiltert ist', async () => {
    const first: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    const second: Card = { ...base, id: 103, columnId: 10, number: 4, title: 'Zweite', description: '', archived: false, positionInColumn: 1 }
    mCards.move.mockResolvedValue({})
    renderPage([first, second])
    await screen.findByText('Erste')
    // Mehrspalt: kein Griff, Hinweis da.
    expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
    expect(screen.getByText(UMORDNEN_HINWEIS)).toBeInTheDocument()

    // „Done" abwählen -> nur noch Backlog aktiv -> umsortierbar: Ziehgriffe erscheinen, Hinweis weg.
    fireEvent.click(screen.getByLabelText('Filter Done'))

    await waitFor(() => expect(screen.getAllByLabelText('Reihenfolge ändern').length).toBeGreaterThan(0))
    expect(screen.queryByText(UMORDNEN_HINWEIS)).not.toBeInTheDocument()
  })

  it('sortiert nicht, wenn eine Karte auf sich selbst fällt (Einzelspalt)', async () => {
    const only: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([only])
    mCards.move.mockResolvedValue({})
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByText('Erste')

    const dataTransfer = { setData: vi.fn() }
    fireEvent.dragStart(screen.getByText('Erste'), { dataTransfer })
    fireEvent.drop(screen.getByText('Erste'), { dataTransfer })

    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('sortiert nicht bei einem Drop ohne laufenden Drag (Einzelspalt)', async () => {
    const only: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([only])
    mCards.move.mockResolvedValue({})
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await screen.findByText('Erste')

    fireEvent.drop(screen.getByText('Erste'), { dataTransfer: { setData: vi.fn() } })

    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('öffnet das Detail per Enter-Taste auf einer Zeile', async () => {
    renderPage()
    const row = await screen.findByLabelText('Detail öffnen: Aufgabe')
    fireEvent.keyDown(row, { key: 'Enter' })
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
  })

  it('öffnet das Detail per Leertaste auf einer Zeile', async () => {
    renderPage()
    const row = await screen.findByLabelText('Detail öffnen: Aufgabe')
    fireEvent.keyDown(row, { key: ' ' })
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
  })

  it('schließt das Detail-Modal wieder und lädt nach dem Speichern Karten und Epics neu', async () => {
    const editCard: Card = {
      ...base, id: 100, columnId: 10, number: 1, title: 'Aufgabe', description: '', archived: false,
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([editCard])
    mCards.update.mockResolvedValue(editCard)
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(await screen.findByText('Aufgabe'))
    fireEvent.click(await screen.findByRole('button', { name: 'Bearbeiten' }))
    mCards.list.mockClear()
    mEpics.list.mockClear()
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() => expect(mCards.list).toHaveBeenCalled())
    expect(mEpics.list).toHaveBeenCalled()

    fireEvent.click(await screen.findByRole('button', { name: 'Schließen' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('zeigt ein Fälligkeitsdatum-Badge in der Titel-Zelle', async () => {
    const withDue: Card = {
      ...base, id: 100, columnId: 10, number: 1, title: 'Aufgabe', description: '', archived: false,
      dueDate: new Date(Date.now() - 86_400_000).toISOString(),
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([withDue])
    mEpics.list.mockResolvedValue([])
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByLabelText('Fällig Aufgabe')).toBeInTheDocument()
  })

  it('zeigt kein überfälliges Fälligkeitsdatum in schlichter Farbe an', async () => {
    const withFutureDue: Card = {
      ...base, id: 100, columnId: 10, number: 1, title: 'Aufgabe', description: '', archived: false,
      dueDate: new Date(Date.now() + 7 * 86_400_000).toISOString(),
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([withFutureDue])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByLabelText('Fällig Aufgabe')).toBeInTheDocument()
  })

  it('richtet die Überfälligkeit nach dem Status statt nach der Spalte (#1303)', async () => {
    const gestern = new Date(Date.now() - 86_400_000).toISOString()
    const fertig: Card = {
      ...base, id: 100, columnId: 30, number: 1, title: 'Fertig anstehend', description: '', archived: false,
      status: 'DONE', dueDate: gestern,
    }
    const offen: Card = {
      ...base, id: 101, columnId: 20, number: 2, title: 'Offen in Done', description: '', archived: false,
      status: 'READY', dueDate: gestern,
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [
        { id: 20, name: 'Done', position: 0, wipLimit: null },
        { id: 30, name: 'Anstehend', position: 1, wipLimit: null },
      ],
    })
    mCards.list.mockResolvedValue([fertig, offen])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByLabelText('Fällig Fertig anstehend')).not.toHaveAttribute('data-ueberfaellig')
    expect(screen.getByLabelText('Filter Überfällig')).toHaveTextContent('Überfällig1')
    expect(screen.getByLabelText('Fällig Offen in Done')).toHaveAttribute('data-ueberfaellig', 'ja')
  })

  it('zeigt ein Epic-Badge in der Epic-Spalte, wenn die Karte einem Epic zugeordnet ist', async () => {
    const child: Card = {
      ...base, id: 100, columnId: 10, number: 1, title: 'Aufgabe', description: '', archived: false, parentId: 7,
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([child])
    mEpics.list.mockResolvedValue([epic])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    await screen.findByText('Aufgabe')
    expect(screen.getByText('EP1')).toBeInTheDocument()
  })

  it('zeigt das Kürzel auch an einer Karte, die allein über ihre Herkunft zum Vorhaben gehört', async () => {
    // Keine `parentId` — die Zugehörigkeit steht nur in `memberNumbers` des Vorhabens, wo der
    // Server den ausdrücklich zugeordneten und den geerbten Weg zusammenführt.
    renderEpicPage()

    await screen.findByText('Aufgabe')
    expect(screen.getByText('EP1')).toBeInTheDocument()
  })

  it('öffnet über das Kürzel den Detail-Dialog des Vorhabens, nicht zusätzlich die Karte', async () => {
    renderEpicPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Vorhaben EP1 öffnen' }))

    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('Mein Epic')).toBeInTheDocument()
    expect(within(dialog).queryByText('Aufgabe')).not.toBeInTheDocument()
  })

  it('öffnet über Enter auf dem Kürzel den Dialog des Vorhabens, nicht zusätzlich die Karte', async () => {
    const user = userEvent.setup()
    renderEpicPage()

    // Die Listenzeile öffnet auf Enter selbst die Karte; der Badge muss den Tastendruck deshalb
    // vor ihr abfangen, sonst gingen Vorhaben und Karte zugleich auf.
    ;(await screen.findByRole('button', { name: 'Vorhaben EP1 öffnen' })).focus()
    await user.keyboard('{Enter}')

    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('Mein Epic')).toBeInTheDocument()
    expect(within(dialog).queryByText('Aufgabe')).not.toBeInTheDocument()
  })

  it('rendert die Beschreibungs-Spalte auch bei fehlender Beschreibung ohne Fehler', async () => {
    const noDesc: Card = {
      ...base, id: 100, columnId: 10, number: 1, title: 'OhneText', description: null, archived: false,
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([noDesc])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByText('OhneText')).toBeInTheDocument()
  })

  it('zeigt eine Karte an, deren Spalte nicht mehr existiert (leerer Status)', async () => {
    localStorage.setItem('manban.listFilters.1', JSON.stringify([999]))
    const orphan: Card = {
      ...base, id: 100, columnId: 999, number: 1, title: 'Verwaist', description: 'x', archived: false,
    }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([orphan])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByText('Verwaist')).toBeInTheDocument()
  })

  it('sortiert mehrere archivierte Karten ohne existierende Spalte stabil nach Position', async () => {
    const a1: Card = { ...base, id: 100, columnId: 999, number: 1, title: 'ArchivEins', description: 'x', archived: true, positionInColumn: 0 }
    const a2: Card = { ...base, id: 101, columnId: 999, number: 2, title: 'ArchivZwei', description: 'y', archived: true, positionInColumn: 1 }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([a1, a2])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    expect(await screen.findByText('ArchivEins')).toBeInTheDocument()
    expect(screen.getByText('ArchivZwei')).toBeInTheDocument()
  })

  it('nimmt eine gespeicherte Beschreibungs-Breite aus localStorage beim Mount an', async () => {
    localStorage.setItem('manban.listExcerptWidth', '45')
    renderPage()
    expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
  })

  it('zeigt bei fehlendem Board-ID-Parameter einen Fehler', async () => {
    render(
      <MemoryRouter initialEntries={['/list']}>
        <Routes>
          <Route path="/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText('Ungültige Board-ID.')).toBeInTheDocument()
    expect(mBoards.get).not.toHaveBeenCalled()
  })

  it('räumt einen laufenden Resize-Drag beim Unmount ab', async () => {
    const rectSpy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
      width: 1000, height: 0, top: 0, left: 0, right: 1000, bottom: 0, x: 0, y: 0, toJSON: () => ({}),
    } as DOMRect)
    const removeSpy = vi.spyOn(document, 'removeEventListener')
    try {
      const { unmount } = renderPage()
      await screen.findByText('Aufgabe')

      // Drag starten (registriert Listener + Cleanup-Ref), dann ohne mouseUp unmounten.
      fireEvent.mouseDown(screen.getByLabelText('Beschreibung-Spalte breiter ziehen'), { clientX: 500 })
      removeSpy.mockClear()
      unmount()

      expect(removeSpy).toHaveBeenCalledWith('mousemove', expect.any(Function))
      expect(removeSpy).toHaveBeenCalledWith('mouseup', expect.any(Function))
    } finally {
      removeSpy.mockRestore()
      rectSpy.mockRestore()
    }
  })

  it('ignoriert Resize-Bewegungen, wenn die View-Breite nicht bestimmbar ist', async () => {
    const rectSpy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
      width: undefined, height: 0, top: 0, left: 0, right: 0, bottom: 0, x: 0, y: 0, toJSON: () => ({}),
    } as unknown as DOMRect)
    try {
      renderPage()
      await screen.findByText('Aufgabe')

      const handle = screen.getByLabelText('Beschreibung-Spalte breiter ziehen')
      fireEvent.mouseDown(handle, { clientX: 500 })
      fireEvent.mouseMove(document, { clientX: 400 })
      fireEvent.mouseUp(document)

      // Ohne bestimmbare Breite bleibt die gespeicherte Breite auf dem Default (keine Verbreiterung).
      expect(localStorage.getItem('manban.listExcerptWidth')).toBe('30')
    } finally {
      rectSpy.mockRestore()
    }
  })

  it('behandelt einen Klick auf den Archiv-Filter, bevor das Board geladen ist', async () => {
    mBoards.get.mockReturnValue(new Promise(() => {}))
    mCards.list.mockResolvedValue([active])
    mEpics.list.mockResolvedValue([])
    render(
      <MemoryRouter initialEntries={['/boards/1/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
    )

    const archiv = await screen.findByLabelText('Filter Archiv')
    expect(archiv).toHaveAttribute('aria-pressed', 'false')
    fireEvent.click(archiv)
    expect(screen.getByLabelText('Filter Archiv')).toHaveAttribute('aria-pressed', 'true')
  })

  it('ignoriert einen Spalten-Drop auf dieselbe Spalte (keine Umsortierung)', async () => {
    renderPage()
    await screen.findByText('Aufgabe')

    fireEvent.dragStart(screen.getByLabelText('Spalte Nr'))
    fireEvent.drop(screen.getByLabelText('Spalte Nr'))
    fireEvent.dragEnd(screen.getByLabelText('Spalte Nr'))

    const order = screen.getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))
    expect(order[0]).toBe('Spalte Nr')
    expect(localStorage.getItem('manban.listColumns.1')).toBeNull()
  })

  it('ignoriert einen Zeilen-Drop ohne vorangehenden Drag', async () => {
    renderPage([active])
    await screen.findByText('Aufgabe')

    fireEvent.drop(screen.getByLabelText('Detail öffnen: Aufgabe'))

    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('öffnet das Detail beim Klick und per Enter-/Leertaste auf einer Karten-Zeile', async () => {
    renderPage([active])
    const row = await screen.findByLabelText('Detail öffnen: Aufgabe')

    fireEvent.click(row)
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
    fireEvent.click(await screen.findByRole('button', { name: 'Schließen' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    fireEvent.keyDown(screen.getByLabelText('Detail öffnen: Aufgabe'), { key: 'Enter' })
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
    fireEvent.click(await screen.findByRole('button', { name: 'Schließen' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    fireEvent.keyDown(screen.getByLabelText('Detail öffnen: Aufgabe'), { key: ' ' })
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
  })

  describe('Sortierung nach Spalteninhalt', () => {
    it('sortiert per Klick auf den Spaltenkopf auf, dann ab, dann zurück in die Board-Reihenfolge', async () => {
      renderSortPage()
      await screen.findByText('Beta')
      expect(zeilenTitel()).toEqual(['Beta', 'Zebra', 'Anton'])

      fireEvent.click(screen.getByLabelText('Spalte Titel'))
      expect(zeilenTitel()).toEqual(['Anton', 'Beta', 'Zebra'])

      fireEvent.click(screen.getByLabelText('Spalte Titel, aufsteigend sortiert'))
      expect(zeilenTitel()).toEqual(['Zebra', 'Beta', 'Anton'])

      fireEvent.click(screen.getByLabelText('Spalte Titel, absteigend sortiert'))
      expect(zeilenTitel()).toEqual(['Beta', 'Zebra', 'Anton'])
      expect(screen.getByLabelText('Spalte Titel')).toBeInTheDocument()
    })

    it('nennt im Hinweis die tatsächlich sortierte Spalte, nicht einen festen Text', async () => {
      renderSortPage()
      await screen.findByText('Beta')

      fireEvent.click(screen.getByLabelText('Spalte Nr'))

      expect(zeilenTitel()).toEqual(['Zebra', 'Anton', 'Beta'])
      expect(screen.getByText(/^Sortiert nach Nr\./)).toBeInTheDocument()
      expect(screen.queryByText(/Sortiert nach Titel/)).not.toBeInTheDocument()
    })

    it('nimmt bei aktiver Sortierung die Ziehgriffe weg und verschiebt keine Karte per Drop', async () => {
      renderSortPage()
      await screen.findByText('Beta')
      // Einspaltiges Board: vor der Sortierung ist das Umordnen per Drag möglich.
      expect(screen.getAllByLabelText('Reihenfolge ändern')).toHaveLength(3)

      fireEvent.click(screen.getByLabelText('Spalte Titel'))

      expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
      expect(screen.getByLabelText('Detail öffnen: Anton')).not.toHaveAttribute('draggable', 'true')
      const dataTransfer = { setData: vi.fn() }
      fireEvent.dragStart(screen.getByLabelText('Detail öffnen: Anton'), { dataTransfer })
      fireEvent.dragOver(screen.getByLabelText('Detail öffnen: Zebra'), { dataTransfer })
      fireEvent.drop(screen.getByLabelText('Detail öffnen: Zebra'), { dataTransfer })

      expect(mCards.move).not.toHaveBeenCalled()
    })

    it('weist bei aktiver Sortierung auf das Aufheben hin, um wieder umordnen zu können', async () => {
      renderSortPage()
      await screen.findByText('Beta')

      fireEvent.click(screen.getByLabelText('Spalte Titel'))

      expect(
        screen.getByText('Sortiert nach Titel. Zum Ändern der Kartenreihenfolge die Sortierung aufheben.'),
      ).toBeInTheDocument()
      expect(screen.queryByText(UMORDNEN_HINWEIS)).not.toBeInTheDocument()
    })

    it('sortiert per Enter und per Leertaste auf dem Spaltenkopf, andere Tasten nicht', async () => {
      renderSortPage()
      await screen.findByText('Beta')

      fireEvent.keyDown(screen.getByLabelText('Spalte Titel'), { key: 'Enter' })
      expect(zeilenTitel()).toEqual(['Anton', 'Beta', 'Zebra'])

      fireEvent.keyDown(screen.getByLabelText('Spalte Titel, aufsteigend sortiert'), { key: ' ' })
      expect(zeilenTitel()).toEqual(['Zebra', 'Beta', 'Anton'])

      // Eine beliebige andere Taste lässt den Zustand, wo er ist.
      fireEvent.keyDown(screen.getByLabelText('Spalte Titel, absteigend sortiert'), { key: 'a' })
      expect(zeilenTitel()).toEqual(['Zebra', 'Beta', 'Anton'])
    })

    it('löst mit einem Drag der Kopfzelle keine Sortierung aus', async () => {
      renderSortPage()
      await screen.findByText('Beta')

      // Spalten-Umordnen per Drag: der abschließende Click darf nicht als Sortierklick zählen.
      fireEvent.dragStart(screen.getByLabelText('Spalte Titel'))
      fireEvent.dragOver(screen.getByLabelText('Spalte Nr'))
      fireEvent.drop(screen.getByLabelText('Spalte Nr'))
      fireEvent.dragEnd(screen.getByLabelText('Spalte Nr'))
      fireEvent.click(screen.getByLabelText('Spalte Nr'))

      expect(zeilenTitel()).toEqual(['Beta', 'Zebra', 'Anton'])
      expect(screen.queryByText(/^Sortiert nach/)).not.toBeInTheDocument()
    })

    it('löst mit einem Klick auf den Resize-Griff keine Sortierung aus', async () => {
      renderSortPage()
      await screen.findByText('Beta')

      fireEvent.click(screen.getByLabelText('Beschreibung-Spalte breiter ziehen'))

      expect(screen.getByLabelText('Spalte Beschreibung')).toBeInTheDocument()
      expect(screen.queryByText(/^Sortiert nach/)).not.toBeInTheDocument()
    })

    it('verweist bei genau einem Status-Filter plus Archiv trotzdem auf das Umordnen', async () => {
      // `sortable` ist auch dann false, wenn genau eine Spalte gefiltert ist und das Archiv dazukommt.
      renderPage()
      await screen.findByText('Aufgabe')

      fireEvent.click(screen.getByLabelText('Filter Done'))
      fireEvent.click(screen.getByLabelText('Filter Archiv'))

      expect(await screen.findByText('AlteKarte')).toBeInTheDocument()
      expect(screen.getByText(UMORDNEN_HINWEIS)).toBeInTheDocument()
      expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
    })

    it('setzt die Sortierung beim Board-Wechsel ohne Remount zurück', async () => {
      renderSortPage()
      await screen.findByText('Beta')
      fireEvent.click(screen.getByLabelText('Spalte Titel'))
      expect(zeilenTitel()).toEqual(['Anton', 'Beta', 'Zebra'])

      fireEvent.click(screen.getByText('Board wechseln'))

      await waitFor(() => expect(zeilenTitel()).toEqual(['Beta', 'Zebra', 'Anton']))
      expect(screen.getByLabelText('Spalte Titel')).toBeInTheDocument()
      expect(screen.queryByText(/^Sortiert nach/)).not.toBeInTheDocument()
    })

    it('lässt einen Nur-Leser sortieren, ohne ihm ein Umordnen anzubieten', async () => {
      mProjects.list.mockResolvedValue([{ id: 42, name: 'Fremd', role: 'VIEWER', createdAt: '' }])
      renderSortPage([beta, zebra, anton], 42)
      await screen.findByText('Beta')
      await waitFor(() => expect(mProjects.list).toHaveBeenCalled())
      expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
      expect(screen.queryByText(UMORDNEN_HINWEIS)).not.toBeInTheDocument()

      fireEvent.click(screen.getByLabelText('Spalte Titel'))

      expect(zeilenTitel()).toEqual(['Anton', 'Beta', 'Zebra'])
      expect(screen.getByText('Sortiert nach Titel.')).toBeInTheDocument()
    })
  })
})

describe('BoardListPage Dichte, Ziffern und Ziehen (AK 7, AK 8, AK 10, AK 12, #957)', () => {
  const erste: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'Erste', description: '', archived: false }
  const zweite: Card = {
    ...base, id: 103, columnId: 10, number: 4, positionInColumn: 1, archived: false, description: '',
    title: 'Ein langer Titel, der in einer schmalen Titelspalte über mehr als eine Zeile laufen darf',
    excerpt: 'Auszug',
  }

  /** Einspaltiges Board: Dort ist das Umordnen per Ziehen zugelassen. Im echten Theme gerendert. */
  const renderEinspaltig = async () => {
    localStorage.setItem('manban.listGruppierung', 'keine')
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([erste, zweite])
    mEpics.list.mockResolvedValue([])
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    render(
      <ThemeProvider theme={theme}>
        <SnackbarProvider>
          <MemoryRouter initialEntries={['/boards/1/list']}>
            <Routes>
              <Route path="/boards/:boardId/list" element={<BoardListPage />} />
            </Routes>
          </MemoryRouter>
        </SnackbarProvider>
      </ThemeProvider>,
    )
    await screen.findByText('Erste')
  }

  it('setzt die Zeilen in der dichteren Stufe: knappe Polsterung, knapper Zeilenabstand', async () => {
    // Ausgangswert vor #957 auf 1440 x 900: 13 vollständig sichtbare Zeilen bei 8 px Polsterung
    // oben und unten und 6 px Abstand. Die neue Stufe hält 2 px Polsterung und 2 px Abstand.
    await renderEinspaltig()

    // Unter dem Variablen-Theme schreibt MUI Abstände als Vielfaches von `--mb-spacing` (8 px).
    expect(theme.spacing(0.25)).toBe('calc(0.25 * var(--mb-spacing, 8px))')
    const zeile = screen.getByLabelText('Detail öffnen: Erste')
    expect(cssRegel(zeile)).toContain('padding-top: calc(0.25 * var(--mb-spacing))')
    expect(cssRegel(zeile)).toContain('padding-bottom: calc(0.25 * var(--mb-spacing))')
    expect(cssRegel(screen.getByTestId('listen-zeilen'))).toContain('gap: calc(0.25 * var(--mb-spacing))')
  })

  it('schneidet den Titel nicht ab, lässt den Auszug aber einzeilig', async () => {
    await renderEinspaltig()

    const titel = screen.getByText(zweite.title)
    expect(cssRegel(titel)).not.toContain('white-space: nowrap')
    expect(cssRegel(titel)).not.toContain('text-overflow')
    // Der Auszug bleibt die „einzeilige Vorschau" aus `lib/listExcerpt.ts` (Plan #932 E16).
    expect(cssRegel(screen.getByText('Auszug'))).toContain('white-space: nowrap')
  })

  it('malt die Zeilenfläche aus einem Token statt mit festem Weiß', async () => {
    await renderEinspaltig()

    const zeile = screen.getByLabelText('Detail öffnen: Erste')
    expect(cssRegel(zeile)).toContain('background-color: var(--mb-palette-background-paper)')
    expect(cssRegel(zeile)).not.toContain('common-white')
  })

  it('setzt die Nummernspalte rechtsbündig in Tabellenziffern, in der Kopfzeile wie in den Zeilen', async () => {
    await renderEinspaltig()

    const nummer = within(screen.getByLabelText('Detail öffnen: Erste')).getByText('#1')
    const zelle = cssRegel(nummer)
    expect(zelle).toContain('font-variant-numeric: tabular-nums')
    expect(zelle).toContain('text-align: right')
    expect(cssRegel(screen.getByLabelText('Spalte Nr'))).toContain('justify-content: flex-end')
  })

  it('kennzeichnet die bewegte Zeile und zeigt die Stelle, an der sie landen würde', async () => {
    await renderEinspaltig()
    const dataTransfer = { setData: vi.fn() }

    fireEvent.dragStart(screen.getByLabelText('Detail öffnen: Erste'), { dataTransfer })
    await waitFor(() => expect(screen.getByLabelText('Detail öffnen: Erste')).toHaveAttribute('data-zieh-zustand', 'bewegt'))
    fireEvent.dragOver(screen.getByLabelText(`Detail öffnen: ${zweite.title}`), { dataTransfer })

    const quelle = screen.getByLabelText('Detail öffnen: Erste')
    const ziel = screen.getByLabelText(`Detail öffnen: ${zweite.title}`)
    // Dieselben Bausteine wie auf dem Board (`boardSurfaceSx.ts`): Platzhalter und Ablagefläche.
    expect(cssRegelMit(quelle, '>*')).toContain('visibility: hidden')
    expect(cssRegel(quelle)).toContain('border: 1px dashed')
    expect(ziel).toHaveAttribute('data-ablage', 'aktiv')
    expect(cssRegel(ziel)).toContain('outline: 2px dashed')

    fireEvent.dragEnd(quelle)

    expect(screen.getByLabelText('Detail öffnen: Erste')).not.toHaveAttribute('data-zieh-zustand')
    expect(screen.getByLabelText(`Detail öffnen: ${zweite.title}`)).not.toHaveAttribute('data-ablage')
  })

  it('setzt keinen Ziehzustand, wenn das Ziehen endet, bevor er greift', async () => {
    await renderEinspaltig()

    fireEvent.dragStart(screen.getByLabelText('Detail öffnen: Erste'), { dataTransfer: { setData: vi.fn() } })
    fireEvent.dragEnd(screen.getByLabelText('Detail öffnen: Erste'))
    await new Promise((fertig) => setTimeout(fertig, 5))

    expect(screen.getByLabelText('Detail öffnen: Erste')).not.toHaveAttribute('data-zieh-zustand')
  })
})

describe('BoardListPage Gruppierung und Filter (#980)', () => {
  const mMembers = membersApi as unknown as { list: ReturnType<typeof vi.fn> }
  const zweitesEpic: Epic = { id: 8, number: 2, title: 'Zweites Vorhaben', description: null, shortcode: 'ZV', done: 1, total: 4, memberNumbers: [5], rootNumbers: [], requirementCardNumber: null }
  const imEpic: Card = { ...active, dueDate: new Date(Date.now() - 86_400_000).toISOString(), assignees: [3] }
  const imZweiten: Card = { ...base, id: 104, columnId: 10, number: 5, positionInColumn: 1, title: 'Im zweiten', description: '', archived: false }
  const ohne: Card = { ...base, id: 105, columnId: 10, number: 6, positionInColumn: 2, title: 'Ohne Zuordnung', description: '', archived: false, assignees: [4] }
  const fertig: Card = { ...base, id: 106, columnId: 20, number: 7, title: 'Fertig und alt', description: '', archived: false, dueDate: new Date(Date.now() - 86_400_000).toISOString() }

  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('localStorage', fakeStorage())
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    mMembers.list.mockResolvedValue([
      { userId: 3, displayName: 'Anna', email: 'a@x', role: 'MEMBER' },
      { userId: 4, displayName: 'Ben', email: 'b@x', role: 'MEMBER' },
    ])
  })

  const renderGruppiert = async (cards: Card[] = [imEpic, imZweiten, ohne, fertig]) => {
    renderPage(cards)
    mEpics.list.mockResolvedValue([epic, zweitesEpic])
    await screen.findByText('Ohne Zuordnung')
  }

  it('gruppiert die Liste standardmäßig nach Vorhaben, Karten ohne Vorhaben am Ende', async () => {
    renderPage([imEpic, imZweiten, ohne])
    mEpics.list.mockResolvedValue([epic, zweitesEpic])
    // renderPage setzt die Vorhaben leer; die Gruppen entstehen, sobald sie geladen sind.
    await screen.findByText('Ohne Zuordnung')

    const koepfe = await screen.findAllByRole('heading', { level: 3 })
    expect(koepfe.map((k) => k.getAttribute('aria-label'))).toContain('Ohne Vorhaben')
    expect(screen.getByRole('button', { name: 'Vorhaben' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText('Kartenreihenfolge ändern: dazu die Gruppierung aufheben.')).toBeInTheDocument()
  })

  it('zeigt je Vorhaben Name und Fortschritt und hebt die Gruppierung auf Wunsch auf', async () => {
    mEpics.list.mockResolvedValue([epic, zweitesEpic])
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [
        { id: 10, name: 'Backlog', position: 0, wipLimit: null },
        { id: 20, name: 'Done', position: 1, wipLimit: null },
      ],
    })
    mCards.list.mockResolvedValue([imEpic, imZweiten, ohne])
    render(
      <SnackbarProvider>
        <MemoryRouter initialEntries={['/boards/1/list']}>
          <Routes>
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
          </Routes>
        </MemoryRouter>
      </SnackbarProvider>,
    )

    const zweite = await screen.findByTestId('gruppe-8')
    expect(zweite).toHaveTextContent('Zweites Vorhaben1 von 4 fertig')
    expect(cssRegel(screen.getByTestId('gruppe-fortschritt-8'))).toContain('width: 25%')
    expect(screen.getByTestId('gruppe-7')).toHaveTextContent('Mein Epic0 von 1 fertig')
    expect(screen.getByTestId('gruppe-ohne')).toHaveTextContent('Ohne Vorhaben1 Karte')

    fireEvent.click(screen.getByRole('button', { name: 'keine' }))

    expect(screen.queryByTestId('gruppe-8')).not.toBeInTheDocument()
    expect(localStorage.getItem('manban.listGruppierung')).toBe('keine')
    fireEvent.click(screen.getByRole('button', { name: 'Vorhaben' }))
    expect(await screen.findByTestId('gruppe-8')).toBeInTheDocument()
  })

  it('nennt mehrere Karten ohne Vorhaben im Plural und lässt eine Gruppe ohne Karten weg', async () => {
    mEpics.list.mockResolvedValue([epic, zweitesEpic])
    mBoards.get.mockResolvedValue({ id: 1, projectId: 9, name: 'B', createdAt: '', columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }] })
    mCards.list.mockResolvedValue([ohne, { ...ohne, id: 107, number: 8, title: 'Noch eine' }])
    render(
      <SnackbarProvider>
        <MemoryRouter initialEntries={['/boards/1/list']}>
          <Routes>
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
          </Routes>
        </MemoryRouter>
      </SnackbarProvider>,
    )

    expect(await screen.findByTestId('gruppe-ohne')).toHaveTextContent('2 Karten')
    expect(screen.queryByTestId('gruppe-7')).not.toBeInTheDocument()
  })

  it('filtert auf überfällige Karten und zählt fertige nicht mit', async () => {
    localStorage.setItem('manban.listGruppierung', 'keine')
    await renderGruppiert()
    fireEvent.click(screen.getByLabelText('Filter Done'))

    const filter = screen.getByLabelText('Filter Überfällig')
    expect(filter).toHaveTextContent('Überfällig1')
    fireEvent.click(filter)

    expect(filter).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText('Aufgabe')).toBeInTheDocument()
    expect(screen.queryByText('Ohne Zuordnung')).not.toBeInTheDocument()
    expect(screen.queryByText('Fertig und alt')).not.toBeInTheDocument()
    expect(within(screen.getByLabelText('Detail öffnen: Aufgabe')).getByLabelText('Fällig Aufgabe')).toHaveAttribute('data-ueberfaellig', 'ja')
  })

  it('filtert nach Zuständigen und zurück auf alle', async () => {
    localStorage.setItem('manban.listGruppierung', 'keine')
    await renderGruppiert()

    const auswahl = await screen.findByRole('combobox', { name: 'Zuständig' })
    fireEvent.change(auswahl, { target: { value: '4' } })
    expect(screen.getByText('Ohne Zuordnung')).toBeInTheDocument()
    expect(screen.queryByText('Aufgabe')).not.toBeInTheDocument()

    fireEvent.change(auswahl, { target: { value: '' } })
    expect(screen.getByText('Aufgabe')).toBeInTheDocument()
  })

  describe('Filtertaste „Fachpläne“ (Issue #2045)', () => {
    const karte = (id: number, title: string, extra: Partial<Card> = {}): Card =>
      ({ ...base, id, columnId: 10, number: id, positionInColumn: id, title, description: '', archived: false, ...extra })
    const requirement = karte(201, '[Requirement] Neuer Fachplan', { assignees: [3], labels: [5] })
    const fachlich = karte(202, '  [fachlich] Alter Fachplan', { columnId: 20, assignees: [4] })
    const plan = karte(203, '[Plan] Ein Plan', { labels: [5] })
    const task = karte(204, '[Task] Eine Aufgabe')
    const idee = karte(205, '[Idea] Eine Idee')
    const ohnePraefix = karte(206, 'Karte ohne Präfix')
    const archiviert = karte(207, '[Requirement] Archivierter Fachplan', { archived: true })
    const alle = [requirement, fachlich, plan, task, idee, ohnePraefix, archiviert]
    const titel = () => screen.queryAllByRole('button', { name: /^Detail öffnen: / })
      .map((z) => z.getAttribute('aria-label')?.replace('Detail öffnen: ', ''))

    const zeige = async () => {
      renderPage(alle)
      await screen.findByText('[Task] Eine Aufgabe')
    }

    beforeEach(() => {
      localStorage.setItem('manban.listGruppierung', 'keine')
      mLabels.list.mockResolvedValue([{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }])
    })

    it('zeigt mit gesetzter Taste nur Karten mit [Requirement] oder [Fachlich] im Titel', async () => {
      await zeige()
      const taste = screen.getByRole('button', { name: 'Filter Fachpläne' })
      expect(taste).toHaveTextContent('Fachpläne')
      expect(taste).toHaveAttribute('aria-pressed', 'false')

      fireEvent.click(taste)

      expect(taste).toHaveAttribute('aria-pressed', 'true')
      expect(titel()).toEqual(['[Requirement] Neuer Fachplan', '  [fachlich] Alter Fachplan'])
      fireEvent.click(taste)
      expect(taste).toHaveAttribute('aria-pressed', 'false')
      expect(titel()).toHaveLength(6)
    })

    it('lässt die Liste ohne gesetzte Taste unverändert', async () => {
      await zeige()
      expect(titel()).toEqual([
        '[Requirement] Neuer Fachplan', '[Plan] Ein Plan', '[Task] Eine Aufgabe', '[Idea] Eine Idee',
        'Karte ohne Präfix', '  [fachlich] Alter Fachplan',
      ])
    })

    it('zeigt zusammen mit dem Archiv-Filter auch archivierte Fachpläne', async () => {
      await zeige()
      fireEvent.click(screen.getByRole('button', { name: 'Filter Fachpläne' }))
      fireEvent.click(screen.getByLabelText('Filter Archiv'))
      expect(titel()).toEqual(expect.arrayContaining(['[Requirement] Archivierter Fachplan']))
      expect(titel()).toHaveLength(3)
    })

    it('gilt zusammen mit Status-, Label- und Zuständig-Filter zugleich', async () => {
      await zeige()
      fireEvent.click(screen.getByRole('button', { name: 'Filter Fachpläne' }))

      fireEvent.click(screen.getByLabelText('Filter Done'))
      expect(titel()).toEqual(['[Requirement] Neuer Fachplan'])
      fireEvent.click(screen.getByLabelText('Filter Done'))

      fireEvent.change(await screen.findByRole('combobox', { name: 'Zuständig' }), { target: { value: '4' } })
      expect(titel()).toEqual(['  [fachlich] Alter Fachplan'])
      fireEvent.change(screen.getByRole('combobox', { name: 'Zuständig' }), { target: { value: '' } })

      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))
      fireEvent.keyDown(screen.getByRole('menu'), { key: 'Escape' })
      await waitFor(() => expect(screen.queryByRole('menu')).not.toBeInTheDocument())
      expect(titel()).toEqual(['[Requirement] Neuer Fachplan'])
    })

    it('ist nach dem Neuladen der Seite wieder aus und speichert nichts', async () => {
      const { unmount } = renderPage(alle)
      fireEvent.click(await screen.findByRole('button', { name: 'Filter Fachpläne' }))
      const schluessel = Array.from({ length: localStorage.length }, (_, i) => localStorage.key(i))
      expect(schluessel).toEqual(['manban.listGruppierung'])
      unmount()

      renderPage(alle)
      expect(await screen.findByRole('button', { name: 'Filter Fachpläne' })).toHaveAttribute('aria-pressed', 'false')
      expect(screen.getByText('[Task] Eine Aufgabe')).toBeInTheDocument()
    })

    it('fehlt, solange das Register lädt', async () => {
      kitNamen.zustand = { status: 'laden' }
      await zeige()
      expect(screen.getByLabelText('Filter Überfällig')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Filter Fachpläne' })).not.toBeInTheDocument()
    })

    it('fehlt, wenn das Register nicht geladen werden konnte', async () => {
      kitNamen.zustand = { status: 'fehler', fehler: new Error('503') }
      await zeige()
      expect(screen.getByLabelText('Filter Überfällig')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Filter Fachpläne' })).not.toBeInTheDocument()
    })
  })

  describe('Kartenart-Filter und Zählzeile (Issue #2299)', () => {
    const karte = (id: number, title: string, extra: Partial<Card> = {}): Card =>
      ({ ...base, id, columnId: 10, number: id, positionInColumn: id, title, description: '', archived: false, ...extra })
    const idee = karte(301, '[Idea] Eine Idee')
    const altIdee = karte(302, '  [idee] Alte Idee', { columnId: 20 })
    const requirement = karte(303, '[Requirement] Ein Fachplan')
    const plan = karte(304, '[Plan] Ein Plan', { dueDate: '2000-01-01' })
    const task = karte(305, '[Task] Eine Aufgabe')
    const mensch = karte(306, '[Human] Ein Menschenschritt')
    const ohnePraefix = karte(307, 'Karte ohne Präfix', { dueDate: '2000-01-01' })
    const archiviertePlan = karte(308, '[Plan] Archivierter Plan', { archived: true })
    const alle = [idee, altIdee, requirement, plan, task, mensch, ohnePraefix, archiviertePlan]
    const titel = () => screen.queryAllByRole('button', { name: /^Detail öffnen: / })
      .map((z) => z.getAttribute('aria-label')?.replace('Detail öffnen: ', ''))
    const taste = (name: string) => screen.getByRole('button', { name: `Filter ${name}` })

    const zeige = async () => {
      renderPage(alle)
      await screen.findByText('[Task] Eine Aufgabe')
    }

    beforeEach(() => {
      localStorage.setItem('manban.listGruppierung', 'keine')
    })

    it('zeigt die vier Tasten in der Reihenfolge Ideen, Fachpläne, Pläne, Sonstige, alle aus', async () => {
      await zeige()
      const namen = ['Ideen', 'Fachpläne', 'Pläne', 'Sonstige']
      const tasten = namen.map(taste)
      tasten.forEach((t, i) => {
        expect(t).toHaveTextContent(namen[i])
        expect(t).toHaveAttribute('aria-pressed', 'false')
      })
      // Direkt hinter „Überfällig“, in der genannten Reihenfolge.
      const folge = [taste('Überfällig'), ...tasten]
      for (let i = 1; i < folge.length; i++) {
        expect(folge[i - 1].compareDocumentPosition(folge[i]) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
      }
    })

    it.each([
      ['Ideen', ['[Idea] Eine Idee', '  [idee] Alte Idee']],
      ['Fachpläne', ['[Requirement] Ein Fachplan']],
      ['Pläne', ['[Plan] Ein Plan']],
      ['Sonstige', ['[Task] Eine Aufgabe', '[Human] Ein Menschenschritt', 'Karte ohne Präfix']],
    ])('zeigt mit der Taste „%s“ nur Karten dieser Art', async (name, erwartet) => {
      await zeige()
      fireEvent.click(taste(name))
      expect(taste(name)).toHaveAttribute('aria-pressed', 'true')
      expect(titel()).toEqual(erwartet)
      fireEvent.click(taste(name))
      expect(taste(name)).toHaveAttribute('aria-pressed', 'false')
      expect(titel()).toHaveLength(7)
    })

    it('zeigt bei mehreren gewählten Tasten die Vereinigung', async () => {
      await zeige()
      fireEvent.click(taste('Ideen'))
      fireEvent.click(taste('Pläne'))
      expect(titel()).toEqual(['[Idea] Eine Idee', '[Plan] Ein Plan', '  [idee] Alte Idee'])
      fireEvent.click(taste('Sonstige'))
      expect(titel()).toEqual([
        '[Idea] Eine Idee', '[Plan] Ein Plan', '[Task] Eine Aufgabe', '[Human] Ein Menschenschritt',
        'Karte ohne Präfix', '  [idee] Alte Idee',
      ])
    })

    it('zeigt ohne Auswahl alle nicht archivierten Karten', async () => {
      await zeige()
      expect(titel()).toEqual([
        '[Idea] Eine Idee', '[Requirement] Ein Fachplan', '[Plan] Ein Plan', '[Task] Eine Aufgabe',
        '[Human] Ein Menschenschritt', 'Karte ohne Präfix', '  [idee] Alte Idee',
      ])
    })

    it('wirkt gemeinsam mit „Überfällig“ und dem Status-Filter', async () => {
      await zeige()
      fireEvent.click(taste('Sonstige'))
      fireEvent.click(taste('Pläne'))
      fireEvent.click(taste('Überfällig'))
      expect(titel()).toEqual(['[Plan] Ein Plan', 'Karte ohne Präfix'])
      expect(screen.getByText('2 von 7 Karten')).toBeInTheDocument()

      fireEvent.click(taste('Überfällig'))
      fireEvent.click(taste('Ideen'))
      fireEvent.click(screen.getByLabelText('Filter Backlog'))
      expect(titel()).toEqual(['  [idee] Alte Idee'])
    })

    it('zählt unter der Filterleiste die übrigen und alle Karten, archivierte nur mit Archiv-Filter', async () => {
      await zeige()
      const zeile = screen.getByText('7 von 7 Karten')
      expect(zeile).toHaveAttribute('aria-live', 'polite')
      // Issue #2301: Die Zeile steht unter der Filterleiste — hinter jedem ihrer Bedienelemente bis
      // zur Gruppierung am rechten Ende — und vor der Liste, nicht darüber.
      const leiste = [
        screen.getByRole('group', { name: 'Status-Filter' }),
        screen.getByRole('button', { name: 'Filter Überfällig' }),
        taste('Sonstige'),
        screen.getByRole('group', { name: 'Gruppieren' }),
      ]
      for (const element of leiste) {
        expect(element.compareDocumentPosition(zeile) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
      }
      // Issue #2302: Die Reihenfolge allein belegt die Lage nicht — als letztes Kind der Leiste stünde
      // die Zeile im Flex-Layout neben den Bedienelementen. Die Leiste ist der kleinste Behälter, der
      // ihr erstes und ihr letztes Bedienelement umfasst; die Zeile liegt außerhalb und folgt ihr als
      // eigener Block auf derselben Ebene.
      let filterleiste: HTMLElement | null = leiste[0]
      while (filterleiste !== null && !filterleiste.contains(leiste[leiste.length - 1])) {
        // eslint-disable-next-line testing-library/no-node-access -- die Leiste hat keine Rolle; sie ist nur über das DOM erreichbar
        filterleiste = filterleiste.parentElement
      }
      expect(filterleiste).not.toBeNull()
      expect(filterleiste!.contains(zeile)).toBe(false)
      // eslint-disable-next-line testing-library/no-node-access -- geprüft wird die Ebene im DOM, nicht ein Inhalt
      expect(zeile.parentElement).toBe(filterleiste!.parentElement)
      expect(filterleiste!.compareDocumentPosition(zeile) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
      const liste = screen.getByRole('region', { name: 'Karten als Liste' })
      expect(zeile.compareDocumentPosition(liste) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

      fireEvent.click(taste('Ideen'))
      expect(screen.getByText('2 von 7 Karten')).toBe(zeile)

      fireEvent.click(screen.getByLabelText('Filter Archiv'))
      expect(screen.getByText('2 von 8 Karten')).toBeInTheDocument()
      fireEvent.click(taste('Ideen'))
      fireEvent.click(taste('Pläne'))
      expect(titel()).toEqual(['[Plan] Ein Plan', '[Plan] Archivierter Plan'])
      expect(screen.getByText('2 von 8 Karten')).toBeInTheDocument()

      fireEvent.click(screen.getByLabelText('Filter Archiv'))
      expect(screen.getByText('1 von 7 Karten')).toBeInTheDocument()
    })

    // Issue #2300: Die Zahlen folgen auch dem Label- und dem Zuständig-Filter, nicht nur den Titeln.
    it('zählt nach jedem Wechsel von Label- und Zuständig-Filter neu, die Gesamtzahl bleibt', async () => {
      mLabels.list.mockResolvedValue([{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }])
      renderPage([
        { ...idee, labels: [5], assignees: [3] },
        altIdee,
        requirement,
        { ...plan, labels: [5], assignees: [4] },
        { ...task, assignees: [4] },
        mensch,
        ohnePraefix,
        { ...archiviertePlan, labels: [5], assignees: [4] },
      ])
      await screen.findByText('[Task] Eine Aufgabe')
      expect(screen.getByText('7 von 7 Karten')).toBeInTheDocument()

      const zustaendig = await screen.findByRole('combobox', { name: 'Zuständig' })
      fireEvent.change(zustaendig, { target: { value: '4' } })
      expect(titel()).toEqual(['[Plan] Ein Plan', '[Task] Eine Aufgabe'])
      expect(screen.getByText('2 von 7 Karten')).toBeInTheDocument()
      fireEvent.change(zustaendig, { target: { value: '3' } })
      expect(screen.getByText('1 von 7 Karten')).toBeInTheDocument()
      fireEvent.change(zustaendig, { target: { value: '' } })
      expect(screen.getByText('7 von 7 Karten')).toBeInTheDocument()

      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))
      fireEvent.keyDown(screen.getByRole('menu'), { key: 'Escape' })
      await waitFor(() => expect(screen.queryByRole('menu')).not.toBeInTheDocument())
      expect(titel()).toEqual(['[Idea] Eine Idee', '[Plan] Ein Plan'])
      expect(screen.getByText('2 von 7 Karten')).toBeInTheDocument()

      fireEvent.change(zustaendig, { target: { value: '4' } })
      expect(screen.getByText('1 von 7 Karten')).toBeInTheDocument()
      fireEvent.click(screen.getByLabelText('Filter Archiv'))
      expect(titel()).toEqual(['[Plan] Ein Plan', '[Plan] Archivierter Plan'])
      expect(screen.getByText('2 von 8 Karten')).toBeInTheDocument()
    })

    it('zeigt die Zählzeile auch bei leerer Trefferliste', async () => {
      await zeige()
      fireEvent.click(taste('Fachpläne'))
      fireEvent.click(screen.getByLabelText('Filter Backlog'))
      expect(screen.getByText('Keine Karten')).toBeInTheDocument()
      expect(screen.getByText('0 von 7 Karten')).toHaveAttribute('aria-live', 'polite')
    })

    it('beginnt nach erneutem Öffnen ohne Auswahl', async () => {
      const { unmount } = renderPage(alle)
      fireEvent.click(await screen.findByRole('button', { name: 'Filter Ideen' }))
      fireEvent.click(taste('Sonstige'))
      unmount()

      renderPage(alle)
      for (const name of ['Ideen', 'Fachpläne', 'Pläne', 'Sonstige']) {
        expect(await screen.findByRole('button', { name: `Filter ${name}` })).toHaveAttribute('aria-pressed', 'false')
      }
      expect(titel()).toHaveLength(7)
    })

    it.each([
      ['lädt', { status: 'laden' } as KitNamenZustand],
      ['nicht geladen werden konnte', { status: 'fehler', fehler: new Error('503') } as KitNamenZustand],
    ])('zeigt keine Kartenart-Taste, solange das Register %s, die Zählzeile aber schon', async (_, zustand) => {
      kitNamen.zustand = zustand
      await zeige()
      for (const name of ['Ideen', 'Fachpläne', 'Pläne', 'Sonstige']) {
        expect(screen.queryByRole('button', { name: `Filter ${name}` })).not.toBeInTheDocument()
      }
      expect(screen.getByText('7 von 7 Karten')).toBeInTheDocument()
    })

    it('lässt eine Auswahl nicht mehr wirken, wenn das Register danach fehlt', async () => {
      await zeige()
      fireEvent.click(taste('Ideen'))
      expect(titel()).toHaveLength(2)

      kitNamen.zustand = { status: 'fehler', fehler: new Error('503') }
      fireEvent.click(taste('Überfällig'))
      fireEvent.click(taste('Überfällig'))

      expect(screen.queryByRole('button', { name: 'Filter Ideen' })).not.toBeInTheDocument()
      expect(titel()).toHaveLength(7)
      expect(screen.getByText('7 von 7 Karten')).toBeInTheDocument()
    })
  })

  // Wie in der Werkzeugleiste des Boards steht die Benennung im Wert, nicht über dem Feld
  // (Entwurf `.waehler`, Z. 833–842; Issue #986).
  it('benennt den Zuständig-Filter im Wert statt über einer Beschriftung', async () => {
    localStorage.setItem('manban.listGruppierung', 'keine')
    await renderGruppiert()

    const auswahl = await screen.findByRole('combobox', { name: 'Zuständig' })
    expect(screen.queryByText('Zuständig')).not.toBeInTheDocument()
    expect(within(auswahl).getByRole('option', { name: 'Zuständig: alle' })).toBeInTheDocument()
    expect(within(auswahl).getByRole('option', { name: 'Zuständig: Anna' })).toBeInTheDocument()
  })

  it('lässt den Zuständigen-Filter weg, wenn die Mitglieder nicht geladen werden können', async () => {
    mMembers.list.mockRejectedValue(new Error('403'))
    localStorage.setItem('manban.listGruppierung', 'keine')
    await renderGruppiert()

    await waitFor(() => expect(mMembers.list).toHaveBeenCalledWith(9))
    expect(screen.queryByRole('combobox', { name: 'Zuständig' })).not.toBeInTheDocument()
  })

  it('liest die Gruppierung auch dann, wenn localStorage nicht verfügbar ist', async () => {
    vi.stubGlobal('localStorage', {
      getItem: () => {
        throw new Error('gesperrt')
      },
      setItem: () => {
        throw new Error('gesperrt')
      },
      removeItem: () => undefined,
      key: () => null,
      length: 0,
      clear: () => undefined,
    })
    await renderGruppiert()

    expect(screen.getByRole('button', { name: 'Vorhaben' })).toHaveAttribute('aria-pressed', 'true')
    fireEvent.click(screen.getByRole('button', { name: 'keine' }))
    expect(screen.getByRole('button', { name: 'keine' })).toHaveAttribute('aria-pressed', 'true')
  })
})

// Label-Filter als Checkbox-Menü wie „Labels“ in der Mehrfachauswahl des Boards (Issue #1346).
describe('BoardListPage – Label-Filter als Menü', () => {
  const bug = { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }
  const doku = { id: 6, boardId: 1, name: 'Doku', color: '#00f', countOnEpicTile: false }

  function renderMitLabels(labels: (typeof bug)[]) {
    const mitBug: Card = { ...base, id: 100, columnId: 10, number: 1, title: 'MitBug', description: '', archived: false, labels: [5] }
    const mitDoku: Card = { ...base, id: 101, columnId: 10, number: 2, title: 'MitDoku', description: '', archived: false, labels: [6] }
    const ohne: Card = { ...base, id: 102, columnId: 10, number: 3, title: 'OhneLabel', description: '', archived: false }
    mBoards.get.mockResolvedValue({
      id: 1, projectId: 9, name: 'B', createdAt: '',
      columns: [{ id: 10, name: 'Backlog', position: 0, wipLimit: null }],
    })
    mCards.list.mockResolvedValue([mitBug, mitDoku, ohne])
    mEpics.list.mockResolvedValue([])
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    mLabels.list.mockResolvedValue(labels)
    render(
      <TabletQuerProvider>
        <MemoryRouter initialEntries={['/boards/1/list']}>
          <Routes>
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
          </Routes>
        </MemoryRouter>
      </TabletQuerProvider>,
    )
  }

  beforeEach(() => {
    localStorage.clear()
  })

  it('zeigt eine Taste „Labels“ statt einzelner Label-Tasten in der Werkzeugleiste', async () => {
    renderMitLabels([bug, doku])
    const taste = await screen.findByRole('button', { name: 'Label-Filter' })
    expect(taste).toHaveTextContent('Labels')
    expect(taste).toHaveAttribute('aria-haspopup', 'menu')
    expect(taste).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByLabelText('Label-Filter Bug')).not.toBeInTheDocument()
    expect(screen.queryByRole('group', { name: 'Label-Filter' })).not.toBeInTheDocument()
  })

  it('öffnet ein Menü mit einem nicht gesetzten Checkbox-Eintrag je Label', async () => {
    renderMitLabels([bug, doku])
    fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
    const eintraege = await screen.findAllByRole('menuitemcheckbox')
    expect(eintraege.map((e) => e.getAttribute('aria-label'))).toEqual(['Label-Filter Bug', 'Label-Filter Doku'])
    for (const e of eintraege) expect(e).toHaveAttribute('aria-checked', 'false')
    // Das offene Menü blendet den Rest der Seite für Hilfstechnik aus — die Taste dahinter auch.
    expect(screen.getByRole('button', { name: 'Label-Filter', hidden: true })).toHaveAttribute('aria-expanded', 'true')
  })

  it('filtert per Menüeintrag, lässt das Menü offen und hebt den Filter mit dem zweiten Klick wieder auf', async () => {
    renderMitLabels([bug, doku])
    expect(await screen.findByText('OhneLabel')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Label-Filter' }))
    fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))

    await waitFor(() => expect(screen.queryByText('OhneLabel')).not.toBeInTheDocument())
    expect(screen.queryByText('MitDoku')).not.toBeInTheDocument()
    expect(screen.getByText('MitBug')).toBeInTheDocument()
    expect(screen.getByRole('menuitemcheckbox', { name: 'Label-Filter Bug' })).toHaveAttribute('aria-checked', 'true')
    expect(screen.getByRole('menu')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))
    expect(await screen.findByText('OhneLabel')).toBeInTheDocument()
    expect(screen.getByRole('menuitemcheckbox', { name: 'Label-Filter Bug' })).toHaveAttribute('aria-checked', 'false')
  })

  it('zeigt bei zwei gewählten Labels Karten mit einem der beiden und nennt die Zahl an der Taste', async () => {
    renderMitLabels([bug, doku])
    await screen.findByText('OhneLabel')
    fireEvent.click(screen.getByRole('button', { name: 'Label-Filter' }))
    fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))
    fireEvent.click(screen.getByRole('menuitemcheckbox', { name: 'Label-Filter Doku' }))

    await waitFor(() => expect(screen.queryByText('OhneLabel')).not.toBeInTheDocument())
    expect(screen.getByText('MitBug')).toBeInTheDocument()
    expect(screen.getByText('MitDoku')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Label-Filter', hidden: true })).toHaveTextContent('Labels · 2')
  })

  it('schließt das Menü per Escape und behält den Filter', async () => {
    renderMitLabels([bug, doku])
    await screen.findByText('OhneLabel')
    fireEvent.click(screen.getByRole('button', { name: 'Label-Filter' }))
    fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' }))
    fireEvent.keyDown(screen.getByRole('menu'), { key: 'Escape' })

    await waitFor(() => expect(screen.queryByRole('menu')).not.toBeInTheDocument())
    expect(screen.queryByText('OhneLabel')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Label-Filter' })).toHaveTextContent('Labels · 1')
  })

  describe('Erklärung der Systemlabels (#1673)', () => {
    const klaeren = { id: 8, boardId: 1, name: 'kit:clarify', color: '#6a1b9a', countOnEpicTile: false }
    const KLAEREN = de.LABEL_ERKLAERUNG.SACHEN.KLAEREN

    it('zeigt die Erklärung, wenn die Pfeiltaste den Menüpunkt kit:clarify fokussiert', async () => {
      renderMitLabels([bug, klaeren])
      await userEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      const punkt = await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter kit:clarify' })

      await userEvent.keyboard('{ArrowDown}')

      expect(punkt).toHaveFocus()
      const tooltip = await screen.findByRole('tooltip')
      expect(tooltip).toHaveTextContent(KLAEREN.bedeutung)
      expect(punkt).toHaveAttribute('aria-describedby', tooltip.id)
      expect(tooltip).toHaveAttribute('data-popper-placement', expect.stringMatching(/^right/))
    })

    it('zeigt an einem selbst angelegten Label keine Erklärung', async () => {
      renderMitLabels([bug, klaeren])
      ;(await screen.findByRole('button', { name: 'Label-Filter' })).focus()
      await userEvent.keyboard('{Enter}')
      const punkt = await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' })
      expect(punkt).toHaveFocus()

      await userEvent.hover(punkt)

      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
      expect(punkt).not.toHaveAttribute('aria-describedby')
    })

    it('filtert mit dem Systemlabel-Punkt per Enter wie bisher', async () => {
      renderMitLabels([bug, klaeren])
      await userEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter kit:clarify' })

      await userEvent.keyboard('{ArrowDown}{Enter}')

      expect(screen.getByRole('menuitemcheckbox', { name: 'Label-Filter kit:clarify' })).toHaveAttribute('aria-checked', 'true')
      await waitFor(() => expect(screen.queryByText('MitBug')).not.toBeInTheDocument())
      expect(screen.getByRole('menu')).toBeInTheDocument()
    })

    it('Szenario: Auswahl im Filter', async () => {
      // Angenommen ein Mensch bedient den Leitstand auf einem Tablet im Querformat per Finger
      setzeMedien({ tabletQuer: true })
      // Und der Filter eines Boards zeigt eine Liste von Labels mit Erklärungen
      renderMitLabels([bug, klaeren])
      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      const punkt = await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter kit:clarify' })

      // Wenn er einen Eintrag antippt
      fireEvent.click(punkt)

      // Dann ist der Eintrag ausgewählt — ohne dass sich eine Erklärung öffnet
      expect(punkt).toHaveAttribute('aria-checked', 'true')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()

      // Und wenn er das Info-Symbol neben dem Eintrag antippt, öffnet sich dessen Erklärung
      fireEvent.click(screen.getByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') }))
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)
      // — die Auswahl bleibt, wie sie war
      expect(punkt).toHaveAttribute('aria-checked', 'true')
    })

    it('setzt auf dem Tablet quer kein Info-Symbol an ein selbst angelegtes Label', async () => {
      setzeMedien({ tabletQuer: true })
      renderMitLabels([bug, klaeren])
      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter Bug' })

      expect(screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('Bug') })).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') })).toBeInTheDocument()
    })

    it('Szenario: Desktop bleibt, wie er ist', async () => {
      // Angenommen ein Mensch arbeitet am Desktop mit der Maus in einem Browserfenster von 1024 px Breite
      renderMitLabels([bug, doku, klaeren])
      // Wenn er den Filter öffnet
      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      const eintraege = await screen.findAllByRole('menuitemcheckbox')

      // Dann steht neben keinem Eintrag im Filter ein Info-Symbol
      expect(eintraege).toHaveLength(3)
      for (const name of ['Bug', 'Doku', 'kit:clarify']) {
        expect(screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN(name) })).not.toBeInTheDocument()
      }
      expect(within(screen.getByRole('menu')).queryAllByRole('button')).toHaveLength(0)
    })

    it('zeigt am Desktop kein Info-Symbol und die Erklärung beim Darüberfahren wie heute (AK 7)', async () => {
      renderMitLabels([bug, klaeren])
      fireEvent.click(await screen.findByRole('button', { name: 'Label-Filter' }))
      const punkt = await screen.findByRole('menuitemcheckbox', { name: 'Label-Filter kit:clarify' })

      expect(screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') })).not.toBeInTheDocument()
      await userEvent.hover(punkt)
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)
    })
  })

  it('zeigt die Taste nicht, wenn das Board keine Labels hat', async () => {
    renderMitLabels([])
    await screen.findByText('OhneLabel')
    expect(screen.queryByRole('button', { name: 'Label-Filter' })).not.toBeInTheDocument()
  })
})

describe('BoardListPage auf Englisch', () => {
  const mMembers = membersApi as unknown as { list: ReturnType<typeof vi.fn> }
  const faellig: Card = { ...active, dueDate: '2099-10-13' }

  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('localStorage', fakeStorage())
    mMembers.list.mockResolvedValue([{ userId: 3, displayName: 'Anna', email: 'a@x', role: 'MEMBER' }])
    mLabels.list.mockResolvedValue([{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }])
  })

  const renderEn = (cards: Card[], epics: Epic[] = [], projectId = 9) => {
    mBoards.get.mockResolvedValue({
      id: 1, projectId, name: 'B', createdAt: '',
      columns: [
        { id: 10, name: 'Backlog', position: 0, wipLimit: null },
        { id: 20, name: 'Done', position: 1, wipLimit: null },
      ],
    })
    mCards.list.mockResolvedValue(cards)
    mEpics.list.mockResolvedValue(epics)
    if (projectId === 9) mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    return renderMitSprache(
      <SnackbarProvider>
        <MemoryRouter initialEntries={['/boards/1/list']}>
          <Routes>
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
          </Routes>
        </MemoryRouter>
      </SnackbarProvider>,
      'en',
    )
  }

  it('beschriftet Werkzeugleiste, Kopfzeile und Zeilen auf Englisch', async () => {
    renderEn([faellig, archived], [epic])
    expect(await screen.findByLabelText('Open details: Aufgabe')).toBeInTheDocument()

    expect(screen.getByRole('group', { name: 'Status filter' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Filter Archive' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Filter Overdue' })).toBeInTheDocument()
    expect(await screen.findByLabelText('Assignee')).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Assignee: all' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Assignee: Anna' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Label filter' })).toHaveTextContent('Labels')
    expect(screen.getByRole('group', { name: 'Group by' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Epic' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'none' })).toBeInTheDocument()
    expect(screen.getByText('To change the card order, clear the grouping.')).toBeInTheDocument()

    expect(screen.getByRole('region', { name: 'Cards as list' })).toBeInTheDocument()
    for (const spalte of ['#', 'Status', 'Epic', 'Title', 'Description']) {
      expect(screen.getByLabelText(`Column ${spalte}`)).toBeInTheDocument()
    }
    expect(screen.getByRole('separator', { name: 'Drag to widen the description column' })).toBeInTheDocument()
    expect(await screen.findByText('0 of 1 done')).toBeInTheDocument()
    expect(screen.getByLabelText('Due Aufgabe')).toHaveTextContent('due Oct 13, 2099')
    expect(screen.getByRole('link', { name: 'Projects' })).toBeInTheDocument()
    expect(screen.getByText('List')).toBeInTheDocument()
  })

  it('zeigt Gruppe ohne Vorhaben, Archiv-Zeile und Sortierhinweis auf Englisch', async () => {
    mCards.restore.mockRejectedValue(new ApiError(500, 'Boom'))
    renderEn([active, archived])
    await screen.findByLabelText('Open details: Aufgabe')

    expect(screen.getByRole('heading', { name: 'No epic' })).toBeInTheDocument()
    expect(screen.getByText('1 card')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'none' }))
    expect(
      screen.getByText('To change the card order, select exactly one status filter and deselect the archive filter.'),
    ).toBeInTheDocument()

    fireEvent.click(screen.getByLabelText('Column Title'))
    expect(screen.getByLabelText('Column Title, sorted ascending')).toBeInTheDocument()
    expect(screen.getByText('Sorted by Title. Clear the sorting to change the card order.')).toBeInTheDocument()
    fireEvent.click(screen.getByLabelText('Column Title, sorted ascending'))
    expect(screen.getByLabelText('Column Title, sorted descending')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Filter Archive' }))
    expect(await screen.findByText('Archive', { selector: '[data-testid="zustand-101"]' })).toBeInTheDocument()
    fireEvent.click(screen.getByLabelText('Restore card AlteKarte'))
    await erwarteFehlerToast('Restoring the card failed.')
  })

  it('beschriftet Kartenart-Tasten und Zählzeile auf Englisch (Issue #2299)', async () => {
    renderEn([active, archived, { ...active, id: 104, number: 4, title: '[Idea] Idee' }])
    await screen.findByLabelText('Open details: Aufgabe')
    for (const name of ['Ideas', 'Requirements', 'Plans', 'Other']) {
      expect(screen.getByRole('button', { name: `Filter ${name}` })).toHaveTextContent(name)
    }
    expect(screen.getByText('2 of 2 cards')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Filter Ideas' }))
    expect(screen.getByText('1 of 2 cards')).toBeInTheDocument()
  })

  it('zählt Karten und gewählte Labels auf Englisch', async () => {
    renderEn([active, { ...active, id: 103, number: 3, title: 'Zweite' }])
    await screen.findByLabelText('Open details: Zweite')
    expect(screen.getByText('2 cards')).toBeInTheDocument()

    fireEvent.click(await screen.findByRole('button', { name: 'Label filter' }))
    fireEvent.click(await screen.findByRole('menuitemcheckbox', { name: 'Label filter Bug' }))
    expect(screen.getByRole('button', { name: 'Label filter', hidden: true })).toHaveTextContent('Labels · 1')
  })

  it('nennt einem Nur-Leser die Sortierung ohne Umordnen auf Englisch', async () => {
    mProjects.list.mockResolvedValue([{ id: 42, name: 'Fremd', role: 'VIEWER', createdAt: '' }])
    renderEn([active], [], 42)
    await screen.findByLabelText('Open details: Aufgabe')
    await waitFor(() => expect(mProjects.list).toHaveBeenCalled())

    fireEvent.click(screen.getByLabelText('Column #'))
    expect(await screen.findByText('Sorted by #.')).toBeInTheDocument()
  })

  it('zeigt den Leerzustand und eine ungültige Board-ID auf Englisch', async () => {
    renderEn([])
    expect(await screen.findByText('No cards')).toBeInTheDocument()

    renderMitSprache(
      <MemoryRouter initialEntries={['/boards/abc/list']}>
        <Routes>
          <Route path="/boards/:boardId/list" element={<BoardListPage />} />
        </Routes>
      </MemoryRouter>,
      'en',
    )
    expect(screen.getByText('Invalid board ID.')).toBeInTheDocument()
  })
})

describe('BoardListPage — Ziehen und Spaltenbreite per Finger auf dem Tablet (Plan #1707, E12)', () => {
  // jsdom kennt weder `PointerEvent` noch `elementFromPoint` (E13): Die Attrappe trägt `pointerId`
  // und `pointerType`, `elementFromPoint` liefert, was der Test unter den Finger legt.
  class PointerEventAttrappe extends MouseEvent {
    readonly pointerId: number
    readonly pointerType: string
    constructor(type: string, init: PointerEventInit = {}) {
      super(type, init)
      this.pointerId = init.pointerId ?? 0
      this.pointerType = init.pointerType ?? ''
    }
  }

  const finger = { pointerType: 'touch', pointerId: 1 }
  let unterFinger: Element | null = null

  /** Einspaltige Liste in Board-Reihenfolge Beta, Zebra, Anton — dort ist Umordnen zugelassen. */
  const zeigen = async () => {
    mBoards.get.mockResolvedValue(einspaltigesBoard(1))
    mCards.list.mockResolvedValue([beta, zebra, anton])
    mEpics.list.mockResolvedValue([])
    mCards.move.mockResolvedValue({})
    render(
      <TabletQuerProvider>
        <SnackbarProvider>
          <MemoryRouter initialEntries={['/boards/1/list']}>
            <Routes>
              <Route path="/boards/:boardId/list" element={<BoardListPage />} />
            </Routes>
          </MemoryRouter>
        </SnackbarProvider>
      </TabletQuerProvider>,
    )
    await screen.findByText('Anton')
  }
  /** Die Zeile in der Liste, nicht ihre schwebende Kopie, die dieselbe Beschriftung trägt. */
  const zeile = (titel: string) => within(screen.getByTestId('listen-zeilen')).getByLabelText(`Detail öffnen: ${titel}`)
  /** Legt die Zeilen untereinander: je 30 px hoch, ab y = 100 im Abstand von 40 px. */
  const stapeln = (...titel: string[]) =>
    titel.forEach((t, i) => {
      const top = 100 + i * 40
      zeile(t).getBoundingClientRect = () =>
        ({ left: 0, top, width: 600, height: 30, right: 600, bottom: top + 30, x: 0, y: top, toJSON: () => ({}) }) as DOMRect
    })
  const greifen = (element: HTMLElement) => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date', 'requestAnimationFrame', 'cancelAnimationFrame'] })
    fireEvent.pointerDown(element, { ...finger, clientX: 50, clientY: 20 })
  }
  const warten = (ms: number) => act(() => { vi.advanceTimersByTime(ms) })
  const ueber = (element: Element, clientY: number) => {
    unterFinger = element
    fireEvent.pointerMove(window, { ...finger, clientX: 300, clientY })
  }
  const loslassen = () => {
    fireEvent.pointerUp(window, finger)
    vi.useRealTimers()
  }
  const kopfReihenfolge = () =>
    within(screen.getByTestId('list-header')).getAllByLabelText(/^Spalte /).map((el) => el.getAttribute('aria-label'))

  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('localStorage', fakeStorage())
    localStorage.setItem('manban.listGruppierung', 'keine')
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
    setzeMedien({ tabletQuer: true })
    vi.stubGlobal('PointerEvent', PointerEventAttrappe)
    unterFinger = null
    document.elementFromPoint = vi.fn(() => unterFinger)
  })

  // Ohne `vi.unstubAllGlobals()`: Es nähme auch den `EventSource`-Stub aus `test/setup.ts` weg,
  // den die Liste über `useBoardEvents` braucht. Die Attrappe ist ein voller `MouseEvent`.
  afterEach(() => {
    vi.useRealTimers()
  })

  it('verschiebt eine Zeile nach langem Antippen an die angezeigte Stelle', async () => {
    await zeigen()
    stapeln('Beta', 'Zebra')

    greifen(zeile('Anton'))
    warten(HALTEZEIT_MS)
    expect(zeile('Anton')).toHaveAttribute('data-zieh-zustand', 'zieht')
    ueber(screen.getByTestId('listen-zeilen'), 110)
    // Die Ablagestelle zeigt die Zeile, vor der die gezogene landet: Beta.
    expect(zeile('Beta')).toHaveAttribute('data-ablage', 'aktiv')
    expect(zeile('Zebra')).not.toHaveAttribute('data-ablage')
    loslassen()

    await waitFor(() => expect(mCards.move).toHaveBeenCalledWith(102, 10, 0))
    expect(mCards.move).toHaveBeenCalledTimes(1)
    expect(zeile('Anton')).not.toHaveAttribute('data-zieh-zustand')
  })

  it('ruft nichts, wenn die Zeile an ihrer eigenen Stelle abgelegt wird', async () => {
    await zeigen()
    stapeln('Beta', 'Anton')

    greifen(zeile('Zebra'))
    warten(HALTEZEIT_MS)
    ueber(screen.getByTestId('listen-zeilen'), 140)
    loslassen()

    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('verschiebt keine Zeile, wenn der Finger außerhalb der Zeilen losgelassen wird', async () => {
    await zeigen()

    greifen(zeile('Anton'))
    warten(HALTEZEIT_MS)
    ueber(screen.getByLabelText('Spalte Titel'), 10)
    loslassen()

    expect(mCards.move).not.toHaveBeenCalled()
    expect(kopfReihenfolge()[0]).toBe('Spalte Nr')
  })

  it('zeigt die Server-Meldung, wenn das Ablegen per Finger scheitert, und lädt nach', async () => {
    await zeigen()
    stapeln('Beta', 'Zebra')
    mCards.move.mockRejectedValue(serverfehler('Karte wurde inzwischen verschoben.'))
    mCards.list.mockClear()

    greifen(zeile('Anton'))
    warten(HALTEZEIT_MS)
    ueber(screen.getByTestId('listen-zeilen'), 110)
    loslassen()

    await erwarteFehlerToast('Karte wurde inzwischen verschoben.')
    expect(mCards.list).toHaveBeenCalled()
  })

  it('ordnet eine Spalte nach langem Antippen des Kopfs per Finger um und merkt die Reihenfolge', async () => {
    await zeigen()

    greifen(screen.getByLabelText('Spalte Beschreibung'))
    warten(HALTEZEIT_MS)
    ueber(screen.getByLabelText('Spalte Nr'), 10)
    expect(screen.getByLabelText('Spalte Nr')).toHaveAttribute('data-ablage', 'aktiv')
    loslassen()

    expect(kopfReihenfolge()[0]).toBe('Spalte Beschreibung')
    expect(JSON.parse(localStorage.getItem('manban.listColumns')!)).toEqual(['excerpt', 'number', 'status', 'epic', 'title'])
  })

  it('ordnet keine Spalte um, wenn der Kopf über den Zeilen losgelassen wird', async () => {
    await zeigen()

    greifen(screen.getByLabelText('Spalte Beschreibung'))
    warten(HALTEZEIT_MS)
    ueber(screen.getByTestId('listen-zeilen'), 110)
    loslassen()

    expect(kopfReihenfolge()[0]).toBe('Spalte Nr')
    expect(localStorage.getItem('manban.listColumns')).toBeNull()
  })

  it('ändert die Beschreibungs-Breite über einen Touch-Pointer am Griff, ohne die Spalte zu greifen', async () => {
    await zeigen()
    const rectSpy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
      width: 1000, height: 0, top: 0, left: 0, right: 1000, bottom: 0, x: 0, y: 0, toJSON: () => ({}),
    } as DOMRect)
    const griff = screen.getByLabelText('Beschreibung-Spalte breiter ziehen')

    try {
      fireEvent.pointerDown(griff, { ...finger, clientX: 500 })
      fireEvent.pointerMove(document, { ...finger, clientX: 400 }) // 100 px nach links → +10 %
      fireEvent.pointerUp(document, finger)
    } finally {
      rectSpy.mockRestore()
    }

    expect(localStorage.getItem('manban.listExcerptWidth')).toBe('40')
    expect(screen.getByLabelText('Spalte Beschreibung')).not.toHaveAttribute('data-zieh-zustand')
    expect(cssRegel(griff)).toContain('touch-action: none')
  })

  it('ändert über den Pointer-Weg nichts, wenn der Pointer eine Maus ist', async () => {
    await zeigen()
    const griff = screen.getByLabelText('Beschreibung-Spalte breiter ziehen')

    fireEvent.pointerDown(griff, { pointerType: 'mouse', pointerId: 1, clientX: 500 })
    fireEvent.pointerMove(document, { pointerType: 'mouse', pointerId: 1, clientX: 400 })
    fireEvent.pointerUp(document, { pointerType: 'mouse', pointerId: 1 })

    expect(localStorage.getItem('manban.listExcerptWidth')).toBeNull()
  })

  it('schaltet im Tablet-Modus das native Ziehen an Zeile und Spaltenkopf ab', async () => {
    await zeigen()

    expect(zeile('Anton')).toHaveAttribute('draggable', 'false')
    expect(screen.getByLabelText('Spalte Titel')).toHaveAttribute('draggable', 'false')
    expect(cssRegel(zeile('Anton'))).toContain('touch-action: pan-x pan-y')
    expect(cssRegel(screen.getByLabelText('Spalte Titel'))).toContain('touch-action: pan-x pan-y')
  })

  it('lässt am Desktop Zeile und Spaltenkopf nativ ziehbar und ohne Finger-Weg (Gegenprobe)', async () => {
    setzeMedien({ tabletQuer: false })
    await zeigen()

    expect(zeile('Anton')).toHaveAttribute('draggable', 'true')
    expect(screen.getByLabelText('Spalte Titel')).toHaveAttribute('draggable', 'true')
    expect(cssRegel(zeile('Anton'))).not.toContain('touch-action')
    expect(cssRegel(screen.getByLabelText('Beschreibung-Spalte breiter ziehen'))).not.toContain('touch-action')

    greifen(zeile('Anton'))
    warten(HALTEZEIT_MS)
    expect(zeile('Anton')).not.toHaveAttribute('data-zieh-zustand')
    loslassen()
  })
})

describe('BoardListPage — Ansicht als XY (Issue #1927)', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('localStorage', fakeStorage())
    localStorage.setItem('manban.listGruppierung', 'keine')
    mProjects.list.mockResolvedValue([{ id: 9, name: 'Projekt', role: 'OWNER', createdAt: '' }])
  })

  it('zeigt Wiederherstellen in der Vorschau gesperrt mit dem Hinweis „Vorschau“', async () => {
    auth.vorschau = vorschau
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    await screen.findByText('AlteKarte')

    expect(screen.queryByLabelText('Karte AlteKarte wiederherstellen')).not.toBeInTheDocument()
    const knopf = screen.getByRole('button', { name: 'Vorschau' })
    expect(knopf).toBeDisabled()
    fireEvent.click(knopf)
    expect(mCards.restore).not.toHaveBeenCalled()
    // Die Zeile selbst bleibt zum Lesen anklickbar.
    fireEvent.click(screen.getByLabelText('Detail öffnen: AlteKarte'))
    expect(await screen.findByRole('button', { name: 'Schließen' })).toBeInTheDocument()
  })

  it('verschiebt in der Vorschau keine Zeile: kein Ziehgriff, nicht ziehbar, eine Ablage verschiebt nichts', async () => {
    auth.vorschau = vorschau
    renderSortPage()
    await screen.findByText('Beta')

    expect(screen.queryByLabelText('Reihenfolge ändern')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Detail öffnen: Beta')).not.toHaveAttribute('draggable', 'true')
    const dataTransfer = { setData: vi.fn() }
    fireEvent.dragStart(screen.getByText('Beta'), { dataTransfer })
    fireEvent.dragOver(screen.getByText('Anton'), { dataTransfer })
    fireEvent.drop(screen.getByText('Anton'), { dataTransfer })
    fireEvent.dragEnd(screen.getByText('Beta'))
    expect(mCards.move).not.toHaveBeenCalled()
  })

  it('lässt Ziehen außerhalb der Vorschau bedienbar', async () => {
    renderSortPage()
    await screen.findByText('Beta')
    expect(screen.getAllByLabelText('Reihenfolge ändern')).toHaveLength(3)
    expect(screen.getByLabelText('Detail öffnen: Beta')).toHaveAttribute('draggable', 'true')
  })

  it('lässt Wiederherstellen außerhalb der Vorschau bedienbar', async () => {
    renderPage()
    fireEvent.click(await screen.findByLabelText('Filter Archiv'))
    expect(await screen.findByLabelText('Karte AlteKarte wiederherstellen')).toBeEnabled()
    expect(screen.queryByRole('button', { name: 'Vorschau' })).not.toBeInTheDocument()
  })
})
