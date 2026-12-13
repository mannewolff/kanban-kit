import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { matchPath, Outlet, useLocation, useParams } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import appQuelle from './App.tsx?raw'
import { authApi, type Me } from './api/auth'
import { cardsApi, type CardByNumber } from './api/cards'
import { AuthProvider } from './auth/AuthContext'
import { AppRouter } from './routes/AppRouter'

/**
 * Hält fest, welche Adresse auf welche Seite führt (Plan #2357, E5). Die Tests laufen in `AppRouter`
 * und am echten Verlauf des Browsers, damit sie die ausgelieferte Router-Einstellung prüfen. Echt
 * laufen Anmeldung, Anmeldelink, Kartenlink und die Dateien unter `routes/`; alle übrigen Seiten sind
 * Platzhalter, die zeigen, wo man gelandet ist.
 */
const { platzhalter, rahmen } = vi.hoisted(() => {
  const seite = (name: string) =>
    function Platzhalter() {
      const { pathname, search, hash } = useLocation()
      const parameter = useParams()
      return (
        <output aria-label="Seite">
          {JSON.stringify({ seite: name, adresse: pathname + search + hash, parameter })}
        </output>
      )
    }
  return {
    platzhalter: (name: string) => ({ [name]: seite(name), default: seite(name) }),
    rahmen: (name: string) => ({ [name]: () => <Outlet /> }),
  }
})

vi.mock('./components/AppShell', () => rahmen('AppShell'))
vi.mock('./pages/mobil/MobilRahmen', () => rahmen('MobilRahmen'))
vi.mock('./pages/mobil/MobilIdeePage', () => platzhalter('MobilIdeePage'))
vi.mock('./pages/mobil/MobilLaeufePage', () => platzhalter('MobilLaeufePage'))
vi.mock('./pages/mobil/MobilLaufPage', () => platzhalter('MobilLaufPage'))
vi.mock('./pages/mobil/MobilEinstellungenPage', () => platzhalter('MobilEinstellungenPage'))
vi.mock('./pages/AcceptInvitationPage', () => platzhalter('AcceptInvitationPage'))
vi.mock('./pages/AdminPage', () => platzhalter('AdminPage'))
vi.mock('./pages/AdministrationPage', () => platzhalter('AdministrationPage'))
vi.mock('./pages/ApiUebersichtPage', () => platzhalter('ApiUebersichtPage'))
vi.mock('./pages/BoardListPage', () => platzhalter('BoardListPage'))
vi.mock('./pages/BoardPage', () => platzhalter('BoardPage'))
vi.mock('./pages/BootstrapAdminPage', () => platzhalter('BootstrapAdminPage'))
vi.mock('./pages/EpicsPage', () => platzhalter('EpicsPage'))
vi.mock('./pages/LeitstandPage', () => platzhalter('LeitstandPage'))
vi.mock('./pages/NightRunPage', () => platzhalter('NightRunPage'))
vi.mock('./pages/PlattformLeitstandPage', () => platzhalter('PlattformLeitstandPage'))
vi.mock('./pages/ProfilePage', () => platzhalter('ProfilePage'))
vi.mock('./pages/ProjectBoardsPage', () => platzhalter('ProjectBoardsPage'))
vi.mock('./pages/ProjectMembersPage', () => platzhalter('ProjectMembersPage'))
vi.mock('./pages/ProjectsPage', () => platzhalter('ProjectsPage'))
vi.mock('./pages/PublishApproversPage', () => platzhalter('PublishApproversPage'))
vi.mock('./pages/RolesPage', () => platzhalter('RolesPage'))
vi.mock('./pages/SignupPage', () => platzhalter('SignupPage'))

vi.mock('./api/auth', () => ({
  authApi: { me: vi.fn(), requestCode: vi.fn(), verifyCode: vi.fn(), linkLogin: vi.fn(), logout: vi.fn() },
}))
vi.mock('./api/cards', () => ({ cardsApi: { byNumber: vi.fn() } }))

const ANGEMELDET: Me = {
  userId: 1,
  email: 'a@b.de',
  displayName: 'A',
  platformRole: 'USER',
  memberships: [],
  colorScheme: 'SYSTEM',
  vorschau: null,
}
const PLATTFORM_ADMIN: Me = { ...ANGEMELDET, platformRole: 'ADMIN' }

/** Das Board, auf dem die Karte 7 des Projekts 9 liegt. */
const BOARD_DER_KARTE = 42

interface Ziel {
  seite: string
  adresse: string
  parameter: Record<string, string>
}

