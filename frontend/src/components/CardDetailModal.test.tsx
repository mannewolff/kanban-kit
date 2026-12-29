import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ComponentProps } from 'react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, test, vi } from 'vitest'
import type { AttachmentsApi } from '../api/attachments'
import type { Board } from '../api/boards'
import { ApiError } from '../api/client'
import type { Wartegruende } from '../api/nightRuns'
import type { EntscheidungsketteView } from '../api/entscheidungskette'
import type { VorhabenKostenView } from '../api/vorhabenKosten'
import type { Card, CardByNumber, CardDetail, DerivationNode } from '../api/cards'
import type { CommentsApi } from '../api/comments'
import type { AuslieferungZuletzt } from '../api/auslieferung'
import type { AntwortAuftrag, Rueckfrage } from '../api/rueckfragen'
import type { KitNamenZustand } from '../api/kitNamen'
import type { CardLocation } from '../lib/cardLocation'
import { CardDetailModal, commentFieldProps, parseDependencyInput, parseHerkunftInput } from './CardDetailModal'
import { SnackbarProvider } from './SnackbarProvider'
import { MAX_TEXT_LENGTH } from '../lib/textLimits'
import { ThemeProvider } from '@mui/material/styles'
import { cssRegel } from '../test/cssRegel'
import { KIT_NAMEN } from '../test/kitNamen'
import { setzeMedien } from '../test/setup'
import { TabletQuerProvider } from '../lib/tabletQuer'
import { ErklaerungOffenProvider } from './Erklaerung'
import { de } from '../i18n/de'
import { abnahmeKommentar, szenarienAus } from '../lib/abnahmeSzenarien'
import { theme } from '../theme'
import { renderMitSprache } from '../i18n/renderMitSprache'
import { formatierer } from '../i18n/format'

// Vorschau-Zustand der „Ansicht als XY“ (Plan #1914, E15); außer im eigenen Block ohne Vorschau.
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../auth/AuthContext', () => ({
  useAuth: () => ({
    user: { userId: 7, email: 'a@b.c', displayName: 'A', platformRole: 'USER', memberships: [] },
    vorschau: auth.vorschau,
  }),
}))

/** Das Namen-Register des Kits (Issue #1595): ohne Angabe geladen, ein Test kann es umstellen. */
const kitNamen = vi.hoisted(() => ({ zustand: null as KitNamenZustand | null }))
vi.mock('../api/kitNamen', async (original) => ({
  ...(await original<typeof import('../api/kitNamen')>()),
  useKitNamen: (): KitNamenZustand => kitNamen.zustand ?? { status: 'fertig', daten: KIT_NAMEN },
}))
beforeEach(() => {
  kitNamen.zustand = null
  auth.vorschau = null
})

const card: Card = {
  id: 100, boardId: 1, columnId: 10, number: 5, title: 'Aufgabe', description: '# Titel\n\n- a\n- b',
  excerpt: null, positionInColumn: 0, archived: false, movedToDoneAt: null, dependencies: [3, 4],
  type: 'CARD', parentId: null, shortcode: null, assignees: [], dueDate: null, labels: [], derivedFrom: null,
  status: null, canSetStatus: false, herkunft: null,
}

/** Karte, auf die der Abhängigkeits-Verweis „#3“ zeigt — bewusst auf einem anderen Board. */
const linkedCard: CardByNumber = {
  id: 300, boardId: 2, columnId: 20, number: 3, title: 'Vorbedingung', description: 'Text der Vorbedingung',
  archived: false, dependencies: [], type: 'CARD', parentId: null, shortcode: null,
  assignees: [], dueDate: null, labels: [], derivedFrom: null,
  status: null, canSetStatus: false,
}

const linkedBoard: Board = {
  id: 2, projectId: 9, name: 'Anderes Board', createdAt: '',
  columns: [{ id: 20, name: 'Done', position: 0, wipLimit: null }],
}

/**
 * Abweisung mit einer Meldung, die das Backend bewusst für den Nutzer formuliert hat: Nur `detail`
 * wird angezeigt (Issue #807), `message` ist der nicht anzeigbare Roh-Fallback.
 */
const serverfehler = (text: string) => new ApiError(409, 'Conflict', undefined, text)

/**
 * Zwei echte Zeitpunkte für die Kommentar-Tests (Issue #843). Sie stehen bewusst nur dort, wo ein
 * Test sie braucht: Die übrigen Fixturen bleiben bei `createdAt: ''` und belegen damit weiter den
 * Fall ohne darstellbaren Zeitstempel.
 */
const ERST = '2026-09-01T08:30:00.000Z'
const SPAETER = '2026-09-02T09:45:00.000Z'

function makeApis() {
  const commentsApi = {
    list: vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Hallo', createdAt: '', updatedAt: '' },
    ]),
    create: vi.fn().mockResolvedValue(
      { id: 2, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Neu', createdAt: '', updatedAt: '' },
    ),
    update: vi.fn(),
    remove: vi.fn().mockResolvedValue(undefined),
  } satisfies CommentsApi
  const attachmentsApi = {
    list: vi.fn().mockResolvedValue([]),
    upload: vi.fn(),
    remove: vi.fn(),
    fetchBlob: vi.fn(),
  } satisfies AttachmentsApi
  const cardsApi = {
    // Das Modal lädt die volle Beschreibung beim Öffnen nach (Issue #769) und übernimmt daraus den
    // Kartenstand (Issue #1328) — eine über `#3` geöffnete Karte bekommt deshalb ihren eigenen.
    get: vi.fn(
      (id: number): Promise<Card> => Promise.resolve(id === linkedCard.id ? { ...card, ...linkedCard } : { ...card }),
    ),
    // Echo der gesendeten Werte über der Fixture (Issue #1328): Die Maske übernimmt nach dem
    // Speichern die Antwort des Servers — ein fester Rückgabewert behauptete einen anderen Stand.
    // Nicht gesendete Felder (`undefined`) behält der Server, hier also die Fixture.
    update: vi.fn(
      (
        id: number,
        title: string,
        description: string | null,
        dependencies?: number[],
        shortcode?: string | null,
        parentId?: number | null,
        dueDate?: string | null,
      ): Promise<Card> =>
        Promise.resolve({
          ...card,
          id,
          title,
          description,
          dependencies: dependencies ?? card.dependencies,
          ...(shortcode === undefined ? {} : { shortcode }),
          ...(parentId === undefined ? {} : { parentId }),
          ...(dueDate === undefined ? {} : { dueDate }),
        }),
    ),
    setAssignees: vi.fn().mockResolvedValue({ ...card }),
    addLabel: vi.fn((id: number, labelId: number): Promise<Card> => Promise.resolve({ ...card, id, labels: [labelId] })),
    removeLabel: vi.fn((id: number): Promise<Card> => Promise.resolve({ ...card, id, labels: [] })),
    getActivity: vi.fn().mockResolvedValue([]),
    restore: vi.fn().mockResolvedValue({ ...card }),
    setStatus: vi.fn().mockResolvedValue(undefined),
    moveToIdeaStorage: vi.fn().mockResolvedValue({ ...card }),
    byNumber: vi.fn().mockResolvedValue({ ...linkedCard }),
    assignDerivedFrom: vi.fn(
      (id: number, derivedFrom: number | null): Promise<Card> => Promise.resolve({ ...card, id, derivedFrom }),
    ),
    epicTree: vi.fn().mockResolvedValue([]),
    // Der Zweig einer Karte (Issue #1986): leer heißt „keine Kette“ — der Bereich bleibt weg.
    cardTree: vi.fn().mockResolvedValue([]),
    openEpic: vi.fn().mockResolvedValue({ ...card, id: 400, number: 9, title: 'Neues Vorhaben', type: 'EPIC' }),
  }
  const boardsApi = { get: vi.fn().mockResolvedValue(linkedBoard) }
  // Die Anlaeufe einer Karte (Issue #968); leer, damit der Block die uebrigen Faelle nicht beruehrt.
  // Der Kettenstand der Stufenleiste (Issue #1453) lädt nie: Die Leiste bleibt beim Stand vor dem Lauf.
  // Der Wartegrund (Issue #1730) meldet 404: Die Karte steht nicht in Ready, der Abschnitt bleibt weg.
  const nightRunsApi = {
    anlaeufeDerKarte: vi.fn().mockResolvedValue([]),
    kettenstand: vi.fn(() => new Promise<never>(() => {})),
    wartegrund: vi.fn<(cardId: number) => Promise<Wartegruende>>(() => Promise.reject(new ApiError(404, 'Not Found'))),
  }
  // Die Kostenzeile eines Vorhabens (Issue #2006): null wie ohne Verbrauchsrecht, der Block bleibt weg.
  const vorhabenKostenApi = {
    jeVorhaben: vi.fn<(cardId: number) => Promise<VorhabenKostenView | null>>().mockResolvedValue(null),
  }
  // Die Entscheidungskette (Issue #2118): ohne Kit — der Abschnitt bleibt weg.
  const entscheidungsketteApi = {
    kette: vi.fn<(cardId: number) => Promise<EntscheidungsketteView>>().mockResolvedValue(OHNE_KIT),
  }
  // Die Rückfragen der KI (Issue #2217): keine — der Abschnitt bleibt weg, die Kommentare wie heute.
  const rueckfragenApi = {
    liste: vi.fn<(cardId: number) => Promise<Rueckfrage[]>>().mockResolvedValue([]),
    antworten: vi.fn<(cardId: number, kommentarId: number, auftrag: AntwortAuftrag) => Promise<Rueckfrage>>(),
  }
  const auslieferungApi = {
    zuletzt: vi.fn<(projectId: number) => Promise<AuslieferungZuletzt>>().mockResolvedValue({ vorschau: null, veroeffentlichung: null }),
  }
  return {
    commentsApi,
    attachmentsApi,
    cardsApi,
    boardsApi,
    nightRunsApi,
    vorhabenKostenApi,
    entscheidungsketteApi,
    rueckfragenApi,
    auslieferungApi,
  }
}

/** Die Antwort in einem Projekt, in dem das Kit nicht arbeitet (Issue #2117). */
const OHNE_KIT: EntscheidungsketteView = { sichtbar: false, art: null, abschnitte: [], nachfahren: [] }

/**
 * Klickt „Bearbeiten", sobald die beim Öffnen nachgeladene Beschreibung da ist (Issue #769). Bis
 * dahin ist der Knopf gesperrt — ein synchroner Klick verpuffte, ohne den Editiermodus zu öffnen.
 */
async function klickeBearbeiten() {
  const knopf = await screen.findByRole('button', { name: 'Bearbeiten' })
  await waitFor(() => expect(knopf).toBeEnabled())
  fireEvent.click(knopf)
}

describe('parseDependencyInput', () => {
  it('parst positive Nummern, entfernt Duplikate', () => {
    expect(parseDependencyInput('12, 34, 12')).toEqual({ deps: [12, 34], valid: true })
  })
  it('meldet ungültige Tokens', () => {
    expect(parseDependencyInput('12, x').valid).toBe(false)
    expect(parseDependencyInput('0').valid).toBe(false)
  })
})

describe('parseHerkunftInput', () => {
  it('nimmt eine positive Nummer und deutet leer als „keine Herkunft"', () => {
    expect(parseHerkunftInput('42')).toEqual({ herkunft: 42, valid: true })
    expect(parseHerkunftInput('  ')).toEqual({ herkunft: null, valid: true })
  })
  it('lehnt Nicht-Zahlen und die Null ab', () => {
    expect(parseHerkunftInput('abc').valid).toBe(false)
    expect(parseHerkunftInput('0').valid).toBe(false)
  })
})

