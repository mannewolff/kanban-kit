import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { accessTokensApi, type KitZugang } from '../api/accessTokens'
import { boardsApi, type Board } from '../api/boards'
import { ApiError } from '../api/client'
import { projectsApi, type Project } from '../api/projects'
import { renderMitSprache } from '../i18n/renderMitSprache'
import { KitZugangSection } from './KitZugangSection'
import { SnackbarProvider } from './SnackbarProvider'

const authState = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../auth/AuthContext', () => ({ useAuth: () => authState }))
vi.mock('../api/accessTokens', () => ({
  accessTokensApi: { listKit: vi.fn(), createKit: vi.fn(), revokeKit: vi.fn() },
}))
vi.mock('../api/projects', () => ({ projectsApi: { list: vi.fn() } }))
vi.mock('../api/boards', () => ({ boardsApi: { list: vi.fn() } }))

const api = vi.mocked(accessTokensApi)
const projekte = vi.mocked(projectsApi)
const boards = vi.mocked(boardsApi)

const dogfood: Project = {
  id: 3,
  name: 'Dogfood',
  role: 'OWNER',
  createdAt: '2026-01-01T12:00:00Z',
  participationEditable: true,
}
const zweites: Project = { ...dogfood, id: 4, name: 'Zweites', role: 'ADMIN' }
const entwicklung = { id: 7, name: 'Entwicklung' } as Board
const abnahme = { id: 8, name: 'Abnahme' } as Board
const keller: KitZugang = {
  id: 12,
  name: 'Keller',
  projectId: 3,
  boardId: 7,
  boardName: 'Entwicklung',
  angelegtVon: 'Ada Admin',
  createdAt: '2026-03-02T12:00:00Z',
  lastUsedAt: null,
  revoked: false,
  art: 'KIT',
}

const ueberschrift = { name: 'Zugänge des Kits', level: 2 }

function renderSection(sprache: 'de' | 'en' = 'de') {
  return renderMitSprache(
    <SnackbarProvider>
      <KitZugangSection />
    </SnackbarProvider>,
    sprache,
  )
}

/** Füllt das Formular aus und legt an. */
async function legeAn(name: string, ort: string) {
  await screen.findByRole('option', { name: ort })
  await userEvent.selectOptions(screen.getByLabelText('Board'), ort)
  await userEvent.type(screen.getByLabelText('Name'), name)
  await userEvent.click(screen.getByRole('button', { name: 'Anlegen' }))
}