/** Öffnet die Adresse wie ein Lesezeichen oder ein Link aus einer E-Mail. */
function oeffne(adresse: string) {
  window.history.pushState(null, '', adresse)
  return render(
    <AppRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
    </AppRouter>,
  )
}

/** Die Adresse, die der Browser gerade anzeigt. */
const adresszeile = () => window.location.pathname + window.location.search + window.location.hash

/** Wartet, bis die Seite erscheint, und prüft Seite, Parameter und Adresszeile. */
async function erwarteZiel({ seite, adresse, parameter }: Ziel) {
  if (seite === 'LoginPage') {
    expect(await screen.findByRole('button', { name: 'Code anfordern' })).toBeInTheDocument()
  } else if (seite === 'LinkLoginPage') {
    expect(await screen.findByText('Anmeldung läuft …')).toBeInTheDocument()
  } else {
    await waitFor(() =>
      expect(JSON.parse(screen.getByRole('status', { name: 'Seite' }).textContent)).toEqual({
        seite,
        adresse,
        parameter,
      }),
    )
  }
  expect(adresszeile()).toBe(adresse)
}

const meldeAnMitCode = async () => {
  await userEvent.type(await screen.findByLabelText(/E-Mail/), 'a@b.de')
  await userEvent.click(screen.getByRole('button', { name: 'Code anfordern' }))
  await userEvent.type(await screen.findByLabelText(/Code/), '123456')
  await userEvent.click(screen.getByRole('button', { name: 'Anmelden' }))
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(authApi.me).mockResolvedValue(ANGEMELDET)
  vi.mocked(authApi.linkLogin).mockReturnValue(new Promise(() => {}))
  vi.mocked(cardsApi.byNumber).mockResolvedValue({ boardId: BOARD_DER_KARTE } as CardByNumber)
})

/**
 * Jede Route aus `App.tsx`: aufgerufene Adresse → Seite, Parameter und die Adresse danach. Ohne
 * `ziel` bleibt die aufgerufene Adresse stehen; mit `ziel` leitet die Route weiter.
 */
const ADRESSEN: {
  route: string
  aufruf: string
  seite: string
  ziel?: string
  parameter?: Record<string, string>
}[] = [
  { route: '/login', aufruf: '/login', seite: 'LoginPage' },
  { route: '/login/link', aufruf: '/login/link?token=tok-9', seite: 'LinkLoginPage' },
  { route: '/signup', aufruf: '/signup', seite: 'SignupPage' },
  { route: '/verify', aufruf: '/verify?token=alt', seite: 'LoginPage', ziel: '/login' },
  { route: '/forgot', aufruf: '/forgot', seite: 'LoginPage', ziel: '/login' },
  { route: '/reset', aufruf: '/reset?token=alt', seite: 'LoginPage', ziel: '/login' },
  { route: '/mobil', aufruf: '/mobil', seite: 'MobilIdeePage' },
  { route: '/mobil/laeufe', aufruf: '/mobil/laeufe', seite: 'MobilLaeufePage' },
  {
    route: '/mobil/laeufe/:laufId',
    aufruf: '/mobil/laeufe/4711',
    seite: 'MobilLaufPage',
    parameter: { laufId: '4711' },
  },
  { route: '/mobil/einstellungen', aufruf: '/mobil/einstellungen', seite: 'MobilEinstellungenPage' },
  { route: '/', aufruf: '/', seite: 'ProjectsPage', ziel: '/projects' },
  { route: '/projects', aufruf: '/projects', seite: 'ProjectsPage' },
  { route: '/plattform-leitstand', aufruf: '/plattform-leitstand', seite: 'PlattformLeitstandPage' },
  {
    route: '/projects/:projectId',
    aufruf: '/projects/5',
    seite: 'ProjectBoardsPage',
    parameter: { projectId: '5' },
  },
  {
    route: '/projects/:projectId/ideas',
    aufruf: '/projects/5/ideas?filter=x#abschnitt',
    seite: 'ProjectBoardsPage',
    ziel: '/projects/5?filter=x#abschnitt',
    parameter: { projectId: '5' },
  },
  {
    route: '/projects/:projectId/karten/:nummer',
    aufruf: '/projects/9/karten/7',
    seite: 'BoardPage',
    ziel: '/boards/42?karte=7',
    parameter: { boardId: '42' },
  },
  {
    route: '/projects/:projectId/members',
    aufruf: '/projects/5/members',
    seite: 'ProjectMembersPage',
    parameter: { projectId: '5' },
  },
  {
    route: '/projects/:projectId/publish-approvers',
    aufruf: '/projects/5/publish-approvers',
    seite: 'PublishApproversPage',
    parameter: { projectId: '5' },
  },
  {
    route: '/projects/:projectId/nachtlauf',
    aufruf: '/projects/5/nachtlauf',
    seite: 'NightRunPage',
    parameter: { projectId: '5' },
  },
  {
    route: '/boards/:boardId',
    aufruf: '/boards/7?karte=3',
    seite: 'BoardPage',
    parameter: { boardId: '7' },
  },
  {
    route: '/boards/:boardId/list',
    aufruf: '/boards/7/list',
    seite: 'BoardListPage',
    parameter: { boardId: '7' },
  },
  {
    route: '/boards/:boardId/vorhaben',
    aufruf: '/boards/7/vorhaben',
    seite: 'EpicsPage',
    parameter: { boardId: '7' },
  },
  {
    route: '/boards/:boardId/epics',
    aufruf: '/boards/7/epics?filter=x#abschnitt',
    seite: 'EpicsPage',
    ziel: '/boards/7/vorhaben?filter=x#abschnitt',
    parameter: { boardId: '7' },
  },
  {
    route: '/boards/:boardId/leitstand',
    aufruf: '/boards/7/leitstand',
    seite: 'LeitstandPage',
    parameter: { boardId: '7' },
  },
  {
    route: '/boards/:boardId/dashboard',
    aufruf: '/boards/7/dashboard?filter=x#abschnitt',
    seite: 'LeitstandPage',
    ziel: '/boards/7/leitstand?filter=x#abschnitt',
    parameter: { boardId: '7' },
  },
  { route: '/admin', aufruf: '/admin', seite: 'AdminPage' },
  { route: '/admin/bootstrap', aufruf: '/admin/bootstrap', seite: 'BootstrapAdminPage' },
  { route: '/roles', aufruf: '/roles', seite: 'RolesPage' },
  { route: '/profil', aufruf: '/profil', seite: 'ProfilePage' },
  { route: '/administration', aufruf: '/administration', seite: 'AdministrationPage' },
  { route: '/administration/api', aufruf: '/administration/api', seite: 'ApiUebersichtPage' },
  {
    route: '/invitations/accept',
    aufruf: '/invitations/accept?token=einladung-1',
    seite: 'AcceptInvitationPage',
  },
]