describe('CardDetailModal', () => {
  beforeEach(() => {
    // jsdom kennt createObjectURL nicht.
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  it('zeigt den Bearbeiten-Button bei canEdit unabhängig vom Editiermodus (#324)', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)
    // Item-/Epic-Bearbeiten ist Kanban-Alltag und nicht mehr ans Editiermodus-Gate gekoppelt.
    expect(await screen.findByRole('button', { name: 'Bearbeiten' })).toBeInTheDocument()
  })

  it('rendert im Lesemodus Markdown, Abhängigkeiten und Kommentare', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    // Die Beschreibung steht erst nach dem Einzelabruf (Issue #769).
    expect(await screen.findByRole('heading', { name: 'Titel' })).toBeInTheDocument()
    expect(screen.getByLabelText('Abhängigkeiten')).toHaveTextContent('Abhängig von: #3, #4')
    expect(await screen.findByText('Hallo')).toBeInTheDocument()
  })

  it('legt einen Kommentar an', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.change(screen.getByLabelText('Kommentar schreiben'), { target: { value: 'Neu' } })
    fireEvent.click(screen.getByRole('button', { name: 'Senden' }))

    await waitFor(() => expect(apis.commentsApi.create).toHaveBeenCalledWith(100, 'Neu'))
    expect(await screen.findByText('Neu')).toBeInTheDocument()
  })

  it('zeigt den jüngeren Kommentar vor dem älteren', async () => {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Älter', createdAt: ERST, updatedAt: ERST },
      { id: 2, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Jünger', createdAt: SPAETER, updatedAt: SPAETER },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Jünger')).toBeInTheDocument()

    const bodies = screen.getAllByTestId('comment-body')
    expect(bodies[0]).toHaveTextContent('Jünger')
    expect(bodies[1]).toHaveTextContent('Älter')
  })

  it('stellt einen neu angelegten Kommentar an die erste Stelle', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Kommentar schreiben'), { target: { value: 'Neu' } })
    fireEvent.click(screen.getByRole('button', { name: 'Senden' }))

    expect(await screen.findByText('Neu')).toBeInTheDocument()
    const bodies = screen.getAllByTestId('comment-body')
    expect(bodies[0]).toHaveTextContent('Neu')
    expect(bodies[1]).toHaveTextContent('Hallo')
  })

  it('zeigt den Zeitpunkt eines Kommentars', async () => {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Hallo', createdAt: ERST, updatedAt: ERST },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const meta = await screen.findByTestId('comment-meta')
    expect(meta).toHaveTextContent(new Date(ERST).toLocaleString('de-DE'))
    expect(meta).not.toHaveTextContent('bearbeitet')
  })

  it('weist einen nachträglich bearbeiteten Kommentar als bearbeitet aus', async () => {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Hallo', createdAt: ERST, updatedAt: SPAETER },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const meta = await screen.findByTestId('comment-meta')
    expect(meta).toHaveTextContent(`bearbeitet ${new Date(SPAETER).toLocaleString('de-DE')}`)
  })

  it('zeigt bei fehlendem Zeitstempel keinen Zeitpunkt und kein „Invalid Date"', async () => {
    // Die Standard-Fixtur trägt genau diesen Fall: createdAt und updatedAt sind leer.
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    expect(screen.queryByTestId('comment-meta')).not.toBeInTheDocument()
    expect(screen.queryByText(/Invalid Date/)).not.toBeInTheDocument()
  })

  it('bietet keine Aktion mehr an, die Karten aus dem Board nimmt (Issue #1202)', () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(screen.queryByRole('button', { name: /Ideen/ })).not.toBeInTheDocument()
  })

  it('speichert Titel, Beschreibung, Abhängigkeiten und Epic in einem Update', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    render(<CardDetailModal card={card} canEdit onChanged={onChanged} onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Markdown-Beschreibung'), { target: { value: 'Neuer Text' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', 'Neuer Text', [3, 4], undefined, null, null),
    )
    expect(onChanged).toHaveBeenCalled()
  })

  it('zeigt einen Fehler-Toast, wenn das Speichern der Karte scheitert', async () => {
    const apis = makeApis()
    apis.cardsApi.update = vi.fn().mockRejectedValue(new Error('boom'))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Markdown-Beschreibung'), { target: { value: 'X' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    expect(await screen.findByText('Speichern fehlgeschlagen.')).toBeInTheDocument()
  })

  it('zeigt dem Autor Bearbeiten, aber ohne Moderationsrecht kein Löschen', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    expect(screen.getByRole('button', { name: 'Kommentar bearbeiten' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Kommentar löschen' })).not.toBeInTheDocument()
  })

  it('zeigt Moderatoren den Löschen-Button', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit canModerateComments onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    expect(screen.getByRole('button', { name: 'Kommentar löschen' })).toBeInTheDocument()
  })

  it('bearbeitet einen eigenen Kommentar inline', async () => {
    const apis = makeApis()
    apis.commentsApi.update = vi.fn().mockResolvedValue(
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Geändert', createdAt: '', updatedAt: '' },
    )
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Kommentar bearbeiten' }))
    fireEvent.change(screen.getByLabelText('Kommentar bearbeiten'), { target: { value: 'Geändert' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() => expect(apis.commentsApi.update).toHaveBeenCalledWith(1, 'Geändert'))
    expect(await screen.findByText('Geändert')).toBeInTheDocument()
  })

  it('öffnet eine Lightbox-Vorschau beim Klick auf einen PDF-Anhang', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 5, cardId: 100, filename: 'doc.pdf', contentType: 'application/pdf', size: 2048, createdAt: '' },
    ])
    apis.attachmentsApi.fetchBlob = vi.fn().mockResolvedValue(new Blob(['x'], { type: 'application/pdf' }))
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByRole('button', { name: 'doc.pdf' }))
    expect(await screen.findByLabelText('Vorschau doc.pdf')).toBeInTheDocument()
  })

  const taskCard: Card = { ...card, description: '[ ] eins\n[ ] zwei' }

  /**
   * Der Einzelabruf liefert die Beschreibung dieser Karte (Issue #769) — der Default aus
   * `makeApis()` kennt nur die Fixture `card`.
   */
  const liefert = (apis: ReturnType<typeof makeApis>, c: Card) =>
    apis.cardsApi.get.mockResolvedValue({ ...c })

  it('rendert auch nackte [ ] als Checkbox', async () => {
    const apis = makeApis()
    liefert(apis, taskCard)
    render(<CardDetailModal card={taskCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByLabelText('Aufgabe 1')).toBeInTheDocument()
    expect(screen.getByLabelText('Aufgabe 2')).toBeInTheDocument()
  })

  it('persistiert den Klick auf die n-te Checkbox mit geflipptem Marker', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    liefert(apis, taskCard)
    render(<CardDetailModal card={taskCard} canEdit onChanged={onChanged} onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        100, 'Aufgabe', '[ ] eins\n[x] zwei', [3, 4], undefined, null, null,
      ),
    )
    expect(onChanged).toHaveBeenCalled()
  })

  // Issue #1327: Der Klick trifft genau die angezeigte Aufgabe — das eingerückte Code-Beispiel
  // sieht aus wie eine Aufgabe, erscheint aber als Code und bleibt unverändert.
  const gemischt = 'Beispiel:\n\n    - [ ] nur Code\n\n- [ ] eins\n  - [ ] verschachtelt\n\n> - [ ] zitiert'
  it.each([
    ['Aufgabe 1', 'Beispiel:\n\n    - [ ] nur Code\n\n- [x] eins\n  - [ ] verschachtelt\n\n> - [ ] zitiert'],
    ['Aufgabe 2', 'Beispiel:\n\n    - [ ] nur Code\n\n- [ ] eins\n  - [x] verschachtelt\n\n> - [ ] zitiert'],
    ['Aufgabe 3', 'Beispiel:\n\n    - [ ] nur Code\n\n- [ ] eins\n  - [ ] verschachtelt\n\n> - [x] zitiert'],
  ])('flippt beim Klick auf %s genau deren Zeile, nie das Code-Beispiel', async (label, erwartet) => {
    const apis = makeApis()
    const gemischtCard: Card = { ...card, description: gemischt }
    liefert(apis, gemischtCard)
    render(<CardDetailModal card={gemischtCard} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText(label))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        100, 'Aufgabe', erwartet, [3, 4], undefined, null, null,
      ),
    )
    expect(screen.queryByLabelText('Aufgabe 4')).not.toBeInTheDocument()
  })

  it('lässt Checkboxen ohne Bearbeiten-Recht deaktiviert', async () => {
    const apis = makeApis()
    liefert(apis, taskCard)
    render(<CardDetailModal card={taskCard} canEdit={false} onClose={vi.fn()} {...apis} />)

    const box = await screen.findByLabelText('Aufgabe 1')
    expect(box).toBeDisabled()
    fireEvent.click(box)
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
  })

  it('zeigt Zuständige als Chips im Lesemodus (ohne Bearbeiten-Recht)', async () => {
    const apis = makeApis()
    const members = [
      { userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const },
    ]
    render(
      <CardDetailModal
        card={{ ...card, assignees: [5] }}
        canEdit={false}
        members={members}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    expect(await screen.findByText('Max')).toBeInTheDocument()
  })

  it('setzt Zuständige über die Mehrfachauswahl', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    const members = [
      { userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const },
      { userId: 6, email: 'e@x.de', displayName: 'Eva', role: 'MEMBER' as const },
    ]
    render(
      <CardDetailModal
        card={card}
        canEdit
        members={members}
        onClose={vi.fn()}
        onChanged={onChanged}
        {...apis}
      />,
    )

    const input = await screen.findByLabelText('Zuständige')
    fireEvent.mouseDown(input)
    fireEvent.click(await screen.findByText('Eva'))

    await waitFor(() => expect(apis.cardsApi.setAssignees).toHaveBeenCalledWith(100, [6]))
    expect(onChanged).toHaveBeenCalled()
  })

  it('zeigt ein überfälliges Datum hervorgehoben im Lesemodus', () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={{ ...card, dueDate: '2020-01-01T00:00:00Z' }}
        canEdit={false}
        columnName="In Progress"
        onClose={vi.fn()}
        {...apis}
      />,
    )

    const due = screen.getByLabelText('Fälligkeitsdatum')
    expect(due).toHaveTextContent('überfällig')
  })

  it('zeigt ein künftiges Datum im Lesemodus ohne Überfällig-Hervorhebung', () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={{ ...card, dueDate: '2099-12-31T00:00:00Z' }}
        canEdit={false}
        columnName="In Progress"
        onClose={vi.fn()}
        {...apis}
      />,
    )

    const due = screen.getByLabelText('Fälligkeitsdatum')
    expect(due).not.toHaveTextContent('überfällig')
    expect(due).toHaveTextContent('Fällig am')
  })

  it('speichert ein gesetztes Fälligkeitsdatum als ISO-Zeitstempel', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Fällig am'), { target: { value: '01.08.2026' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        100, 'Aufgabe', expect.any(String), [3, 4], undefined, null, '2026-08-01T00:00:00Z',
      ),
    )
  })

  it('zeigt Labels als farbige Chips im Lesemodus', () => {
    const apis = makeApis()
    const boardLabels = [{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }]
    render(
      <CardDetailModal
        card={{ ...card, labels: [5], derivedFrom: null }}
        canEdit={false}
        boardLabels={boardLabels}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    expect(screen.getByText('Bug')).toBeInTheDocument()
  })

  it('zeigt für ein unbekanntes Label eine graue #ID-Chip', () => {
    const apis = makeApis()
    // Label 99 fehlt in boardLabels → find() undefined → Fallback `#99` und grey.500.
    render(
      <CardDetailModal
        card={{ ...card, labels: [99], derivedFrom: null }}
        canEdit={false}
        boardLabels={[{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }]}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    expect(screen.getByText('#99')).toBeInTheDocument()
  })

  it('setzt Labels über die Mehrfachauswahl', async () => {
    const apis = makeApis()
    const boardLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 6, boardId: 1, name: 'Ux', color: '#0f0', countOnEpicTile: false },
    ]
    render(
      <CardDetailModal card={card} canEdit boardLabels={boardLabels} onClose={vi.fn()} {...apis} />,
    )

    fireEvent.mouseDown(await screen.findByLabelText('Labels'))
    fireEvent.click(await screen.findByText('Ux'))

    await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 6))
    expect(apis.cardsApi.removeLabel).not.toHaveBeenCalled()
  })

  it('schreibt ein serverseitig schon abgenommenes kit:night nicht zurück (Issue #1512)', async () => {
    const apis = makeApis()
    // Der Server hat kit:night (9) längst verbraucht; die Seite zeigt noch den alten Stand.
    apis.cardsApi.addLabel = vi.fn().mockResolvedValue({ ...card, labels: [5, 6] })
    const boardLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 6, boardId: 1, name: 'Ux', color: '#0f0', countOnEpicTile: false },
      { id: 9, boardId: 1, name: 'kit:night', color: '#888', countOnEpicTile: false },
    ]
    render(
      <CardDetailModal
        card={{ ...card, labels: [5, 9] }}
        canEdit
        boardLabels={boardLabels}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    fireEvent.mouseDown(await screen.findByLabelText('Labels'))
    fireEvent.click(await screen.findByText('Ux'))

    await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledTimes(1))
    expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 6)
    expect(apis.cardsApi.removeLabel).not.toHaveBeenCalled()
    // Danach zeigt der Dialog den Stand des Servers — ohne kit:night.
    await waitFor(() => expect(screen.queryByText('kit:night')).toBeNull())
  })

  it('nimmt ein Label einzeln ab', async () => {
    const apis = makeApis()
    const boardLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 6, boardId: 1, name: 'Ux', color: '#0f0', countOnEpicTile: false },
    ]
    render(
      <CardDetailModal card={{ ...card, labels: [5, 6] }} canEdit boardLabels={boardLabels} onClose={vi.fn()} {...apis} />,
    )

    // Rücktaste im leeren Eingabefeld nimmt das letzte gewählte Label ab.
    fireEvent.keyDown(await screen.findByLabelText('Labels'), { key: 'Backspace' })

    await waitFor(() => expect(apis.cardsApi.removeLabel).toHaveBeenCalledWith(100, 6))
    expect(apis.cardsApi.addLabel).not.toHaveBeenCalled()
  })

  describe('Erklärung der Systemlabels (#1672)', () => {
    const systemLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 8, boardId: 1, name: 'kit:clarify', color: '#6a1b9a', countOnEpicTile: false },
    ]
    // eslint-disable-next-line testing-library/no-node-access -- ein Chip hat keine Rolle; Tooltip und tabindex sitzen an seiner Wurzel, nicht am Text
    const chip = (name: string) => screen.getByText(name).closest('.MuiChip-root') as HTMLElement
    const KLAEREN = de.LABEL_ERKLAERUNG.SACHEN.KLAEREN

    test('Szenario: Bedienung mit der Tastatur', async () => {
      // Angenommen der Nutzer bewegt sich mit der Tabulatortaste durch das Karten-Detail
      render(
        <CardDetailModal
          card={{ ...card, labels: [5, 8], derivedFrom: null }}
          canEdit={false}
          boardLabels={systemLabels}
          onClose={vi.fn()}
          {...makeApis()}
        />,
      )
      const ziel = chip('kit:clarify')

      // Wenn er auf ein Systemlabel springt
      for (let i = 0; i < 50 && !ziel.matches(':focus'); i++) await userEvent.tab()
      expect(ziel).toHaveFocus()

      // Dann erscheint die Erklärung genauso wie beim Darüberfahren mit der Maus
      const tooltip = await screen.findByRole('tooltip')
      expect(tooltip).toHaveTextContent(KLAEREN.bedeutung)
      expect(tooltip).toHaveTextContent(KLAEREN.handlung)
      expect(ziel).toHaveAttribute('aria-describedby', tooltip.id)
    })

    it('erklärt ein Systemlabel der Leseansicht beim Darüberfahren, ein eigenes Label nicht', async () => {
      render(
        <CardDetailModal
          card={{ ...card, labels: [5, 8], derivedFrom: null }}
          canEdit={false}
          boardLabels={systemLabels}
          onClose={vi.fn()}
          {...makeApis()}
        />,
      )

      expect(chip('Bug')).not.toHaveAttribute('tabindex')
      await userEvent.hover(chip('kit:clarify'))
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)
    })

    it('erklärt die Systemlabels unter den gewählten Labels der Bearbeitungsansicht', async () => {
      render(
        <CardDetailModal card={{ ...card, labels: [5, 8] }} canEdit boardLabels={systemLabels} onClose={vi.fn()} {...makeApis()} />,
      )
      await screen.findByLabelText('Labels')

      expect(chip('kit:clarify')).toHaveAttribute('tabindex', '0')
      expect(chip('Bug')).toHaveAttribute('tabindex', '-1')
      await userEvent.hover(chip('kit:clarify'))
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.verschwindet)
    })
  })

  describe('Erklärung in der Label-Auswahl (#1673)', () => {
    const auswahl = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 8, boardId: 1, name: 'kit:clarify', color: '#6a1b9a', countOnEpicTile: false },
    ]
    const KLAEREN = de.LABEL_ERKLAERUNG.SACHEN.KLAEREN

    it('zeigt die Erklärung der per Tastatur markierten Option kit:clarify, Enter wählt sie aus', async () => {
      const apis = makeApis()
      render(<CardDetailModal card={card} canEdit boardLabels={auswahl} onClose={vi.fn()} {...apis} />)
      await userEvent.click(await screen.findByLabelText('Labels'))

      // Erste Pfeiltaste markiert „Bug“: keine Erklärung.
      await userEvent.keyboard('{ArrowDown}')
      expect(screen.getByRole('option', { name: 'Bug' })).toHaveClass('Mui-focused')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()

      await userEvent.keyboard('{ArrowDown}')
      const option = screen.getByRole('option', { name: 'kit:clarify' })
      expect(option).toHaveClass('Mui-focused')
      const tooltip = await screen.findByRole('tooltip')
      expect(tooltip).toHaveTextContent(KLAEREN.bedeutung)
      expect(option).toHaveAttribute('aria-describedby', tooltip.id)
      expect(option).toHaveAttribute('tabindex', '-1')

      await userEvent.keyboard('{Enter}')
      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 8))
    })

    it('vergisst die Markierung, wenn die Liste schließt: Wiederöffnen zeigt keine alte Erklärung', async () => {
      render(<CardDetailModal card={card} canEdit boardLabels={auswahl} onClose={vi.fn()} {...makeApis()} />)
      const feld = await screen.findByLabelText('Labels')
      await userEvent.click(feld)
      await userEvent.keyboard('{ArrowDown}{ArrowDown}')
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)

      await userEvent.keyboard('{Escape}')
      await waitFor(() => expect(screen.queryByRole('listbox')).not.toBeInTheDocument())
      await waitFor(() => expect(screen.queryByRole('tooltip')).not.toBeInTheDocument())
      fireEvent.mouseDown(feld)

      const option = await screen.findByRole('option', { name: 'kit:clarify' })
      expect(option).not.toHaveClass('Mui-focused')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    })

    it('schließt die Erklärung, wenn das Eintippen die markierte Option wegfiltert', async () => {
      render(<CardDetailModal card={card} canEdit boardLabels={auswahl} onClose={vi.fn()} {...makeApis()} />)
      await userEvent.click(await screen.findByLabelText('Labels'))
      await userEvent.keyboard('{ArrowDown}{ArrowDown}')
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)

      await userEvent.keyboard('zzz')

      await waitFor(() => expect(screen.queryByRole('tooltip')).not.toBeInTheDocument())
      await userEvent.keyboard('{Backspace}{Backspace}{Backspace}')
      expect(await screen.findByRole('option', { name: 'kit:clarify' })).not.toHaveClass('Mui-focused')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    })

    it('zeigt an einer selbst angelegten Option keine Erklärung, auch nicht beim Darüberfahren', async () => {
      render(<CardDetailModal card={card} canEdit boardLabels={auswahl} onClose={vi.fn()} {...makeApis()} />)
      await userEvent.click(await screen.findByLabelText('Labels'))

      await userEvent.hover(screen.getByRole('option', { name: 'Bug' }))

      expect(screen.getByRole('option', { name: 'Bug' })).toHaveClass('Mui-focused')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    })
  })

  describe('Erklärungen auf dem Tablet im Querformat (Plan #1707, E7)', () => {
    const auswahl = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 8, boardId: 1, name: 'kit:clarify', color: '#6a1b9a', countOnEpicTile: false },
    ]
    const KLAEREN = de.LABEL_ERKLAERUNG.SACHEN.KLAEREN
    // eslint-disable-next-line testing-library/no-node-access -- ein Chip hat keine Rolle; das Antippen gilt seiner Wurzel
    const chip = (name: string) => screen.getByText(name).closest('.MuiChip-root') as HTMLElement
    const info = (name: string) => screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN(name) })
    const mitAgent = () => {
      const apis = makeApis()
      apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
        { id: 1, actorUserId: 5, type: 'CREATED', detail: 'Idee angelegt', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: 'Nachtlauf', agent: 'claude-opus-5' },
      ])
      return apis
    }
    const zeigen = (props: Partial<ComponentProps<typeof CardDetailModal>>, apis = makeApis()) =>
      render(
        <TabletQuerProvider>
          <ErklaerungOffenProvider>
            <CardDetailModal card={card} canEdit={false} boardLabels={auswahl} onClose={vi.fn()} {...apis} {...props} />
          </ErklaerungOffenProvider>
        </TabletQuerProvider>,
      )

    it('öffnet die Erklärung eines Labels der Kartenansicht per Antippen', () => {
      setzeMedien({ tabletQuer: true })
      zeigen({ card: { ...card, labels: [5, 8] } })

      fireEvent.click(chip('kit:clarify'))

      expect(screen.getByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)
    })

    it('öffnet die Erklärung des Agent-Kennzeichens per Antippen', async () => {
      setzeMedien({ tabletQuer: true })
      zeigen({}, mitAgent())

      fireEvent.click(await screen.findByTestId('activity-agent'))

      expect(screen.getByRole('tooltip')).toHaveTextContent(de.KARTE.AGENT_HINWEIS)
    })

    it('setzt an eine Option mit Erklärung ein Info-Symbol; es öffnet sie, ohne die Auswahl zu ändern', async () => {
      setzeMedien({ tabletQuer: true })
      const apis = makeApis()
      zeigen({ canEdit: true }, apis)
      fireEvent.mouseDown(await screen.findByLabelText('Labels'))
      const option = await screen.findByRole('option', { name: /kit:clarify/ })
      expect(info('Bug')).not.toBeInTheDocument()

      fireEvent.click(within(option).getByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') }))

      expect(screen.getByRole('tooltip')).toHaveTextContent(KLAEREN.bedeutung)
      expect(apis.cardsApi.addLabel).not.toHaveBeenCalled()
      expect(option).toBeInTheDocument()

      // Das Antippen der Option selbst wählt sie aus wie heute.
      fireEvent.click(option)
      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 8))
    })

    it('öffnet an einer markierten Option keine Erklärung von selbst', async () => {
      setzeMedien({ tabletQuer: true })
      zeigen({ canEdit: true })
      fireEvent.mouseDown(await screen.findByLabelText('Labels'))

      fireEvent.mouseMove(await screen.findByRole('option', { name: /kit:clarify/ }))

      expect(screen.getByRole('option', { name: /kit:clarify/ })).toHaveClass('Mui-focused')
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    })

    it('setzt neben einen Tag-Chip mit Erklärung ein Info-Symbol; Antippen des Chips öffnet nichts', async () => {
      setzeMedien({ tabletQuer: true })
      zeigen({ canEdit: true, card: { ...card, labels: [5, 8] } })
      await screen.findByLabelText('Labels')
      expect(info('Bug')).not.toBeInTheDocument()

      fireEvent.click(chip('kit:clarify'))
      expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()

      fireEvent.click(info('kit:clarify') as HTMLElement)
      expect(screen.getByRole('tooltip')).toHaveTextContent(KLAEREN.verschwindet)
      expect(chip('kit:clarify')).toBeInTheDocument()
    })

    it('zeigt am Desktop kein Info-Symbol und die Erklärungen beim Darüberfahren wie heute (AK 7)', async () => {
      zeigen({ canEdit: true, card: { ...card, labels: [8] } }, mitAgent())
      await userEvent.hover(await screen.findByTestId('activity-agent'))
      expect(await screen.findByRole('tooltip')).toHaveTextContent(de.KARTE.AGENT_HINWEIS)
      await userEvent.unhover(screen.getByTestId('activity-agent'))
      await waitFor(() => expect(screen.queryByRole('tooltip')).not.toBeInTheDocument())

      expect(info('kit:clarify')).not.toBeInTheDocument()
      await userEvent.hover(chip('kit:clarify'))
      expect(await screen.findByRole('tooltip')).toHaveTextContent(KLAEREN.verschwindet)

      fireEvent.mouseDown(screen.getByLabelText('Labels'))
      await screen.findByRole('listbox')
      expect(info('kit:clarify')).not.toBeInTheDocument()
    })
  })

  it('zeigt den Aktivitätsverlauf mit Akteur und Detail', async () => {
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'MOVED', detail: 'Verschoben nach Done', createdAt: '2026-01-01T10:00:00Z' },
    ])
    const members = [{ userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const }]
    render(<CardDetailModal card={card} canEdit members={members} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/Verschoben nach Done/)).toBeInTheDocument()
    expect(screen.getByText(/Max/)).toBeInTheDocument()
  })

  it('lässt Alt-Einträge ohne Herkunft unmarkiert', async () => {
    // Vor V23 gespeicherte Einträge tragen keine Herkunft — sie sehen aus wie bisher.
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'MOVED', detail: 'Verschoben', createdAt: '2026-01-01T10:00:00Z', origin: null, tokenName: null, agent: null },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/Verschoben/)).toBeInTheDocument()
    expect(screen.queryByTestId('activity-token')).not.toBeInTheDocument()
    expect(screen.queryByTestId('activity-agent')).not.toBeInTheDocument()
  })

  it('lässt Session-Einträge unmarkiert — der Mensch ist der Default', async () => {
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'CREATED', detail: 'Karte angelegt', createdAt: '2026-01-01T10:00:00Z', origin: 'SESSION', tokenName: null, agent: null },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/Karte angelegt/)).toBeInTheDocument()
    expect(screen.queryByTestId('activity-token')).not.toBeInTheDocument()
    expect(screen.queryByTestId('activity-agent')).not.toBeInTheDocument()
  })

  it('kennzeichnet Token-Einträge mit dem Token-Namen als Tatsache', async () => {
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'CREATED', detail: 'Idee angelegt', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: 'Nachtlauf', agent: null },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const token = await screen.findByTestId('activity-token')
    expect(token).toHaveTextContent('Nachtlauf')
    expect(screen.queryByTestId('activity-agent')).not.toBeInTheDocument()
  })

  it('zeigt die Modell-Angabe eines Token-Eintrags als unverifizierte Angabe', async () => {
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'CREATED', detail: 'Idee angelegt', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: 'Nachtlauf', agent: 'claude-opus-5' },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByTestId('activity-token')).toHaveTextContent('Nachtlauf')
    const agent = screen.getByTestId('activity-agent')
    expect(agent).toHaveTextContent('claude-opus-5')
    // Selbstauskunft, keine Tatsache: für Screenreader explizit als unverifizierte Angabe benannt.
    expect(agent).toHaveAttribute(
      'aria-label',
      'Modell-Angabe des Clients, nicht verifiziert: claude-opus-5',
    )
  })

  it('zeigt einen Token-Eintrag ohne Namen mit neutraler Beschriftung', async () => {
    // Defensiv: origin=TOKEN, aber kein Name überliefert.
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 5, type: 'CREATED', detail: 'Idee angelegt', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: null, agent: null },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByTestId('activity-token')).toHaveTextContent('Token')
  })

  describe('Marke des Kit-Zugangs (Issue #2324)', () => {
    const personen = [
      { userId: 5, email: 'm@x.de', displayName: 'Manfred', role: 'OWNER' as const },
      { userId: 6, email: 'k@x.de', displayName: 'Kit', role: 'MEMBER' as const },
    ]
    const marken = () => screen.queryAllByTestId('kit-zugang-marke').map((e) => e.textContent)

    it('zeigt einen Kommentar des Kit-Zugangs als „Kit“ mit Marke, einen Menschen namens „Kit“ ohne', async () => {
      const apis = makeApis()
      apis.commentsApi.list = vi.fn().mockResolvedValue([
        { id: 1, cardId: 100, authorUserId: 5, authorName: 'Manfred', body: 'Vom Kit', createdAt: '', updatedAt: '', tokenName: 'nachtlauf', zugangArt: 'STANDARD', vonKi: true, kitZugang: true },
        { id: 2, cardId: 100, authorUserId: 6, authorName: 'Kit', body: 'Vom Menschen', createdAt: '', updatedAt: '', tokenName: null, zugangArt: null, vonKi: false, kitZugang: false },
      ])
      render(<CardDetailModal card={card} canEdit members={personen} onClose={vi.fn()} {...apis} />)

      expect(await screen.findByText('Vom Kit')).toBeInTheDocument()
      expect(screen.getByText('Vom Menschen')).toBeInTheDocument()
      expect(screen.getAllByText('Kit')).toHaveLength(2)
      expect(screen.queryByText('Manfred')).not.toBeInTheDocument()
      expect(marken()).toEqual(['Kit-Zugang · nachtlauf'])
    })

    it('zeigt einen Verlaufseintrag des Kit-Zugangs als „Kit“ mit Marke statt des Namens aus der Mitgliederliste', async () => {
      const apis = makeApis()
      apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
        { id: 1, actorUserId: 5, type: 'MOVED', detail: 'Vom Kit verschoben', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: 'nachtlauf', agent: null, kitZugang: true },
      ])
      render(<CardDetailModal card={card} canEdit members={personen} onClose={vi.fn()} {...apis} />)

      expect(await screen.findByText(/· Kit · Vom Kit verschoben/)).toBeInTheDocument()
      expect(screen.queryByText(/Manfred/)).not.toBeInTheDocument()
      expect(marken()).toEqual(['Kit-Zugang · nachtlauf'])
      // Die Marke nennt den Zugang schon — das gewöhnliche Token-Kennzeichen käme doppelt.
      expect(screen.queryByTestId('activity-token')).not.toBeInTheDocument()
    })

    it('gibt im Verlauf einem Menschen namens „Kit“ keine Marke, auch nicht über einen gewöhnlichen Zugang', async () => {
      const apis = makeApis()
      apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
        { id: 1, actorUserId: 6, type: 'MOVED', detail: 'Von Hand', createdAt: '2026-01-01T10:00:00Z', origin: 'TOKEN', tokenName: 'Kit-Zugang · x', agent: null, kitZugang: false },
      ])
      render(<CardDetailModal card={card} canEdit members={personen} onClose={vi.fn()} {...apis} />)

      expect(await screen.findByText(/· Kit · Von Hand/)).toBeInTheDocument()
      expect(marken()).toEqual([])
      expect(screen.getByTestId('activity-token')).toBeInTheDocument()
    })
  })

  it('bietet bei archivierter Karte Wiederherstellen und ruft restore', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    const onClose = vi.fn()
    render(
      <CardDetailModal
        card={{ ...card, archived: true }}
        canEdit
        onChanged={onChanged}
        onClose={onClose}
        {...apis}
      />,
    )

    fireEvent.click(await screen.findByRole('button', { name: 'Wiederherstellen' }))

    await waitFor(() => expect(apis.cardsApi.restore).toHaveBeenCalledWith(100))
    expect(onChanged).toHaveBeenCalled()
    expect(onClose).toHaveBeenCalled()
  })

  it('zeigt keinen Wiederherstellen-Button für aktive Karten', () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(screen.queryByRole('button', { name: 'Wiederherstellen' })).not.toBeInTheDocument()
  })

  const epicCard: Card = { ...card, id: 200, type: 'EPIC', shortcode: 'AUT' }

  /**
   * Die flache Kartenliste ist entfallen (Issue #660): Sie zeigte die per `parentId` zugeordneten
   * Karten -- und genau die sind im Herkunftsbaum die Wurzeln. Zwei Darstellungen desselben
   * Bestands untereinander, von denen die obere nichts beitraegt.
   */
  it('zeigt im Vorhaben keine flache Kartenliste mehr, sondern nur den Herkunftsbaum', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockResolvedValue([baumZeile(7)])
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('tree')).toBeInTheDocument()
    expect(screen.queryByText(/^Karten \(/)).toBeNull()
    expect(screen.queryByText('Keine zugeordneten Karten.')).toBeNull()
  })

  // --- Entscheidungskette im Block „Verlauf“ (Issue #2118, Plan #2108 E7, E8) ---

  const mitKette = (): EntscheidungsketteView => ({
    sichtbar: true,
    art: 'PAKET',
    abschnitte: [
      {
        art: 'PAKET',
        glieder: [
          {
            art: 'HERKUNFT',
            zustand: 'ERFASST',
            freigegebenVon: null,
            ausgefuehrtVon: { typ: 'MODELL', name: 'claude-opus-5-5', modell: null, gemeldet: false },
            zeitpunkt: '2026-11-10T10:00:00Z',
            ergebnis: 'Paket geschnitten',
            quelle: { karte: 300, nummer: 3, titel: 'Der Plan', oeffenbar: true, kommentar: null },
            hinweise: [],
            pruefung: null,
            freigabe: null,
            umsetzung: null,
            codeReview: null,
            uebertragung: null,
            veroeffentlichung: null,
          },
        ],
      },
    ],
    nachfahren: [],
  })

  it('Szenario: Projekt ohne Kit — die Karte trägt keinen Abschnitt „Entscheidungskette“', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(apis.entscheidungsketteApi.kette).toHaveBeenCalledWith(100))
    expect(await screen.findByText('Aktivität')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Entscheidungskette' })).not.toBeInTheDocument()
  })

  it('zeigt die Kette eingeklappt im Block „Verlauf“ direkt vor der Aktivität und lädt sie einmal', async () => {
    const apis = makeApis()
    apis.entscheidungsketteApi.kette.mockResolvedValue(mitKette())
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const knopf = await screen.findByRole('button', { name: 'Entscheidungskette' })
    const verlauf = screen.getByRole('region', { name: 'Verlauf' })
    expect(verlauf).toContainElement(knopf)
    expect(knopf).toHaveAttribute('aria-expanded', 'false')
    const aktivitaet = within(verlauf).getByText('Aktivität')
    expect(knopf.compareDocumentPosition(aktivitaet) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    const anhaenge = within(verlauf).getByText('Anhänge')
    expect(anhaenge.compareDocumentPosition(knopf) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    fireEvent.click(knopf)
    expect(screen.getByText('Paket geschnitten')).toBeInTheDocument()
    expect(apis.entscheidungsketteApi.kette).toHaveBeenCalledTimes(1)
  })

  it('öffnet eine sichtbare Karte der Kette über den Verweis-Stapel', async () => {
    const apis = makeApis()
    apis.entscheidungsketteApi.kette.mockResolvedValue(mitKette())
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByRole('button', { name: 'Entscheidungskette' }))
    fireEvent.click(screen.getByRole('button', { name: '#3 Der Plan' }))

    await waitFor(() => expect(apis.cardsApi.byNumber).toHaveBeenCalledWith(9, 3))
  })

  it('lässt den Abschnitt bei einem Fehler des Abrufs entfallen', async () => {
    const apis = makeApis()
    apis.entscheidungsketteApi.kette.mockRejectedValue(new ApiError(500, 'Fehler'))
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(apis.entscheidungsketteApi.kette).toHaveBeenCalled())
    expect(await screen.findByText('Aktivität')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Entscheidungskette' })).not.toBeInTheDocument()
  })

  it('zeigt die Kette im Bearbeiten-Modus nicht', async () => {
    const apis = makeApis()
    apis.entscheidungsketteApi.kette.mockResolvedValue(mitKette())
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    await screen.findByRole('button', { name: 'Entscheidungskette' })

    await klickeBearbeiten()

    expect(screen.queryByRole('button', { name: 'Entscheidungskette' })).not.toBeInTheDocument()
  })

  // --- Kostenzeile im Vorhaben-Dialog (Issue #2006) -------------------------

  const kostenLaufend = (archiviert = false): VorhabenKostenView => ({
    epicId: 200,
    number: 1,
    archiviert,
    laufend: {
      hatDokumentOderPaket: true,
      bisher: 4,
      unvollstaendig: false,
      voraussage: { art: 'PAKETE', typisch: 16, unten: 12, oben: 24, paketzahl: 8, ohneStufe: 0 },
      zuWenigDaten: null,
    },
    abschluss: null,
  })

  it('zeigt im Vorhaben die Kostenzeile aus dem Abruf je Vorhaben', async () => {
    const apis = makeApis()
    apis.vorhabenKostenApi.jeVorhaben.mockResolvedValue(kostenLaufend())
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    const zeile = await screen.findByTestId('kosten-1')
    expect(zeile).toHaveTextContent('Voraussichtliche Kosten: typisch 16,00 $ (12,00 $–24,00 $) · aus 8 Paketen · bisher 4,00 $')
    expect(apis.vorhabenKostenApi.jeVorhaben).toHaveBeenCalledWith(200)
  })

  it('zeigt die Kostenzeile auch an einem archivierten Vorhaben, mit dem Vergleich nach dem Abschluss', async () => {
    const apis = makeApis()
    apis.vorhabenKostenApi.jeVorhaben.mockResolvedValue({
      ...kostenLaufend(true),
      laufend: null,
      abschluss: {
        abgeschlossenAt: '2026-11-01T06:00:00Z',
        tatsaechlich: 18,
        unvollstaendig: false,
        anforderung: { beziffert: true, art: 'ANFORDERUNG', typisch: 16, unten: 12, oben: 21, abweichungProzent: 13 },
        pakete: { beziffert: false, art: null, typisch: null, unten: null, oben: null, abweichungProzent: null },
      },
    })
    render(<CardDetailModal card={{ ...epicCard, archived: true }} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByTestId('kosten-1')).toHaveTextContent(
      'tatsächlich 18,00 $ · aus der Anforderung 16,00 $ (+13 %) · aus den Paketen keine Voraussage',
    )
  })

  it('zeigt im Vorhaben ohne Anforderung, Plan und Paket die bisherigen Kosten', async () => {
    const apis = makeApis()
    apis.vorhabenKostenApi.jeVorhaben.mockResolvedValue({
      ...kostenLaufend(),
      laufend: { hatDokumentOderPaket: false, bisher: 0, unvollstaendig: false, voraussage: null, zuWenigDaten: null },
    })
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByTestId('kosten-1')).toHaveTextContent('bisher 0,00 $')
  })

  it('zeigt ohne Verbrauchsrecht keine Kostenzeile', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(apis.vorhabenKostenApi.jeVorhaben).toHaveBeenCalledWith(200))
    expect(await screen.findByText('Anhänge')).toBeInTheDocument()
    expect(screen.queryByTestId('kosten-1')).not.toBeInTheDocument()
    expect(screen.queryByText('Kosten')).not.toBeInTheDocument()
  })

  it('zeigt bei einem Fehler des Abrufs keine Kostenzeile', async () => {
    const apis = makeApis()
    apis.vorhabenKostenApi.jeVorhaben.mockRejectedValue(new ApiError(500, 'Kaputt'))
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(apis.vorhabenKostenApi.jeVorhaben).toHaveBeenCalled())
    expect(await screen.findByText('Anhänge')).toBeInTheDocument()
    expect(screen.queryByTestId('kosten-1')).not.toBeInTheDocument()
  })

  it('fragt für eine Karte, die kein Vorhaben ist, keine Kosten ab', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Anhänge')).toBeInTheDocument()
    expect(apis.vorhabenKostenApi.jeVorhaben).not.toHaveBeenCalled()
  })

  // --- Herkunftsbaum im Vorhaben-Dialog (Issue #644) ------------------------

  /** Eine Baumzeile, wie sie GET /api/boards/{id}/epics/{epicId}/tree liefert. */
  function baumZeile(nummer: number, depth = 0) {
    return {
      number: nummer, title: `Karte ${nummer}`, type: 'CARD' as const, derivedFrom: null, depth,
      done: false, inReview: false, blocked: false, dependencies: [], externalDependencies: [],
      externalOrigin: false, broken: false, labels: [],
    }
  }

  it('zeigt im Detail-Dialog eines Vorhabens den Baum', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockResolvedValue([baumZeile(7), baumZeile(8, 1)])
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('tree')).toBeInTheDocument()
    expect(screen.getAllByRole('treeitem')).toHaveLength(2)
    expect(apis.cardsApi.epicTree).toHaveBeenCalledWith(1, 200)
  })

  it('zeigt bei einer gewöhnlichen Karte keinen Baum und ruft den Endpunkt nicht auf', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await screen.findByText('Aufgabe')
    expect(screen.queryByRole('tree')).toBeNull()
    expect(apis.cardsApi.epicTree).not.toHaveBeenCalled()
  })

  it('zeigt für ein Vorhaben ohne zugeordnete Karten den vorhabenbezogenen Hinweis', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockResolvedValue([])
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(
      await screen.findByText(/diesem vorhaben sind noch keine karten zugeordnet/i),
    ).toBeInTheDocument()
    expect(screen.queryByRole('tree')).toBeNull()
  })

  it('zeigt während des Ladens einen Platzhalter', () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockReturnValue(new Promise(() => {}))
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(screen.getByRole('progressbar')).toBeInTheDocument()
  })

  /**
   * Scheitert der Abruf, bleibt der Rest des Dialogs bedienbar: Der Baum ist ein Bereich neben
   * Beschreibung, Anhaengen und Kommentaren, nicht an ihrer Stelle.
   */
  it('zeigt bei fehlgeschlagenem Baum-Abruf eine Meldung und lässt den Dialog bedienbar', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockRejectedValue(serverfehler('Kein Zugriff auf dieses Board.'))
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/kein zugriff auf dieses board/i)).toBeInTheDocument()
    expect(screen.queryByRole('tree')).toBeNull()
    // Die uebrigen Bereiche stehen weiterhin da.
    expect(screen.getByText('Kommentare')).toBeInTheDocument()
  })

  it('meldet auch einen Fehler ohne API-Kontext', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockRejectedValue(new Error('Netzwerk weg'))
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/herkunftsbaum konnte nicht geladen werden/i)).toBeInTheDocument()
  })

  /**
   * Enter auf einer Baumzeile oeffnet die Karte ueber dem Vorhaben — ueber denselben Verweis-Stapel
   * wie die `#N`-Spruenge (Issue #1987, E11). Damit behaelt die Enter-Bedienung aus #611 ein Ziel.
   */
  it('öffnet per Enter auf einer Baumzeile die Karte über dem Vorhaben', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree.mockResolvedValue([baumZeile(3)])
    render(
      <CardDetailModal card={epicCard} canEdit projectId={9} onClose={vi.fn()} {...apis} />,
    )
    const zeile = (await screen.findAllByRole('treeitem'))[0]

    fireEvent.keyDown(zeile, { key: 'Enter' })

    // `byNumber` liefert die Vorbedingung — sie liegt als zweiter Dialog über dem Vorhaben.
    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    expect(apis.cardsApi.byNumber).toHaveBeenCalledWith(9, 3)
  })

  /**
   * Ohne diesen Schutz schriebe eine langsame Antwort in einen Dialog, den es nicht mehr gibt.
   * Der Test ist aus `DerivationTree.test.tsx` hierher gewandert: Dort lag frueher das Laden.
   */
  it('verwirft eine Baum-Antwort, die erst nach dem Schliessen eintrifft', async () => {
    const apis = makeApis()
    let aufloesen: (zeilen: unknown[]) => void = () => {}
    apis.cardsApi.epicTree.mockReturnValue(
      new Promise<unknown[]>((r) => {
        aufloesen = r
      }),
    )
    const { unmount } = render(
      <CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />,
    )
    unmount()

    aufloesen([baumZeile(7)])
    await Promise.resolve()

    expect(screen.queryByRole('tree')).toBeNull()
  })

  // --- Herkunftsbaum im Karten-Detail (Issue #1986, Plan #1980) -------------

  /** Eine Zeile, wie sie GET /api/cards/{cardId}/tree liefert. */
  function zweigZeile(nummer: number, depth: number, extra: Partial<DerivationNode> = {}): DerivationNode {
    return { ...baumZeile(nummer, depth), ...extra }
  }

  /** Die Kette aus dem Anlass: Anforderung #1957, Plan #1962, Pakete #1964 bis #1970. */
  const plankette = [
    zweigZeile(1957, 0, { title: 'Anforderung' }),
    zweigZeile(1962, 1, { title: 'Plan', derivedFrom: 1957 }),
    ...[1964, 1965, 1966, 1967, 1968, 1969, 1970].map((n) => zweigZeile(n, 2, { derivedFrom: 1962, done: true })),
  ]
  const plankarte: Card = { ...card, id: 500, number: 1962, title: 'Plan' }

  it('Szenario: Plan zeigt seine Kette', async () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockResolvedValue(plankette)
    render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)

    const zuordnung = screen.getByRole('region', { name: 'Zuordnung' })
    const baum = await within(zuordnung).findByRole('tree')
    expect(apis.cardsApi.cardTree).toHaveBeenCalledWith(500)
    const zeilen = within(baum).getAllByRole('treeitem')
    expect(zeilen).toHaveLength(9)
    expect(zeilen[0]).toHaveTextContent('#1957')
    // Die geöffnete Karte ist die aktuelle Zeile, die übrigen nicht.
    expect(zeilen[1]).toHaveTextContent('#1962')
    expect(zeilen[1]).toHaveAttribute('aria-current', 'true')
    expect(zeilen.filter((z) => z.getAttribute('aria-current') === 'true')).toHaveLength(1)
    expect(zeilen[8]).toHaveTextContent('#1970')
    // Unter Zuständigen und Labels: Die Überschrift folgt beiden im Dokument.
    const ueberschrift = within(zuordnung).getByText('Herkunft')
    const labels = within(zuordnung).getAllByText('Labels')[0]
    expect(labels.compareDocumentPosition(ueberschrift) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('Szenario: Karte ohne Kette', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(apis.cardsApi.cardTree).toHaveBeenCalledWith(100))
    await screen.findByText('Aufgabe')
    const zuordnung = screen.getByRole('region', { name: 'Zuordnung' })
    await waitFor(() => expect(within(zuordnung).queryByRole('progressbar')).toBeNull())
    expect(within(zuordnung).queryByText('Herkunft')).toBeNull()
    expect(screen.queryByRole('tree')).toBeNull()
  })

  it('zeigt den Bereich „Herkunft“ nicht im Bearbeiten-Modus (E10)', async () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockResolvedValue(plankette)
    render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)
    await screen.findByRole('tree')

    await klickeBearbeiten()

    expect(screen.queryByRole('tree')).toBeNull()
    expect(within(screen.getByRole('region', { name: 'Zuordnung' })).queryByText('Herkunft')).toBeNull()
  })

  it('zeigt beim Laden des Zweigs einen Platzhalter unter „Herkunft“', () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockReturnValue(new Promise(() => {}))
    render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)

    const zuordnung = screen.getByRole('region', { name: 'Zuordnung' })
    expect(within(zuordnung).getByText('Herkunft')).toBeInTheDocument()
    expect(within(zuordnung).getByRole('progressbar')).toBeInTheDocument()
  })

  it('meldet einen gescheiterten Zweig und lässt den Dialog bedienbar', async () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockRejectedValue(serverfehler('Karte nicht gefunden.'))
    render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)

    const zuordnung = screen.getByRole('region', { name: 'Zuordnung' })
    expect(await within(zuordnung).findByText(/karte nicht gefunden/i)).toBeInTheDocument()
    expect(within(zuordnung).getByText('Herkunft')).toBeInTheDocument()
    expect(within(zuordnung).queryByRole('progressbar')).toBeNull()
    expect(screen.queryByRole('tree')).toBeNull()
    expect(screen.getByText('Kommentare')).toBeInTheDocument()
  })

  it('meldet einen Zweig-Fehler ohne API-Kontext mit dem Wortlaut des Baums', async () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockRejectedValue(new Error('Netzwerk weg'))
    render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/herkunftsbaum konnte nicht geladen werden/i)).toBeInTheDocument()
  })

  it('ruft für ein Vorhaben den Zweig nicht ab', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await screen.findByText(/diesem vorhaben sind noch keine karten zugeordnet/i)
    expect(apis.cardsApi.cardTree).not.toHaveBeenCalled()
  })

  it('öffnet eine Zeile des Zweigs über den Verweis-Weg des Dialogs', async () => {
    const apis = makeApis()
    apis.cardsApi.cardTree.mockResolvedValue([zweigZeile(3, 0), zweigZeile(1962, 1, { derivedFrom: 3 })])
    render(<CardDetailModal card={plankarte} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    const zeile = (await screen.findAllByRole('treeitem'))[0]

    fireEvent.keyDown(zeile, { key: 'Enter' })

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    expect(apis.cardsApi.byNumber).toHaveBeenCalledWith(9, 3)
  })

  it('verwirft eine Zweig-Antwort, die erst nach dem Schliessen eintrifft', async () => {
    const apis = makeApis()
    let aufloesen: (zeilen: unknown[]) => void = () => {}
    apis.cardsApi.cardTree.mockReturnValue(
      new Promise<unknown[]>((r) => {
        aufloesen = r
      }),
    )
    const { unmount } = render(<CardDetailModal card={plankarte} canEdit onClose={vi.fn()} {...apis} />)
    unmount()

    aufloesen(plankette)
    await Promise.resolve()

    expect(screen.queryByRole('tree')).toBeNull()
  })

  // --- Fortschritt im Vorhaben-Dialog (Issue #686) --------------------------

  /** Ein Vorhaben, wie es die `epics`-Prop traegt — die ID trifft die geoeffnete Karte. */
  function epicEintrag(id: number, done: number, total: number) {
    return {
      id, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done, total,
      memberNumbers: [], rootNumbers: [], requirementCardNumber: null,
    }
  }

  const fortschrittText = () => screen.queryByText(/\d+ von \d+ fertig/)

  it('zeigt im Vorhaben-Dialog den Fortschritt aus der epics-Prop', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={epicCard} canEdit epics={[epicEintrag(200, 2, 5)]} onClose={vi.fn()} {...apis} />,
    )

    expect(await screen.findByText('2 von 5 fertig')).toBeInTheDocument()
  })

  /**
   * Der Fortschritt haengt an der Prop, nicht am Board: Ein Aufrufer ohne Board-Kontext reicht die
   * Karte als reines `CardDetail` herein — ohne `boardId` und damit ohne Herkunftsbaum. Die Zahlen
   * liegen trotzdem vor.
   */
  it('zeigt den Fortschritt auch für ein Vorhaben ohne Board-Bindung', async () => {
    const apis = makeApis()
    const ohneBoard: CardDetail = {
      id: epicCard.id, number: epicCard.number, title: epicCard.title, description: null,
      type: epicCard.type, dependencies: [], assignees: [], labels: [], parentId: null,
      shortcode: epicCard.shortcode, dueDate: null, archived: false, derivedFrom: null,
      status: null, canSetStatus: false,
    }
    render(
      <CardDetailModal
        card={ohneBoard} canEdit epics={[epicEintrag(200, 3, 4)]} onClose={vi.fn()} {...apis} />,
    )

    expect(await screen.findByText('3 von 4 fertig')).toBeInTheDocument()
    expect(screen.queryByRole('tree')).toBeNull()
  })

  /** Die echte Null ist eine Aussage („noch nichts fertig"), kein fehlender Wert. */
  it('zeigt „0 von 0 fertig" für ein Vorhaben, das mit Nullen in der Prop liegt', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={epicCard} canEdit epics={[epicEintrag(200, 0, 0)]} onClose={vi.fn()} {...apis} />,
    )

    expect(await screen.findByText('0 von 0 fertig')).toBeInTheDocument()
  })

  /** Fehlt der Eintrag, gibt es keinen Wert — und ein erfundenes „0 von 0" waere eine Falschaussage. */
  it('zeigt keinen Fortschritt, wenn das Vorhaben nicht in der epics-Prop liegt', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit epics={[]} onClose={vi.fn()} {...apis} />)

    await screen.findByText('Kommentare')
    expect(fortschrittText()).toBeNull()
  })

  it('zeigt bei einer gewöhnlichen Karte keinen Fortschritt', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={card} canEdit epics={[epicEintrag(100, 2, 5)]} onClose={vi.fn()} {...apis} />,
    )

    await screen.findByText('Kommentare')
    expect(fortschrittText()).toBeNull()
  })

  it('blendet den Fortschritt im Edit-Modus aus', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={epicCard} canEdit initialEditing epics={[epicEintrag(200, 2, 5)]}
        onClose={vi.fn()} {...apis} />,
    )

    await screen.findByRole('button', { name: 'Speichern' })
    expect(fortschrittText()).toBeNull()
  })

  // --- Vorgang eröffnen (Issue #647) ----------------------------------------

  const vorgangKnopf = () => screen.getByRole('button', { name: 'Vorgang eröffnen' })

  async function oeffneVorgangsDialog(apis: ReturnType<typeof makeApis>, karte = card) {
    const onChanged = vi.fn()
    render(
      <CardDetailModal
        card={karte}
        canEdit
        projectId={9}
        onClose={vi.fn()}
        onChanged={onChanged}
        {...apis}
      />,
      { wrapper: SnackbarProvider },
    )
    await screen.findByText(karte.title)
    fireEvent.click(vorgangKnopf())
    return onChanged
  }

  it('zeigt an einer gewöhnlichen Karte ohne Vorhaben den Knopf „Vorgang eröffnen"', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })

    await screen.findByText('Aufgabe')
    expect(vorgangKnopf()).toBeInTheDocument()
  })

  it('zeigt den Knopf an einem Vorhaben nicht', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })

    await screen.findByText('Aufgabe')
    expect(screen.queryByRole('button', { name: 'Vorgang eröffnen' })).toBeNull()
  })

  it('zeigt den Knopf an einer bereits zugeordneten Karte nicht', async () => {
    // Stillschweigendes Umhaengen entzoege einer bestehenden Gruppierung eine Karte (#640).
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, parentId: 200 })
    render(
      <CardDetailModal card={{ ...card, parentId: 200 }} canEdit onClose={vi.fn()} {...apis} />,
      { wrapper: SnackbarProvider },
    )

    await screen.findByText('Aufgabe')
    expect(screen.queryByRole('button', { name: 'Vorgang eröffnen' })).toBeNull()
  })

  it('schlägt den Kartentitel als Namen vor', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    expect(screen.getByLabelText('Name des Vorhabens')).toHaveValue('Aufgabe')
  })

  it('eröffnet auch ohne Kürzel', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    await waitFor(() => expect(apis.cardsApi.openEpic).toHaveBeenCalledWith(100, 'Aufgabe', null, null))
  })

  it('macht den Erfolg sichtbar und führt zum neuen Vorhaben', async () => {
    const apis = makeApis()
    const onChanged = await oeffneVorgangsDialog(apis)

    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    expect(await screen.findByText('Vorgang eröffnet: Neues Vorhaben')).toBeInTheDocument()
    // Der Aufrufer laedt nach: Die Karte traegt jetzt eine Vorhaben-Zuordnung.
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    // Der Weg zum neuen Vorhaben laeuft ueber denselben Verweis-Stack wie die `#N`-Spruenge.
    await waitFor(() => expect(apis.cardsApi.byNumber).toHaveBeenCalledWith(9, 9))
  })

  /**
   * Die Ablehnungen aus #640 tragen einen Feldbezug; eine eigene Ersatzmeldung liesse den Nutzer
   * raten, woran es lag.
   */
  it('zeigt bei einem Fehler die Meldung des Servers und lässt den Dialog bedienbar', async () => {
    const apis = makeApis()
    apis.cardsApi.openEpic.mockRejectedValue(
      serverfehler('Die Karte ist bereits einem Vorhaben zugeordnet: 5'),
    )
    await oeffneVorgangsDialog(apis)

    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    expect(
      await screen.findByText('Die Karte ist bereits einem Vorhaben zugeordnet: 5'),
    ).toBeInTheDocument()
    // Der Dialog bleibt offen und bedienbar.
    expect(screen.getByRole('button', { name: 'Eröffnen' })).toBeInTheDocument()
  })

  it('lässt den vorgeschlagenen Namen überschreiben', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.change(screen.getByLabelText('Name des Vorhabens'), {
      target: { value: 'Eigener Name' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    await waitFor(() =>
      expect(apis.cardsApi.openEpic).toHaveBeenCalledWith(100, 'Eigener Name', null, null),
    )
  })

  it('bricht ohne Aufruf ab', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))

    expect(apis.cardsApi.openEpic).not.toHaveBeenCalled()
  })

  it('schließt den Dialog auch per Escape, ohne zu eröffnen', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.keyDown(screen.getByRole('dialog', { name: 'Vorgang eröffnen' }), { key: 'Escape' })

    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Vorgang eröffnen' })).toBeNull(),
    )
    expect(apis.cardsApi.openEpic).not.toHaveBeenCalled()
  })

  it('gibt ein eingegebenes Kürzel mit', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.change(screen.getByLabelText('Kürzel (optional)'), { target: { value: 'VOR' } })
    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    await waitFor(() => expect(apis.cardsApi.openEpic).toHaveBeenCalledWith(100, 'Aufgabe', 'VOR', null))
  })

  // --- Namensvorschlag und Beschreibung (Issue #1932) ----------------------

  it.each(['[Requirement] Export', '[Fachlich] Export'])(
    'schlägt für „%s" den Namen „[Epic] Export" vor',
    async (titel) => {
      const apis = makeApis()
      const karte = { ...card, title: titel }
      apis.cardsApi.get.mockResolvedValue(karte)
      await oeffneVorgangsDialog(apis, karte)

      expect(screen.getByLabelText('Name des Vorhabens')).toHaveValue('[Epic] Export')
    },
  )

  it('lässt den Vorschlag unverändert, solange die Kit-Namen laden', async () => {
    kitNamen.zustand = { status: 'laden' }
    const apis = makeApis()
    const karte = { ...card, title: '[Requirement] Export' }
    apis.cardsApi.get.mockResolvedValue(karte)
    await oeffneVorgangsDialog(apis, karte)

    expect(screen.getByLabelText('Name des Vorhabens')).toHaveValue('[Requirement] Export')
  })

  it('zeigt ein leeres Beschreibungsfeld und gibt die Eingabe mit', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    const feld = screen.getByLabelText('Beschreibung (optional)')
    expect(feld).toHaveValue('')
    fireEvent.change(feld, { target: { value: 'Ziel des Vorhabens' } })
    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    await waitFor(() =>
      expect(apis.cardsApi.openEpic).toHaveBeenCalledWith(
        100,
        'Aufgabe',
        null,
        'Ziel des Vorhabens',
      ),
    )
  })

  it('schickt eine Beschreibung aus Leerraum als null', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)

    fireEvent.change(screen.getByLabelText('Beschreibung (optional)'), {
      target: { value: '   ' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    await waitFor(() =>
      expect(apis.cardsApi.openEpic).toHaveBeenCalledWith(100, 'Aufgabe', null, null),
    )
  })

  it('leert die Beschreibung beim erneuten Öffnen', async () => {
    const apis = makeApis()
    await oeffneVorgangsDialog(apis)
    fireEvent.change(screen.getByLabelText('Beschreibung (optional)'), {
      target: { value: 'Entwurf' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Vorgang eröffnen' })).toBeNull(),
    )

    fireEvent.click(vorgangKnopf())

    expect(screen.getByLabelText('Beschreibung (optional)')).toHaveValue('')
  })

  /**
   * Ohne `projectId` gibt es keine Aufloesung von Kartennummern — dann bleibt es bei der Meldung,
   * statt ins Leere zu springen. Dieselbe Semantik wie bei den `#N`-Verweisen.
   */
  it('meldet den Erfolg auch ohne Projekt-ID, führt dann aber nicht weiter', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })
    await screen.findByText('Aufgabe')
    fireEvent.click(vorgangKnopf())
    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    expect(await screen.findByText('Vorgang eröffnet: Neues Vorhaben')).toBeInTheDocument()
    expect(apis.cardsApi.byNumber).not.toHaveBeenCalled()
  })

  it('meldet beim Eröffnen auch einen Fehler ohne API-Kontext', async () => {
    const apis = makeApis()
    apis.cardsApi.openEpic.mockRejectedValue(new Error('Netzwerk weg'))
    await oeffneVorgangsDialog(apis)

    fireEvent.click(screen.getByRole('button', { name: 'Eröffnen' }))

    expect(await screen.findByText('Vorgang eröffnen fehlgeschlagen.')).toBeInTheDocument()
  })

  /**
   * Der Knopf muss per Tastatur ausloesbar sein. Ein Test, der nur klickt, belegt das nicht:
   * jsx-a11y prueft nur DOM-Elemente in Kleinschreibung, keine MUI-Komponenten.
   */
  it('löst den Knopf auch per Tastatur aus', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })
    await screen.findByText('Aufgabe')

    vorgangKnopf().focus()
    expect(vorgangKnopf()).toHaveFocus()
    await userEvent.keyboard('{Enter}')

    expect(screen.getByRole('dialog', { name: 'Vorgang eröffnen' })).toBeInTheDocument()
  })

  it('zeigt im Edit-Modus eines Epics nur das Kürzel-Feld', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...epicCard })
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()

    expect(screen.getByLabelText('Kürzel')).toHaveValue('AUT')
    expect(screen.queryByLabelText('Vorhaben')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Fällig am')).not.toBeInTheDocument()
  })

  it('bietet im Edit-Modus einer Nicht-Epic-Karte die Epic-Zuordnung an', async () => {
    const apis = makeApis()
    const epics = [{ id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }]
    render(<CardDetailModal card={card} canEdit epics={epics} onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Vorhaben'), { target: { value: '9' } })

    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', expect.any(String), [3, 4], undefined, 9, null),
    )
  })

  it('setzt die Epic-Zuordnung über die leere Auswahl wieder auf null', async () => {
    const apis = makeApis()
    const epics = [{ id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }]
    render(<CardDetailModal card={{ ...card, parentId: 9 }} canEdit epics={epics} onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    // Auswahl auf „—" (leerer Wert) → onParentIdChange(null), deckt den `=== '' ? null`-Zweig ab.
    fireEvent.change(screen.getByLabelText('Vorhaben'), { target: { value: '' } })

    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', expect.any(String), [3, 4], undefined, null, null),
    )
  })

  it('lässt eine gesetzte Epic-Zuordnung ohne ladbare Epic-Liste unangetastet', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, parentId: 9 })
    render(
      <CardDetailModal
        card={{ ...card, parentId: 9 }}
        canEdit
        canEditEpic={false}
        epics={[]}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    await klickeBearbeiten()

    // Lesend statt Auswahl: Ein leerer Optionsvorrat böte nur „(kein Epic)" an — ein Klick darauf
    // löschte die Zuordnung, ohne sie je gezeigt zu haben (#586).
    const field = screen.getByLabelText('Vorhaben')
    expect(field).toHaveValue('#9')
    expect(field).toHaveAttribute('readonly')

    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', expect.any(String), [3, 4], undefined, 9, null),
    )
  })

  // Issue #1981: Das lesende Feld bei Zuordnung zu einem ausgeblendeten Vorhaben (Plan #717) entfällt.
  it('zeigt die Zuordnung zu einem ausgeblendeten Vorhaben bearbeitbar und meldet ohne Änderung nur das Speichern', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, parentId: 9 })
    const epics = [{ id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }]
    render(
      <CardDetailModal
        card={{ ...card, parentId: 9 }}
        canEdit
        epics={epics}
        hiddenEpics={new Set([9])}
        onClose={vi.fn()}
        {...apis}
      />,
      { wrapper: SnackbarProvider },
    )

    await klickeBearbeiten()

    const field = screen.getByLabelText('Vorhaben')
    expect(field).not.toHaveAttribute('readonly')
    expect(field).toHaveValue('9')
    expect(within(field).getByRole('option', { name: 'AUT – Auth (ausgeblendet)' })).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', expect.any(String), [3, 4], undefined, 9, null),
    )
    expect(await screen.findByText('Karte gespeichert.')).toBeInTheDocument()
  })

  it('bietet ein ausgeblendetes Vorhaben nach den eingeblendeten an und meldet nach dem Zuordnen die Verdeckung', async () => {
    const apis = makeApis()
    const auth = { id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }
    const nice = { ...auth, id: 11, number: 3, title: 'Nice to Have', shortcode: 'NTH' }
    render(
      <CardDetailModal card={card} canEdit epics={[nice, auth]} hiddenEpics={new Set([11])} onClose={vi.fn()} {...apis} />,
      { wrapper: SnackbarProvider },
    )

    await klickeBearbeiten()

    const field = screen.getByLabelText('Vorhaben')
    expect(within(field).getAllByRole('option').map((o) => o.textContent)).toEqual([
      '(kein Vorhaben)',
      'AUT – Auth',
      'NTH – Nice to Have (ausgeblendet)',
    ])
    fireEvent.change(field, { target: { value: '11' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', expect.any(String), [3, 4], undefined, 11, null),
    )
    expect(
      await screen.findByText(
        '1 Karte dem ausgeblendeten Vorhaben „Nice to Have“ zugeordnet. Sie ist auf diesem Board jetzt verdeckt — „Ausgeblendete zeigen“ blendet sie wieder ein.',
      ),
    ).toBeInTheDocument()
  })

  it('zeigt die nackte Nummer, wenn auch die Vorhaben-Liste das Vorhaben nicht kennt', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, parentId: 9 })
    // `epics=[]` ohne `canEditEpic` (Plan #717, A6). Ohne Eintrag in
    // `epics` gibt es keinen Titel zu zeigen — die Nummer belegt trotzdem, dass eine Zuordnung
    // besteht.
    render(<CardDetailModal card={{ ...card, parentId: 9 }} canEdit epics={[]} onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()

    const field = screen.getByLabelText('Vorhaben')
    expect(field).toHaveAttribute('readonly')
    expect(field).toHaveValue('#9')
  })

  it('zeigt die Label-Sektion ohne ladbare Label-Liste nur lesend', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={{ ...card, labels: [6], derivedFrom: null }}
        canEdit
        canEditLabels={false}
        boardLabels={[]}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    // Nummern-Fallback statt Name: Das Label ist gesetzt und bleibt sichtbar, auch ohne Vorrat.
    expect(await screen.findByText('#6')).toBeInTheDocument()
    expect(screen.queryByLabelText('Labels')).not.toBeInTheDocument()
    expect(apis.cardsApi.addLabel).not.toHaveBeenCalled()
    expect(apis.cardsApi.removeLabel).not.toHaveBeenCalled()
  })

  it('deaktiviert den Speichern-Button bei leerem Titel im Edit-Modus', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: '   ' } })

    // Der Button ist die Gatung (kein redundanter Guard in save()): leerer Titel → disabled.
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeDisabled()
  })

  it('zeigt „Keine Beschreibung.“ bei leerem Beschreibungstext', async () => {
    const apis = makeApis()
    liefert(apis, { ...card, description: null })
    render(<CardDetailModal card={{ ...card, description: null }} canEdit={false} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Keine Beschreibung.')).toBeInTheDocument()
  })

  it('lädt die volle Beschreibung beim Öffnen nach (#769)', async () => {
    const apis = makeApis()
    // Die Listen-Antwort trägt den Volltext nicht mehr (#771) — die Prop kommt hier ohne ihn.
    apis.cardsApi.get.mockResolvedValue({ ...card, description: 'Voller Text aus dem Einzelabruf' })
    render(<CardDetailModal card={{ ...card, description: null }} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Voller Text aus dem Einzelabruf')).toBeInTheDocument()
    expect(apis.cardsApi.get).toHaveBeenCalledWith(100)
    expect(screen.queryByText('Keine Beschreibung.')).toBeNull()
  })

  it('sperrt Bearbeiten und zeigt einen Lade-Hinweis, solange die Beschreibung fehlt (#769)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockReturnValue(new Promise(() => {}))
    render(<CardDetailModal card={{ ...card, description: null }} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('button', { name: 'Bearbeiten' })).toBeDisabled()
    expect(screen.getByRole('status')).toHaveTextContent('Beschreibung wird geladen…')
    // Kein vorschnelles „Keine Beschreibung." — der Text ist noch unbekannt, nicht leer.
    expect(screen.queryByText('Keine Beschreibung.')).toBeNull()
  })

  it('meldet einen fehlgeschlagenen Nachladeversuch und lässt Bearbeiten gesperrt (#769)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockRejectedValue(new Error('fail'))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Beschreibung konnte nicht geladen werden.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Bearbeiten' })).toBeDisabled()
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
  })

  it('verwirft einen fehlgeschlagenen Nachladeversuch, der erst nach dem Schließen eintrifft (#769)', async () => {
    const apis = makeApis()
    let ablehnen: (grund: unknown) => void = () => {}
    apis.cardsApi.get.mockReturnValue(
      new Promise((_, r) => {
        ablehnen = r
      }),
    )
    const { unmount } = render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    unmount()

    ablehnen(new Error('fail'))
    await Promise.resolve()

    expect(screen.queryByText('Beschreibung konnte nicht geladen werden.')).toBeNull()
  })

  it('startet ein zweites Bearbeiten mit dem gespeicherten Text, nicht mit dem geladenen (#769)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, description: 'Zuerst geladen' })
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Markdown-Beschreibung'), { target: { value: 'Gespeicherter Text' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalled())

    await klickeBearbeiten()
    expect(screen.getByLabelText('Markdown-Beschreibung')).toHaveValue('Gespeicherter Text')
  })

  it('zeigt einen nicht-vorschaubaren Anhang als Download-Link', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 6, cardId: 100, filename: 'notiz.txt', contentType: 'text/plain', size: 512, createdAt: '' },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const link = await screen.findByRole('link', { name: 'notiz.txt' })
    expect(link).toHaveAttribute('href', '/api/attachments/6')
  })

  it('lädt für Bild-Anhänge automatisch eine Vorschau und öffnet sie per Klick', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 7, cardId: 100, filename: 'bild.png', contentType: 'image/png', size: 1024, createdAt: '' },
    ])
    apis.attachmentsApi.fetchBlob = vi.fn().mockResolvedValue(new Blob(['x'], { type: 'image/png' }))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const thumb = await screen.findByAltText('bild.png')
    expect(thumb).toHaveAttribute('src', 'blob:preview')

    fireEvent.click(thumb)
    expect(await screen.findByLabelText('Vorschau bild.png')).toBeInTheDocument()
  })

  it('lädt eine Datei hoch und zeigt sie in der Liste', async () => {
    const apis = makeApis()
    const created = { id: 8, cardId: 100, filename: 'neu.pdf', contentType: 'application/pdf', size: 100, createdAt: '' }
    apis.attachmentsApi.upload = vi.fn().mockResolvedValue(created)
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const file = new File(['x'], 'neu.pdf', { type: 'application/pdf' })
    fireEvent.change(screen.getByLabelText('Datei anhängen'), { target: { files: [file] } })

    expect(await screen.findByRole('button', { name: 'neu.pdf' })).toBeInTheDocument()
    expect(apis.attachmentsApi.upload).toHaveBeenCalledWith(100, file)
  })

  it('lädt eine Bilddatei hoch und deren Vorschau gleich mit', async () => {
    const apis = makeApis()
    const created = { id: 9, cardId: 100, filename: 'foto.png', contentType: 'image/png', size: 100, createdAt: '' }
    apis.attachmentsApi.upload = vi.fn().mockResolvedValue(created)
    apis.attachmentsApi.fetchBlob = vi.fn().mockResolvedValue(new Blob(['x'], { type: 'image/png' }))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const file = new File(['x'], 'foto.png', { type: 'image/png' })
    fireEvent.change(screen.getByLabelText('Datei anhängen'), { target: { files: [file] } })

    expect(await screen.findByAltText('foto.png')).toBeInTheDocument()
  })

  it('zeigt einen Fehler, wenn der Upload fehlschlägt', async () => {
    const apis = makeApis()
    apis.attachmentsApi.upload = vi.fn().mockRejectedValue(new Error('boom'))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const file = new File(['x'], 'neu.pdf', { type: 'application/pdf' })
    fireEvent.change(screen.getByLabelText('Datei anhängen'), { target: { files: [file] } })

    expect(await screen.findByText(/Upload fehlgeschlagen/)).toBeInTheDocument()
  })

  /**
   * Review-Fund (Code-Review Schritt 7, #807-#812-Batch): Upload und Vorschau-Abruf sind zwei
   * getrennte Netzwerkaufrufe. Scheitert nur die Vorschau, ist der Anhang trotzdem angekommen —
   * das darf nicht als „Upload fehlgeschlagen" erscheinen, sonst laedt ein erneuter Versuch einen
   * zweiten, ueberfluessigen Anhang hoch.
   */
  it('meldet einen gescheiterten Vorschau-Abruf getrennt vom Uploaderfolg', async () => {
    const apis = makeApis()
    const created = { id: 9, cardId: 100, filename: 'foto.png', contentType: 'image/png', size: 100, createdAt: '' }
    apis.attachmentsApi.upload = vi.fn().mockResolvedValue(created)
    apis.attachmentsApi.fetchBlob = vi.fn().mockRejectedValue(new Error('boom'))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    const file = new File(['x'], 'foto.png', { type: 'image/png' })
    fireEvent.change(screen.getByLabelText('Datei anhängen'), { target: { files: [file] } })

    // Der Anhang steht in der Liste — der Upload selbst war erfolgreich.
    expect(await screen.findByRole('button', { name: 'foto.png' })).toBeInTheDocument()
    expect(
      await screen.findByText('Anhang hochgeladen, Vorschau konnte nicht geladen werden.'),
    ).toBeInTheDocument()
    expect(screen.queryByText(/^Upload fehlgeschlagen/)).not.toBeInTheDocument()
  })

  it('löscht einen Anhang', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 6, cardId: 100, filename: 'notiz.txt', contentType: 'text/plain', size: 512, createdAt: '' },
    ])
    apis.attachmentsApi.remove = vi.fn().mockResolvedValue(undefined)
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Anhang notiz.txt löschen'))

    await waitFor(() => expect(apis.attachmentsApi.remove).toHaveBeenCalledWith(6))
    expect(screen.queryByText('notiz.txt')).not.toBeInTheDocument()
  })

  it('zeigt einen Fehler, wenn die Anhangs-Vorschau nicht geladen werden kann', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 5, cardId: 100, filename: 'doc.pdf', contentType: 'application/pdf', size: 2048, createdAt: '' },
    ])
    apis.attachmentsApi.fetchBlob = vi.fn().mockRejectedValue(new Error('boom'))
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByRole('button', { name: 'doc.pdf' }))
    expect(await screen.findByText('Vorschau konnte nicht geladen werden.')).toBeInTheDocument()
  })

  it('schließt die Anhangs-Vorschau wieder', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 5, cardId: 100, filename: 'doc.pdf', contentType: 'application/pdf', size: 2048, createdAt: '' },
    ])
    apis.attachmentsApi.fetchBlob = vi.fn().mockResolvedValue(new Blob(['x'], { type: 'application/pdf' }))
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByRole('button', { name: 'doc.pdf' }))
    expect(await screen.findByLabelText('Vorschau doc.pdf')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: /schließen/i }))
    await waitFor(() => expect(screen.queryByLabelText('Vorschau doc.pdf')).not.toBeInTheDocument())
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview')
  })

  it('zeigt frisch gespeicherte Abhängigkeiten sofort im Lesemodus (#537)', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Abhängig von'), { target: { value: '12' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    // Ohne Schließen/Neuöffnen: der Lesemodus zeigt den gespeicherten Stand, nicht die alte Prop.
    expect(await screen.findByLabelText('Abhängigkeiten')).toHaveTextContent('Abhängig von: #12')

    // Und erneutes Bearbeiten startet mit dem gespeicherten Stand im Eingabefeld.
    await klickeBearbeiten()
    expect(screen.getByLabelText('Abhängig von')).toHaveValue('12')
  })

  it('sendet beim Task-Toggle die zuletzt gespeicherten Abhängigkeiten mit (#537)', async () => {
    // Ein Checkbox-Klick nach dem Abhängigkeits-Save darf den frischen Stand nicht mit der
    // veralteten Prop überschreiben.
    const apis = makeApis()
    liefert(apis, taskCard)
    render(<CardDetailModal card={taskCard} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Abhängig von'), { target: { value: '12' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(1))

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(2))
    expect(apis.cardsApi.update).toHaveBeenLastCalledWith(
      100,
      taskCard.title,
      expect.any(String),
      [12],
      undefined,
      null,
      null,
    )
  })

  it('zeigt einen Fehler bei ungültiger Abhängigkeits-Eingabe und löscht ihn beim erneuten Tippen', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Abhängig von'), { target: { value: '12, x' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    expect(
      await screen.findByText('Nur positive Nummern, kommagetrennt (z. B. 12, 34).'),
    ).toBeInTheDocument()
    expect(apis.cardsApi.update).not.toHaveBeenCalled()

    fireEvent.change(screen.getByLabelText('Abhängig von'), { target: { value: '12' } })
    expect(
      screen.queryByText('Nur positive Nummern, kommagetrennt (z. B. 12, 34).'),
    ).not.toBeInTheDocument()
  })

  it('rollt die Checkbox zurück, wenn das Persistieren fehlschlägt', async () => {
    const apis = makeApis()
    apis.cardsApi.update = vi.fn().mockRejectedValue(new Error('boom'))
    liefert(apis, taskCard)
    render(<CardDetailModal card={taskCard} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalled())
    await waitFor(() => expect(screen.getByLabelText('Aufgabe 2')).not.toBeChecked())
  })

  it('löscht einen Kommentar', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit canModerateComments onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Kommentar löschen' }))

    await waitFor(() => expect(apis.commentsApi.remove).toHaveBeenCalledWith(1))
    expect(screen.queryByText('Hallo')).not.toBeInTheDocument()
  })

  it('zeigt „System“, wenn der Akteur einer Aktivität nicht (mehr) Mitglied ist', async () => {
    const apis = makeApis()
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 99, type: 'MOVED', detail: 'Verschoben nach Done', createdAt: '2026-01-01T10:00:00Z' },
    ])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/System/)).toBeInTheDocument()
  })

  it('ruft onChanged nach dem Setzen von Labels auf', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    const boardLabels = [{ id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false }]
    render(
      <CardDetailModal card={card} canEdit boardLabels={boardLabels} onChanged={onChanged} onClose={vi.fn()} {...apis} />,
    )

    fireEvent.mouseDown(await screen.findByLabelText('Labels'))
    fireEvent.click(await screen.findByText('Bug'))

    await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalled())
    expect(onChanged).toHaveBeenCalled()
  })

  it('übernimmt vorhandene Beschreibung und Fälligkeitsdatum beim Öffnen des Edit-Modus', async () => {
    const apis = makeApis()
    const filled: Card = { ...card, description: 'Vorhandener Text', dueDate: '2026-08-01T00:00:00Z' }
    liefert(apis, filled)
    render(<CardDetailModal card={filled} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()

    expect(screen.getByLabelText('Markdown-Beschreibung')).toHaveValue('Vorhandener Text')
    expect(screen.getByLabelText('Fällig am')).toHaveValue('01.08.2026')
  })

  it('bietet im Edit-Modus die bereits gesetzte Epic-Zuordnung an', async () => {
    const apis = makeApis()
    const epics = [{ id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }]
    const linked: Card = { ...card, parentId: 9 }
    apis.cardsApi.get.mockResolvedValue({ ...linked })
    render(<CardDetailModal card={linked} canEdit epics={epics} onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()

    expect(screen.getByLabelText('Vorhaben')).toHaveValue('9')
  })

  it('speichert eine Epic-Karte mit geändertem Titel und Kürzel', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: 'Neuer Titel' } })
    fireEvent.change(screen.getByLabelText('Kürzel'), { target: { value: 'NEU' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        200, 'Neuer Titel', expect.any(String), [3, 4], 'NEU', undefined, undefined,
      ),
    )
  })

  it('persistiert einen Checkbox-Klick auf einer Epic-Karte mit Epic-typischen Update-Feldern', async () => {
    const apis = makeApis()
    const epicTaskCard: Card = { ...epicCard, description: '[ ] eins\n[ ] zwei' }
    liefert(apis, epicTaskCard)
    render(<CardDetailModal card={epicTaskCard} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        200, 'Aufgabe', '[ ] eins\n[x] zwei', [3, 4], 'AUT', undefined, undefined,
      ),
    )
  })

  it('legt keinen leeren Kommentar an', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(screen.getByRole('button', { name: 'Senden' }))

    expect(apis.commentsApi.create).not.toHaveBeenCalled()
  })

  it('speichert keinen leeren Kommentar beim inline-Bearbeiten und bricht per Abbrechen ab', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Kommentar bearbeiten' }))
    fireEvent.change(screen.getByLabelText('Kommentar bearbeiten'), { target: { value: '   ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    expect(apis.commentsApi.update).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))
    expect(screen.queryByRole('textbox', { name: 'Kommentar bearbeiten' })).not.toBeInTheDocument()
    expect(screen.getByText('Hallo')).toBeInTheDocument()
  })

  it('schließt das Modal per Escape im Lesemodus', async () => {
    const onClose = vi.fn()
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={onClose} {...apis} />)

    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape', code: 'Escape' })
    expect(onClose).toHaveBeenCalled()
  })

  it('bricht das Bearbeiten der Karte über Abbrechen ab', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: 'Verworfen' } })
    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))

    expect(screen.getByRole('heading', { name: 'Titel' })).toBeInTheDocument()
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
  })

  it('vergleicht bereits zugewiesene Zuständige beim Öffnen der Auswahl', async () => {
    const apis = makeApis()
    const members = [
      { userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const },
      { userId: 6, email: 'e@x.de', displayName: 'Eva', role: 'MEMBER' as const },
    ]
    render(
      <CardDetailModal
        card={{ ...card, assignees: [5] }}
        canEdit
        members={members}
        onClose={vi.fn()}
        {...apis}
      />,
    )

    fireEvent.mouseDown(await screen.findByLabelText('Zuständige'))
    expect(await screen.findByText('Eva')).toBeInTheDocument()
  })

  it('vergleicht bereits gesetzte Labels beim Öffnen der Auswahl', async () => {
    const apis = makeApis()
    const boardLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 6, boardId: 1, name: 'Ux', color: '#0f0', countOnEpicTile: false },
    ]
    render(
      <CardDetailModal card={{ ...card, labels: [5], derivedFrom: null }} canEdit boardLabels={boardLabels} onClose={vi.fn()} {...apis} />,
    )

    fireEvent.mouseDown(await screen.findByLabelText('Labels'))
    expect(await screen.findByText('Ux')).toBeInTheDocument()
  })

  it('zeigt eine Nummer statt eines Namens für einen unbekannten Zuständigen', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal card={{ ...card, assignees: [42] }} canEdit={false} onClose={vi.fn()} {...apis} />,
    )

    expect(await screen.findByText('#42')).toBeInTheDocument()
  })

  it('übernimmt eine leere Beschreibung beim Öffnen des Edit-Modus', async () => {
    const apis = makeApis()
    liefert(apis, { ...card, description: null })
    render(<CardDetailModal card={{ ...card, description: null }} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    expect(screen.getByLabelText('Markdown-Beschreibung')).toHaveValue('')
  })

  it('speichert eine Epic-Karte mit geleertem Kürzel als null', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={epicCard} canEdit onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Kürzel'), { target: { value: '   ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        200, 'Aufgabe', expect.any(String), [3, 4], null, undefined, undefined,
      ),
    )
  })

  it('persistiert einen Checkbox-Klick auf einer Epic-Karte ohne Kürzel als null', async () => {
    const apis = makeApis()
    const epicTaskCardNoShortcode: Card = { ...epicCard, shortcode: null, description: '[ ] eins\n[ ] zwei' }
    liefert(apis, epicTaskCardNoShortcode)
    render(<CardDetailModal card={epicTaskCardNoShortcode} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        200, 'Aufgabe', '[ ] eins\n[x] zwei', [3, 4], null, undefined, undefined,
      ),
    )
  })

  it('bearbeitet einen Kommentar inline, ohne die übrigen Kommentare zu verändern', async () => {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Hallo', createdAt: '', updatedAt: '' },
      { id: 2, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Zweiter', createdAt: '', updatedAt: '' },
    ])
    apis.commentsApi.update = vi.fn().mockResolvedValue(
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Geändert', createdAt: '', updatedAt: '' },
    )
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Zweiter')).toBeInTheDocument()

    fireEvent.click(screen.getAllByRole('button', { name: 'Kommentar bearbeiten' })[0])
    fireEvent.change(screen.getByRole('textbox', { name: 'Kommentar bearbeiten' }), { target: { value: 'Geändert' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() => expect(apis.commentsApi.update).toHaveBeenCalled())
    expect(await screen.findByText('Geändert')).toBeInTheDocument()
    expect(screen.getByText('Zweiter')).toBeInTheDocument()
  })

  it('schließt den Edit-Modus per Escape, ohne das ganze Modal zu schließen', async () => {
    const onClose = vi.fn()
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={onClose} {...apis} />)

    await klickeBearbeiten()
    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape', code: 'Escape' })

    expect(await screen.findByRole('heading', { name: 'Titel' })).toBeInTheDocument()
    expect(onClose).not.toHaveBeenCalled()
  })

  // Abhängigkeits-Verweise (#488): #N führt projektweit zur verknüpften Karte.
  it('stellt Abhängigkeits-Verweise ohne projectId als reinen Text dar', () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    expect(screen.getByLabelText('Abhängigkeiten')).toHaveTextContent('Abhängig von: #3, #4')
    expect(screen.queryByRole('button', { name: 'Karte #3 öffnen' })).not.toBeInTheDocument()
  })

  it('öffnet beim Klick auf #3 die verknüpfte Karte samt Status ihres eigenen Boards', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} columnName="In Progress" onClose={vi.fn()} {...apis} />)

    fireEvent.click(screen.getByRole('button', { name: 'Karte #3 öffnen' }))

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    expect(apis.cardsApi.byNumber).toHaveBeenCalledWith(9, 3)
    // Spaltenname stammt aus dem nachgeladenen fremden Board, nicht aus dem Kontext der Ausgangskarte.
    expect(apis.boardsApi.get).toHaveBeenCalledWith(2)
    expect(await screen.findByText('Done')).toBeInTheDocument()
    // Der Board-Kontext der verknüpften Karte fehlt — sie wird deshalb nur gelesen.
    expect(screen.queryByRole('button', { name: 'Bearbeiten' })).not.toBeInTheDocument()
  })

  it('meldet einen nicht auflösbaren Verweis und bleibt bei der Ausgangskarte', async () => {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi.fn().mockRejectedValue(new Error('404'))
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })

    fireEvent.click(screen.getByRole('button', { name: 'Karte #4 öffnen' }))

    expect(await screen.findByText('Karte #4 nicht gefunden — gelöscht oder kein Zugriff.')).toBeInTheDocument()
    expect(screen.getByText('Aufgabe')).toBeInTheDocument()
  })

  it('öffnet einen Verweis per Tastatur', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const link = screen.getByRole('button', { name: 'Karte #3 öffnen' })
    link.focus()
    expect(link).toHaveFocus()
    await userEvent.keyboard('{Enter}')

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
  })

  it('zeigt die verknüpfte Karte auch, wenn ihr Board nicht geladen werden kann', async () => {
    const apis = makeApis()
    apis.boardsApi.get = vi.fn().mockRejectedValue(new Error('403'))
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    fireEvent.click(screen.getByRole('button', { name: 'Karte #3 öffnen' }))

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    expect(screen.queryByText('Done')).not.toBeInTheDocument()
  })

  const onBoard: CardLocation = {
    projectId: 9,
    projectName: 'IT-Bildungshaus',
    board: { id: 1, name: 'Entwicklung', columnName: 'In Progress' },
  }

  it('zeigt den Ortspfad aus Projekt, Board und Spalte', () => {
    const apis = makeApis()
    render(
      <MemoryRouter>
        <CardDetailModal card={card} canEdit location={onBoard} onClose={vi.fn()} {...apis} />
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'IT-Bildungshaus' })).toHaveAttribute('href', '/projects/9')
    expect(screen.getByRole('link', { name: 'Entwicklung' })).toHaveAttribute('href', '/boards/1')
    // Der Spaltenname steht im Pfad und (bei gesetztem columnName) zusätzlich im Status-Chip.
    expect(screen.getAllByText('In Progress').length).toBeGreaterThan(0)
  })

  it('nennt im Pfad stets Board und Spalte — kein Segment „Ideen“ mehr (Issue #1202)', () => {
    const apis = makeApis()
    render(
      <MemoryRouter>
        <CardDetailModal
          card={card}
          canEdit
          location={{
            projectId: 9,
            projectName: 'IT-Bildungshaus',
            board: { id: 2, name: 'Entwicklung', columnName: 'In Progress' },
          }}
          onClose={vi.fn()}
          {...apis}
        />
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'Entwicklung' })).toHaveAttribute('href', '/boards/2')
    expect(screen.queryByRole('link', { name: 'Ideen' })).not.toBeInTheDocument()
  })

  it('zeigt ohne Ortsangabe keinen Pfad', () => {
    const apis = makeApis()
    render(
      <MemoryRouter>
        <CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />
      </MemoryRouter>,
    )

    expect(screen.queryByRole('link', { name: 'IT-Bildungshaus' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
  })

  it('überträgt den Ortspfad nicht auf eine über #N geöffnete Karte eines anderen Boards', async () => {
    const apis = makeApis()
    render(
      <MemoryRouter>
        <CardDetailModal card={card} canEdit projectId={9} location={onBoard} onClose={vi.fn()} {...apis} />
      </MemoryRouter>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Karte #3 öffnen' }))

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Entwicklung' })).not.toBeInTheDocument()
  })

  it('sperrt Senden und meldet die Ueberschreitung bei einem zu langen neuen Kommentar', () => {
    // Der Text bleibt vollstaendig stehen; abgeschickt wird nichts (Issue #572).
    const apis = makeApis()
    const tooLong = 'a'.repeat(MAX_TEXT_LENGTH + 10_000)
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.change(screen.getByLabelText('Kommentar schreiben'), { target: { value: tooLong } })

    expect(screen.getByLabelText('Kommentar schreiben')).toHaveValue(tooLong)
    expect(screen.getByText('60.000 / 50.000 Zeichen')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Senden' })).toBeDisabled()
    fireEvent.click(screen.getByRole('button', { name: 'Senden' }))
    expect(apis.commentsApi.create).not.toHaveBeenCalled()
  })

  it('sperrt Speichern beim Bearbeiten eines Kommentars ueber der Grenze', async () => {
    const apis = makeApis()
    const tooLong = 'a'.repeat(MAX_TEXT_LENGTH + 10_000)
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Kommentar bearbeiten' }))
    fireEvent.change(screen.getByLabelText('Kommentar bearbeiten'), { target: { value: tooLong } })

    expect(screen.getByLabelText('Kommentar bearbeiten')).toHaveValue(tooLong)
    expect(screen.getByText('60.000 / 50.000 Zeichen')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeDisabled()
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    expect(apis.commentsApi.update).not.toHaveBeenCalled()
  })

  /**
   * Fehlerbehandlung aller schreibenden Wege des Dialogs (Issue #809): Was der Server als `detail`
   * mitgibt, steht wörtlich in der Meldung — der bisherige Ersatztext bleibt nur der Fallback für
   * Fehler ohne API-Kontext (dafür stehen die bestehenden Tests weiter oben).
   */
  describe('Meldung des Servers (#809)', () => {
    const members = [
      { userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const },
      { userId: 6, email: 'e@x.de', displayName: 'Eva', role: 'MEMBER' as const },
    ]
    const boardLabels = [
      { id: 5, boardId: 1, name: 'Bug', color: '#f00', countOnEpicTile: false },
      { id: 6, boardId: 1, name: 'Ux', color: '#0f0', countOnEpicTile: false },
    ]

    it('meldet den Servertext beim Speichern der Zuständigen', async () => {
      const apis = makeApis()
      apis.cardsApi.setAssignees = vi.fn().mockRejectedValue(serverfehler('Eva ist kein Mitglied mehr.'))
      render(
        <CardDetailModal card={card} canEdit members={members} onClose={vi.fn()} {...apis} />,
        { wrapper: SnackbarProvider },
      )

      fireEvent.mouseDown(await screen.findByLabelText('Zuständige'))
      fireEvent.click(await screen.findByText('Eva'))

      expect(await screen.findByText('Eva ist kein Mitglied mehr.')).toBeInTheDocument()
    })

    it('stellt die Zuständigen nach einem Fehlschlag auf den Ausgangsstand zurück', async () => {
      // Der State wird vor dem Await gesetzt; ohne Rollback bliebe eine nie gespeicherte Zuweisung
      // stehen und der Dialog behauptete einen Stand, den der Server nicht hat.
      const apis = makeApis()
      apis.cardsApi.setAssignees = vi.fn().mockRejectedValue(serverfehler('Zuweisung abgelehnt.'))
      const onChanged = vi.fn()
      render(
        <CardDetailModal
          card={{ ...card, assignees: [5] }}
          canEdit
          members={members}
          onChanged={onChanged}
          onClose={vi.fn()}
          {...apis}
        />,
        { wrapper: SnackbarProvider },
      )

      fireEvent.mouseDown(await screen.findByLabelText('Zuständige'))
      fireEvent.click(await screen.findByText('Eva'))

      expect(await screen.findByText('Zuweisung abgelehnt.')).toBeInTheDocument()
      await waitFor(() => expect(screen.queryByText('Eva')).toBeNull())
      expect(screen.getByText('Max')).toBeInTheDocument()
      expect(onChanged).not.toHaveBeenCalled()
    })

    /**
     * Review-Fund (Code-Review Schritt 7, #807-#812-Batch): `saveAssignees` erlaubt parallele
     * Requests. Loest ein aelterer Request seinen Rollback nach einem bereits erfolgreichen
     * neueren aus, darf der veraltete Stand den aktuellen nicht ueberschreiben.
     */
    it('verwirft einen veralteten Rollback, wenn zwischenzeitlich ein neuerer Request erfolgreich war', async () => {
      const apis = makeApis()
      const raceMembers = [
        { userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const },
        { userId: 6, email: 'e@x.de', displayName: 'Eva', role: 'MEMBER' as const },
        { userId: 7, email: 't@x.de', displayName: 'Tom', role: 'MEMBER' as const },
      ]
      let rejectFirst: (error: unknown) => void = () => {}
      const firstRequest = new Promise((_resolve, reject) => {
        rejectFirst = reject
      })
      apis.cardsApi.setAssignees = vi
        .fn()
        .mockImplementationOnce(() => firstRequest)
        .mockResolvedValueOnce({ ...card })
      const onChanged = vi.fn()
      render(
        <CardDetailModal
          card={{ ...card, assignees: [5] }}
          canEdit
          members={raceMembers}
          onChanged={onChanged}
          onClose={vi.fn()}
          {...apis}
        />,
        { wrapper: SnackbarProvider },
      )

      // Erster Request (wird spaeter abgelehnt): Eva dazu.
      fireEvent.mouseDown(await screen.findByLabelText('Zuständige'))
      fireEvent.click(await screen.findByText('Eva'))
      await waitFor(() => expect(apis.cardsApi.setAssignees).toHaveBeenNthCalledWith(1, 100, [5, 6]))

      // Zweiter Request, bevor der erste beantwortet ist — und der als Erstes durchkommt: Tom dazu.
      fireEvent.mouseDown(await screen.findByLabelText('Zuständige'))
      fireEvent.click(await screen.findByText('Tom'))
      await waitFor(() => expect(apis.cardsApi.setAssignees).toHaveBeenNthCalledWith(2, 100, [5, 6, 7]))
      await waitFor(() => expect(onChanged).toHaveBeenCalled())

      // Erst jetzt scheitert der laengst ueberholte erste Request.
      rejectFirst(serverfehler('Zuweisung abgelehnt.'))
      await screen.findByText('Zuweisung abgelehnt.')

      // Der neuere, bereits bestaetigte Stand bleibt stehen statt auf [Max] zurueckzufallen.
      expect(screen.getByText('Eva')).toBeInTheDocument()
      expect(screen.getByText('Tom')).toBeInTheDocument()
    })

    it('meldet den Servertext beim Speichern der Labels', async () => {
      const apis = makeApis()
      apis.cardsApi.addLabel = vi.fn().mockRejectedValue(serverfehler('Label gehört zu einem anderen Board.'))
      render(
        <CardDetailModal card={card} canEdit boardLabels={boardLabels} onClose={vi.fn()} {...apis} />,
        { wrapper: SnackbarProvider },
      )

      fireEvent.mouseDown(await screen.findByLabelText('Labels'))
      fireEvent.click(await screen.findByText('Ux'))

      expect(await screen.findByText('Label gehört zu einem anderen Board.')).toBeInTheDocument()
    })

    it('stellt die Labels nach einem Fehlschlag auf den Ausgangsstand zurück', async () => {
      const apis = makeApis()
      apis.cardsApi.addLabel = vi.fn().mockRejectedValue(serverfehler('Label abgelehnt.'))
      const onChanged = vi.fn()
      render(
        <CardDetailModal
          card={{ ...card, labels: [5] }}
          canEdit
          boardLabels={boardLabels}
          onChanged={onChanged}
          onClose={vi.fn()}
          {...apis}
        />,
        { wrapper: SnackbarProvider },
      )

      fireEvent.mouseDown(await screen.findByLabelText('Labels'))
      fireEvent.click(await screen.findByText('Ux'))

      expect(await screen.findByText('Label abgelehnt.')).toBeInTheDocument()
      await waitFor(() => expect(screen.queryByText('Ux')).toBeNull())
      expect(screen.getByText('Bug')).toBeInTheDocument()
      expect(onChanged).not.toHaveBeenCalled()
    })

    it('meldet den Servertext beim Wiederherstellen und lässt den Dialog offen', async () => {
      const apis = makeApis()
      apis.cardsApi.restore = vi.fn().mockRejectedValue(serverfehler('Das Board ist archiviert.'))
      const onChanged = vi.fn()
      const onClose = vi.fn()
      render(
        <CardDetailModal
          card={{ ...card, archived: true }}
          canEdit
          onChanged={onChanged}
          onClose={onClose}
          {...apis}
        />,
        { wrapper: SnackbarProvider },
      )

      fireEvent.click(await screen.findByRole('button', { name: 'Wiederherstellen' }))

      expect(await screen.findByText('Das Board ist archiviert.')).toBeInTheDocument()
      expect(onClose).not.toHaveBeenCalled()
      expect(onChanged).not.toHaveBeenCalled()
    })

    it('meldet den Servertext beim Anlegen eines Kommentars und behält den Text', async () => {
      const apis = makeApis()
      apis.commentsApi.create = vi.fn().mockRejectedValue(serverfehler('Kommentare sind gesperrt.'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
        wrapper: SnackbarProvider,
      })

      fireEvent.change(screen.getByLabelText('Kommentar schreiben'), { target: { value: 'Neu' } })
      fireEvent.click(screen.getByRole('button', { name: 'Senden' }))

      expect(await screen.findByText('Kommentare sind gesperrt.')).toBeInTheDocument()
      // Der Text bleibt stehen — ein geleertes Feld hätte den Kommentar verloren.
      expect(screen.getByLabelText('Kommentar schreiben')).toHaveValue('Neu')
    })

    it('meldet den Servertext beim Löschen eines Kommentars und lässt ihn stehen', async () => {
      const apis = makeApis()
      apis.commentsApi.remove = vi.fn().mockRejectedValue(serverfehler('Kommentar ist gesperrt.'))
      render(
        <CardDetailModal card={card} canEdit canModerateComments onClose={vi.fn()} {...apis} />,
        { wrapper: SnackbarProvider },
      )
      expect(await screen.findByText('Hallo')).toBeInTheDocument()

      fireEvent.click(screen.getByRole('button', { name: 'Kommentar löschen' }))

      expect(await screen.findByText('Kommentar ist gesperrt.')).toBeInTheDocument()
      expect(screen.getByText('Hallo')).toBeInTheDocument()
    })

    it('meldet den Servertext beim Speichern eines bearbeiteten Kommentars', async () => {
      const apis = makeApis()
      apis.commentsApi.update = vi.fn().mockRejectedValue(serverfehler('Kommentar ist zu alt.'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
        wrapper: SnackbarProvider,
      })
      expect(await screen.findByText('Hallo')).toBeInTheDocument()

      fireEvent.click(screen.getByRole('button', { name: 'Kommentar bearbeiten' }))
      fireEvent.change(screen.getByLabelText('Kommentar bearbeiten'), { target: { value: 'Geändert' } })
      fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

      expect(await screen.findByText('Kommentar ist zu alt.')).toBeInTheDocument()
      // Das Bearbeitungsfeld bleibt mit dem Inhalt stehen.
      expect(screen.getByLabelText('Kommentar bearbeiten')).toHaveValue('Geändert')
    })

    it('meldet den Servertext beim Löschen eines Anhangs und lässt ihn in der Liste', async () => {
      const apis = makeApis()
      apis.attachmentsApi.list = vi.fn().mockResolvedValue([
        { id: 6, cardId: 100, filename: 'notiz.txt', contentType: 'text/plain', size: 512, createdAt: '' },
      ])
      apis.attachmentsApi.remove = vi.fn().mockRejectedValue(serverfehler('Anhang ist gesperrt.'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
        wrapper: SnackbarProvider,
      })

      fireEvent.click(await screen.findByLabelText('Anhang notiz.txt löschen'))

      expect(await screen.findByText('Anhang ist gesperrt.')).toBeInTheDocument()
      expect(screen.getByText('notiz.txt')).toBeInTheDocument()
    })

    it('meldet den Servertext beim Abhaken einer Aufgabe und rollt die Checkbox zurück', async () => {
      const apis = makeApis()
      apis.cardsApi.update = vi.fn().mockRejectedValue(serverfehler('Die Karte ist gesperrt.'))
      liefert(apis, taskCard)
      render(<CardDetailModal card={taskCard} canEdit onClose={vi.fn()} {...apis} />, {
        wrapper: SnackbarProvider,
      })

      fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

      expect(await screen.findByText('Die Karte ist gesperrt.')).toBeInTheDocument()
      await waitFor(() => expect(screen.getByLabelText('Aufgabe 2')).not.toBeChecked())
    })

    it('meldet den Servertext beim Hochladen im Anhänge-Bereich', async () => {
      // Anzeigeort bleibt der Inline-Alert der Anhänge-Sektion, nur der Text kommt vom Server.
      const apis = makeApis()
      apis.attachmentsApi.upload = vi.fn().mockRejectedValue(serverfehler('Datei ist zu groß (max. 5 MB).'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

      const file = new File(['x'], 'neu.pdf', { type: 'application/pdf' })
      fireEvent.change(screen.getByLabelText('Datei anhängen'), { target: { files: [file] } })

      expect(await screen.findByText('Datei ist zu groß (max. 5 MB).')).toBeInTheDocument()
    })

    it('meldet den Servertext beim Öffnen einer Anhangs-Vorschau', async () => {
      const apis = makeApis()
      apis.attachmentsApi.list = vi.fn().mockResolvedValue([
        { id: 5, cardId: 100, filename: 'doc.pdf', contentType: 'application/pdf', size: 2048, createdAt: '' },
      ])
      apis.attachmentsApi.fetchBlob = vi.fn().mockRejectedValue(serverfehler('Der Objektspeicher antwortet nicht.'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

      fireEvent.click(await screen.findByRole('button', { name: 'doc.pdf' }))

      expect(await screen.findByText('Der Objektspeicher antwortet nicht.')).toBeInTheDocument()
    })

    it('meldet den Servertext beim Speichern der Karte', async () => {
      const apis = makeApis()
      apis.cardsApi.update = vi.fn().mockRejectedValue(serverfehler('Abhängigkeit #99 gibt es nicht.'))
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />, {
        wrapper: SnackbarProvider,
      })

      await klickeBearbeiten()
      fireEvent.change(screen.getByLabelText('Markdown-Beschreibung'), { target: { value: 'X' } })
      fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

      expect(await screen.findByText('Abhängigkeit #99 gibt es nicht.')).toBeInTheDocument()
    })
  })
})

/** Kommentar-Darstellung (Issue #575): Markdown statt einzeiliger Textwand. */
/**
 * Verweise öffnen Karten als eigenen Dialog über der vorigen (Issue #1987, Plan #1980, E11–E13):
 * Schließen nimmt genau eine Ebene ab, die untere zeigt danach den neuen Stand.
 */
describe('CardDetailModal — Verweise als Dialog darüber (Issue #1987)', () => {
  /** Eine Karte des Projekts 9 mit fortlaufender ID aus ihrer Nummer. */
  function karteNr(nummer: number, extra: Partial<CardByNumber> = {}): CardByNumber {
    return { ...linkedCard, id: nummer * 10, number: nummer, title: `Karte ${nummer}`, ...extra }
  }

  function zeile(nummer: number, depth: number, extra: Partial<DerivationNode> = {}): DerivationNode {
    return {
      number: nummer, title: `Karte ${nummer}`, type: 'CARD', derivedFrom: null, depth,
      done: false, inReview: false, blocked: false, dependencies: [], externalDependencies: [],
      externalOrigin: false, broken: false, labels: [], ...extra,
    }
  }

  /**
   * APIs, die jede Nummer auf `karten` auflösen; `get` liefert dieselbe Karte nach ihrer ID und
   * für die Ausgangskarte deren eigenen Stand.
   */
  function stapelApis(karten: CardByNumber[], ausgang: Card = card) {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi.fn((_projekt: number, nummer: number) => {
      const treffer = karten.find((k) => k.number === nummer)
      return treffer ? Promise.resolve({ ...treffer }) : Promise.reject(new Error('404'))
    })
    apis.cardsApi.get = vi.fn((id: number): Promise<Card> => {
      const treffer = karten.find((k) => k.id === id)
      return Promise.resolve(treffer ? { ...card, ...treffer } : { ...ausgang })
    })
    return apis
  }

  /** Der oberste Dialog: Die unteren sind für Hilfstechnik verborgen, solange einer darüber liegt. */
  const oben = () => screen.getByRole('dialog')
  const offeneDialoge = () => screen.getAllByRole('dialog', { hidden: true })

  /** Wartet, bis der oberste Dialog den Text zeigt — er wird bei jedem Versuch neu bestimmt. */
  async function obenSteht(text: string) {
    await waitFor(() => expect(within(oben()).getByText(text)).toBeInTheDocument())
  }

  async function schliesseOben() {
    fireEvent.click(within(oben()).getByRole('button', { name: 'Schließen' }))
  }

  it('Szenario: Karte aus dem Baum öffnen und wieder schließen', async () => {
    const vorhaben: Card = { ...card, id: 19570, number: 1957, title: 'Vorhaben zu 1957', type: 'EPIC' }
    const apis = stapelApis([karteNr(1966, { title: 'Paket 1966' })], vorhaben)
    apis.cardsApi.epicTree.mockResolvedValue([zeile(1957, 0), zeile(1962, 1), zeile(1966, 2)])
    const onClose = vi.fn()
    render(<CardDetailModal card={vorhaben} canEdit projectId={9} onClose={onClose} {...apis} />)

    const zeilen = await within(oben()).findAllByRole('treeitem')
    fireEvent.click(zeilen[2])

    // #1966 liegt über dem Vorhaben; das Vorhaben bleibt darunter eingehängt.
    await obenSteht('Paket 1966')
    expect(offeneDialoge()).toHaveLength(2)
    expect(within(offeneDialoge()[0]).getByText('Vorhaben zu 1957')).toBeInTheDocument()

    await schliesseOben()

    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(within(oben()).getByText('Vorhaben zu 1957')).toBeInTheDocument()
    expect(screen.queryByText('Paket 1966')).toBeNull()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('Szenario: Status oben wechseln', async () => {
    const plan: Card = { ...card, id: 19620, number: 1962, title: 'Plan 1962', dependencies: [] }
    const apis = stapelApis([karteNr(1970, { title: 'Paket 1970', status: 'IN_PROGRESS', canSetStatus: true })], plan)
    const vorher = [zeile(1957, 0), zeile(1962, 1, { derivedFrom: 1957 }), zeile(1970, 2, { derivedFrom: 1962 })]
    const nachher = [vorher[0], vorher[1], zeile(1970, 2, { derivedFrom: 1962, inReview: true })]
    apis.cardsApi.cardTree.mockResolvedValue(vorher)
    const onChanged = vi.fn()
    render(
      <CardDetailModal card={plan} canEdit projectId={9} onClose={vi.fn()} onChanged={onChanged} {...apis} />,
    )
    const baum = await within(oben()).findByRole('tree')
    expect(within(baum).queryByRole('img', { name: 'in review' })).toBeNull()
    fireEvent.click(within(baum).getAllByRole('treeitem')[2])
    await obenSteht('Paket 1970')

    // Ab jetzt liefert der Server den neuen Stand.
    apis.cardsApi.cardTree.mockResolvedValue(nachher)
    fireEvent.mouseDown(await within(oben()).findByRole('combobox', { name: 'Status' }))
    fireEvent.click(await screen.findByRole('option', { name: 'In review' }))
    await waitFor(() => expect(apis.cardsApi.setStatus).toHaveBeenCalledWith(19700, 'IN_REVIEW'))
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    const ladungenVorher = apis.cardsApi.get.mock.calls.filter(([id]) => id === 19620).length

    await schliesseOben()

    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(within(oben()).getByText('Plan 1962')).toBeInTheDocument()
    const zeile1970 = (await within(oben()).findAllByRole('treeitem'))[2]
    expect(await within(zeile1970).findByRole('img', { name: 'in review' })).toBeInTheDocument()
    // Auch der volle Kartenstand der unteren Ebene wird neu geladen (E12).
    expect(apis.cardsApi.get.mock.calls.filter(([id]) => id === 19620).length).toBeGreaterThan(ladungenVorher)
  })

  it('Szenario: Mehrere Sprünge', async () => {
    const plan: Card = { ...card, id: 19620, number: 1962, title: 'Plan 1962', dependencies: [] }
    const apis = stapelApis(
      [karteNr(1957, { title: 'Anforderung 1957', dependencies: [1930] }), karteNr(1930, { title: 'Vorbedingung 1930' })],
      plan,
    )
    apis.cardsApi.cardTree.mockResolvedValue([zeile(1957, 0), zeile(1962, 1, { derivedFrom: 1957 })])
    const onClose = vi.fn()
    render(<CardDetailModal card={plan} canEdit projectId={9} onClose={onClose} {...apis} />)

    fireEvent.click((await within(oben()).findAllByRole('treeitem'))[0])
    await obenSteht('Anforderung 1957')
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #1930 öffnen' }))
    await obenSteht('Vorbedingung 1930')
    expect(offeneDialoge()).toHaveLength(3)

    await schliesseOben()
    await waitFor(() => expect(within(oben()).getByText('Anforderung 1957')).toBeInTheDocument())
    expect(onClose).not.toHaveBeenCalled()

    await schliesseOben()
    await waitFor(() => expect(within(oben()).getByText('Plan 1962')).toBeInTheDocument())
    expect(onClose).not.toHaveBeenCalled()

    await schliesseOben()
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('öffnet eine Abhängigkeit als zweiten Dialog und behält die Eingaben der unteren Karte', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    fireEvent.change(within(oben()).getByLabelText('Kommentar schreiben'), { target: { value: 'Halb fertig' } })

    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))

    await obenSteht('Vorbedingung')
    expect(offeneDialoge()).toHaveLength(2)
    await schliesseOben()
    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(within(oben()).getByLabelText('Kommentar schreiben')).toHaveValue('Halb fertig')
  })

  it('nimmt per Escape nur den obersten Dialog ab', async () => {
    const apis = makeApis()
    const onClose = vi.fn()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={onClose} {...apis} />)
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))
    await obenSteht('Vorbedingung')

    fireEvent.keyDown(oben(), { key: 'Escape', code: 'Escape' })

    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(within(oben()).getByText('Aufgabe')).toBeInTheDocument()
    expect(onClose).not.toHaveBeenCalled()

    fireEvent.keyDown(oben(), { key: 'Escape', code: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('nimmt per Klick auf den Hintergrund nur den obersten Dialog ab', async () => {
    const apis = makeApis()
    const onClose = vi.fn()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={onClose} {...apis} />)
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))
    await obenSteht('Vorbedingung')

    // Der Klick auf den Hintergrund trifft den Container um das Blatt des obersten Dialogs; eine
    // Rolle oder einen Namen hat er nicht, deshalb der Weg über das DOM.
    // eslint-disable-next-line testing-library/no-node-access -- der Hintergrund ist nur über das DOM erreichbar
    const hintergrund = oben().parentElement as HTMLElement
    fireEvent.mouseDown(hintergrund)
    fireEvent.click(hintergrund)

    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(within(oben()).getByText('Aufgabe')).toBeInTheDocument()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('lädt die untere Ebene ohne Änderung oben nicht neu', async () => {
    const apis = makeApis()
    const onChanged = vi.fn()
    render(
      <CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} onChanged={onChanged} {...apis} />,
    )
    await waitFor(() => expect(apis.cardsApi.cardTree).toHaveBeenCalledWith(100))
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))
    await obenSteht('Vorbedingung')
    const baumLadungen = apis.cardsApi.cardTree.mock.calls.filter(([id]) => id === 100).length

    await schliesseOben()

    await waitFor(() => expect(offeneDialoge()).toHaveLength(1))
    expect(apis.cardsApi.cardTree.mock.calls.filter(([id]) => id === 100)).toHaveLength(baumLadungen)
    expect(onChanged).not.toHaveBeenCalled()
  })

  it('reicht eine Änderung über zwei Ebenen bis zur Ausgangskarte durch', async () => {
    const plan: Card = { ...card, id: 19620, number: 1962, title: 'Plan 1962', dependencies: [] }
    const apis = stapelApis(
      [
        karteNr(1957, { title: 'Anforderung 1957', dependencies: [1970] }),
        karteNr(1970, { title: 'Paket 1970', status: 'IN_PROGRESS', canSetStatus: true }),
      ],
      plan,
    )
    apis.cardsApi.cardTree.mockResolvedValue([zeile(1957, 0), zeile(1962, 1, { derivedFrom: 1957 })])
    render(<CardDetailModal card={plan} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    fireEvent.click((await within(oben()).findAllByRole('treeitem'))[0])
    await obenSteht('Anforderung 1957')
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #1970 öffnen' }))
    await obenSteht('Paket 1970')
    fireEvent.mouseDown(await within(oben()).findByRole('combobox', { name: 'Status' }))
    fireEvent.click(await screen.findByRole('option', { name: 'In review' }))
    await waitFor(() => expect(apis.cardsApi.setStatus).toHaveBeenCalledWith(19700, 'IN_REVIEW'))
    const planBaum = () => apis.cardsApi.cardTree.mock.calls.filter(([id]) => id === 19620).length
    const planBaumVorher = planBaum()

    await schliesseOben()
    await waitFor(() => expect(within(oben()).getByText('Anforderung 1957')).toBeInTheDocument())
    await schliesseOben()

    await waitFor(() => expect(planBaum()).toBeGreaterThan(planBaumVorher))
  })

  it('meldet eine nicht auffindbare Karte und lässt die aktuelle offen', async () => {
    const plan: Card = { ...card, id: 19620, number: 1962, title: 'Plan 1962', dependencies: [1957] }
    const apis = stapelApis([karteNr(1957, { title: 'Anforderung 1957', dependencies: [1930] })], plan)
    render(<CardDetailModal card={plan} canEdit projectId={9} onClose={vi.fn()} {...apis} />, {
      wrapper: SnackbarProvider,
    })
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #1957 öffnen' }))
    await obenSteht('Anforderung 1957')

    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #1930 öffnen' }))

    expect(await screen.findByText('Karte #1930 nicht gefunden — gelöscht oder kein Zugriff.')).toBeInTheDocument()
    expect(offeneDialoge()).toHaveLength(2)
    expect(within(oben()).getByText('Anforderung 1957')).toBeInTheDocument()
  })

  /**
   * E13 schreibt den heutigen Stand fest: `canEdit={false}`, Status nach `canSetStatus` der Karte,
   * Kommentare und die Anhänge der Karte — hochladen lässt sich dort wie bisher nichts.
   */
  it('lässt die Rechte in einer geöffneten Karte unverändert (E13)', async () => {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi.fn().mockResolvedValue({ ...linkedCard, status: 'IN_PROGRESS', canSetStatus: true })
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))
    await obenSteht('Vorbedingung')

    const dialog = within(oben())
    expect(dialog.queryByRole('button', { name: 'Bearbeiten' })).toBeNull()
    expect(await dialog.findByRole('combobox', { name: 'Status' })).toBeInTheDocument()
    expect(dialog.getByLabelText('Kommentar schreiben')).toBeInTheDocument()
    expect(dialog.getByText('Anhänge')).toBeInTheDocument()
    expect(dialog.queryByLabelText('Datei anhängen')).toBeNull()
  })

  it('zeigt keinen Knopf „Zurück“ mehr', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    fireEvent.click(within(oben()).getByRole('button', { name: 'Karte #3 öffnen' }))
    await obenSteht('Vorbedingung')

    expect(screen.queryByRole('button', { name: /zurück/i, hidden: true })).toBeNull()
  })
})

describe('CardDetailModal — Kommentar-Body als Markdown', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  /** Apis mit genau einem Kommentar des angegebenen Bodys. */
  function apisWithComment(body: string) {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body, createdAt: '', updatedAt: '' },
    ])
    return apis
  }

  /** Rendert das Modal und liefert den Container des einzigen Kommentar-Bodys. */
  async function renderComment(body: string) {
    const apis = apisWithComment(body)
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    return { apis, body: await screen.findByTestId('comment-body') }
  }

  it('rendert Ueberschrift, Aufzaehlung und Codeblock als eigene Elemente', async () => {
    const { body } = await renderComment('## Befund\n\n- eins\n- zwei\n\n```\nnpm test\n```')

    expect(within(body).getByRole('heading', { name: 'Befund' })).toBeInTheDocument()
    expect(within(body).getAllByRole('listitem').map((li) => li.textContent)).toEqual(['eins', 'zwei'])
    expect(within(body).getByText('npm test', { selector: 'pre code' })).toBeInTheDocument()
  })

  it('haelt zwei durch eine Leerzeile getrennte Absaetze getrennt', async () => {
    // Der gemeldete Fehler: <Typography> kollabierte alles zu einer Textwand. Die beiden exakten
    // Treffer je eigenem <p> gäbe es nicht mehr, wenn die Absätze zu einem Text zusammenfielen.
    const { body } = await renderComment('Erster Absatz\n\nZweiter Absatz')

    expect(within(body).getByText('Erster Absatz', { selector: 'p' })).toBeInTheDocument()
    expect(within(body).getByText('Zweiter Absatz', { selector: 'p' })).toBeInTheDocument()
  })

  it('zeigt eingebettetes HTML als Text statt als Markup', async () => {
    const { body } = await renderComment('<b>fett</b> und <img src="x" onerror="alert(1)">')

    expect(within(body).queryByText('fett', { selector: 'b' })).toBeNull()
    expect(within(body).queryByRole('img')).toBeNull()
    expect(body).toHaveTextContent('<b>fett</b> und <img src="x" onerror="alert(1)">')
  })

  it('entfernt href/src bei nicht erlaubten Schemata und laesst https durch', async () => {
    const { body } = await renderComment(
      '[boese](javascript:alert(1)) [daten](data:text/html,x) [gut](https://example.org)\n\n' +
        '![gefaehrlich](javascript:alert(1)) ![harmlos](https://example.org/b.png)',
    )

    expect(within(body).getByText('boese')).not.toHaveAttribute('href')
    expect(within(body).getByText('daten')).not.toHaveAttribute('href')
    expect(within(body).getByText('gut')).toHaveAttribute('href', 'https://example.org')
    expect(within(body).getByAltText('gefaehrlich')).not.toHaveAttribute('src')
    expect(within(body).getByAltText('harmlos')).toHaveAttribute('src', 'https://example.org/b.png')
  })

  it('rendert Task-Listen als gesperrte Checkboxen ohne Schreibpfad', async () => {
    // Kommentare haben keinen Persistenzpfad für Toggles — die Beschreibung schon (TaskMarkdown).
    const { apis, body } = await renderComment('- [ ] offen\n- [x] erledigt')

    const boxes = within(body).getAllByRole('checkbox')
    expect(boxes).toHaveLength(2)
    expect(boxes[0]).toBeDisabled()
    expect(boxes[1]).toBeDisabled()
    expect(boxes[0]).not.toBeChecked()
    expect(boxes[1]).toBeChecked()

    fireEvent.click(boxes[0])
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
    expect(apis.commentsApi.update).not.toHaveBeenCalled()
  })

  it('normalisiert Task-Marker wie die Beschreibung', async () => {
    // Gleiche Schreibweise, gleiches Ergebnis in Beschreibung und Kommentar (normalizeTaskLists).
    const { body } = await renderComment('[] roh\n\n- [ X ] erledigt')

    const boxes = within(body).getAllByRole('checkbox')
    expect(boxes).toHaveLength(2)
    expect(boxes[1]).toBeChecked()
  })

  it('bricht lange Tokens um und scrollt Codebloecke und Tabellen im eigenen Bereich', async () => {
    const { body } = await renderComment(
      `${'x'.repeat(300)}\n\n\`\`\`\n${'y'.repeat(300)}\n\`\`\`\n\n| a | b |\n| - | - |\n| 1 | 2 |`,
    )

    // `pre` trägt keinen eigenen Textknoten (der Text steckt im `code`), daher der Element-Matcher.
    const pre = within(body).getByText(
      (_, el) => el?.tagName === 'PRE' && el.textContent === `${'y'.repeat(300)}\n`,
    )

    expect(getComputedStyle(body).overflowWrap).toBe('anywhere')
    expect(getComputedStyle(pre).overflowX).toBe('auto')
    expect(getComputedStyle(within(body).getByRole('table')).overflowX).toBe('auto')
  })

  it('verfasst und bearbeitet Kommentare in mehrzeiligen Feldern', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByTestId('comment-body')).toBeInTheDocument()

    expect(screen.getByLabelText('Kommentar schreiben').tagName).toBe('TEXTAREA')
    fireEvent.click(screen.getByRole('button', { name: 'Kommentar bearbeiten' }))
    expect(screen.getByLabelText('Kommentar bearbeiten').tagName).toBe('TEXTAREA')
  })

  it('konfiguriert beide Kommentar-Felder gleich', () => {
    // Beide Felder spreaden dieselbe Konstante — sonst sehen Verfassen und Bearbeiten anders aus.
    expect(commentFieldProps).toEqual({ multiline: true, minRows: 3 })
  })
})

