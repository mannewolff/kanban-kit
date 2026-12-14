import { render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import { authApi } from './api/auth'
import { boardsApi } from './api/boards'
import { ApiError } from './api/client'
import { membersApi } from './api/members'
import { mobilApi } from './api/mobil'
import { projectsApi } from './api/projects'
import { publishOrdersApi } from './api/publishOrders'
import { AuthProvider } from './auth/AuthContext'

vi.mock('./api/auth', () => ({
  authApi: { me: vi.fn(), requestCode: vi.fn(), verifyCode: vi.fn(), linkLogin: vi.fn(), logout: vi.fn() },
}))

vi.mock('./api/projects', () => ({ projectsApi: { list: vi.fn() } }))

vi.mock('./api/mobil', () => ({ mobilApi: { laeufe: vi.fn(), lauf: vi.fn() } }))

vi.mock('./api/boards', () => ({ boardsApi: { list: vi.fn(), get: vi.fn() } }))

vi.mock('./api/members', () => ({ membersApi: { list: vi.fn() } }))

vi.mock('./api/publishOrders', () => ({ publishOrdersApi: { listApprovers: vi.fn(), listMobile: vi.fn().mockResolvedValue([]) } }))

const mockedApi = authApi as unknown as {
  me: ReturnType<typeof vi.fn>
  linkLogin: ReturnType<typeof vi.fn>
}

function renderApp(pfad: string) {
  return render(
    <MemoryRouter initialEntries={[pfad]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('App-Routen der Anmeldung', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockedApi.me.mockRejectedValue(new Error('401'))
  })

  it.each(['/forgot', '/reset?token=alt', '/verify?token=alt'])('leitet den alten Pfad %s auf die Anmeldung', async (pfad) => {
    renderApp(pfad)
    expect(await screen.findByRole('button', { name: 'Code anfordern' }, { timeout: 5000 })).toBeInTheDocument()
    expect(mockedApi.linkLogin).not.toHaveBeenCalled()
  })

  it('lädt unter /login/link die Link-Seite und löst das Token ein', async () => {
    mockedApi.linkLogin.mockReturnValue(new Promise(() => {}))
    renderApp('/login/link?token=tok-9')
    expect(await screen.findByText('Anmeldung läuft …', undefined, { timeout: 5000 })).toBeInTheDocument()
    await waitFor(() => expect(mockedApi.linkLogin).toHaveBeenCalledWith('tok-9'))
    expect(screen.queryByRole('button', { name: 'Code anfordern' })).not.toBeInTheDocument()
  })
})

const ANGEMELDET = {
  userId: 1,
  email: 'a@b.de',
  displayName: 'A',
  platformRole: 'USER',
  memberships: [],
  colorScheme: 'SYSTEM',
  vorschau: null,
}

describe('App-Routen der mobilen Oberfläche', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(projectsApi.list).mockResolvedValue([])
  })

  it('öffnet /mobil im schmalen Rahmen ohne AppShell und führt ohne Board zu den Einstellungen', async () => {
    mockedApi.me.mockResolvedValue({
      userId: 1,
      email: 'a@b.de',
      displayName: 'A',
      platformRole: 'USER',
      memberships: [],
      colorScheme: 'SYSTEM',
      vorschau: null,
    })
    renderApp('/mobil')
    expect(await screen.findByRole('navigation', { name: 'Mobile Navigation' }, { timeout: 5000 })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Einstellungen' }, { timeout: 5000 })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Hauptnavigation' })).not.toBeInTheDocument()
  })

  it('öffnet /mobil/laeufe im schmalen Rahmen ohne AppShell', async () => {
    mockedApi.me.mockResolvedValue(ANGEMELDET)
    vi.mocked(mobilApi.laeufe).mockResolvedValue([])
    renderApp('/mobil/laeufe')
    expect(await screen.findByRole('heading', { name: 'Läufe' }, { timeout: 5000 })).toBeInTheDocument()
    expect(screen.getByRole('navigation', { name: 'Mobile Navigation' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Hauptnavigation' })).not.toBeInTheDocument()
  })

  it('öffnet /mobil/laeufe/:laufId im schmalen Rahmen ohne AppShell', async () => {
    mockedApi.me.mockResolvedValue(ANGEMELDET)
    vi.mocked(mobilApi.lauf).mockRejectedValue(new ApiError(404, 'Not Found'))
    renderApp('/mobil/laeufe/4711')
    expect(await screen.findByText('Lauf nicht gefunden.', undefined, { timeout: 5000 })).toBeInTheDocument()
    expect(mobilApi.lauf).toHaveBeenCalledWith(4711)
    expect(screen.getByRole('navigation', { name: 'Mobile Navigation' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Hauptnavigation' })).not.toBeInTheDocument()
  })

  it('führt /mobil/laeufe ohne Anmeldung zur Anmeldung', async () => {
    mockedApi.me.mockRejectedValue(new Error('401'))
    renderApp('/mobil/laeufe')
    expect(await screen.findByRole('button', { name: 'Code anfordern' }, { timeout: 5000 })).toBeInTheDocument()
    expect(mobilApi.laeufe).not.toHaveBeenCalled()
  })

  it('führt /mobil ohne Anmeldung zur Anmeldung', async () => {
    mockedApi.me.mockRejectedValue(new Error('401'))
    renderApp('/mobil')
    expect(await screen.findByRole('button', { name: 'Code anfordern' }, { timeout: 5000 })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Mobile Navigation' })).not.toBeInTheDocument()
  })
})

describe('App-Route der Freigabeberechtigten', () => {
  it('öffnet /projects/:projectId/publish-approvers mit dem Eintrag in der Navigation (Issue #2325)', async () => {
    vi.clearAllMocks()
    mockedApi.me.mockResolvedValue(ANGEMELDET)
    vi.mocked(boardsApi.list).mockResolvedValue([])
    vi.mocked(projectsApi.list).mockResolvedValue([{ id: 5, name: 'Team', role: 'VIEWER', createdAt: '' }])
    vi.mocked(membersApi.list).mockResolvedValue([])
    vi.mocked(publishOrdersApi.listApprovers).mockResolvedValue([])
    renderApp('/projects/5/publish-approvers')

    expect(await screen.findByText(/Niemand ist festgelegt/, undefined, { timeout: 5000 })).toBeInTheDocument()
    expect(publishOrdersApi.listApprovers).toHaveBeenCalledWith(5)
    expect(screen.getByRole('link', { name: 'Freigabeberechtigte' })).toHaveAttribute('aria-current', 'page')
  })
})