describe('Adressen der Oberfläche', () => {
  it('führt in der Tabelle genau die Routen aus App.tsx', () => {
    const routen = [...appQuelle.matchAll(/<Route\s+path="([^"]+)"/g)].map(([, pfad]) => pfad)
    // Eine anders geschriebene Pfadangabe entginge dem Muster und damit der Tabelle.
    expect(routen).toHaveLength([...appQuelle.matchAll(/\bpath=/g)].length)

    expect(ADRESSEN.map(({ route }) => route).sort()).toEqual([...routen].sort())
  })

  it.each(ADRESSEN)('$aufruf öffnet $seite', async ({ route, aufruf, seite, ziel, parameter }) => {
    // Die Zeile prüft wirklich ihre eigene Route.
    expect(matchPath(route, new URL(aufruf, window.location.origin).pathname)).not.toBeNull()

    oeffne(aufruf)

    await erwarteZiel({ seite, adresse: ziel ?? aufruf, parameter: parameter ?? {} })
  })

  it('führt einen Plattform-Admin von der Startadresse auf den Plattform-Leitstand', async () => {
    vi.mocked(authApi.me).mockResolvedValue(PLATTFORM_ADMIN)
    oeffne('/')

    await erwarteZiel({ seite: 'PlattformLeitstandPage', adresse: '/plattform-leitstand', parameter: {} })
  })

  it.each(ADRESSEN.filter(({ ziel }) => ziel != null))(
    '$aufruf hinterlässt keinen eigenen Schritt im Verlauf',
    async ({ aufruf, seite, ziel = '', parameter = {} }) => {
      window.history.pushState(null, '', '/signup')
      oeffne(aufruf)
      await erwarteZiel({ seite, adresse: ziel, parameter })

      window.history.back()

      await erwarteZiel({ seite: 'SignupPage', adresse: '/signup', parameter: {} })
    },
  )
})