describe('CardDetailModal — Herkunft (#608)', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  const mitHerkunft: Card = { ...card, derivedFrom: 42 }
  // Eigene Fixture mit echter Aufgabenliste: Die Standard-Beschreibung traegt eine
  // gewoehnliche Liste, dort rendert MarkdownInput keine Checkbox.
  const mitAufgabe: Card = { ...mitHerkunft, description: '- [ ] Schritt eins' }

  it('zeigt eine gesetzte Herkunft im Feld', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...mitHerkunft })
    render(<CardDetailModal card={mitHerkunft} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    expect(screen.getByRole('textbox', { name: 'Herkunft' })).toHaveValue('42')
  })

  it('schickt die eingetragene Nummer an den eigenen Endpunkt', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    await userEvent.type(screen.getByRole('textbox', { name: 'Herkunft' }), '42')
    await userEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() => expect(apis.cardsApi.assignDerivedFrom).toHaveBeenCalledWith(100, 42))
  })

  it('loescht die Herkunft, wenn das Feld geleert wird', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...mitHerkunft })
    render(<CardDetailModal card={mitHerkunft} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    await userEvent.clear(screen.getByRole('textbox', { name: 'Herkunft' }))
    await userEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() => expect(apis.cardsApi.assignDerivedFrom).toHaveBeenCalledWith(100, null))
  })

  /**
   * Der zweite, leicht uebersehene Schreibaufrufer: `toggleTask` persistiert ausserhalb des
   * Editiermodus sofort. Wuerde `cardsApi.update` die Herkunft tragen, loeschte jeder
   * Checkbox-Klick sie kommentarlos (Issue #607, Entscheidung D1a).
   */
  it('laesst die Herkunft beim Checkbox-Klick unberuehrt', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...mitAufgabe })
    render(<CardDetailModal card={mitAufgabe} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await userEvent.click((await screen.findAllByRole('checkbox'))[0])

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalled())
    // Kein Argument des Update-Aufrufs traegt die Herkunft — der Vertrag kennt sie gar nicht.
    expect(apis.cardsApi.assignDerivedFrom).not.toHaveBeenCalled()
    const args = apis.cardsApi.update.mock.calls[0]
    expect(args).not.toContain(42)
  })

  it('faengt eine unparsebare Eingabe lokal ab, ohne zu schreiben', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    await userEvent.type(screen.getByRole('textbox', { name: 'Herkunft' }), 'abc')
    await userEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    expect(apis.cardsApi.assignDerivedFrom).not.toHaveBeenCalled()
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
    expect(screen.getByRole('textbox', { name: 'Herkunft' })).toBeInvalid()
  })

  it('zeigt die Server-Meldung am Feld und laesst die Maske offen', async () => {
    const apis = makeApis()
    apis.cardsApi.assignDerivedFrom = vi.fn().mockRejectedValue(
      new ApiError(400, 'Ablehnung', { derivedFrom: 'Unbekannte Kartennummer als Herkunft: 99999' }),
    )
    render(<CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} />)

    await klickeBearbeiten()
    await userEvent.type(screen.getByRole('textbox', { name: 'Herkunft' }), '99999')
    await userEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    expect(await screen.findByText('Unbekannte Kartennummer als Herkunft: 99999')).toBeInTheDocument()
    // Die Maske bleibt im Editiermodus, die Eingabe steht noch da.
    expect(screen.getByRole('textbox', { name: 'Herkunft' })).toHaveValue('99999')

    // Weitertippen raeumt die Meldung weg — sonst bliebe sie neben einer laengst geaenderten Eingabe stehen.
    await userEvent.type(screen.getByRole('textbox', { name: 'Herkunft' }), '1')
    expect(screen.queryByText('Unbekannte Kartennummer als Herkunft: 99999')).toBeNull()
  })

  it('zeigt die Herkunft ohne Schreibrecht schreibgeschuetzt an', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={mitHerkunft} canEdit={false} columnName="In Progress" onClose={vi.fn()} {...apis} />)

    expect(await screen.findByLabelText('Herkunft')).toHaveTextContent('#42')
    expect(screen.queryByRole('textbox', { name: 'Herkunft' })).toBeNull()
  })
})

