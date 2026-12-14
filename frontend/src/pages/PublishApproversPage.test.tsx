import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom'
import { beforeEach, describe, expect, it, test, vi } from 'vitest'
import { ApiError } from '../api/client'
import { membersApi, type Member } from '../api/members'
import { projectsApi, type Project } from '../api/projects'
import { publishOrdersApi, type PublishApprover } from '../api/publishOrders'
import { renderMitSprache } from '../i18n/renderMitSprache'
import type { Sprache } from '../i18n/woerterbuch'
import { PublishApproversPage } from './PublishApproversPage'

vi.mock('../api/members', () => ({ membersApi: { list: vi.fn() } }))
vi.mock('../api/projects', () => ({ projectsApi: { list: vi.fn() } }))
vi.mock('../api/publishOrders', () => ({
  publishOrdersApi: { listApprovers: vi.fn(), addApprover: vi.fn(), removeApprover: vi.fn() },
}))
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../auth/AuthContext', () => ({ useAuth: () => ({ user: { userId: 1 }, vorschau: auth.vorschau }) }))

const mApprovers = vi.mocked(publishOrdersApi)
const mMembers = vi.mocked(membersApi)
const mProjects = vi.mocked(projectsApi)

const mitglieder: Member[] = [
  { userId: 1, email: 'olga@x.de', displayName: 'Olga Owner', role: 'OWNER' },
  { userId: 2, email: 'mika@x.de', displayName: 'Mika Member', role: 'MEMBER' },
  { userId: 3, email: 'kim@x.de', displayName: 'Kim Kundin', role: 'CUSTOMER' },
  { userId: 4, email: 'vera@x.de', displayName: 'Vera Viewer', role: 'VIEWER' },
]
const eintrag = (userId: number, displayName: string): PublishApprover => ({
  userId,
  displayName,
  addedAt: '2026-12-11T10:00:00Z',
})
const olga = eintrag(1, 'Olga Owner')
const kim = eintrag(3, 'Kim Kundin')

const projekt = (role: string, participationEditable = role === 'OWNER' || role === 'ADMIN'): Project => ({
  id: 5,
  name: 'Team',
  role,
  createdAt: '',
  participationEditable,
})

function Weiter() {
  const navigate = useNavigate()
  return <button onClick={() => navigate('/projects/6/publish-approvers')}>weiter</button>
}

function zeige(sprache: Sprache = 'de', pfad = '/projects/5/publish-approvers') {
  return renderMitSprache(
    <MemoryRouter initialEntries={[pfad]}>
      <Weiter />
      <Routes>
        <Route path="/projects/:projectId/publish-approvers" element={<PublishApproversPage />} />
        <Route path="/ohne" element={<PublishApproversPage />} />
      </Routes>
    </MemoryRouter>,
    sprache,
  )
}

const auswahl = () => screen.getByLabelText<HTMLSelectElement>('Mitglied')
const hinzufuegen = () => screen.getByRole('button', { name: 'Hinzufügen' })

beforeEach(() => {
  vi.resetAllMocks()
  auth.vorschau = null
  mMembers.list.mockResolvedValue(mitglieder)
  mProjects.list.mockResolvedValue([projekt('OWNER')])
  mApprovers.listApprovers.mockResolvedValue([olga, kim])
  mApprovers.addApprover.mockResolvedValue(undefined)
  mApprovers.removeApprover.mockResolvedValue(undefined)
})

test('Szenario: Niemand steht auf der Liste', async () => {
  mProjects.list.mockResolvedValue([projekt('VIEWER')])
  mApprovers.listApprovers.mockResolvedValue([])
  zeige()

  expect(await screen.findByText(/Niemand ist festgelegt/)).toBeInTheDocument()
  const erklaerung = screen.getByRole('alert')
  expect(erklaerung).toHaveTextContent('Owner und Admin des Projekts legen die Berechtigten auf dieser Seite fest')
  expect(erklaerung).toHaveTextContent('Mitglied auswählen und „Hinzufügen“ drücken')
  expect(erklaerung).toHaveTextContent('außer der Rolle Viewer')
  expect(screen.queryByRole('table')).not.toBeInTheDocument()
})

