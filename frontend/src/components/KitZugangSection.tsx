import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Chip from '@mui/material/Chip'
import Paper from '@mui/material/Paper'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { accessTokensApi, type CreatedAccessToken, type KitZugang } from '../api/accessTokens'
import { boardsApi } from '../api/boards'
import { apiErrorMessage } from '../api/client'
import { projectsApi, type Project } from '../api/projects'
import { useAuth } from '../auth/AuthContext'
import { formatierer } from '../i18n/format'
import { useSprache, useT } from '../i18n/SpracheContext'
import { useSnackbar } from './SnackbarProvider'
import {
  ZugangKlartext,
  ZugangRueckfrage,
  ZugangsArtZeile,
  type ZugangAktion,
} from './ZugangBausteine'

/** Ein Board, für das der Angemeldete einen Zugang des Kits anlegen darf. */
interface BoardWahl {
  projectId: number
  boardId: number
  ort: string
}

/** Ein Zugang samt dem Namen seines Projekts, den der Server nicht mitliefert. */
type KitZeile = KitZugang & { projectName: string }

/**
 * Zugänge des Kits (Issue #2323, Plan #2310): sichtbar nur, wenn der Angemeldete in mindestens einem
 * Projekt selbst Owner oder Admin ist. Das sagt `participationEditable`, nicht `role`: Ein
 * Plattform-Admin ohne Mitgliedschaft trägt dort die synthetische Rolle OWNER, der Server weist ihn
 * hier aber ab. In der „Ansicht als XY“ bleibt der Abschnitt weg, und es wird nichts geladen.
 */
export function KitZugangSection() {
  const { vorschau } = useAuth()
  const notify = useSnackbar()
  const ladenFehlgeschlagen = useT().ADMINISTRATION.KIT_ZUGANG.LADEN_FEHLGESCHLAGEN
  const [projekte, setProjekte] = useState<Project[]>([])

  useEffect(() => {
    if (vorschau) return
    projectsApi
      .list()
      .then((ps) => setProjekte(ps.filter((p) => p.participationEditable === true)))
      .catch((e: unknown) => notify(apiErrorMessage(e, ladenFehlgeschlagen), 'error'))
  }, [vorschau, notify, ladenFehlgeschlagen])

  if (vorschau || projekte.length === 0) {
    return null
  }
  return <KitZugaenge projekte={projekte} />
}

/**
 * Formular und Liste über alle verwalteten Projekte. Der Klartext steht nur im Zustand dieses
 * Abschnitts, bis er geschlossen wird; die Liste liefert ihn nie.
 */
function KitZugaenge({ projekte }: Readonly<{ projekte: Project[] }>) {
  const ta = useT().ADMINISTRATION
  const t = ta.KIT_ZUGANG
  const notify = useSnackbar()

  const [zugaenge, setZugaenge] = useState<KitZeile[] | null>(null)
  const [erzeugt, setErzeugt] = useState<CreatedAccessToken | null>(null)
  const [aktion, setAktion] = useState<ZugangAktion | null>(null)

  const ladenFehlgeschlagen = t.LADEN_FEHLGESCHLAGEN
  const laden = useCallback(() => {
    const jeProjekt = projekte.map(async (p) =>
      (await accessTokensApi.listKit(p.id)).map((z) => ({ ...z, projectName: p.name })),
    )
    Promise.all(jeProjekt)
      .then((listen) => setZugaenge(listen.flat()))
      .catch((e: unknown) => notify(apiErrorMessage(e, ladenFehlgeschlagen), 'error'))
  }, [projekte, notify, ladenFehlgeschlagen])

  useEffect(laden, [laden])

  const ort = (z: KitZeile) =>
    ta.APP_ZUGANG.ORT(z.projectName, z.boardName ?? t.BOARD_OHNE_NAMEN(z.boardId))

  const widerrufen = (z: KitZeile) =>
    setAktion({
      titel: t.WIDERRUFEN_TITEL,
      frage: t.WIDERRUFEN_FRAGE(z.name, ort(z)),
      bestaetigen: ta.APP_ZUGANG.WIDERRUFEN,
      ausfuehren: () => accessTokensApi.revokeKit(z.id).then(() => null),
    })

  return (
    <Paper variant="outlined" sx={{ p: 2 }}>
      <Stack spacing={1.5}>
        <Typography variant="h6" component="h2">
          {t.TITEL}
        </Typography>
        <Typography variant="body2" color="text.secondary">
          {t.HINWEIS}
        </Typography>

        <Anlegen
          projekte={projekte}
          onAngelegt={(neu) => {
            setErzeugt(neu)
            laden()
          }}
        />

        {erzeugt && (
          <ZugangKlartext
            key={erzeugt.id}
            meldung={t.ERZEUGT(erzeugt.name)}
            klartext={erzeugt.plaintext}
            onSchliessen={() => setErzeugt(null)}
          />
        )}

        {zugaenge?.length === 0 && (
          <Typography variant="body2" color="text.secondary">
            {t.KEINE}
          </Typography>
        )}

        {zugaenge !== null && zugaenge.length > 0 && (
          <Stack spacing={0.75}>
            {zugaenge.map((z) => (
              <Zeile key={z.id} zugang={z} ort={ort(z)} onWiderrufen={() => widerrufen(z)} />
            ))}
          </Stack>
        )}
      </Stack>

      {aktion && (
        <ZugangRueckfrage
          aktion={aktion}
          onAbbrechen={() => setAktion(null)}
          onErledigt={() => {
            setAktion(null)
            laden()
          }}
          onFehlgeschlagen={laden}
        />
      )}
    </Paper>
  )
}

