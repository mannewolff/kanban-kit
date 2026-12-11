import Alert from '@mui/material/Alert'
import Button from '@mui/material/Button'
import CircularProgress from '@mui/material/CircularProgress'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
import { useEffect, useState, type FormEvent } from 'react'
import { useParams } from 'react-router-dom'
import { apiErrorMessage } from '../api/client'
import { membersApi, type Member } from '../api/members'
import { projectsApi, type Project } from '../api/projects'
import { publishOrdersApi, type PublishApprover } from '../api/publishOrders'
import { Breadcrumbs } from '../components/Breadcrumbs'
import { DataTable, type DataTableColumn } from '../components/DataTable'
import { VorschauGesperrt } from '../components/VorschauGesperrt'
import { useT } from '../i18n/SpracheContext'

/**
 * Die Freigabeberechtigten eines Projekts (Issue #2325, Plan #2310 E14): Jeder im Projekt sieht die
 * Liste, Owner und Admin mit eigener Rolle ändern sie. Auf diese Adresse verweist das Board das Kit.
 */
export function PublishApproversPage() {
  const { projectId } = useParams()
  const t = useT()
  const id = Number.parseInt(projectId ?? '', 10)
  if (!(id > 0)) {
    return <Alert severity="error">{t.ALLGEMEIN.UNGUELTIGE_PROJEKT_ID}</Alert>
  }
  // Der Schlüssel verwirft beim Projektwechsel Liste, Auswahl und Meldung des vorigen Projekts.
  return <Freigabeliste key={id} projectId={id} />
}

/** Was die Seite beim Öffnen lädt; `projekt` fehlt, wenn die Projektliste es nicht nennt. */
interface Stand {
  berechtigte: PublishApprover[]
  mitglieder: Member[]
  projekt: Project | undefined
}

function Freigabeliste({ projectId }: Readonly<{ projectId: number }>) {
  const t = useT()
  const tf = t.FREIGABEBERECHTIGTE
  const [stand, setStand] = useState<Stand | null>(null)
  const [fehler, setFehler] = useState<string | null>(null)
  const [laeuft, setLaeuft] = useState(false)

  const ladenFehlgeschlagen = tf.LADEN_FEHLGESCHLAGEN
  useEffect(() => {
    let aktiv = true
    Promise.all([publishOrdersApi.listApprovers(projectId), membersApi.list(projectId), projectsApi.list()])
      .then(([berechtigte, mitglieder, projekte]) => {
        if (aktiv) setStand({ berechtigte, mitglieder, projekt: projekte.find((p) => p.id === projectId) })
      })
      .catch((e: unknown) => {
        if (aktiv) setFehler(apiErrorMessage(e, ladenFehlgeschlagen))
      })
    return () => {
      aktiv = false
    }
  }, [projectId, ladenFehlgeschlagen])

  /** Führt eine Änderung aus und lädt die Liste neu; sagt, ob die Änderung selbst gelang. */
  const aendern = async (aktion: () => Promise<void>, fehlschlag: string): Promise<boolean> => {
    setLaeuft(true)
    setFehler(null)
    let geaendert = false
    try {
      await aktion()
      geaendert = true
      const berechtigte = await publishOrdersApi.listApprovers(projectId)
      setStand((alt) => alt && { ...alt, berechtigte })
    } catch (e) {
      setFehler(apiErrorMessage(e, geaendert ? ladenFehlgeschlagen : fehlschlag))
    } finally {
      setLaeuft(false)
    }
    return geaendert
  }

  // `participationEditable` statt `role`: Ein Plattform-Admin ohne eigene Rolle trägt dort die
  // synthetische Rolle OWNER, der Server weist seine Änderung aber ab.
  const verwaltet = stand?.projekt?.participationEditable === true
  const rollenNamen: Readonly<Record<string, string>> = t.ROLLEN.NAME
  const rolle = (userId: number) => {
    const wert = stand?.mitglieder.find((m) => m.userId === userId)?.role
    return wert ? (rollenNamen[wert] ?? wert) : tf.ROLLE_UNBEKANNT
  }

  const spalten: DataTableColumn<PublishApprover>[] = [
    { key: 'name', header: t.MITGLIEDER.SPALTE_NAME, render: (b) => b.displayName, defaultWidth: 240 },
    { key: 'role', header: t.ALLGEMEIN.ROLLE, render: (b) => rolle(b.userId), defaultWidth: 140 },
  ]
  if (verwaltet) {
    spalten.push({
      key: 'actions',
      header: t.MITGLIEDER.SPALTE_AKTIONEN,
      align: 'right',
      defaultWidth: 140,
      render: (b) => (
        <VorschauGesperrt>
          <Button
            size="small"
            color="error"
            disabled={laeuft}
            aria-label={tf.ENTFERNEN_ARIA(b.displayName)}
            onClick={() =>
              void aendern(() => publishOrdersApi.removeApprover(projectId, b.userId), tf.ENTFERNEN_FEHLER)
            }
          >
            {t.ALLGEMEIN.ENTFERNEN}
          </Button>
        </VorschauGesperrt>
      ),
    })
  }

  const projekt = stand?.projekt
  return (
    <Stack spacing={2}>
      <Breadcrumbs
        items={[
          { label: t.RAHMEN.NAV_PROJEKTE, to: '/projects' },
          ...(projekt ? [{ label: projekt.name, to: `/projects/${projectId}` }] : []),
          { label: t.RAHMEN.NAV_FREIGABEBERECHTIGTE },
        ]}
      />
      <Typography variant="body2" color="text.secondary">
        {tf.HINWEIS}
      </Typography>

      {fehler && <Alert severity="error">{fehler}</Alert>}
      {!stand && !fehler && <CircularProgress aria-label={tf.LAEDT} />}

      {stand && verwaltet && (
        <Hinzufuegen
          waehlbar={stand.mitglieder.filter(
            (m) => m.role !== 'VIEWER' && !stand.berechtigte.some((b) => b.userId === m.userId),
          )}
          gesperrt={laeuft}
          onHinzufuegen={(userId) =>
            aendern(() => publishOrdersApi.addApprover(projectId, userId), tf.HINZUFUEGEN_FEHLER)
          }
        />
      )}

      {stand?.berechtigte.length === 0 && <Alert severity="info">{tf.LEER}</Alert>}
      {stand && stand.berechtigte.length > 0 && (
        <DataTable
          columns={spalten}
          rows={stand.berechtigte}
          getRowKey={(b) => b.userId}
          getRowTestId={(b) => `approver-${b.userId}`}
          storageKey="publish-approvers"
        />
      )}
    </Stack>
  )
}

