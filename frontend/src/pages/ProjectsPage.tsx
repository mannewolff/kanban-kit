import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Checkbox from '@mui/material/Checkbox'
import Chip from '@mui/material/Chip'
import Dialog from '@mui/material/Dialog'
import DialogActions from '@mui/material/DialogActions'
import DialogContent from '@mui/material/DialogContent'
import DialogContentText from '@mui/material/DialogContentText'
import DialogTitle from '@mui/material/DialogTitle'
import FormControlLabel from '@mui/material/FormControlLabel'
import IconButton from '@mui/material/IconButton'
import Link from '@mui/material/Link'
import Paper from '@mui/material/Paper'
import Stack from '@mui/material/Stack'
import Switch from '@mui/material/Switch'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline'
import EditOutlinedIcon from '@mui/icons-material/EditOutlined'
import { useEffect, useState } from 'react'
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom'
import { benachrichtigungenApi } from '../api/benachrichtigungen'
import { ApiError, apiErrorMessage } from '../api/client'
import { projectsApi, type Project } from '../api/projects'
import { canManageProject, isPlatformAdmin } from '../lib/roles'
import { useAuth } from '../auth/AuthContext'
import { useSnackbar } from '../components/SnackbarProvider'
import { VorschauGesperrt } from '../components/VorschauGesperrt'
import { useEditMode } from '../lib/EditModeContext'
import { formatierer } from '../i18n/format'
import { useSprache, useT } from '../i18n/SpracheContext'
import type { Sprache } from '../i18n/woerterbuch'
import { SURFACE_HOVER_SHADOW } from '../theme'

const ROLE_CHIP: Record<string, 'primary' | 'info' | 'default'> = {
  OWNER: 'primary',
  ADMIN: 'info',
}

function formatDate(iso: string, sprache: Sprache): string {
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? '' : formatierer(sprache).datum(d)
}

/**
 * Der Mail-Schalter eines Projekts (Issue #2083, Plan #2070 E15). Hängt nur im Dialog, sein Stand
 * wird darum erst beim Öffnen gelesen; scheitert das Schalten, springt er zurück.
 */
function ProjektMailSchalter({ projectId }: Readonly<{ projectId: number }>) {
  const t = useT()
  const notify = useSnackbar()
  const [an, setAn] = useState<boolean | null>(null)
  const [ladenFehlgeschlagen, setLadenFehlgeschlagen] = useState(false)

  useEffect(() => {
    benachrichtigungenApi.projektschalter(projectId).then(
      (schalter) => setAn(schalter.an),
      () => setLadenFehlgeschlagen(true),
    )
  }, [projectId])

  const schalte = async (neu: boolean) => {
    setAn(neu)
    try {
      await benachrichtigungenApi.schalteProjekt(projectId, neu)
    } catch (e) {
      setAn(!neu)
      notify(apiErrorMessage(e, t.ALLGEMEIN.SPEICHERN_FEHLGESCHLAGEN), 'error')
    }
  }

  if (ladenFehlgeschlagen) {
    return <Alert severity="error" sx={{ mt: 2 }}>{t.PROFIL.MAIL_LADEN_FEHLGESCHLAGEN}</Alert>
  }

  return (
    <FormControlLabel
      sx={{ mt: 1, display: 'block' }}
      control={
        <Switch
          slotProps={{ input: { role: 'switch' } }}
          disabled={an === null}
          checked={an === true}
          onChange={(e) => void schalte(e.target.checked)}
        />
      }
      label={t.PROJEKTE.MAIL_SCHALTER}
    />
  )
}