describe('KitZugangSection', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    authState.vorschau = null
    projekte.list.mockResolvedValue([dogfood])
    boards.list.mockResolvedValue([entwicklung])
    api.listKit.mockResolvedValue([])
  })

  describe('Sichtbarkeit', () => {
    it.each(['OWNER', 'ADMIN'])('erscheint für %s des Projekts', async (role) => {
      projekte.list.mockResolvedValue([{ ...dogfood, role }])
      renderSection()

      expect(await screen.findByRole('heading', ueberschrift)).toBeInTheDocument()
      expect(await screen.findByText('Noch keine Zugänge des Kits.')).toBeInTheDocument()
    })

    it.each([
      ['Mitglied', 'MEMBER'],
      ['Viewer', 'VIEWER'],
      ['Kunde', 'CUSTOMER'],
      // Der Server nennt für ihn die synthetische Rolle OWNER, die Verwaltung weist ihn aber ab.
      ['Plattform-Admin ohne eigene Rolle', 'OWNER'],
    ])('erscheint nicht für %s und ruft keine Zugänge ab', async (_, role) => {
      projekte.list.mockResolvedValue([{ ...dogfood, role, participationEditable: false }])
      renderSection()

      await waitFor(() => expect(projekte.list).toHaveBeenCalledTimes(1))
      await act(async () => {
        await projekte.list.mock.results[0].value
      })
      expect(screen.queryByRole('heading', ueberschrift)).not.toBeInTheDocument()
      expect(api.listKit).not.toHaveBeenCalled()
      expect(boards.list).not.toHaveBeenCalled()
    })

    it('bietet nur die Projekte an, die der Angemeldete verwaltet', async () => {
      projekte.list.mockResolvedValue([
        dogfood,
        { ...zweites, role: 'MEMBER', participationEditable: false },
      ])
      renderSection()

      await screen.findByRole('option', { name: 'Dogfood · Entwicklung' })
      expect(api.listKit.mock.calls).toEqual([[3]])
      expect(boards.list.mock.calls).toEqual([[3]])
    })

    it('bleibt in der Ansicht als XY weg und ruft nichts ab', () => {
      authState.vorschau = { kennung: 'vk-1' }
      renderSection()

      expect(screen.queryByRole('heading', ueberschrift)).not.toBeInTheDocument()
      expect(projekte.list).not.toHaveBeenCalled()
    })
  })

  describe('Liste', () => {
    it('nennt Name, Board, Art und Anlegedatum über alle verwalteten Projekte', async () => {
      projekte.list.mockResolvedValue([dogfood, zweites])
      api.listKit.mockImplementation((projectId) =>
        Promise.resolve(
          projectId === 3
            ? [keller]
            : [{ ...keller, id: 13, name: 'Büro', projectId: 4, boardId: 8, boardName: 'Abnahme' }],
        ),
      )
      renderSection()

      expect(await screen.findByText('Keller')).toBeInTheDocument()
      expect(screen.getByText('Büro')).toBeInTheDocument()
      expect(screen.getByText('Dogfood · Entwicklung · angelegt am 2.3.2026')).toBeInTheDocument()
      expect(screen.getByText('Zweites · Abnahme · angelegt am 2.3.2026')).toBeInTheDocument()
      expect(screen.getAllByText('Art: Kit')).toHaveLength(2)
      expect(screen.getAllByText('Aktiv')).toHaveLength(2)
      expect(screen.queryByText('Noch keine Zugänge des Kits.')).not.toBeInTheDocument()
    })

    it('nennt ein nicht mehr sichtbares Board mit seiner Nummer', async () => {
      api.listKit.mockResolvedValue([{ ...keller, boardName: null }])
      renderSection()

      expect(await screen.findByText('Dogfood · #7 · angelegt am 2.3.2026')).toBeInTheDocument()
    })

    it('zeigt einen widerrufenen Zugang ohne Widerrufen-Knopf', async () => {
      api.listKit.mockResolvedValue([{ ...keller, revoked: true }])
      renderSection()

      expect(await screen.findByText('Widerrufen')).toBeInTheDocument()
      expect(screen.getByText('Art: Kit')).toBeInTheDocument()
      expect(screen.queryByText('Aktiv')).not.toBeInTheDocument()
      expect(
        screen.queryByRole('button', { name: 'Zugang „Keller“ widerrufen' }),
      ).not.toBeInTheDocument()
    })

    it('behauptet vor der Antwort nicht, es gebe keine Zugänge', async () => {
      api.listKit.mockReturnValue(new Promise(() => {}))
      renderSection()

      await screen.findByRole('option', { name: 'Dogfood · Entwicklung' })
      expect(screen.queryByText('Noch keine Zugänge des Kits.')).not.toBeInTheDocument()
    })

    it.each([
      ['der Projekte', () => projekte.list],
      ['der Zugänge', () => api.listKit],
      ['der Boards', () => boards.list],
    ])('meldet einen Fehler beim Laden %s', async (_, aufruf) => {
      aufruf().mockRejectedValue(new Error('Netz weg'))
      renderSection()

      expect(
        await screen.findByText('Die Zugänge des Kits ließen sich nicht laden.'),
      ).toBeInTheDocument()
    })
  })

  describe('Anlegen', () => {
    it('verlangt Board und Namen', async () => {
      renderSection()
      await screen.findByRole('option', { name: 'Dogfood · Entwicklung' })
      const knopf = screen.getByRole('button', { name: 'Anlegen' })
      expect(knopf).toBeDisabled()

      await userEvent.selectOptions(screen.getByLabelText('Board'), '7')
      await userEvent.type(screen.getByLabelText('Name'), '   ')
      expect(knopf).toBeDisabled()

      await userEvent.type(screen.getByLabelText('Name'), 'Keller')
      expect(knopf).toBeEnabled()

      await userEvent.selectOptions(screen.getByLabelText('Board'), '')
      expect(knopf).toBeDisabled()
      fireEvent.submit(screen.getByRole('form', { name: 'Zugang des Kits anlegen' }))
      expect(api.createKit).not.toHaveBeenCalled()
    })

    it('legt für das gewählte Board an und zeigt den Klartext genau einmal', async () => {
      projekte.list.mockResolvedValue([dogfood, zweites])
      boards.list.mockImplementation((projectId) =>
        Promise.resolve(projectId === 3 ? [entwicklung] : [abnahme]),
      )
      api.createKit.mockResolvedValue({ id: 12, name: 'Keller', plaintext: 'tk_einmal' })
      renderSection()

      await legeAn(' Keller ', 'Zweites · Abnahme')

      expect(await screen.findByLabelText('Token-Klartext')).toHaveTextContent('tk_einmal')
      expect(api.createKit).toHaveBeenCalledWith(4, 8, 'Keller')
      expect(api.createKit).toHaveBeenCalledTimes(1)
      expect(
        screen.getByText(
          'Zugang „Keller“ angelegt. Kopiere den Klartext jetzt, er erscheint nicht wieder:',
        ),
      ).toBeInTheDocument()
      // Liste neu geladen (je Projekt ein zweiter Abruf), Formular leer.
      await waitFor(() => expect(api.listKit).toHaveBeenCalledTimes(4))
      expect(screen.getByLabelText('Name')).toHaveValue('')
      expect(screen.getByLabelText('Board')).toHaveValue('')

      await userEvent.click(screen.getByRole('button', { name: 'Klartext schließen' }))
      expect(screen.queryByText('tk_einmal')).not.toBeInTheDocument()
    })

    it('zeigt den Klartext nach dem erneuten Öffnen der Seite nicht wieder', async () => {
      api.createKit.mockResolvedValue({ id: 12, name: 'Keller', plaintext: 'tk_einmal' })
      const { unmount } = renderSection()
      await legeAn('Keller', 'Dogfood · Entwicklung')
      await screen.findByText('tk_einmal')
      unmount()

      api.listKit.mockResolvedValue([keller])
      renderSection()
      expect(await screen.findByText('Keller')).toBeInTheDocument()
      expect(screen.queryByText('tk_einmal')).not.toBeInTheDocument()
    })

    it('verhindert ein doppeltes Anlegen, solange die Antwort aussteht', async () => {
      api.createKit.mockReturnValue(new Promise(() => {}))
      renderSection()
      await legeAn('Keller', 'Dogfood · Entwicklung')

      expect(screen.getByRole('button', { name: 'Anlegen' })).toBeDisabled()
      fireEvent.submit(screen.getByRole('form', { name: 'Zugang des Kits anlegen' }))
      expect(api.createKit).toHaveBeenCalledTimes(1)
    })

    it('zeigt eine Abweisung am Formular und behält die Eingaben', async () => {
      api.createKit.mockRejectedValueOnce(new ApiError(403, 'x', undefined, 'Kein Recht'))
      api.createKit.mockResolvedValue({ id: 12, name: 'Keller', plaintext: 'tk_einmal' })
      renderSection()
      await legeAn('Keller', 'Dogfood · Entwicklung')

      expect(await screen.findByText('Kein Recht')).toBeInTheDocument()
      expect(screen.getByLabelText('Name')).toHaveValue('Keller')
      expect(screen.queryByLabelText('Token-Klartext')).not.toBeInTheDocument()

      await userEvent.click(screen.getByRole('button', { name: 'Anlegen' }))
      expect(await screen.findByText('tk_einmal')).toBeInTheDocument()
      expect(screen.queryByText('Kein Recht')).not.toBeInTheDocument()
    })
  })

  describe('Widerrufen', () => {
    it('widerruft erst nach der Rückfrage und lädt die Liste neu', async () => {
      api.listKit.mockResolvedValueOnce([keller]).mockResolvedValue([{ ...keller, revoked: true }])
      api.revokeKit.mockResolvedValue(undefined)
      renderSection()

      await userEvent.click(
        await screen.findByRole('button', { name: 'Zugang „Keller“ widerrufen' }),
      )
      const dialog = await screen.findByRole('dialog', { name: 'Zugang des Kits widerrufen' })
      expect(
        within(dialog).getByText(
          'Zugang „Keller“ für Dogfood · Entwicklung widerrufen? Das ist endgültig. Das Kit verliert damit sofort den Zugriff.',
        ),
      ).toBeInTheDocument()
      expect(api.revokeKit).not.toHaveBeenCalled()
      await userEvent.click(within(dialog).getByRole('button', { name: 'Widerrufen' }))

      await waitFor(() => expect(api.revokeKit).toHaveBeenCalledWith(12))
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
      expect(screen.queryByText('Aktiv')).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Token-Klartext')).not.toBeInTheDocument()
    })

    it('tut beim Abbrechen nichts', async () => {
      api.listKit.mockResolvedValue([keller])
      renderSection()

      await userEvent.click(
        await screen.findByRole('button', { name: 'Zugang „Keller“ widerrufen' }),
      )
      await userEvent.click(await screen.findByRole('button', { name: 'Abbrechen' }))

      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
      expect(api.revokeKit).not.toHaveBeenCalled()
    })

    it('zeigt eine Abweisung im Dialog und lädt die Liste neu', async () => {
      api.listKit.mockResolvedValue([keller])
      api.revokeKit.mockRejectedValue(new ApiError(403, 'x', undefined, 'Kein Recht'))
      renderSection()

      await userEvent.click(
        await screen.findByRole('button', { name: 'Zugang „Keller“ widerrufen' }),
      )
      const dialog = await screen.findByRole('dialog')
      await userEvent.click(within(dialog).getByRole('button', { name: 'Widerrufen' }))

      expect(await within(dialog).findByText('Kein Recht')).toBeInTheDocument()
      await waitFor(() => expect(api.listKit).toHaveBeenCalledTimes(2))
    })
  })

  it('zeigt die Texte auf Englisch', async () => {
    api.listKit.mockResolvedValue([keller, { ...keller, id: 13, name: 'Old', boardName: null }])
    api.createKit.mockResolvedValue({ id: 14, name: 'Attic', plaintext: 'tk_einmal' })
    renderSection('en')

    expect(await screen.findByRole('heading', { name: 'Kit accesses', level: 2 })).toBeInTheDocument()
    expect(await screen.findAllByText('Type: Kit')).toHaveLength(2)
    expect(screen.getByText('Dogfood · #7 · created on Mar 2, 2026')).toBeInTheDocument()
    expect(screen.getByText('Dogfood · Entwicklung · created on Mar 2, 2026')).toBeInTheDocument()

    await screen.findByRole('option', { name: 'Dogfood · Entwicklung' })
    await userEvent.selectOptions(screen.getByLabelText('Board'), '7')
    await userEvent.type(screen.getByLabelText('Name'), 'Attic')
    await userEvent.click(screen.getByRole('button', { name: 'Create' }))
    expect(
      await screen.findByText('Access “Attic” created. Copy the plaintext now, it will not appear again:'),
    ).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Revoke access “Keller”' }))
    const dialog = await screen.findByRole('dialog', { name: 'Revoke kit access' })
    expect(
      within(dialog).getByText(
        'Revoke access “Keller” for Dogfood · Entwicklung? This is final. The kit loses access immediately.',
      ),
    ).toBeInTheDocument()
  })
})