/** Auswahl eines Mitglieds für die Liste. Eine Abweisung lässt die Auswahl stehen. */
function Hinzufuegen({
  waehlbar,
  gesperrt,
  onHinzufuegen,
}: Readonly<{ waehlbar: Member[]; gesperrt: boolean; onHinzufuegen: (userId: number) => Promise<boolean> }>) {
  const tf = useT().FREIGABEBERECHTIGTE
  const [auswahl, setAuswahl] = useState('')
  const nichtBereit = gesperrt || auswahl === ''

  const absenden = async (e: FormEvent) => {
    e.preventDefault()
    if (nichtBereit) return
    if (await onHinzufuegen(Number(auswahl))) setAuswahl('')
  }

  return (
    <Stack
      component="form"
      direction="row"
      spacing={1}
      alignItems="center"
      aria-label={tf.FORMULAR}
      onSubmit={(e: FormEvent) => void absenden(e)}
    >
      <TextField
        select
        size="small"
        label={tf.MITGLIED}
        value={auswahl}
        onChange={(e) => setAuswahl(e.target.value)}
        slotProps={{
          htmlInput: { 'aria-label': tf.MITGLIED },
          select: { native: true },
          inputLabel: { shrink: true },
        }}
        sx={{ minWidth: 260 }}
      >
        <option value="">{tf.MITGLIED_WAEHLEN}</option>
        {waehlbar.map((m) => (
          <option key={m.userId} value={m.userId}>
            {tf.MITGLIED_EINTRAG(m.displayName, m.email)}
          </option>
        ))}
      </TextField>
      <VorschauGesperrt>
        <Button type="submit" variant="contained" disabled={nichtBereit}>
          {tf.HINZUFUEGEN}
        </Button>
      </VorschauGesperrt>
    </Stack>
  )
}