// --- Statuswechsler (Issue #751, umgestellt mit Issue #1302) -----------------

/**
 * Ein Arbeitspaket mit eigenem Status und Schreibrecht. Es liegt bewusst in der eigenen Spalte
 * „Wartet auf Zulieferung": Der Kopf zeigt den Status, nicht den Spaltennamen (Plan #1294, E16).
 */
const paket: Card = { ...card, status: 'BACKLOG', canSetStatus: true }

describe('CardDetailModal — Statuswechsler', () => {
  function renderPaket(
    props: Partial<ComponentProps<typeof CardDetailModal>> = {},
    apis: ReturnType<typeof makeApis> = makeApis(),
  ) {
    render(
      <MemoryRouter>
        <SnackbarProvider>
          <CardDetailModal
            card={paket}
            canEdit
            columnName="Wartet auf Zulieferung"
            onClose={vi.fn()}
            {...apis}
            {...props}
          />
        </SnackbarProvider>
      </MemoryRouter>,
    )
    return apis
  }

  /** Öffnet die Auswahlliste des Statuswechslers. */
  async function oeffneStatus() {
    fireEvent.mouseDown(await screen.findByRole('combobox', { name: 'Status' }))
  }

  it('zeigt an einem Arbeitspaket den Status als Wechsler statt des Spaltennamens', async () => {
    renderPaket()

    const wechsler = await screen.findByRole('combobox', { name: 'Status' })
    expect(wechsler).toHaveTextContent('Backlog')
    expect(screen.queryByText('Wartet auf Zulieferung')).toBeNull()
  })

  it('bietet alle fünf Zustände an, der aktuelle ist nicht wählbar', async () => {
    renderPaket()

    await oeffneStatus()
    const optionen = await screen.findAllByRole('option')
    expect(optionen.map((o) => o.textContent)).toEqual([
      'Backlog',
      'Ready',
      'In progress',
      'In review',
      'Done',
    ])
    expect(optionen[0]).toHaveAttribute('aria-disabled', 'true')
  })

  it('zeigt ohne canSetStatus den Status lesend', async () => {
    renderPaket({ card: { ...paket, canSetStatus: false } })

    expect(await screen.findByText('Backlog')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('richtet sich nach canSetStatus, nicht nach canEdit', async () => {
    renderPaket({ canEdit: false })

    expect(await screen.findByRole('combobox', { name: 'Status' })).toBeInTheDocument()
  })

  it('zeigt an einem Vorhaben weiterhin den Chip „Vorhaben"', async () => {
    renderPaket({ card: { ...card, type: 'EPIC', status: null, canSetStatus: false } })

    expect(await screen.findByText('Vorhaben')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('zeigt an einer archivierten Karte den Status lesend', async () => {
    renderPaket({ card: { ...paket, archived: true } })

    expect(await screen.findByText('Backlog')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('zeigt auf einem archivierten Board den Status lesend', async () => {
    renderPaket({
      location: {
        projectId: 9,
        projectName: 'P',
        board: { id: 1, name: 'Altes Board', archived: true, columnName: 'Wartet auf Zulieferung' },
      },
    })

    expect(await screen.findByText('Backlog')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('zeigt an einer Karte ohne eigenen Status den lesenden Spaltenchip wie bisher', async () => {
    renderPaket({ card: { ...card, status: null, canSetStatus: false }, columnName: 'In Progress' })

    expect(await screen.findByText('In Progress')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('deaktiviert den Wechsler im Editiermodus', async () => {
    renderPaket({ initialEditing: true })

    expect(await screen.findByRole('combobox', { name: 'Status' })).toHaveAttribute(
      'aria-disabled',
      'true',
    )
  })

  it('setzt einen Nicht-Ready-Status ohne Rückfrage und meldet die Änderung', async () => {
    const onChanged = vi.fn()
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockResolvedValue(undefined)
    renderPaket({ onChanged }, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'In progress' }))

    await waitFor(() => expect(apis.cardsApi.setStatus).toHaveBeenCalledWith(100, 'IN_PROGRESS'))
    expect(screen.queryByText('Status auf Ready setzen?')).toBeNull()
    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'Status' })).toHaveTextContent('In progress'),
    )
    expect(onChanged).toHaveBeenCalled()
  })

  it('fragt vor Ready nach und lässt den Status bei Abbruch unverändert', async () => {
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockResolvedValue(undefined)
    renderPaket({}, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'Ready' }))

    expect(await screen.findByText('Status auf Ready setzen?')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))

    await waitFor(() => expect(screen.queryByText('Status auf Ready setzen?')).toBeNull())
    expect(apis.cardsApi.setStatus).not.toHaveBeenCalled()
    expect(screen.getByRole('combobox', { name: 'Status' })).toHaveTextContent('Backlog')
  })

  it('schließt die Rückfrage per Escape, ohne den Status zu setzen', async () => {
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockResolvedValue(undefined)
    renderPaket({}, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'Ready' }))
    expect(await screen.findByText('Status auf Ready setzen?')).toBeInTheDocument()

    await userEvent.keyboard('{Escape}')

    await waitFor(() => expect(screen.queryByText('Status auf Ready setzen?')).toBeNull())
    expect(apis.cardsApi.setStatus).not.toHaveBeenCalled()
  })

  it('setzt Ready, sobald bestätigt wurde', async () => {
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockResolvedValue(undefined)
    renderPaket({}, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'Ready' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Status auf Ready setzen' }))

    await waitFor(() => expect(apis.cardsApi.setStatus).toHaveBeenCalledWith(100, 'READY'))
  })

  it('deaktiviert den Wechsler, solange das Setzen läuft', async () => {
    let aufloesen = () => {}
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockReturnValue(
      new Promise<void>((resolve) => {
        aufloesen = resolve
      }),
    )
    renderPaket({}, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'Done' }))

    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'Status' })).toHaveAttribute(
        'aria-disabled',
        'true',
      ),
    )

    aufloesen()
    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'Status' })).not.toHaveAttribute('aria-disabled'),
    )
  })

  it('meldet einen abgewiesenen Wechsel und lässt den Status stehen', async () => {
    const onChanged = vi.fn()
    const apis = makeApis()
    apis.cardsApi.setStatus = vi.fn().mockRejectedValue(serverfehler('Keine Berechtigung.'))
    renderPaket({ onChanged }, apis)

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'In progress' }))

    expect(await screen.findByText('Keine Berechtigung.')).toBeInTheDocument()
    const wechsler = screen.getByRole('combobox', { name: 'Status' })
    await waitFor(() => expect(wechsler).not.toHaveAttribute('aria-disabled'))
    expect(wechsler).toHaveTextContent('Backlog')
    expect(onChanged).not.toHaveBeenCalled()
  })

  it('zeigt an einer über #N geöffneten Karte den Wechsler, wenn canSetStatus es zulässt', async () => {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi
      .fn()
      .mockResolvedValue({ ...linkedCard, status: 'IN_REVIEW', canSetStatus: true })
    apis.cardsApi.setStatus = vi.fn().mockResolvedValue(undefined)
    renderPaket({ projectId: 9 }, apis)

    fireEvent.click(screen.getByRole('button', { name: 'Karte #3 öffnen' }))

    expect(await screen.findByText('Vorbedingung')).toBeInTheDocument()
    const wechsler = await screen.findByRole('combobox', { name: 'Status' })
    expect(wechsler).toHaveTextContent('In review')
    // Nur der Status wird bedienbar; die übrigen Felder bleiben auf dem fremden Board lesend.
    expect(screen.queryByRole('button', { name: 'Bearbeiten' })).toBeNull()

    await oeffneStatus()
    fireEvent.click(await screen.findByRole('option', { name: 'Done' }))
    await waitFor(() => expect(apis.cardsApi.setStatus).toHaveBeenCalledWith(300, 'DONE'))
  })

  it('zeigt an einer über #N geöffneten Karte ohne canSetStatus den Status lesend', async () => {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi
      .fn()
      .mockResolvedValue({ ...linkedCard, status: 'IN_REVIEW', canSetStatus: false })
    renderPaket({ projectId: 9 }, apis)

    fireEvent.click(screen.getByRole('button', { name: 'Karte #3 öffnen' }))

    expect(await screen.findByText('In review')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).toBeNull()
  })

  it('rechnet die Überfälligkeit nach dem Status, nicht nach der Spalte', async () => {
    const faellig = '2020-01-01T00:00:00Z'
    const { unmount } = render(
      <CardDetailModal
        card={{ ...paket, dueDate: faellig, status: 'DONE' }}
        canEdit={false}
        columnName="Wartet auf Zulieferung"
        onClose={vi.fn()}
        {...makeApis()}
      />,
    )
    expect(screen.getByLabelText('Fälligkeitsdatum')).not.toHaveTextContent('überfällig')
    unmount()

    render(
      <CardDetailModal
        card={{ ...paket, dueDate: faellig, status: 'IN_REVIEW' }}
        canEdit={false}
        columnName="Done"
        onClose={vi.fn()}
        {...makeApis()}
      />,
    )
    expect(screen.getByLabelText('Fälligkeitsdatum')).toHaveTextContent('überfällig')
  })

  it('rechnet die Überfälligkeit ohne eigenen Status weiter nach der Spalte', () => {
    render(
      <CardDetailModal
        card={{ ...card, dueDate: '2020-01-01T00:00:00Z' }}
        canEdit={false}
        columnName="Done"
        onClose={vi.fn()}
        {...makeApis()}
      />,
    )
    expect(screen.getByLabelText('Fälligkeitsdatum')).not.toHaveTextContent('überfällig')
  })

  describe('Wartegrund (Issue #1730)', () => {
    it('zeigt den Abschnitt im Block „Verlauf“, wenn der Server einen Wartegrund liefert', async () => {
      const apis = makeApis()
      apis.nightRunsApi.wartegrund.mockResolvedValue({
        runReasons: [],
        cardReasons: [],
        packagesAhead: 0,
        notes: [],
        startable: true,
      })
      render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

      const abschnitt = await screen.findByTestId('wartegrund')
      expect(apis.nightRunsApi.wartegrund).toHaveBeenCalledWith(card.id)
      expect(within(abschnitt).getByText('startbereit – kein Hinderungsgrund festgestellt')).toBeInTheDocument()
    })

    it('fragt für jede Karte, ohne die Spalte zu prüfen, und zeigt bei 404 nichts', async () => {
      const apis = makeApis()
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

      await waitFor(() => expect(apis.nightRunsApi.wartegrund).toHaveBeenCalledWith(card.id))
      expect(await screen.findByText('Anhänge')).toBeInTheDocument()
      expect(screen.queryByTestId('wartegrund')).not.toBeInTheDocument()
    })
  })

  describe('Nachtlauf-Anläufe (Issue #968)', () => {
    const einAnlauf = {
      startedAt: '2026-09-01T22:00:00Z',
      mode: 'IMPLEMENTATION' as const,
      kind: 'NIGHT' as const,
      state: 'GREEN' as const,
      errorClass: null,
      durationMs: 60_000,
      commitHash: null,
      usage: null,
    }

    it('zeigt den Block, wenn Projekt und Kartennummer vorliegen', async () => {
      const apis = makeApis()
      apis.nightRunsApi.anlaeufeDerKarte.mockResolvedValue([einAnlauf])
      render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

      expect(await screen.findByTestId('karten-anlaeufe')).toBeInTheDocument()
      expect(apis.nightRunsApi.anlaeufeDerKarte).toHaveBeenCalledWith(9, 5)
    })

    it('ruft ohne projectId nichts ab', async () => {
      const apis = makeApis()
      render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...apis} />)

      expect(await screen.findByText('Aufgabe')).toBeInTheDocument()
      expect(apis.nightRunsApi.anlaeufeDerKarte).not.toHaveBeenCalled()
    })

    it('zeigt bei 403 keinen Block und keine Meldung — die übrige Karte bleibt sichtbar', async () => {
      const apis = makeApis()
      apis.nightRunsApi.anlaeufeDerKarte.mockRejectedValue(new ApiError(403, 'Forbidden'))
      render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

      await waitFor(() => expect(apis.nightRunsApi.anlaeufeDerKarte).toHaveBeenCalled())
      expect(await screen.findByText('Hallo')).toBeInTheDocument()
      expect(screen.getByText('Anhänge')).toBeInTheDocument()
      expect(screen.queryByTestId('karten-anlaeufe')).not.toBeInTheDocument()
      expect(screen.queryByText(/Anläufe konnten nicht geladen/)).not.toBeInTheDocument()
    })
  })

  describe('Stufenleiste (Issue #1449)', () => {
    const zielLabels = [
      { id: 21, boardId: 1, name: 'ziel:pakete', color: '#888', countOnEpicTile: false },
      { id: 22, boardId: 1, name: 'ziel:umsetzung', color: '#888', countOnEpicTile: false },
    ]
    const fachlich: Card = { ...card, title: '[Fachlich] Neue Ansicht' }

    const oeffne = (c: Card, props: Partial<ComponentProps<typeof CardDetailModal>> = {}) => {
      const apis = makeApis()
      apis.cardsApi.get.mockResolvedValue({ ...c })
      render(<CardDetailModal card={c} canEdit boardLabels={zielLabels} onClose={vi.fn()} {...apis} {...props} />)
      return apis
    }

    it('zeigt die Leiste nur an Karten mit [Fachlich]- oder [Plan]-Präfix', async () => {
      oeffne(card)
      expect(await screen.findByText('Hallo')).toBeInTheDocument()
      expect(screen.queryByTestId('ketten-stufenleiste')).not.toBeInTheDocument()
    })

    it('zeigt die Leiste an einer [Plan]-Karte', async () => {
      oeffne({ ...card, title: '[Plan] Neue Ansicht' })
      expect(await screen.findByTestId('ketten-stufenleiste')).toBeInTheDocument()
    })

    it('zeigt die Leiste an einer [Requirement]-Karte wie an [Fachlich] (Issue #1595)', async () => {
      oeffne({ ...card, title: '[Requirement] New view' })
      expect(await screen.findByTestId('ketten-stufenleiste')).toBeInTheDocument()
    })

    it('zeigt einen englischen Labelnamen wörtlich und setzt am englischen Board das englische Ziel (Issue #1595)', async () => {
      const englisch = [
        { id: 31, boardId: 1, name: 'goal:packages', color: '#888', countOnEpicTile: false },
        { id: 32, boardId: 1, name: 'goal:implementation', color: '#888', countOnEpicTile: false },
      ]
      const apis = oeffne({ ...card, title: '[Requirement] New view', labels: [31] }, { boardLabels: englisch })

      expect(await screen.findByText('goal:packages')).toBeInTheDocument()
      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      fireEvent.click(leiste.getByRole('button', { name: /^Umsetzung/ }))

      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 32))
      expect(apis.cardsApi.removeLabel).toHaveBeenCalledWith(100, 31)
    })

    it('zeigt beim Fehler der Kit-Namen den Hinweis statt der Leiste (Issue #1595, E10)', async () => {
      kitNamen.zustand = { status: 'fehler', fehler: new Error('weg') }
      oeffne(fachlich)

      expect(await screen.findByText('Kit-Namen nicht ladbar')).toBeInTheDocument()
      expect(screen.queryByTestId('ketten-stufenleiste')).not.toBeInTheDocument()
    })

    it('speichert das gewählte Ziel über den Label-Aufruf der Karte', async () => {
      const apis = oeffne(fachlich)

      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      fireEvent.click(leiste.getByRole('button', { name: /^Umsetzung/ }))

      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 22))
      expect(apis.cardsApi.removeLabel).not.toHaveBeenCalled()
    })

    it('tauscht das Ziel einzeln: das alte ab, das neue an (Issue #1512)', async () => {
      const apis = oeffne({ ...fachlich, labels: [21] })

      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      fireEvent.click(leiste.getByRole('button', { name: /^Umsetzung/ }))

      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 22))
      expect(apis.cardsApi.removeLabel).toHaveBeenCalledWith(100, 21)
      expect(apis.cardsApi.removeLabel.mock.invocationCallOrder[0]).toBeLessThan(
        apis.cardsApi.addLabel.mock.invocationCallOrder[0],
      )
    })

    it('zeigt nach einem halb gescheiterten Tausch den Stand der letzten Serverantwort', async () => {
      const apis = makeApis()
      apis.cardsApi.get.mockResolvedValue({ ...fachlich, labels: [21] })
      // Das Abnehmen geht durch, das Setzen scheitert: ziel:pakete ist weg, ziel:umsetzung nicht da.
      apis.cardsApi.removeLabel.mockResolvedValue({ ...fachlich, labels: [] })
      apis.cardsApi.addLabel.mockRejectedValue(new Error('Label abgelehnt.'))
      render(
        <CardDetailModal card={{ ...fachlich, labels: [21] }} canEdit boardLabels={zielLabels} onClose={vi.fn()} {...apis} />,
      )
      expect(await screen.findByText('ziel:pakete')).toBeInTheDocument()

      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      fireEvent.click(leiste.getByRole('button', { name: /^Umsetzung/ }))

      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalled())
      // Kein Rückfall auf den Ausgangsstand: Der Server trägt ziel:pakete nicht mehr.
      await waitFor(() => expect(screen.queryByText('ziel:pakete')).toBeNull())
      expect(screen.queryByText('ziel:umsetzung')).toBeNull()
    })

    it('ist bei canEdit={false} nur Anzeige', async () => {
      oeffne(fachlich, { canEdit: false })

      const leiste = await screen.findByTestId('ketten-stufenleiste')
      expect(within(leiste).queryAllByRole('button')).toHaveLength(0)
    })

    it('ist in der Ansicht als XY nur Anzeige (Issue #1926)', async () => {
      auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
      oeffne(fachlich)

      const leiste = await screen.findByTestId('ketten-stufenleiste')
      expect(within(leiste).queryAllByRole('button')).toHaveLength(0)
    })

    it('ist ohne geladenen Label-Vorrat nur Anzeige', async () => {
      oeffne(fachlich, { canEditLabels: false })

      const leiste = await screen.findByTestId('ketten-stufenleiste')
      expect(within(leiste).queryAllByRole('button')).toHaveLength(0)
    })

    it('reicht den Body an die Leiste: ein [Plan] mit Zeile Plan-Review: lässt sich starten (Issue #1450)', async () => {
      const plan: Card = { ...card, title: '[Plan] Neue Ansicht', description: 'Plan.\nPlan-Review: fable' }
      const apis = oeffne(plan, {
        boardLabels: [...zielLabels, { id: 23, boardId: 1, name: 'kit:night', color: '#888', countOnEpicTile: false }],
      })

      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      fireEvent.click(leiste.getByRole('button', { name: 'Kette starten' }))

      await waitFor(() => expect(apis.cardsApi.addLabel).toHaveBeenCalledWith(100, 23))
    })

    it('sperrt den Start an einem [Plan] ohne Body (Issue #1450)', async () => {
      const plan: Card = { ...card, title: '[Plan] Neue Ansicht', description: null }
      oeffne(plan, {
        boardLabels: [...zielLabels, { id: 23, boardId: 1, name: 'kit:night', color: '#888', countOnEpicTile: false }],
      })

      const leiste = within(await screen.findByTestId('ketten-stufenleiste'))
      expect(leiste.getByRole('button', { name: 'Kette starten' })).toHaveAttribute('aria-disabled', 'true')
    })

    it('reicht die Kommentare an die Leiste: nach der Übernahme ist sie nur Anzeige (Issue #1450)', async () => {
      const apis = makeApis()
      apis.cardsApi.get.mockResolvedValue({ ...fachlich })
      apis.commentsApi.list = vi.fn().mockResolvedValue([
        {
          id: 1,
          cardId: 100,
          authorUserId: 1,
          authorName: 'Runner',
          body: '## Laufstand\n\nProtokoll: .claude/protokolle/2026-10-05-175710/100-umsetzung.log',
          createdAt: '2026-10-05T18:00:00Z',
          updatedAt: '2026-10-05T18:00:00Z',
        },
      ])
      render(<CardDetailModal card={fachlich} canEdit boardLabels={zielLabels} onClose={vi.fn()} {...apis} />)

      expect(await screen.findByText(/Ein Runner hat die Kette übernommen/)).toBeInTheDocument()
      const leiste = screen.getByTestId('ketten-stufenleiste')
      expect(within(leiste).queryAllByRole('button')).toHaveLength(0)
    })
  })
})