export function ProjectsPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { user } = useAuth()
  const { editMode } = useEditMode()
  const notify = useSnackbar()
  const t = useT()
  const { sprache } = useSprache()
  const admin = isPlatformAdmin(user)
  const [projects, setProjects] = useState<Project[]>([])
  const [name, setName] = useState('')
  const [ownerEmail, setOwnerEmail] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [confirmDelete, setConfirmDelete] = useState<Project | null>(null)
  const [renameProject, setRenameProject] = useState<Project | null>(null)
  const [renameValue, setRenameValue] = useState('')
  const [renameError, setRenameError] = useState<string | null>(null)
  // Nächste Kartennummer: mit dem effektiven Wert aus dem Backend vorbelegt (nächste logische
  // Nummer); nextOriginal merkt sich den geladenen Wert, damit nur bei echter Änderung ein PUT geht.
  const [nextValue, setNextValue] = useState('')
  const [nextOriginal, setNextOriginal] = useState('')

  const reload = () => projectsApi.list().then(setProjects)

  const openRename = (project: Project) => {
    setRenameProject(project)
    setRenameValue(project.name)
    setRenameError(null)
    setNextValue('')
    setNextOriginal('')
    void projectsApi.nextCardNumber(project.id).then((r) => {
      setNextValue(String(r.nextCardNumber))
      setNextOriginal(String(r.nextCardNumber))
    })
  }
  /** Wer Name und Kartennummer aendern darf — OWNER oder Plattform-Admin, wie bisher. */
  const darfProjektVerwalten = (project: Project) => canManageProject(project.role, admin)

  /**
   * Schaltet die Teilnahme und uebernimmt den zurueckgegebenen Wert (AK 15).
   *
   * Der Server antwortet mit der aktualisierten Sicht, also wird sie eingesetzt statt geraten — ein
   * optimistisch gesetzter Haken staende sonst auch dann, wenn der Aufruf scheitert.
   */
  const handleTeilnahme = async (project: Project, teilnehmend: boolean) => {
    try {
      const aktualisiert = await projectsApi.setDashboardParticipation(project.id, teilnehmend)
      setRenameProject(aktualisiert)
      setProjects((vorher) => vorher.map((p) => (p.id === aktualisiert.id ? aktualisiert : p)))
    } catch {
      setRenameError(t.PROJEKTE.TEILNAHME_FEHLER)
    }
  }

  const closeRename = () => {
    setRenameProject(null)
    setRenameError(null)
  }
  // Kein Nullable-Guard nötig: der Speichern-Button existiert nur im Dialog, der ausschließlich
  // bei gesetztem renameProject gemountet ist; bei leerem renameValue ist er zusätzlich disabled.
  const handleRename = async (project: Project) => {
    try {
      await projectsApi.rename(project.id, renameValue.trim())
    } catch {
      setRenameError(t.PROJEKTE.UMBENENNEN_FEHLER)
      return
    }
    // Nur bei geänderter, gültiger Startnummer setzen. Ein zu kleiner Wert (≤ höchste vergebene
    // Nummer) liefert 400 → verständliche Meldung.
    if (nextValue.trim() !== nextOriginal && Number(nextValue) >= 1) {
      try {
        await projectsApi.setNextCardNumber(project.id, Number(nextValue))
      } catch (e) {
        setRenameError(apiErrorMessage(e, t.PROJEKTE.NUMMER_ZU_KLEIN))
        return
      }
    }
    notify(t.PROJEKTE.GESPEICHERT, 'success')
    closeRename()
    await reload()
  }

  useEffect(() => {
    void projectsApi.list().then((ps) => {
      setProjects(ps)
      // Bei genau einem Projekt direkt zur Boardauswahl — aber nur beim Erst-Aufruf (key 'default')
      // oder in der Auto-Routing-Kette. Bewusste Navigation (Sidebar/Zurück = Push) zeigt die Liste.
      const auto = location.key === 'default' || (location.state as { autoRoute?: boolean } | null)?.autoRoute
      if (ps.length === 1 && auto) {
        void navigate(`/projects/${ps[0].id}`, { replace: true, state: { autoRoute: true } })
      }
    })
    // Nur beim Mount laden: location/navigate bewusst aus den Deps ausgelassen, damit der
    // Single-Projekt-Auto-Redirect nicht bei jeder Navigation neu feuert.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const handleCreate = async (event: React.FormEvent) => {
    event.preventDefault()
    if (!name.trim() || !ownerEmail.trim()) {
      return
    }
    setError(null)
    try {
      await projectsApi.create(name.trim(), ownerEmail.trim())
      setName('')
      setOwnerEmail('')
      await reload()
    } catch (e) {
      if (e instanceof ApiError && e.status === 400) {
        setError(t.PROJEKTE.OWNER_UNBEKANNT)
      } else if (e instanceof ApiError && e.status === 403) {
        setError(t.PROJEKTE.NUR_ADMINS)
      } else {
        setError(t.PROJEKTE.ANLEGEN_FEHLER)
      }
    }
  }

  const handleDelete = async (id: number) => {
    try {
      await projectsApi.remove(id)
    } catch (e) {
      notify(apiErrorMessage(e, t.PROJEKTE.LOESCHEN_FEHLER), 'error')
      return
    }
    setConfirmDelete(null)
    try {
      await reload()
    } catch (e) {
      // Geloescht ist geloescht — nur das Nachladen der Liste ist gescheitert.
      notify(apiErrorMessage(e, t.PROJEKTE.GELOESCHT_LISTE_FEHLER), 'error')
    }
  }

  return (
    <Box>
      <Typography variant="h5" gutterBottom>
        {t.RAHMEN.NAV_PROJEKTE}
      </Typography>

      {admin && (
        <Box component="form" onSubmit={handleCreate} sx={{ mb: 3 }}>
          <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
            <TextField size="small" label={t.PROJEKTE.NEUES_PROJEKT} value={name} onChange={(e) => setName(e.target.value)} />
            <TextField size="small" type="email" label={t.PROJEKTE.OWNER_EMAIL} value={ownerEmail}
              onChange={(e) => setOwnerEmail(e.target.value)} />
            <VorschauGesperrt>
              <Button type="submit" variant="contained">
                {t.ALLGEMEIN.ANLEGEN}
              </Button>
            </VorschauGesperrt>
          </Stack>
          {error && <Alert severity="error" sx={{ mt: 1 }}>{error}</Alert>}
        </Box>
      )}

      {projects.length === 0 ? (
        <Typography color="text.secondary">
          {admin ? t.PROJEKTE.LEER_ADMIN : t.PROJEKTE.LEER}
        </Typography>
      ) : (
        <Stack spacing={1}>
          {projects.map((project) => (
            <Paper
              key={project.id}
              variant="outlined"
              // autoRoute mitgeben, damit die Board-Ebene bei genau einem Board direkt durchroutet —
              // auch wenn der Nutzer mehrere Projekte hat und das Projekt manuell anwählt.
              onClick={() => navigate(`/projects/${project.id}`, { state: { autoRoute: true } })}
              sx={{
                px: 2,
                py: 1.5,
                width: '100%',
                cursor: 'pointer',
                display: 'flex',
                alignItems: 'center',
                gap: 1.5,
                transition: 'box-shadow 150ms, border-color 150ms',
                '&:hover': { boxShadow: SURFACE_HOVER_SHADOW, borderColor: 'primary.main' },
              }}
            >
              <Typography variant="subtitle1" sx={{ fontWeight: 600, flexGrow: 1, minWidth: 0 }}>
                {/* Tastaturweg zum Projekt (Issue #1307): Der Name ist ein echter Link, die Fläche
                    behält ihren Klick. stopPropagation, damit der Klick nicht doppelt navigiert. */}
                <Link
                  component={RouterLink}
                  to={`/projects/${project.id}`}
                  state={{ autoRoute: true }}
                  underline="none"
                  color="inherit"
                  onClick={(e) => e.stopPropagation()}
                >
                  {project.name}
                </Link>
              </Typography>
              <Chip label={project.role} size="small" color={ROLE_CHIP[project.role] ?? 'default'} />
              {formatDate(project.createdAt, sprache) && (
                <Typography variant="caption" color="text.secondary" sx={{ minWidth: 72, textAlign: 'right' }}>
                  {formatDate(project.createdAt, sprache)}
                </Typography>
              )}
              {/* AK 15: Ein Projekt-ADMIN darf die Teilnahme schalten, kaeme ueber
                  canManageProject aber nie an den Dialog — das Stift-Symbol oeffnet ihn. */}
              {(canManageProject(project.role, admin) || project.participationEditable === true) &&
                editMode && (
                <VorschauGesperrt>
                  <IconButton
                    size="small"
                    aria-label={t.PROJEKTE.UMBENENNEN_ARIA(project.name)}
                    onClick={(e) => {
                      e.stopPropagation()
                      openRename(project)
                    }}
                  >
                    <EditOutlinedIcon fontSize="small" />
                  </IconButton>
                </VorschauGesperrt>
              )}
              {admin && editMode && (
                <VorschauGesperrt>
                  <IconButton
                    size="small"
                    aria-label={t.PROJEKTE.LOESCHEN_ARIA(project.name)}
                    onClick={(e) => {
                      e.stopPropagation()
                      setConfirmDelete(project)
                    }}
                  >
                    <DeleteOutlineIcon fontSize="small" />
                  </IconButton>
                </VorschauGesperrt>
              )}
            </Paper>
          ))}
        </Stack>
      )}

      <Dialog open={confirmDelete !== null} onClose={() => setConfirmDelete(null)}>
        <DialogTitle>{t.PROJEKTE.LOESCHEN_TITEL}</DialogTitle>
        <DialogContent>
          <DialogContentText>
            {t.PROJEKTE.LOESCHEN_TEXT(confirmDelete?.name ?? '')}
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmDelete(null)}>{t.ALLGEMEIN.ABBRECHEN}</Button>
          <Button color="error" onClick={() => { if (confirmDelete) void handleDelete(confirmDelete.id) }}>
            {t.ALLGEMEIN.LOESCHEN}
          </Button>
        </DialogActions>
      </Dialog>

      {renameProject && (
        <Dialog open onClose={closeRename}>
          <DialogTitle>{t.PROJEKTE.UMBENENNEN_TITEL}</DialogTitle>
          <DialogContent>
            {renameError && <Alert severity="error" sx={{ mb: 2 }}>{renameError}</Alert>}
            {darfProjektVerwalten(renameProject) && (
              <>
                <TextField
                  autoFocus
                  fullWidth
                  label={t.PROJEKTE.PROJEKTNAME}
                  value={renameValue}
                  onChange={(e) => setRenameValue(e.target.value)}
                  sx={{ mt: 1 }}
                  slotProps={{ htmlInput: { 'aria-label': t.PROJEKTE.NEUER_PROJEKTNAME } }}
                />
                <TextField
                  fullWidth
                  type="number"
                  label={t.PROJEKTE.NAECHSTE_NUMMER}
                  value={nextValue}
                  onChange={(e) => setNextValue(e.target.value)}
                  helperText={t.PROJEKTE.NAECHSTE_NUMMER_HILFE}
                  sx={{ mt: 2 }}
                  slotProps={{ htmlInput: { 'aria-label': t.PROJEKTE.NAECHSTE_NUMMER, min: 1 } }}
                />
              </>
            )}
            {/* AK 15/16: Nur wer echtes Mitglied als OWNER oder ADMIN ist, darf die Teilnahme
                schalten. Ob das gilt, sagt der Server — aus `role` ist es nicht ablesbar. */}
            {renameProject.participationEditable === true && (
              <FormControlLabel
                sx={{ mt: 2, display: 'block' }}
                control={
                  <Checkbox
                    checked={renameProject.dashboardParticipation === true}
                    onChange={(e) => void handleTeilnahme(renameProject, e.target.checked)}
                  />
                }
                label={t.PROJEKTE.TEILNAHME}
              />
            )}
            {renameProject.participationEditable === true && <ProjektMailSchalter projectId={renameProject.id} />}
          </DialogContent>
          <DialogActions>
            <Button onClick={closeRename}>{t.ALLGEMEIN.ABBRECHEN}</Button>
            <Button
              variant="contained"
              disabled={!renameValue.trim()}
              onClick={() => void handleRename(renameProject)}
            >
              {t.ALLGEMEIN.SPEICHERN}
            </Button>
          </DialogActions>
        </Dialog>
      )}
    </Box>
  )
}