/** Eine Zeile der Liste: Name, Board, Anlegedatum, Art und Zustand; widerrufen lässt sich nur ein aktiver. */
function Zeile({
  zugang,
  ort,
  onWiderrufen,
}: Readonly<{ zugang: KitZugang; ort: string; onWiderrufen: () => void }>) {
  const ta = useT().ADMINISTRATION
  const { sprache } = useSprache()
  const angelegt = ta.APP_ZUGANG.ANGELEGT_AM(formatierer(sprache).datum(zugang.createdAt))

  return (
    <Box
      sx={{
        display: 'flex',
        alignItems: 'center',
        flexWrap: 'wrap',
        gap: 1.5,
        border: 1,
        borderColor: 'divider',
        borderRadius: (theme) => `${theme.shape.borderRadius}px`,
        px: 1.5,
        py: 1,
      }}
    >
      <Box sx={{ flexGrow: 1, minWidth: 0 }}>
        <Typography variant="body2" sx={{ fontWeight: 500 }}>
          {zugang.name}
        </Typography>
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block' }}>
          {[ort, angelegt].join(ta.APP_ZUGANG.TRENNER)}
        </Typography>
        <ZugangsArtZeile art={zugang.art} />
      </Box>
      <Chip
        size="small"
        label={zugang.revoked ? ta.WIDERRUFEN : ta.AKTIV}
        color={zugang.revoked ? 'default' : 'success'}
        variant={zugang.revoked ? 'outlined' : 'filled'}
      />
      {!zugang.revoked && (
        <Button
          variant="outlined"
          size="small"
          aria-label={ta.KIT_ZUGANG.WIDERRUFEN_ARIA(zugang.name)}
          onClick={onWiderrufen}
        >
          {ta.APP_ZUGANG.WIDERRUFEN}
        </Button>
      )}
    </Box>
  )
}

/** Formular zum Anlegen: Board wählen, Namen vergeben. Eine Abweisung lässt die Eingaben stehen. */
function Anlegen({
  projekte,
  onAngelegt,
}: Readonly<{ projekte: Project[]; onAngelegt: (neu: CreatedAccessToken) => void }>) {
  const ta = useT().ADMINISTRATION
  const t = ta.KIT_ZUGANG
  const notify = useSnackbar()

  const [boards, setBoards] = useState<BoardWahl[]>([])
  const [boardId, setBoardId] = useState('')
  const [name, setName] = useState('')
  const [fehler, setFehler] = useState<string | null>(null)
  const [laeuft, setLaeuft] = useState(false)

  const ortText = ta.APP_ZUGANG.ORT
  const ladenFehlgeschlagen = t.LADEN_FEHLGESCHLAGEN
  useEffect(() => {
    const jeProjekt = projekte.map(async (p) =>
      (await boardsApi.list(p.id)).map((b) => ({
        projectId: p.id,
        boardId: b.id,
        ort: ortText(p.name, b.name),
      })),
    )
    Promise.all(jeProjekt)
      .then((listen) => setBoards(listen.flat()))
      .catch((e: unknown) => notify(apiErrorMessage(e, ladenFehlgeschlagen), 'error'))
  }, [projekte, notify, ortText, ladenFehlgeschlagen])

  const gewaehlt = boards.find((b) => String(b.boardId) === boardId)
  const gesperrt = gewaehlt === undefined || name.trim() === '' || laeuft

  const anlegen = async (e: FormEvent) => {
    e.preventDefault()
    if (gesperrt) return
    setLaeuft(true)
    setFehler(null)
    try {
      onAngelegt(
        await accessTokensApi.createKit(gewaehlt.projectId, gewaehlt.boardId, name.trim()),
      )
      setBoardId('')
      setName('')
    } catch (err) {
      setFehler(apiErrorMessage(err, ta.APP_ZUGANG.FEHLGESCHLAGEN))
    } finally {
      setLaeuft(false)
    }
  }

  return (
    <Stack
      component="form"
      spacing={1.5}
      aria-label={t.FORMULAR}
      onSubmit={(e) => void anlegen(e)}
    >
      {fehler && <Alert severity="error">{fehler}</Alert>}
      <TextField
        select
        label={ta.BOARD}
        value={boardId}
        onChange={(e) => setBoardId(e.target.value)}
        slotProps={{
          htmlInput: { 'aria-label': ta.BOARD },
          select: { native: true },
          inputLabel: { shrink: true },
        }}
        fullWidth
      >
        <option value="">{ta.BOARD_WAEHLEN}</option>
        {boards.map((b) => (
          <option key={b.boardId} value={b.boardId}>
            {b.ort}
          </option>
        ))}
      </TextField>
      <TextField
        label={ta.NAME}
        value={name}
        onChange={(e) => setName(e.target.value)}
        autoComplete="off"
        slotProps={{ htmlInput: { maxLength: 120, 'aria-label': ta.NAME } }}
        fullWidth
      />
      <Box>
        <Button type="submit" variant="contained" disabled={gesperrt}>
          {ta.APP_ZUGANG.ANLEGEN}
        </Button>
      </Box>
    </Stack>
  )
}