describe('Randfälle der Adressen', () => {
  it.each<{ fall: string; aufruf: string; seite: string; parameter: Record<string, string> }>([
    { fall: 'Schrägstrich am Ende', aufruf: '/projects/', seite: 'ProjectsPage', parameter: {} },
    {
      fall: 'Schrägstrich am Ende nach einem Parameter',
      aufruf: '/boards/7/',
      seite: 'BoardPage',
      parameter: { boardId: '7' },
    },
    { fall: 'Großschreibung', aufruf: '/PROJECTS/5', seite: 'ProjectBoardsPage', parameter: { projectId: '5' } },
    {
      fall: 'kodierte Zeichen',
      aufruf: '/projects/%C3%BC%20b',
      seite: 'ProjectBoardsPage',
      parameter: { projectId: 'ü b' },
    },
    {
      fall: 'kodierter Schrägstrich',
      aufruf: '/projects/a%2Fb',
      seite: 'ProjectBoardsPage',
      parameter: { projectId: 'a/b' },
    },
  ])('$fall: $aufruf öffnet $seite', async ({ aufruf, seite, parameter }) => {
    oeffne(aufruf)

    await erwarteZiel({ seite, adresse: aufruf, parameter })
  })

  it('zeigt unter einer unbekannten Adresse keine Seite und lässt die Adresse stehen', async () => {
    // Der Router meldet die fehlende Route auf der Konsole; hier zählt nur, was zu sehen ist.
    const warnung = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const { container } = oeffne('/gibt-es-nicht')
    await waitFor(() => expect(authApi.me).toHaveBeenCalled())

    expect(container).toBeEmptyDOMElement()
    expect(adresszeile()).toBe('/gibt-es-nicht')
    warnung.mockRestore()
  })
})

describe('Wege über die Anmeldung', () => {
  it.each([
    { wer: 'ein Mitglied', konto: ANGEMELDET, seite: 'ProjectsPage', adresse: '/projects' },
    {
      wer: 'ein Plattform-Admin',
      konto: PLATTFORM_ADMIN,
      seite: 'PlattformLeitstandPage',
      adresse: '/plattform-leitstand',
    },
  ])('Anmeldelink: $wer landet auf $adresse, der Link bleibt nicht im Verlauf', async ({ konto, seite, adresse }) => {
    vi.mocked(authApi.me).mockRejectedValue(new Error('401'))
    // Wie im Browser: Erst steht fest, dass niemand angemeldet ist, dann antwortet das Einlösen.
    let einloesen: (konto: Me) => void = () => {}
    vi.mocked(authApi.linkLogin).mockReturnValue(
      new Promise((fertig) => {
        einloesen = fertig
      }),
    )
    window.history.pushState(null, '', '/signup')

    oeffne('/login/link?token=tok-9')
    await erwarteZiel({ seite: 'LinkLoginPage', adresse: '/login/link?token=tok-9', parameter: {} })
    await waitFor(() => expect(authApi.linkLogin).toHaveBeenCalled())
    await act(async () => einloesen(konto))

    await erwarteZiel({ seite, adresse, parameter: {} })
    expect(vi.mocked(authApi.linkLogin).mock.calls).toEqual([['tok-9']])

    window.history.back()
    await erwarteZiel({ seite: 'SignupPage', adresse: '/signup', parameter: {} })
  })

  it('Einladung aus einer E-Mail: führt nach der Anmeldung samt Token auf die Einladung', async () => {
    vi.mocked(authApi.me).mockRejectedValue(new Error('401'))
    vi.mocked(authApi.verifyCode).mockResolvedValue(ANGEMELDET)
    oeffne('/invitations/accept?token=einladung-1')

    await meldeAnMitCode()

    await erwarteZiel({
      seite: 'AcceptInvitationPage',
      adresse: '/invitations/accept?token=einladung-1',
      parameter: {},
    })
  })

  it('Szenario: Ein alter Link auf eine Karte funktioniert weiter', async () => {
    oeffne('/projects/9/karten/7')

    await erwarteZiel({
      seite: 'BoardPage',
      adresse: `/boards/${BOARD_DER_KARTE}?karte=7`,
      parameter: { boardId: String(BOARD_DER_KARTE) },
    })
    expect(cardsApi.byNumber).toHaveBeenCalledWith(9, 7)
  })

  it('Szenario: Anmeldung führt zum gewünschten Ziel', async () => {
    vi.mocked(authApi.me).mockRejectedValue(new Error('401'))
    vi.mocked(authApi.verifyCode).mockResolvedValue(ANGEMELDET)
    oeffne('/boards/7')
    await erwarteZiel({ seite: 'LoginPage', adresse: '/login', parameter: {} })

    await meldeAnMitCode()

    await erwarteZiel({ seite: 'BoardPage', adresse: '/boards/7', parameter: { boardId: '7' } })
    expect(authApi.verifyCode).toHaveBeenCalledWith('a@b.de', '123456')
  })
})
