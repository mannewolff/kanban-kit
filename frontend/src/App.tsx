import { Suspense, lazy } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { Box, CircularProgress } from '@mui/material'
import { AppShell } from './components/AppShell'
import { LegacyDashboardRedirect } from './routes/LegacyDashboardRedirect'
import { LegacyEpicsRedirect } from './routes/LegacyEpicsRedirect'
import { LegacyIdeasRedirect } from './routes/LegacyIdeasRedirect'
import { ProtectedRoute } from './routes/ProtectedRoute'
import { StartRedirect } from './routes/StartRedirect'

// Route-Level Lazy Loading (CLAUDE-react.md Performance-Budget): jede Page wird als
// eigener Chunk geladen. AppShell/ProtectedRoute bleiben statisch (App-Shell).
const AcceptInvitationPage = lazy(() =>
  import('./pages/AcceptInvitationPage').then((m) => ({ default: m.AcceptInvitationPage })),
)
const AdminPage = lazy(() => import('./pages/AdminPage').then((m) => ({ default: m.AdminPage })))
const AdministrationPage = lazy(() =>
  import('./pages/AdministrationPage').then((m) => ({ default: m.AdministrationPage })),
)
const ApiUebersichtPage = lazy(() =>
  import('./pages/ApiUebersichtPage').then((m) => ({ default: m.ApiUebersichtPage })),
)
const BoardListPage = lazy(() =>
  import('./pages/BoardListPage').then((m) => ({ default: m.BoardListPage })),
)
const BoardPage = lazy(() => import('./pages/BoardPage').then((m) => ({ default: m.BoardPage })))
const LeitstandPage = lazy(() =>
  import('./pages/LeitstandPage').then((m) => ({ default: m.LeitstandPage })),
)
const BootstrapAdminPage = lazy(() =>
  import('./pages/BootstrapAdminPage').then((m) => ({ default: m.BootstrapAdminPage })),
)
const EpicsPage = lazy(() => import('./pages/EpicsPage').then((m) => ({ default: m.EpicsPage })))
const LinkLoginPage = lazy(() =>
  import('./pages/LinkLoginPage').then((m) => ({ default: m.LinkLoginPage })),
)
const KartenLinkRedirect = lazy(() =>
  import('./pages/KartenLinkPage').then((m) => ({ default: m.KartenLinkRedirect })),
)
// Die mobile Oberfläche lädt ihren Rahmen und ihre Seiten eigenständig (Plan #1989, E3).
const MobilRahmen = lazy(() => import('./pages/mobil/MobilRahmen').then((m) => ({ default: m.MobilRahmen })))
const MobilIdeePage = lazy(() =>
  import('./pages/mobil/MobilIdeePage').then((m) => ({ default: m.MobilIdeePage })),
)
const MobilLaeufePage = lazy(() =>
  import('./pages/mobil/MobilLaeufePage').then((m) => ({ default: m.MobilLaeufePage })),
)
const MobilLaufPage = lazy(() => import('./pages/mobil/MobilLaufPage').then((m) => ({ default: m.MobilLaufPage })))
const MobilEinstellungenPage = lazy(() =>
  import('./pages/mobil/MobilEinstellungenPage').then((m) => ({ default: m.MobilEinstellungenPage })),
)
const LoginPage = lazy(() => import('./pages/LoginPage').then((m) => ({ default: m.LoginPage })))
const NightRunPage = lazy(() => import('./pages/NightRunPage').then((m) => ({ default: m.NightRunPage })))
const ProjectBoardsPage = lazy(() =>
  import('./pages/ProjectBoardsPage').then((m) => ({ default: m.ProjectBoardsPage })),
)
const ProjectMembersPage = lazy(() =>
  import('./pages/ProjectMembersPage').then((m) => ({ default: m.ProjectMembersPage })),
)
const PublishApproversPage = lazy(() =>
  import('./pages/PublishApproversPage').then((m) => ({ default: m.PublishApproversPage })),
)
const ProjectsPage = lazy(() =>
  import('./pages/ProjectsPage').then((m) => ({ default: m.ProjectsPage })),
)
const PlattformLeitstandPage = lazy(() => import("./pages/PlattformLeitstandPage"))
const ProfilePage = lazy(() =>
  import('./pages/ProfilePage').then((m) => ({ default: m.ProfilePage })),
)
const RolesPage = lazy(() => import('./pages/RolesPage').then((m) => ({ default: m.RolesPage })))
const SignupPage = lazy(() => import('./pages/SignupPage').then((m) => ({ default: m.SignupPage })))