describe('CardDetailModal — drei Blöcke (AK 13, #958)', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  const renderThemed = (props: Partial<ComponentProps<typeof CardDetailModal>> = {}) => {
    const apis = makeApis()
    render(
      <ThemeProvider theme={theme}>
        <CardDetailModal card={card} canEdit columnName="In Progress" onClose={vi.fn()} {...apis} {...props} />
      </ThemeProvider>,
    )
    return apis
  }

  it('gliedert das Kartenblatt in Beschreibung, Zuordnung und Verlauf', async () => {
    renderThemed()

    const beschreibung = screen.getByRole('region', { name: 'Beschreibung und Details' })
    const zuordnung = screen.getByRole('region', { name: 'Zuordnung' })
    const verlauf = screen.getByRole('region', { name: 'Verlauf' })

    // Welche Felder in welchen Block gehören, legt der Plan fest (#932): nicht zwei beliebige Blöcke.
    expect(await within(beschreibung).findByRole('heading', { name: 'Titel' })).toBeInTheDocument()
    expect(within(beschreibung).getByLabelText('Abhängigkeiten')).toBeInTheDocument()
    expect(within(zuordnung).getByLabelText('Zuständige')).toBeInTheDocument()
    expect(within(verlauf).getByLabelText('Kommentar schreiben')).toBeInTheDocument()
    expect(within(verlauf).getByText('Anhänge')).toBeInTheDocument()
    expect(within(verlauf).getByText('Aktivität')).toBeInTheDocument()
    expect(await within(verlauf).findByText('Hallo')).toBeInTheDocument()
  })

  it('behält im Bearbeiten-Modus Beschreibung und Zuordnung, ohne Verlauf wie bisher', async () => {
    renderThemed()
    await klickeBearbeiten()

    expect(screen.getByRole('region', { name: 'Beschreibung und Details' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Zuordnung' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Verlauf' })).not.toBeInTheDocument()
  })

  it('lässt bei einem Vorhaben den leeren Zuordnungsblock weg', async () => {
    renderThemed({ card: { ...card, type: 'EPIC' } })

    expect(await screen.findByRole('region', { name: 'Beschreibung und Details' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Zuordnung' })).not.toBeInTheDocument()
  })

  it.each(['Beschreibung und Details', 'Zuordnung', 'Verlauf'])(
    'malt den Block „%s" mit Fläche und Haarlinie aus den Tokens, ohne festen Hellwert',
    (name) => {
      renderThemed()

      const regel = cssRegel(screen.getByRole('region', { name }))
      expect(regel).toContain('background-color: var(--mb-palette-background-paper)')
      expect(regel).toContain('border-color: var(--mb-palette-divider)')
      expect(regel).not.toMatch(/#[0-9A-Fa-f]{3,8}\b/)
    },
  )
})

// --- Vom Server bestätigter Kartenstand (Issue #1328, Plan #1325) ------------

describe('CardDetailModal — bestätigter Kartenstand (#1328)', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  const aufgaben: Card = { ...card, description: '[ ] eins\n[ ] zwei' }
  const vorhabenListe = [{ id: 9, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 0, total: 1, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }]

  /** Öffnet die Karte; der Einzelabruf liefert dieselbe Karte wie die Prop. */
  function oeffne(karte: Card, props: Partial<ComponentProps<typeof CardDetailModal>> = {}) {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...karte })
    render(<CardDetailModal card={karte} canEdit columnName="In Progress" onClose={vi.fn()} {...props} {...apis} />)
    return apis
  }

  /**
   * Schließt den Editiermodus über den Hintergrund des Dialogs: MUI wertet mousedown + click auf
   * dem Container aus. Rolle `presentation` tragen Wurzel und Container; der Container ist der
   * innere, in Dokumentreihenfolge also der letzte.
   */
  function klickeDaneben() {
    const container = screen.getAllByRole('presentation').at(-1)!
    fireEvent.mouseDown(container)
    fireEvent.click(container)
  }

  it('sendet beim Checkbox-Klick nach dem Speichern Titel, Fälligkeit und Vorhaben des gespeicherten Stands (AK 1, 2)', async () => {
    const apis = oeffne(aufgaben, { epics: vorhabenListe })

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: 'Neuer Titel' } })
    fireEvent.change(screen.getByLabelText('Fällig am'), { target: { value: '01.08.2099' } })
    fireEvent.change(screen.getByLabelText('Vorhaben'), { target: { value: '9' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(1))

    // Kopfzeile und Lesemodus zeigen den gespeicherten Stand.
    expect(await screen.findByText('Neuer Titel')).toBeInTheDocument()
    expect(screen.getByLabelText('Fälligkeitsdatum')).toHaveTextContent('Fällig am')
    // Mit gesetztem Vorhaben steht der Weg „Vorgang eröffnen" nicht mehr offen.
    expect(screen.queryByRole('button', { name: 'Vorgang eröffnen' })).not.toBeInTheDocument()

    fireEvent.click(await screen.findByLabelText('Aufgabe 2'))

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(2))
    expect(apis.cardsApi.update).toHaveBeenLastCalledWith(
      100, 'Neuer Titel', '[ ] eins\n[x] zwei', [3, 4], undefined, 9, '2099-08-01T00:00:00Z',
    )
    expect(screen.getByText('Neuer Titel')).toBeInTheDocument()
  })

  it('sendet beim Checkbox-Klick nach dem Speichern das gespeicherte Kürzel eines Vorhabens (AK 1)', async () => {
    const vorhaben: Card = { ...aufgaben, id: 200, type: 'EPIC', shortcode: 'AUT' }
    const apis = oeffne(vorhaben)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: 'Neues Vorhaben' } })
    fireEvent.change(screen.getByLabelText('Kürzel'), { target: { value: 'NEU' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(1))

    expect(await screen.findByText('Neues Vorhaben')).toBeInTheDocument()
    fireEvent.click(await screen.findByLabelText('Aufgabe 1'))

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(2))
    expect(apis.cardsApi.update).toHaveBeenLastCalledWith(
      200, 'Neues Vorhaben', '[x] eins\n[ ] zwei', [3, 4], 'NEU', undefined, undefined,
    )
  })

  it.each([
    ['Abbrechen-Button', () => fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))],
    ['Escape', () => fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape', code: 'Escape' })],
    ['Klick daneben', klickeDaneben],
  ])('verwirft den Beschreibungsentwurf per %s und speichert ihn auch beim Checkbox-Klick nicht (AK 3, 4)', async (_, verlassen) => {
    const apis = oeffne(aufgaben)

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Markdown-Beschreibung'), { target: { value: '[ ] Entwurf' } })
    verlassen()

    // Sofort der gespeicherte Text, nicht der Entwurf.
    expect(await screen.findByLabelText('Aufgabe 2')).toBeInTheDocument()
    expect(screen.queryByText('Entwurf')).not.toBeInTheDocument()

    fireEvent.click(screen.getByLabelText('Aufgabe 1'))

    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(1))
    expect(apis.cardsApi.update).toHaveBeenLastCalledWith(
      100, 'Aufgabe', '[x] eins\n[ ] zwei', [3, 4], undefined, null, null,
    )
  })

  it('setzt eine verworfene Herkunft beim erneuten Bearbeiten auf den gespeicherten Wert zurück (E5)', async () => {
    const apis = oeffne({ ...card, derivedFrom: 42 })

    await klickeBearbeiten()
    fireEvent.change(screen.getByRole('textbox', { name: 'Herkunft' }), { target: { value: 'abc' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    expect(await screen.findByText('Nur eine positive Kartennummer, oder leer.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))

    await klickeBearbeiten()
    expect(screen.getByRole('textbox', { name: 'Herkunft' })).toHaveValue('42')
    expect(screen.queryByText('Nur eine positive Kartennummer, oder leer.')).not.toBeInTheDocument()
    expect(apis.cardsApi.assignDerivedFrom).not.toHaveBeenCalled()
  })

  it('sendet bei initialEditing ohne Änderung den nachgeladenen Text (Review-Fund 2)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, description: 'Nachgeladen' })
    render(<CardDetailModal card={{ ...card, description: null }} canEdit initialEditing onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(screen.getByLabelText('Markdown-Beschreibung')).toHaveValue('Nachgeladen'))
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(100, 'Aufgabe', 'Nachgeladen', [3, 4], undefined, null, null),
    )
  })

  it('übernimmt bei initialEditing die nachgeladenen Felder in den Entwurf (E2)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...card, title: 'Vom Server', dependencies: [8], derivedFrom: 42 })
    render(<CardDetailModal card={card} canEdit initialEditing onClose={vi.fn()} {...apis} />)

    await waitFor(() => expect(screen.getByLabelText('Titel')).toHaveValue('Vom Server'))
    expect(screen.getByLabelText('Abhängig von')).toHaveValue('8')
    expect(screen.getByRole('textbox', { name: 'Herkunft' })).toHaveValue('42')
  })

  it('sendet beim Checkbox-Klick einer synthetischen Vorhaben-Karte den nachgeladenen Stand, nicht die Ersatzwerte (E2)', async () => {
    // Wie `epicToCard`: Abhängigkeiten, Fälligkeit, Vorhaben und Herkunft sind Ersatzwerte.
    const synthetisch: Card = {
      ...card, id: 200, type: 'EPIC', title: 'Auth', shortcode: 'AUT', description: null,
      dependencies: [], parentId: null, dueDate: null, derivedFrom: null,
    }
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({
      ...synthetisch, title: 'Auth', description: '[ ] eins', dependencies: [7], dueDate: '2099-01-01T00:00:00Z',
    })
    render(<CardDetailModal card={synthetisch} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 1'))

    // Fälligkeit und Vorhaben sendet ein Vorhaben nicht (Weiche wie bisher) — der Server behält sie.
    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(200, 'Auth', '[x] eins', [7], 'AUT', undefined, undefined),
    )
  })

  it('sendet beim Checkbox-Klick die nachgeladene Fälligkeit, nicht den Wert der Prop (E2)', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...aufgaben, dueDate: '2099-01-01T00:00:00Z' })
    render(<CardDetailModal card={{ ...aufgaben, dueDate: null }} canEdit onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByLabelText('Aufgabe 1'))

    await waitFor(() =>
      expect(apis.cardsApi.update).toHaveBeenCalledWith(
        100, 'Aufgabe', '[x] eins\n[ ] zwei', [3, 4], undefined, null, '2099-01-01T00:00:00Z',
      ),
    )
  })

  it('zeigt die neue Herkunft, wenn sie gespeichert wurde und das Update danach scheitert (E1)', async () => {
    const apis = oeffne(card)
    apis.cardsApi.update.mockRejectedValue(new Error('boom'))

    await klickeBearbeiten()
    fireEvent.change(screen.getByRole('textbox', { name: 'Herkunft' }), { target: { value: '42' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalled())

    // Die Maske bleibt im Editiermodus; der Lesemodus danach zeigt, was der Server schon hat.
    fireEvent.click(screen.getByRole('button', { name: 'Abbrechen' }))
    expect(await screen.findByLabelText('Herkunft')).toHaveTextContent('Hervorgegangen aus: #42')
  })

  it('übernimmt nach dem Speichern den Stand aus der Antwort des Servers (E1)', async () => {
    const apis = oeffne(card)
    // Der Server normalisiert: Er trimmt und meldet einen anderen Titel zurück als gesendet.
    apis.cardsApi.update.mockResolvedValue({ ...card, title: 'Vom Server normalisiert', dependencies: [12] })

    await klickeBearbeiten()
    fireEvent.change(screen.getByLabelText('Titel'), { target: { value: 'Gesendet' } })
    fireEvent.click(screen.getByRole('button', { name: 'Speichern' }))

    expect(await screen.findByText('Vom Server normalisiert')).toBeInTheDocument()
    expect(screen.getByLabelText('Abhängigkeiten')).toHaveTextContent('Abhängig von: #12')
  })

  it('setzt nach einem gescheiterten Checkbox-Klick den vorherigen Stand zurück (E3)', async () => {
    const apis = oeffne(aufgaben)
    apis.cardsApi.update.mockRejectedValueOnce(new Error('boom'))

    fireEvent.click(await screen.findByLabelText('Aufgabe 1'))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(screen.getByLabelText('Aufgabe 1')).not.toBeChecked())

    // Der nächste Klick geht vom gespeicherten Text aus, nicht vom gescheiterten.
    fireEvent.click(screen.getByLabelText('Aufgabe 2'))
    await waitFor(() => expect(apis.cardsApi.update).toHaveBeenCalledTimes(2))
    expect(apis.cardsApi.update).toHaveBeenLastCalledWith(
      100, 'Aufgabe', '[ ] eins\n[x] zwei', [3, 4], undefined, null, null,
    )
  })
})