describe('PublishApproversPage Ansicht', () => {
  it('zeigt Name und Rolle jeder Person und den Pfad zum Projekt', async () => {
    zeige()

    const zeileOlga = await screen.findByTestId('approver-1')
    expect(within(zeileOlga).getByText('Olga Owner')).toBeInTheDocument()
    expect(within(zeileOlga).getByText('OWNER')).toBeInTheDocument()
    expect(within(screen.getByTestId('approver-3')).getByText('Kunde')).toBeInTheDocument()
    expect(screen.queryByText(/Niemand ist festgelegt/)).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Team' })).toHaveAttribute('href', '/projects/5')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Freigabeberechtigte')
    expect(mApprovers.listApprovers).toHaveBeenCalledWith(5)
    expect(mMembers.list).toHaveBeenCalledWith(5)
  })

  it('zeigt einen Strich, wenn die Mitgliederliste die Rolle nicht kennt', async () => {
    mMembers.list.mockResolvedValue([])
    zeige()

    expect(within(await screen.findByTestId('approver-1')).getByText('—')).toBeInTheDocument()
  })

  it.each(['OWNER', 'ADMIN'])('bietet %s Hinzufügen und Entfernen an', async (rolle) => {
    mProjects.list.mockResolvedValue([projekt(rolle)])
    zeige()

    expect(await screen.findByRole('button', { name: 'Olga Owner von der Liste nehmen' })).toBeEnabled()
    expect(screen.getByRole('form', { name: 'Person auf die Liste setzen' })).toBeInTheDocument()
  })

  it.each([
    ['MEMBER', false],
    ['VIEWER', false],
    ['CUSTOMER', false],
    // Plattform-Admin ohne eigene Rolle: Der Server meldet die synthetische Rolle OWNER.
    ['OWNER', false],
  ])('zeigt %s ohne eigenes Verwaltungsrecht nur die Liste', async (rolle, eigeneRolle) => {
    mProjects.list.mockResolvedValue([projekt(rolle, eigeneRolle)])
    zeige()

    expect(await screen.findByTestId('approver-1')).toBeInTheDocument()
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /von der Liste nehmen/ })).not.toBeInTheDocument()
    expect(screen.queryByText('Aktionen')).not.toBeInTheDocument()
  })

  it('zeigt nur die Liste, wenn das Projekt in der Projektliste fehlt', async () => {
    mProjects.list.mockResolvedValue([{ ...projekt('OWNER'), id: 6, name: 'Fremd' }])
    zeige()

    expect(await screen.findByTestId('approver-1')).toBeInTheDocument()
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
    expect(screen.queryByText('Fremd')).not.toBeInTheDocument()
  })

  it.each(['/projects/abc/publish-approvers', '/projects/0/publish-approvers', '/ohne'])(
    'weist die ungültige Adresse %s ab, ohne zu laden',
    (pfad) => {
      zeige('de', pfad)

      expect(screen.getByText('Ungültige Projekt-ID.')).toBeInTheDocument()
      expect(mApprovers.listApprovers).not.toHaveBeenCalled()
    },
  )

  it('meldet einen Ladefehler lesbar und behauptet keine leere Liste', async () => {
    mApprovers.listApprovers.mockRejectedValue(new ApiError(404, 'x', undefined, 'Projekt nicht gefunden'))
    zeige()

    expect(await screen.findByText('Projekt nicht gefunden')).toBeInTheDocument()
    expect(screen.queryByText(/Niemand ist festgelegt/)).not.toBeInTheDocument()
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument()
  })

  it('zeigt bis zur Antwort einen Fortschrittsring', async () => {
    zeige()

    expect(screen.getByRole('progressbar', { name: 'Liste wird geladen' })).toBeInTheDocument()
    expect(await screen.findByTestId('approver-1')).toBeInTheDocument()
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument()
  })

  it.each(['Erfolg', 'Fehler'])('verwirft nach einem Projektwechsel die späte Antwort des alten (%s)', async (ausgang) => {
    let spaet: () => void = () => {}
    mApprovers.listApprovers.mockImplementation((id) =>
      id === 5
        ? new Promise((erfuellen, ablehnen) => {
            spaet = () => (ausgang === 'Erfolg' ? erfuellen([olga]) : ablehnen(new ApiError(500, 'x', undefined, 'zu spät')))
          })
        : Promise.resolve([kim]),
    )
    zeige()
    fireEvent.click(screen.getByRole('button', { name: 'weiter' }))
    expect(await screen.findByTestId('approver-3')).toBeInTheDocument()

    spaet()
    await Promise.resolve()

    await waitFor(() => expect(screen.queryByTestId('approver-1')).not.toBeInTheDocument())
    expect(screen.queryByText('zu spät')).not.toBeInTheDocument()
  })
})