function PageFallback() {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: '40vh' }}>
      <CircularProgress />
    </Box>
  )
}

export function App() {
  return (
    <Suspense fallback={<PageFallback />}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/login/link" element={<LinkLoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
        {/* Entfallene Zurücksetzungs- und Bestätigungsseiten: alte Links aus Mails landen auf der Anmeldung (Plan #1801). */}
        <Route path="/verify" element={<Navigate to="/login" replace />} />
        <Route path="/forgot" element={<Navigate to="/login" replace />} />
        <Route path="/reset" element={<Navigate to="/login" replace />} />
        <Route element={<ProtectedRoute />}>
          {/* Schmale Oberfläche für das Handy, ohne AppShell und ohne Seitenleiste (Plan #1989, E3). */}
          <Route path="/mobil" element={<MobilRahmen />}>
            <Route index element={<MobilIdeePage />} />
            <Route path="/mobil/laeufe" element={<MobilLaeufePage />} />
            <Route path="/mobil/laeufe/:laufId" element={<MobilLaufPage />} />
            <Route path="/mobil/einstellungen" element={<MobilEinstellungenPage />} />
          </Route>
          <Route element={<AppShell />}>
            <Route path="/" element={<StartRedirect />} />
            <Route path="/projects" element={<ProjectsPage />} />
            <Route path="/plattform-leitstand" element={<PlattformLeitstandPage />} />
            <Route path="/projects/:projectId" element={<ProjectBoardsPage />} />
            {/* Alter Pfad der entfallenen Ideen-Seite: leitet auf das Projekt weiter (#1201). */}
            <Route path="/projects/:projectId/ideas" element={<LegacyIdeasRedirect />} />
            <Route path="/projects/:projectId/karten/:nummer" element={<KartenLinkRedirect />} />
            <Route path="/projects/:projectId/members" element={<ProjectMembersPage />} />
            <Route path="/projects/:projectId/publish-approvers" element={<PublishApproversPage />} />
            <Route path="/projects/:projectId/nachtlauf" element={<NightRunPage />} />
            <Route path="/boards/:boardId" element={<BoardPage />} />
            <Route path="/boards/:boardId/list" element={<BoardListPage />} />
            <Route path="/boards/:boardId/vorhaben" element={<EpicsPage />} />
            {/* Alter Pfad: leitet weiter, damit Lesezeichen und Doku-Verweise tragen. */}
            <Route path="/boards/:boardId/epics" element={<LegacyEpicsRedirect />} />
            <Route path="/boards/:boardId/leitstand" element={<LeitstandPage />} />
            <Route path="/boards/:boardId/dashboard" element={<LegacyDashboardRedirect />} />
            <Route path="/admin" element={<AdminPage />} />
            <Route path="/admin/bootstrap" element={<BootstrapAdminPage />} />
            <Route path="/roles" element={<RolesPage />} />
            <Route path="/profil" element={<ProfilePage />} />
            <Route path="/administration" element={<AdministrationPage />} />
            <Route path="/administration/api" element={<ApiUebersichtPage />} />
            <Route path="/invitations/accept" element={<AcceptInvitationPage />} />
          </Route>
        </Route>
      </Routes>
    </Suspense>
  )
}