describe('CardDetailModal — Abnahme durchklicken (Issue #1629)', () => {
  const SZENARIEN = [
    '## Szenarien',
    '',
    '### Knopf öffnet die Liste',
    '- **Angenommen** eine fachliche Anforderung',
    '- **Wenn** ich den Knopf klicke',
    '- **Dann** sehe ich die Szenarien',
    '',
    '### Kommentar entsteht',
    '- **Wenn** ich abschicke',
    '- **Dann** steht der Kommentar an der Karte',
  ].join('\n')
  const SCENARIOS = ['## Scenarios', '', '### Button opens the list', '- **Given** a requirement', '- **Then** I see it'].join('\n')
  const fachlich: Card = { ...card, title: '[Fachlich] Abnahme', description: SZENARIEN }
  const knopfName = 'Abnahme durchklicken'

  const oeffne = (c: Card) => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...c })
    render(<CardDetailModal card={c} canEdit onClose={vi.fn()} {...apis} />)
    return apis
  }

  /** Wartet, bis die Beschreibung geladen ist — erst dann darf der Knopf erscheinen. */
  async function beschreibungGeladen() {
    const bearbeiten = await screen.findByRole('button', { name: 'Bearbeiten' })
    await waitFor(() => expect(bearbeiten).toBeEnabled())
  }

  it('zeigt den Knopf an einer [Fachlich]-Karte mit Abschnitt ## Szenarien', async () => {
    oeffne(fachlich)
    expect(await screen.findByRole('button', { name: knopfName })).toBeInTheDocument()
  })

  it('zeigt den Knopf an einer [Requirement]-Karte mit Abschnitt ## Scenarios (E5)', async () => {
    oeffne({ ...card, title: '[Requirement] Acceptance', description: SCENARIOS })
    expect(await screen.findByRole('button', { name: knopfName })).toBeInTheDocument()
  })

  it('zeigt den Knopf nicht, solange die Beschreibung lädt', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockReturnValue(new Promise<never>(() => {}))
    render(<CardDetailModal card={fachlich} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: knopfName })).not.toBeInTheDocument()
  })

  it.each([
    ['fachliche Karte ohne Szenarien', { ...fachlich, description: '## Ziel\n\nEtwas.' }],
    ['[Plan]-Karte', { ...fachlich, title: '[Plan] Abnahme' }],
    ['gewöhnliche Karte', { ...fachlich, title: 'Abnahme' }],
  ])('zeigt den Knopf nicht an einer %s', async (_, c: Card) => {
    oeffne(c)
    await beschreibungGeladen()
    expect(screen.queryByRole('button', { name: knopfName })).not.toBeInTheDocument()
  })

  it('zeigt den Knopf nicht im Bearbeitungsmodus', async () => {
    oeffne(fachlich)
    expect(await screen.findByRole('button', { name: knopfName })).toBeInTheDocument()
    await klickeBearbeiten()
    expect(await screen.findByRole('button', { name: 'Speichern' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: knopfName })).not.toBeInTheDocument()
  })

  it.each([
    ['solange das Namen-Register lädt', { status: 'laden' } as KitNamenZustand],
    ['wenn das Namen-Register fehlschlägt', { status: 'fehler', fehler: new Error('weg') } as KitNamenZustand],
  ])('zeigt den Knopf nicht, %s', async (_, zustand: KitNamenZustand) => {
    kitNamen.zustand = zustand
    oeffne(fachlich)
    await beschreibungGeladen()
    expect(screen.queryByRole('button', { name: knopfName })).not.toBeInTheDocument()
  })

  it('öffnet den Dialog mit dem Kartentitel und den Szenarien', async () => {
    oeffne(fachlich)
    fireEvent.click(await screen.findByRole('button', { name: knopfName }))

    const dialog = within(await screen.findByRole('dialog', { name: 'Abnahme: [Fachlich] Abnahme' }))
    expect(dialog.getByRole('heading', { name: '1. Knopf öffnet die Liste' })).toBeInTheDocument()
    expect(dialog.getByRole('heading', { name: '2. Kommentar entsteht' })).toBeInTheDocument()
  })

  it('schreibt das Ergebnis als Kommentar, stellt ihn oben ein und bewegt nichts am Board (E11)', async () => {
    const apis = oeffne(fachlich)
    apis.commentsApi.create.mockResolvedValue(
      { id: 3, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Abnahme-Ergebnis', createdAt: '', updatedAt: '' },
    )
    expect(await screen.findByText('Hallo')).toBeInTheDocument()
    fireEvent.click(await screen.findByRole('button', { name: knopfName }))

    const dialog = within(await screen.findByRole('dialog', { name: 'Abnahme: [Fachlich] Abnahme' }))
    fireEvent.click(within(dialog.getByRole('group', { name: 'Vermerk zu Szenario 1' })).getByRole('button', { name: 'okay' }))
    fireEvent.click(within(dialog.getByRole('group', { name: 'Vermerk zu Szenario 2' })).getByRole('button', { name: 'nicht okay' }))
    fireEvent.change(dialog.getByLabelText('Notiz (optional)'), { target: { value: 'fehlt' } })
    fireEvent.click(dialog.getByRole('button', { name: 'Ergebnis an den Fachplan schreiben' }))

    await waitFor(() => expect(screen.queryByRole('dialog', { name: /^Abnahme:/ })).not.toBeInTheDocument())
    expect(apis.commentsApi.create).toHaveBeenCalledTimes(1)
    const text = abnahmeKommentar(szenarienAus(SZENARIEN), [
      { urteil: 'okay', notiz: '' },
      { urteil: 'nicht okay', notiz: 'fehlt' },
    ])
    expect(text).toContain('2. **Kommentar entsteht** — nicht okay: fehlt')
    expect(apis.commentsApi.create).toHaveBeenCalledWith(100, text)
    const bodies = screen.getAllByTestId('comment-body')
    expect(bodies[0]).toHaveTextContent('Abnahme-Ergebnis')
    expect(bodies[1]).toHaveTextContent('Hallo')
    expect(apis.commentsApi.list).toHaveBeenCalledTimes(1)
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
    expect(apis.cardsApi.setStatus).not.toHaveBeenCalled()
    expect(apis.cardsApi.addLabel).not.toHaveBeenCalled()
    expect(apis.cardsApi.removeLabel).not.toHaveBeenCalled()
    expect(apis.cardsApi.moveToIdeaStorage).not.toHaveBeenCalled()
    expect(apis.cardsApi.openEpic).not.toHaveBeenCalled()
  })

  it('reicht einen Fehler an den Dialog weiter und behält die Vermerke (E6)', async () => {
    const apis = oeffne(fachlich)
    apis.commentsApi.create.mockRejectedValue(serverfehler('Keine Berechtigung'))
    fireEvent.click(await screen.findByRole('button', { name: knopfName }))

    const dialog = within(await screen.findByRole('dialog', { name: 'Abnahme: [Fachlich] Abnahme' }))
    fireEvent.click(within(dialog.getByRole('group', { name: 'Vermerk zu Szenario 1' })).getByRole('button', { name: 'okay' }))
    fireEvent.click(within(dialog.getByRole('group', { name: 'Vermerk zu Szenario 2' })).getByRole('button', { name: 'okay' }))
    fireEvent.click(dialog.getByRole('button', { name: 'Ergebnis an den Fachplan schreiben' }))

    expect(await dialog.findByText('Keine Berechtigung')).toBeInTheDocument()
    expect(within(dialog.getByRole('group', { name: 'Vermerk zu Szenario 1' })).getByRole('button', { name: 'okay' }))
      .toHaveAttribute('aria-pressed', 'true')
    expect(screen.getAllByTestId('comment-body')).toHaveLength(1)
  })
})