describe('PublishApproversPage Ändern', () => {
  it('bietet weder Viewer noch Personen an, die schon auf der Liste stehen', async () => {
    mApprovers.listApprovers.mockResolvedValue([olga])
    zeige()

    await screen.findByTestId('approver-1')
    expect([...auswahl().options].map((o) => o.textContent)).toEqual([
      'Mitglied wählen',
      'Mika Member (mika@x.de)',
      'Kim Kundin (kim@x.de)',
    ])
  })

  it('setzt ein gewähltes Mitglied auf die Liste und zeigt den neuen Stand', async () => {
    mApprovers.listApprovers.mockResolvedValueOnce([]).mockResolvedValue([eintrag(2, 'Mika Member')])
    zeige()
    await screen.findByText(/Niemand ist festgelegt/)
    expect(hinzufuegen()).toBeDisabled()

    fireEvent.change(auswahl(), { target: { value: '2' } })
    fireEvent.click(hinzufuegen())

    expect(await screen.findByTestId('approver-2')).toBeInTheDocument()
    expect(mApprovers.addApprover).toHaveBeenCalledWith(5, 2)
    expect(auswahl().value).toBe('')
    expect(screen.queryByText(/Niemand ist festgelegt/)).not.toBeInTheDocument()
  })

  it('schickt ohne Auswahl nichts ab', async () => {
    zeige()

    fireEvent.submit(await screen.findByRole('form', { name: 'Person auf die Liste setzen' }))

    expect(mApprovers.addApprover).not.toHaveBeenCalled()
  })

  it('nimmt eine Person von der Liste', async () => {
    mApprovers.listApprovers.mockResolvedValueOnce([olga, kim]).mockResolvedValue([olga])
    zeige()

    fireEvent.click(await screen.findByRole('button', { name: 'Kim Kundin von der Liste nehmen' }))

    await waitFor(() => expect(screen.queryByTestId('approver-3')).not.toBeInTheDocument())
    expect(mApprovers.removeApprover).toHaveBeenCalledWith(5, 3)
  })

  it('sperrt beide Wege, solange eine Änderung läuft', async () => {
    let fertig: () => void = () => {}
    mApprovers.addApprover.mockReturnValue(new Promise((erfuellen) => { fertig = () => erfuellen(undefined) }))
    zeige()
    await screen.findByTestId('approver-1')

    fireEvent.change(auswahl(), { target: { value: '2' } })
    fireEvent.click(hinzufuegen())

    expect(hinzufuegen()).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Olga Owner von der Liste nehmen' })).toBeDisabled()
    fertig()
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Olga Owner von der Liste nehmen' })).toBeEnabled(),
    )
  })

  it.each([
    [400, 'Wer die Rolle Viewer hat, kann nicht auf die Liste der Freigabeberechtigten.'],
    [403, 'Keine Berechtigung für diese Projekt-Aktion'],
    [404, 'Die Person ist kein Mitglied des Projekts.'],
  ])('zeigt die Abweisung %i des Servers und behält die Auswahl', async (status, meldung) => {
    mApprovers.addApprover.mockRejectedValue(new ApiError(status, 'roh', undefined, meldung))
    zeige()
    await screen.findByTestId('approver-1')

    fireEvent.change(auswahl(), { target: { value: '2' } })
    fireEvent.click(hinzufuegen())

    expect(await screen.findByText(meldung)).toBeInTheDocument()
    expect(auswahl().value).toBe('2')
    expect(hinzufuegen()).toBeEnabled()
  })

  it('nennt ohne Server-Meldung einen eigenen Text und räumt ihn beim nächsten Versuch', async () => {
    mApprovers.removeApprover.mockRejectedValueOnce(new ApiError(403, '<html>'))
    mApprovers.addApprover.mockRejectedValueOnce(new ApiError(502, '<html>'))
    zeige()

    fireEvent.click(await screen.findByRole('button', { name: 'Olga Owner von der Liste nehmen' }))
    expect(await screen.findByText('Die Person ließ sich nicht von der Liste nehmen.')).toBeInTheDocument()

    fireEvent.change(auswahl(), { target: { value: '2' } })
    fireEvent.click(hinzufuegen())
    expect(await screen.findByText('Die Person ließ sich nicht auf die Liste setzen.')).toBeInTheDocument()
    expect(screen.queryByText('Die Person ließ sich nicht von der Liste nehmen.')).not.toBeInTheDocument()

    fireEvent.click(hinzufuegen())
    await waitFor(() =>
      expect(screen.queryByText('Die Person ließ sich nicht auf die Liste setzen.')).not.toBeInTheDocument(),
    )
  })

  it('unterscheidet eine gelungene Änderung von einem gescheiterten Nachladen', async () => {
    mApprovers.listApprovers.mockResolvedValueOnce([olga]).mockRejectedValue(new Error('offline'))
    zeige()

    fireEvent.click(await screen.findByRole('button', { name: 'Olga Owner von der Liste nehmen' }))

    expect(await screen.findByText('Die Liste ließ sich nicht laden.')).toBeInTheDocument()
  })

  it('sperrt in der „Ansicht als XY“ Hinzufügen und Entfernen', async () => {
    auth.vorschau = { kennung: 'vk-1' }
    mApprovers.listApprovers.mockResolvedValue([olga])
    zeige()

    await screen.findByTestId('approver-1')
    fireEvent.change(auswahl(), { target: { value: '2' } })
    const gesperrt = screen.getAllByRole('button', { name: 'Vorschau' })
    expect(gesperrt).toHaveLength(2)
    gesperrt.forEach((knopf) => expect(knopf).toBeDisabled())
  })
})

describe('PublishApproversPage auf Englisch', () => {
  it('beschriftet Liste und Formular auf Englisch', async () => {
    zeige('en')

    expect(await screen.findByRole('button', { name: 'Take Olga Owner off the list' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Approvers')
    expect(screen.getByRole('form', { name: 'Put a person on the list' })).toBeInTheDocument()
    expect(screen.getByLabelText('Member')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Add' })).toBeInTheDocument()
  })

  it('erklärt die leere Liste auf Englisch', async () => {
    mApprovers.listApprovers.mockResolvedValue([])
    zeige('en')

    expect(await screen.findByText(/Nobody has been named/)).toBeInTheDocument()
  })
})