// --- Sprache (Issue #1653) --------------------------------------------------

describe('CardDetailModal auf Englisch', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  const zeigeEn = (
    props: Partial<ComponentProps<typeof CardDetailModal>> = {},
    apis: ReturnType<typeof makeApis> = makeApis(),
  ) => {
    renderMitSprache(
      <ThemeProvider theme={theme}>
        <SnackbarProvider>
          <CardDetailModal card={card} canEdit columnName="In Progress" projectId={9} onClose={vi.fn()} {...apis} {...props} />
        </SnackbarProvider>
      </ThemeProvider>,
      'en',
    )
    return apis
  }

  it('beschriftet Blöcke, Abschnitte und Knöpfe auf Englisch', async () => {
    zeigeEn()

    const beschreibung = screen.getByRole('region', { name: 'Description and details' })
    const zuordnung = screen.getByRole('region', { name: 'Assignment' })
    const verlauf = screen.getByRole('region', { name: 'History' })
    expect(await within(beschreibung).findByRole('heading', { name: 'Titel' })).toBeInTheDocument()
    expect(within(beschreibung).getByLabelText('Dependencies')).toHaveTextContent('Depends on: #3, #4')
    expect(within(beschreibung).getByRole('button', { name: 'Open card #3' })).toBeInTheDocument()
    expect(within(zuordnung).getByRole('combobox', { name: 'Assignees' })).toBeInTheDocument()
    expect(within(zuordnung).getByLabelText('Labels')).toBeInTheDocument()
    expect(within(verlauf).getByText('Attachments')).toBeInTheDocument()
    expect(within(verlauf).getByText('No attachments.')).toBeInTheDocument()
    expect(within(verlauf).getByLabelText('Attach file')).toBeInTheDocument()
    expect(within(verlauf).getByText('Comments')).toBeInTheDocument()
    expect(within(verlauf).getByLabelText('Write a comment')).toHaveAttribute('placeholder', 'Write a comment')
    expect(within(verlauf).getByRole('button', { name: 'Send' })).toBeInTheDocument()
    expect(within(verlauf).getByText('Activity')).toBeInTheDocument()
    expect(within(verlauf).getByText('No activity.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Edit' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Open epic' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Close' })).toBeInTheDocument()
  })

  it('ordnet die Blöcke auch auf Englisch ihren Rasterflächen zu', async () => {
    zeigeEn()
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    const regeln = [...document.styleSheets].flatMap((blatt) => [...blatt.cssRules]).map((regel) => regel.cssText)
    for (const [name, bereich] of [['Description and details', 'blatt'], ['Assignment', 'felder'], ['History', 'verlauf']]) {
      expect(screen.getByRole('region', { name })).toHaveAttribute('data-bereich', bereich)
      expect(regeln.some((regel) => regel.endsWith(`>[data-bereich="${bereich}"] {grid-area: ${bereich};}`))).toBe(true)
    }
  })

  it('zeigt Leerzustände und gelesene Felder auf Englisch', async () => {
    const apis = makeApis()
    const leer: Card = { ...card, description: '', dependencies: [], derivedFrom: 12, dueDate: '2020-01-01T12:00:00Z' }
    apis.cardsApi.get = vi.fn().mockResolvedValue(leer)
    apis.commentsApi.list = vi.fn().mockResolvedValue([])
    zeigeEn({ canEdit: false, card: leer }, apis)

    expect(await screen.findByText('No description.')).toBeInTheDocument()
    expect(screen.getByLabelText('Origin')).toHaveTextContent('Derived from: #12')
    const due = screen.getByLabelText('Due date')
    expect(due).toHaveTextContent('Due Jan 1, 2020 — overdue')
    expect(screen.getByText('Nobody assigned.')).toBeInTheDocument()
    expect(screen.getByText('No labels.')).toBeInTheDocument()
    expect(await screen.findByText('No comments yet.')).toBeInTheDocument()
  })

  it('meldet Laden und Ladefehler der Beschreibung auf Englisch', async () => {
    const apis = makeApis()
    let ablehnen: (grund: unknown) => void = () => {}
    apis.cardsApi.get = vi.fn(() => new Promise<Card>((_, reject) => { ablehnen = reject }))
    zeigeEn({}, apis)

    expect(screen.getByRole('status')).toHaveTextContent('Loading description…')
    ablehnen(new Error('weg'))
    expect(await screen.findByText('The description could not be loaded.')).toBeInTheDocument()
  })

  it('zeigt Zeitpunkte von Kommentar und Aktivität in der US-Schreibweise', async () => {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 1, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Hallo', createdAt: ERST, updatedAt: SPAETER },
    ])
    apis.cardsApi.getActivity = vi.fn().mockResolvedValue([
      { id: 1, actorUserId: 99, type: 'CREATED', detail: 'Idee angelegt', createdAt: ERST, origin: 'TOKEN', tokenName: null, agent: 'claude-opus-5' },
    ])
    zeigeEn({}, apis)

    const f = formatierer('en')
    expect(await screen.findByTestId('comment-meta')).toHaveTextContent(
      `${f.datumUhrzeit(ERST)} · edited ${f.datumUhrzeit(SPAETER)}`,
    )
    const token = await screen.findByTestId('activity-token')
    expect(token).toHaveAttribute('aria-label', 'Via access token: unnamed')
    expect(screen.getByTestId('activity-agent')).toHaveAttribute(
      'aria-label',
      'Model stated by the client, not verified: claude-opus-5',
    )
    expect(screen.getByText(`${f.datumUhrzeit(ERST)} · System · Idee angelegt`, { exact: false })).toBeInTheDocument()
  })

  it('beschriftet Kommentar- und Anhangsaktionen auf Englisch', async () => {
    const apis = makeApis()
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 5, cardId: 100, filename: 'notiz.txt', contentType: 'text/plain', size: 2048, createdAt: '' },
    ])
    zeigeEn({ canModerateComments: true }, apis)

    expect(await screen.findByText('2 KB')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Delete attachment notiz.txt' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Delete comment' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Edit comment' }))
    expect(screen.getByRole('textbox', { name: 'Edit comment' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Save' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeInTheDocument()
  })

  it('meldet einen ungültigen Feldwert auf Englisch', async () => {
    const apis = zeigeEn()

    const knopf = await screen.findByRole('button', { name: 'Edit' })
    await waitFor(() => expect(knopf).toBeEnabled())
    fireEvent.click(knopf)
    fireEvent.change(screen.getByLabelText('Depends on'), { target: { value: '12, x' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Only positive numbers, comma-separated (e.g. 12, 34).')).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Depends on'), { target: { value: '12' } })
    fireEvent.change(screen.getByLabelText('Origin'), { target: { value: 'x' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Only one positive card number, or empty.')).toBeInTheDocument()
    expect(apis.cardsApi.update).not.toHaveBeenCalled()
  })

  it('bestätigt das Speichern auf Englisch', async () => {
    zeigeEn()

    const knopf = await screen.findByRole('button', { name: 'Edit' })
    await waitFor(() => expect(knopf).toBeEnabled())
    fireEvent.click(knopf)
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Card saved.')).toBeInTheDocument()
  })

  it('nennt den Rückfalltext beim Anlegen eines Kommentars auf Englisch', async () => {
    const apis = makeApis()
    apis.commentsApi.create = vi.fn().mockRejectedValue(new Error('roh'))
    zeigeEn({}, apis)

    fireEvent.change(screen.getByLabelText('Write a comment'), { target: { value: 'Neu' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByText('Creating the comment failed.')).toBeInTheDocument()
  })

  it('meldet Fehler bei Anhängen auf Englisch', async () => {
    const apis = makeApis()
    apis.attachmentsApi.upload = vi.fn().mockRejectedValue(new Error('roh'))
    zeigeEn({}, apis)

    const datei = new File(['x'], 'a.txt', { type: 'text/plain' })
    fireEvent.change(screen.getByLabelText('Attach file'), { target: { files: [datei] } })
    expect(
      await screen.findByText(
        'Upload failed: the file is too large, or the card already has the maximum number of attachments.',
      ),
    ).toBeInTheDocument()
  })

  it('meldet eine nicht auffindbare verknüpfte Karte auf Englisch', async () => {
    const apis = makeApis()
    apis.cardsApi.byNumber = vi.fn().mockRejectedValue(new Error('404'))
    zeigeEn({}, apis)

    fireEvent.click(await screen.findByRole('button', { name: 'Open card #4' }))
    expect(await screen.findByText('Card #4 not found — deleted or no access.')).toBeInTheDocument()
  })

  it('führt durch „Open epic“ auf Englisch', async () => {
    zeigeEn()

    fireEvent.click(await screen.findByRole('button', { name: 'Open epic' }))
    const dialog = within(await screen.findByRole('dialog', { name: 'Open epic' }))
    expect(dialog.getByLabelText('Epic name')).toHaveValue('Aufgabe')
    expect(dialog.getByLabelText('Short code (optional)')).toBeInTheDocument()
    fireEvent.click(dialog.getByRole('button', { name: 'Open' }))
    expect(await screen.findByText('Epic opened: Neues Vorhaben')).toBeInTheDocument()
  })

  it('zeigt Kopf und Fortschritt eines Vorhabens auf Englisch', async () => {
    zeigeEn({
      card: { ...card, id: 200, type: 'EPIC', shortcode: 'AUT' },
      epics: [{ id: 200, number: 2, title: 'Auth', description: null, shortcode: 'AUT', done: 2, total: 5, memberNumbers: [], rootNumbers: [], requirementCardNumber: null }],
    })

    expect(screen.getByText('Epic')).toBeInTheDocument()
    expect(await screen.findByLabelText('Progress')).toHaveTextContent('2 of 5 done')
    expect(screen.getAllByText('Progress')).toHaveLength(1)
    expect(screen.getByText('Origin')).toBeInTheDocument()
  })

  it('meldet einen gescheiterten Herkunftsbaum auf Englisch', async () => {
    const apis = makeApis()
    apis.cardsApi.epicTree = vi.fn().mockRejectedValue(new Error('roh'))
    zeigeEn({ card: { ...card, id: 200, type: 'EPIC', shortcode: 'AUT' } }, apis)

    expect(await screen.findByText('The origin tree could not be loaded.')).toBeInTheDocument()
  })

  it('fragt vor „Ready“ auf Englisch nach', async () => {
    zeigeEn({ card: paket })

    fireEvent.mouseDown(await screen.findByRole('combobox', { name: 'Status' }))
    fireEvent.click(await screen.findByRole('option', { name: 'Ready' }))
    const dialog = within(await screen.findByRole('dialog', { name: 'Set status to Ready?' }))
    expect(dialog.getByRole('button', { name: 'Set status to Ready' })).toBeInTheDocument()
    expect(dialog.getByRole('button', { name: 'Cancel' })).toBeInTheDocument()
  })

  it('beschriftet Wiederherstellen auf Englisch', () => {
    zeigeEn({ card: { ...card, archived: true } })

    expect(screen.getByRole('button', { name: 'Restore' })).toBeInTheDocument()
  })

  it('beschriftet die Checkboxen der Beschreibung auf Englisch', async () => {
    const apis = makeApis()
    apis.cardsApi.get = vi.fn().mockResolvedValue({ ...card, description: '- [ ] eins' })
    zeigeEn({}, apis)

    expect(await screen.findByRole('checkbox', { name: 'Task 1' })).toBeInTheDocument()
  })
})

describe('CardDetailModal — Ansicht als XY (Issue #1926)', () => {
  const members = [{ userId: 5, email: 'm@x.de', displayName: 'Max', role: 'MEMBER' as const }]
  const boardLabels = [{ id: 1, boardId: 1, name: 'Bug', color: '#ff0000', countOnEpicTile: false }]
  const taskCard: Card = { ...card, description: '[ ] eins' }

  beforeEach(() => {
    auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
  })

  /** Das gesperrte Bedienelement mit dem Namen „Vorschau“ und dem Text `text`. */
  const gesperrtMitText = (text: string) =>
    screen.getAllByRole('button', { name: 'Vorschau' }).find((k) => k.textContent === text) ?? null

  /** Ob eine Hülle mit dem Namen „Vorschau“ das Element umschließt. */
  const inVorschauHuelle = (element: HTMLElement) =>
    screen.getAllByLabelText('Vorschau').some((huelle) => huelle !== element && huelle.contains(element))

  /** Ein sichtbares Bedienelement, gesperrt und mit dem zugänglichen Namen „Vorschau“. */
  function erwarteGesperrt(element: HTMLElement | null) {
    expect(element).toBeInTheDocument()
    expect(element).toHaveAccessibleName('Vorschau')
    expect(element).toBeDisabled()
  }

  it('Szenario: Veränderungen sind in der Vorschau gesperrt', async () => {
    // Rolle MEMBER: Bearbeitungsrecht, aber keine Moderation der Kommentare.
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit canModerateComments={false} onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    const feld = screen.getByPlaceholderText('Kommentar schreiben')
    expect(feld).toBeVisible()
    erwarteGesperrt(feld)
    fireEvent.change(feld, { target: { value: 'Neu' } })
    const senden = gesperrtMitText('Senden')
    erwarteGesperrt(senden)
    fireEvent.click(senden!)
    expect(apis.commentsApi.create).not.toHaveBeenCalled()
    expect(screen.queryByRole('button', { name: 'Kommentar löschen' })).not.toBeInTheDocument()
  })

  it('sperrt Bearbeiten, Vorgang eröffnen, Kommentar bearbeiten, Aufgaben und Anhänge', async () => {
    const apis = makeApis()
    apis.cardsApi.get.mockResolvedValue({ ...taskCard })
    apis.attachmentsApi.list = vi.fn().mockResolvedValue([
      { id: 5, cardId: 100, filename: 'doc.pdf', contentType: 'application/pdf', size: 2048, createdAt: '' },
    ])
    render(<CardDetailModal card={taskCard} canEdit canModerateComments onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    await waitFor(() => expect(screen.getByLabelText('Vorschau', { selector: 'input[type="checkbox"]' })).toBeDisabled())
    fireEvent.click(screen.getByLabelText('Vorschau', { selector: 'input[type="checkbox"]' }))
    expect(apis.cardsApi.update).not.toHaveBeenCalled()

    const texte = (await screen.findAllByRole('button', { name: 'Vorschau' })).map((k) => k.textContent)
    expect(texte).toEqual(expect.arrayContaining(['Bearbeiten', 'Vorgang eröffnen', '✎', '✕', 'Senden']))
    // Der Datei-Knopf ist ein <label> mit Knopfrolle: Er meldet die Sperre über `aria-disabled`.
    screen.getAllByRole('button', { name: 'Vorschau' }).forEach((k) =>
      k.tagName === 'LABEL' ? expect(k).toHaveAttribute('aria-disabled', 'true') : expect(k).toBeDisabled(),
    )
    // Die Kommentarzeile trägt neben „Bearbeiten“ auch „Löschen“ (Moderation) — beide gesperrt.
    expect(texte.filter((t) => t === '✕')).toHaveLength(2)

    const anhaengen = gesperrtMitText('Datei anhängen')
    expect(anhaengen).toHaveAccessibleName('Vorschau')
    expect(anhaengen).toHaveAttribute('aria-disabled', 'true')
    expect(screen.getByLabelText('Datei anhängen')).toBeDisabled()
    // Lesen bleibt möglich: die Vorschau eines Anhangs öffnet sich weiter.
    expect(screen.getByRole('button', { name: 'doc.pdf' })).toBeEnabled()
  })

  it('sperrt Zuständige und Labels mit dem Hinweis „Vorschau“', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal card={card} canEdit members={members} boardLabels={boardLabels} onClose={vi.fn()} {...apis} />,
    )

    const zustaendige = await screen.findByLabelText('Zuständige', { selector: 'input' })
    const labels = screen.getByLabelText('Labels', { selector: 'input' })
    expect(zustaendige).toBeDisabled()
    expect(labels).toBeDisabled()
    expect(inVorschauHuelle(zustaendige)).toBe(true)
    expect(inVorschauHuelle(labels)).toBe(true)
    fireEvent.mouseDown(zustaendige)
    expect(screen.queryByText('Max')).not.toBeInTheDocument()
  })

  it('sperrt Wiederherstellen einer archivierten Karte', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={{ ...card, archived: true }} canEdit onClose={vi.fn()} {...apis} />)

    await screen.findByText('Wiederherstellen')
    const knopf = gesperrtMitText('Wiederherstellen')
    erwarteGesperrt(knopf)
    fireEvent.click(knopf!)
    expect(apis.cardsApi.restore).not.toHaveBeenCalled()
  })

  it('sperrt den Statuswechsler eines Arbeitspakets', async () => {
    const apis = makeApis()
    render(
      <CardDetailModal
        card={{ ...card, status: 'BACKLOG', canSetStatus: true }}
        canEdit
        columnName="Backlog"
        onClose={vi.fn()}
        {...apis}
      />,
    )

    const status = await screen.findByRole('combobox', { name: 'Status' })
    expect(status).toHaveAttribute('aria-disabled', 'true')
    expect(inVorschauHuelle(status)).toBe(true)
    fireEvent.mouseDown(status)
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
  })

  it('lässt außerhalb der Vorschau alles bedienbar', async () => {
    auth.vorschau = null
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit canModerateComments onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()

    expect(screen.getByLabelText('Kommentar schreiben')).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Senden' })).toBeEnabled()
    expect(screen.getByLabelText('Datei anhängen')).toBeEnabled()
    expect(screen.queryByRole('button', { name: 'Vorschau' })).not.toBeInTheDocument()
  })
})

describe('CardDetailModal — Rückfragen der KI (Issue #2217)', () => {
  const RUECKFRAGE_TEXT = '## Rückfrage\n\nBitte entscheiden.\n\n```json kit-vorlage\n[]\n```'
  const ANTWORT_TEXT = '## Answer\n\n```json kit-antwort\n{"vorlage": 11, "ja": true}\n```'

  const offen: Rueckfrage = {
    kommentarId: 11,
    angelegtAm: ERST,
    zustand: 'OFFEN',
    vorschau: null,
    commit: null,
    eintraege: [
      {
        nr: 1, art: 'FRAGE', frage: 'Welche Farbe?', empfehlung: 'Blau', grund: 'Passt zum Logo', einarbeitung: '',
        optionen: [{ text: 'Blau', hinweis: null, empfohlen: true }, { text: 'Rot', hinweis: null, empfohlen: false }],
        zustand: 'OFFEN', wahl: null, text: null, empfehlungUebernommen: false,
      },
    ],
  }

  function apisMitRueckfrage() {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 11, cardId: 100, authorUserId: 8, authorName: 'KI', body: RUECKFRAGE_TEXT, createdAt: ERST, updatedAt: ERST },
      { id: 12, cardId: 100, authorUserId: 7, authorName: 'A', body: ANTWORT_TEXT, createdAt: SPAETER, updatedAt: SPAETER },
      { id: 13, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Gewöhnlicher Kommentar', createdAt: SPAETER, updatedAt: SPAETER },
    ])
    apis.rueckfragenApi.liste.mockResolvedValue([offen])
    return apis
  }

  it('zeigt die Rückfrage im Block Verlauf vor den Kommentaren und Rückfrage wie Antwort nicht noch einmal als Kommentar', async () => {
    const apis = apisMitRueckfrage()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const karte = await screen.findByTestId('rueckfrage-karte')
    expect(within(karte).getByText('Welche Farbe?')).toBeInTheDocument()
    expect(apis.rueckfragenApi.liste).toHaveBeenCalledWith(100)
    const kommentar = await screen.findByText('Gewöhnlicher Kommentar')
    // Die Rückfrage steht vor den Kommentaren.
    expect(karte.compareDocumentPosition(kommentar) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(screen.queryByText('Bitte entscheiden.')).not.toBeInTheDocument()
    expect(screen.queryByText(/"vorlage": 11/)).not.toBeInTheDocument()
    // Ohne Freigabe-Rückfrage wird die jüngste Auslieferung nicht gebraucht.
    expect(apis.auslieferungApi.zuletzt).not.toHaveBeenCalled()
  })

  it('lädt nach einer Antwort die Kommentare neu, damit die Antwort an der Karte steht', async () => {
    const apis = apisMitRueckfrage()
    apis.rueckfragenApi.antworten.mockResolvedValue({ ...offen, zustand: 'BEANTWORTET' })
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    fireEvent.click(await screen.findByRole('button', { name: 'Alles übernehmen' }))

    await waitFor(() => expect(apis.rueckfragenApi.antworten).toHaveBeenCalledWith(100, 11, { ja: true }))
    await waitFor(() => expect(apis.commentsApi.list).toHaveBeenCalledTimes(2))
    expect(await screen.findByText('Antwort übermittelt, die KI arbeitet daran')).toBeInTheDocument()
  })

  it('ersetzt nach einer Antwort nur den Stand der beantworteten Rückfrage', async () => {
    const apis = apisMitRueckfrage()
    const zweite: Rueckfrage = { ...offen, kommentarId: 14, eintraege: [{ ...offen.eintraege[0], frage: 'Welche Größe?' }] }
    apis.rueckfragenApi.liste.mockResolvedValue([offen, zweite])
    apis.rueckfragenApi.antworten.mockResolvedValue({
      ...offen,
      zustand: 'BEANTWORTET',
      eintraege: [{ ...offen.eintraege[0], zustand: 'BEANTWORTET', wahl: 1, empfehlungUebernommen: true }],
    })
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const knoepfe = await screen.findAllByRole('button', { name: 'Alles übernehmen' })
    expect(knoepfe).toHaveLength(2)
    fireEvent.click(knoepfe[0])

    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Alles übernehmen' })).toHaveLength(1))
    expect(screen.getByText('Welche Größe?')).toBeInTheDocument()
    expect(screen.getByText('Empfehlung übernommen')).toBeInTheDocument()
  })

  it('holt für eine Freigabe-Rückfrage die jüngste Veröffentlichung des Projekts', async () => {
    const apis = apisMitRueckfrage()
    apis.rueckfragenApi.liste.mockResolvedValue([{ ...offen, zustand: 'BEANTWORTET', commit: 'abc1234', vorschau: 'https://vorschau.example.org' }])
    apis.auslieferungApi.zuletzt.mockResolvedValue({
      vorschau: null,
      veroeffentlichung: { url: 'https://www.example.org', revision: 'abc1234', finishedAt: SPAETER },
    })
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('link', { name: 'https://www.example.org' })).toBeInTheDocument()
    expect(apis.auslieferungApi.zuletzt).toHaveBeenCalledWith(9)
  })

  it('zeigt eine Freigabe-Rückfrage ohne Projekt und bei einem Fehler der Auslieferung ohne „Veröffentlicht unter …“', async () => {
    const apis = apisMitRueckfrage()
    apis.rueckfragenApi.liste.mockResolvedValue([{ ...offen, zustand: 'BEANTWORTET', commit: 'abc1234' }])
    apis.auslieferungApi.zuletzt.mockRejectedValue(new ApiError(500, 'Server Error'))
    const { unmount } = render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Freigabe erteilt, wird veröffentlicht')).toBeInTheDocument()
    unmount()

    const ohneProjekt = apisMitRueckfrage()
    ohneProjekt.rueckfragenApi.liste.mockResolvedValue([{ ...offen, zustand: 'BEANTWORTET', commit: 'abc1234' }])
    render(<CardDetailModal card={card} canEdit onClose={vi.fn()} {...ohneProjekt} />)
    expect(await screen.findByText('Freigabe erteilt, wird veröffentlicht')).toBeInTheDocument()
    expect(ohneProjekt.auslieferungApi.zuletzt).not.toHaveBeenCalled()
  })

  it('bleibt ohne Rückfragen vom Server wie heute: alle Kommentare, kein Abschnitt', async () => {
    const apis = apisMitRueckfrage()
    apis.rueckfragenApi.liste.mockResolvedValue([])
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Gewöhnlicher Kommentar')).toBeInTheDocument()
    expect(screen.getByText(/"vorlage": 11/)).toBeInTheDocument()
    expect(screen.getByText('Bitte entscheiden.')).toBeInTheDocument()
    expect(screen.queryByTestId('rueckfrage-karte')).not.toBeInTheDocument()
  })

  it('bleibt bei einem Fehler der Rückfragen wie heute', async () => {
    const apis = apisMitRueckfrage()
    apis.rueckfragenApi.liste.mockRejectedValue(new ApiError(404, 'Not Found'))
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText(/"vorlage": 11/)).toBeInTheDocument()
    expect(screen.queryByTestId('rueckfrage-karte')).not.toBeInTheDocument()
  })

  it('sperrt die Knöpfe der Rückfrage in der Ansicht als jemand anderes', async () => {
    auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    const apis = apisMitRueckfrage()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('button', { name: 'Alles übernehmen' })).toBeDisabled()
  })
})

describe('CardDetailModal — Gespräch mit der KI (Issue #2219)', () => {
  const GESPRAECH_KUNDE = { id: 21, cardId: 100, authorUserId: 7, authorName: 'A', body: '## Gespräch\n\nGeht das schneller?', createdAt: ERST, updatedAt: ERST, zugangArt: null, vonKi: false }
  const GESPRAECH_KI = { id: 22, cardId: 100, authorUserId: 8, authorName: 'Rechenzentrum', body: '## Gespräch\n\nJa, morgen.', createdAt: SPAETER, updatedAt: SPAETER, zugangArt: 'STANDARD', vonKi: true }
  const GEWOEHNLICH = { id: 23, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Gewöhnlicher Kommentar', createdAt: SPAETER, updatedAt: SPAETER, zugangArt: null, vonKi: false }

  function apisMitGespraech() {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([GESPRAECH_KUNDE, GESPRAECH_KI, GEWOEHNLICH])
    return apis
  }

  it('zeigt das Gespräch nach den Rückfragen und vor den Kommentaren, seine Beiträge nicht noch einmal als Kommentar', async () => {
    const apis = apisMitGespraech()
    apis.rueckfragenApi.liste.mockResolvedValue([
      {
        kommentarId: 11, angelegtAm: ERST, zustand: 'OFFEN', vorschau: null, commit: null,
        eintraege: [{
          nr: 1, art: 'FRAGE', frage: 'Welche Farbe?', empfehlung: 'Blau', grund: '', einarbeitung: '',
          optionen: [{ text: 'Blau', hinweis: null, empfohlen: true }],
          zustand: 'OFFEN', wahl: null, text: null, empfehlungUebernommen: false,
        }],
      },
    ])
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const gespraech = await screen.findByTestId('gespraech-verlauf')
    expect(await within(gespraech).findByText('Geht das schneller?')).toBeInTheDocument()
    expect(within(gespraech).getByText('Ja, morgen.')).toBeInTheDocument()
    const rueckfrage = await screen.findByTestId('rueckfrage-karte')
    const kommentar = screen.getByText('Gewöhnlicher Kommentar')
    expect(rueckfrage.compareDocumentPosition(gespraech) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(gespraech.compareDocumentPosition(kommentar) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(screen.getAllByText('Geht das schneller?')).toHaveLength(1)
    expect(screen.queryByText(/## Gespräch/)).not.toBeInTheDocument()
  })

  it('trägt einen gesendeten Beitrag ins Gespräch ein, nicht unter die Kommentare', async () => {
    const apis = apisMitGespraech()
    const neu = { id: 24, cardId: 100, authorUserId: 7, authorName: 'A', body: '## Gespräch\n\nDanke!', createdAt: '2026-09-03T08:00:00.000Z', updatedAt: '2026-09-03T08:00:00.000Z', zugangArt: null, vonKi: false }
    apis.commentsApi.create.mockResolvedValue(neu)
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    const gespraech = await screen.findByTestId('gespraech-verlauf')
    await within(gespraech).findByText('Ja, morgen.')
    fireEvent.change(within(gespraech).getByRole('textbox', { name: 'Dein Beitrag' }), { target: { value: 'Danke!' } })
    fireEvent.click(within(gespraech).getByRole('button', { name: 'Senden' }))

    await waitFor(() => expect(apis.commentsApi.create).toHaveBeenCalledWith(100, '## Gespräch\n\nDanke!'))
    expect(await within(gespraech).findByText('Danke!')).toBeInTheDocument()
    expect(screen.getAllByText('Danke!')).toHaveLength(1)
    expect(within(gespraech).getByText('Die KI antwortet gleich …')).toBeInTheDocument()
  })

  it('bietet an einer Karte ohne Gespräch „Gespräch beginnen“ und lässt die Kommentare wie heute', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByRole('button', { name: 'Gespräch beginnen' })).toBeInTheDocument()
    expect(await screen.findByText('Hallo')).toBeInTheDocument()
  })

  it('sperrt das Gespräch in der Ansicht als jemand anderes', async () => {
    auth.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    render(<CardDetailModal card={card} canEdit projectId={9} onClose={vi.fn()} {...apisMitGespraech()} />)

    const gespraech = await screen.findByTestId('gespraech-verlauf')
    expect(await within(gespraech).findByRole('textbox', { name: 'Dein Beitrag' })).toBeDisabled()
  })
})

describe('CardDetailModal — Karte aus GitLab, nur lesend (Issue #2170, Plan #2152 A10)', () => {
  const GITLAB = 'https://gitlab.firma.example/team/board/-/issues/5'
  const ausGitLab: Card = { ...card, externUrl: GITLAB }
  const HALT = '## Kette angehalten\n\nFrage: Soll der Export auch PDF können?'

  function apisMitFrage() {
    const apis = makeApis()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 21, cardId: 100, authorUserId: 8, authorName: 'Kit', body: HALT, createdAt: ERST, updatedAt: ERST },
    ])
    return apis
  }

  it('Szenario: Ein Durchlauf hält an einer Frage an', async () => {
    const apis = apisMitFrage()
    render(<CardDetailModal card={ausGitLab} canEdit={false} canModerateComments projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Frage: Soll der Export auch PDF können?')).toBeInTheDocument()
    const verweis = screen.getByRole('link', { name: 'In GitLab öffnen' })
    expect(verweis).toHaveAttribute('href', GITLAB)
    expect(verweis).toHaveAttribute('target', '_blank')
    expect(verweis).toHaveAttribute('rel', 'noopener noreferrer')
    // Beantwortet wird in GitLab: Hier gibt es weder Kommentarfeld noch Bearbeiten oder Löschen.
    expect(screen.queryByLabelText('Kommentar schreiben')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Senden' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Bearbeiten' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Kommentar löschen' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Gespräch beginnen' })).toBeDisabled()
  })

  it('bleibt nur lesend, auch wenn der Aufrufer Bearbeiten erlaubt', async () => {
    const apis = apisMitFrage()
    apis.commentsApi.list = vi.fn().mockResolvedValue([
      { id: 22, cardId: 100, authorUserId: 7, authorName: 'A', body: 'Eigener', createdAt: ERST, updatedAt: ERST },
    ])
    render(<CardDetailModal card={ausGitLab} canEdit canModerateComments projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Eigener')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'In GitLab öffnen' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Bearbeiten' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Kommentar bearbeiten' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Kommentar löschen' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Kommentar schreiben')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Datei anhängen')).not.toBeInTheDocument()
  })

  it('sperrt die Antwort auf eine Rückfrage, die in GitLab beantwortet wird', async () => {
    const apis = apisMitFrage()
    apis.rueckfragenApi.liste.mockResolvedValue([
      {
        kommentarId: 21,
        angelegtAm: ERST,
        zustand: 'OFFEN',
        vorschau: null,
        commit: null,
        eintraege: [
          {
            nr: 1, art: 'FRAGE', frage: 'Welche Farbe?', empfehlung: 'Blau', grund: 'Passt', einarbeitung: '',
            optionen: [{ text: 'Blau', hinweis: null, empfohlen: true }],
            zustand: 'OFFEN', wahl: null, text: null, empfehlungUebernommen: false,
          },
        ],
      },
    ])
    render(<CardDetailModal card={ausGitLab} canEdit={false} projectId={9} onClose={vi.fn()} {...apis} />)

    expect(await screen.findByText('Welche Farbe?')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Alles übernehmen' })).toBeDisabled()
  })

  it('bietet an einer Karte aus GitLab keinen Statuswechsel an', async () => {
    const apis = apisMitFrage()
    render(
      <CardDetailModal
        card={{ ...ausGitLab, status: 'READY', canSetStatus: true }}
        canEdit={false}
        projectId={9}
        onClose={vi.fn()}
        {...apis}
      />,
    )
    expect(await screen.findByText('Frage: Soll der Export auch PDF können?')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Status' })).not.toBeInTheDocument()
  })

  it('macht aus einer Adresse ohne erlaubtes Schema keinen Verweis, bleibt aber nur lesend', async () => {
    const apis = apisMitFrage()
    render(<CardDetailModal card={{ ...card, externUrl: 'javascript:alert(1)' }} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Frage: Soll der Export auch PDF können?')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'In GitLab öffnen' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Bearbeiten' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Kommentar schreiben')).not.toBeInTheDocument()
  })

  it('zeigt bei einer eigenen Karte keinen Verweis nach GitLab', async () => {
    const apis = makeApis()
    render(<CardDetailModal card={{ ...card, externUrl: null }} canEdit onClose={vi.fn()} {...apis} />)
    expect(await screen.findByText('Hallo')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'In GitLab öffnen' })).not.toBeInTheDocument()
    expect(screen.getByLabelText('Kommentar schreiben')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Kommentar bearbeiten' })).toBeInTheDocument()
  })
})
