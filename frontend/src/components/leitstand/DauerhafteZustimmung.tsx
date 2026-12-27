import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Dialog from '@mui/material/Dialog'
import DialogActions from '@mui/material/DialogActions'
import DialogContent from '@mui/material/DialogContent'
import DialogTitle from '@mui/material/DialogTitle'
import { useId, useState } from 'react'
import { apiErrorMessage } from '../../api/client'
import {
  publishOrdersApi,
  type StandingConsent,
  type StandingConsentAccess,
  type StandingConsentHistoryEntry,
  type StandingConsentState,
} from '../../api/publishOrders'
import { formatierer } from '../../i18n/format'
import { useSprache, useT } from '../../i18n/SpracheContext'
import { RAND } from '../../theme'
import { dialogTitleSx } from '../dialogChromeSx'
import { VorschauGesperrt } from '../VorschauGesperrt'

type Handlung = 'zustimmen' | 'widerrufen'

/**
 * Die dauerhafte Zustimmung zum Veröffentlichen einer Tafel (Issue #2484, Plan #2477 E11 bis E14,
 * E16): wer wann auf welchem Weg zugestimmt hat und ob es zählt, die Knöpfe zum Zustimmen und
 * Widerrufen und der zugeklappte Verlauf. Der Baustein steht in der Platte „Veröffentlichung“; das
 * Laden liegt beim Aufrufer.
 *
 * <p>Wer was darf, sagt allein der Server (`mayConsent`, `mayRevoke`). Jeder Knopf öffnet erst einen
 * Dialog mit den Hinweisen; erst dessen Knopf schickt den Aufruf (E12). Namen sind Fremdtext und
 * stehen als reiner Text (CLAUDE-security.md).
 */
export function DauerhafteZustimmung({
  boardId,
  stand,
  neuLaden,
}: Readonly<{
  boardId: number
  stand: StandingConsentState
  /** Holt den Stand neu; läuft nach jedem gelungenen Zustimmen oder Widerrufen. */
  neuLaden: () => Promise<void>
}>) {
  const t = useT().LEITSTAND_ZUSTIMMUNG
  const titelId = useId()
  const verlaufId = useId()
  // Die Art bleibt nach dem Schließen stehen, damit der Dialog beim Ausblenden nicht umspringt.
  // Stryker disable next-line StringLiteral: gleichwertig — oeffnen setzt die Art, bevor der Dialog zum ersten Mal erscheint
  const [art, setArt] = useState<Handlung>('zustimmen')
  const [offen, setOffen] = useState(false)
  const [laeuft, setLaeuft] = useState(false)
  const [dialogFehler, setDialogFehler] = useState<string | null>(null)
  const [ladeFehler, setLadeFehler] = useState<string | null>(null)
  const [verlaufOffen, setVerlaufOffen] = useState(false)

  const { consent, history } = stand
  // Solange eine Zustimmung zählt, ändert ein zweites Zustimmen nichts; ohne Zustimmung gibt es nichts zu widerrufen.
  const zustimmbar = stand.mayConsent && !consent?.eligible
  const widerrufbar = stand.mayRevoke && consent !== null

  const oeffnen = (handlung: Handlung) => {
    setDialogFehler(null)
    setArt(handlung)
    setOffen(true)
  }

  const schliessen = () => {
    if (!laeuft) setOffen(false)
  }

  const absenden = async (handlung: Handlung) => {
    setLaeuft(true)
    setDialogFehler(null)
    try {
      if (handlung === 'zustimmen') {
        await publishOrdersApi.giveStandingConsent(boardId)
      } else {
        await publishOrdersApi.revokeStandingConsent(boardId)
      }
    } catch (e) {
      // Der Dialog bleibt offen und nennt den Fehler (E12).
      setDialogFehler(apiErrorMessage(e, handlung === 'zustimmen' ? t.ZUSTIMMEN_FEHLER : t.WIDERRUFEN_FEHLER))
      setLaeuft(false)
      return
    }
    setOffen(false)
    setLaeuft(false)
    try {
      await neuLaden()
      setLadeFehler(null)
    } catch {
      setLadeFehler(t.NEU_LADEN_FEHLER)
    }
  }

  return (
    <Box
      component="section"
      aria-labelledby={titelId}
      sx={{ display: 'flex', flexDirection: 'column', gap: '8px', px: '16px', py: '14px', fontSize: 13, borderTop: 1, borderColor: RAND }}
    >
      <Box id={titelId} sx={{ fontWeight: 600 }}>
        {t.TITEL}
      </Box>
      {ladeFehler && <Alert severity="error">{ladeFehler}</Alert>}
      {consent ? <Zustimmung zustimmung={consent} /> : <Box>{t.KEINE}</Box>}
      {(zustimmbar || widerrufbar) && (
        <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: '8px' }}>
          {zustimmbar && (
            <VorschauGesperrt>
              <Button size="small" variant="contained" onClick={() => oeffnen('zustimmen')}>
                {t.ZUSTIMMEN}
              </Button>
            </VorschauGesperrt>
          )}
          {widerrufbar && (
            <VorschauGesperrt>
              <Button
                size="small"
                variant="outlined"
                // Stryker disable next-line StringLiteral: gleichwertig — Dialog und Absenden nehmen jede Art außer 'zustimmen' als Widerruf
                onClick={() => oeffnen('widerrufen')}
              >
                {t.WIDERRUFEN}
              </Button>
            </VorschauGesperrt>
          )}
        </Box>
      )}
      {history.length > 0 && (
        <Box>
          <Button
            size="small"
            aria-expanded={verlaufOffen}
            aria-controls={verlaufOffen ? verlaufId : undefined}
            onClick={() => setVerlaufOffen((o) => !o)}
          >
            {verlaufOffen ? t.VERLAUF_VERBERGEN : t.VERLAUF_ZEIGEN(history.length)}
          </Button>
          {verlaufOffen && <Verlauf id={verlaufId} eintraege={history} />}
        </Box>
      )}
      <HandlungsDialog
        art={art}
        offen={offen}
        laeuft={laeuft}
        fehler={dialogFehler}
        onAbbrechen={schliessen}
        onAbsenden={(handlung) => void absenden(handlung)}
      />
    </Box>
  )
}

/** Name der Person; ein gelöschtes Konto liefert keinen (E14). */
function usePerson() {
  const t = useT().LEITSTAND_ZUSTIMMUNG
  return (name: string | null) => name ?? t.GELOESCHT
}

function useZeit() {
  const { sprache } = useSprache()
  return (wert: string) => formatierer(sprache).datumUhrzeit(wert)
}

/** Die aktuelle Zustimmung: Person, Zeitpunkt, Weg und ob sie zählt. */
function Zustimmung({ zustimmung }: Readonly<{ zustimmung: StandingConsent }>) {
  const t = useT().LEITSTAND_ZUSTIMMUNG
  const person = usePerson()
  const zeit = useZeit()
  return (
    <Box>
      <Box>{t.ZUGESTIMMT_VON(person(zustimmung.name), zeit(zustimmung.at), t.WEG[zustimmung.access])}</Box>
      <Box sx={{ fontWeight: zustimmung.eligible ? 400 : 600 }}>{zustimmung.eligible ? t.ZAEHLT : t.ZAEHLT_NICHT}</Box>
    </Box>
  )
}

/** Alle Einträge in der Reihenfolge des Servers, jüngster zuerst (E13). */
function Verlauf({ id, eintraege }: Readonly<{ id: string; eintraege: readonly StandingConsentHistoryEntry[] }>) {
  const t = useT().LEITSTAND_ZUSTIMMUNG
  return (
    <Box
      component="ul"
      id={id}
      aria-label={t.VERLAUF}
      sx={{ listStyle: 'none', m: 0, mt: '6px', p: 0, display: 'flex', flexDirection: 'column', gap: '6px' }}
    >
      {eintraege.map((eintrag) => (
        <VerlaufEintrag key={`${eintrag.at}-${eintrag.userId}`} eintrag={eintrag} />
      ))}
    </Box>
  )
}

function VerlaufEintrag({ eintrag }: Readonly<{ eintrag: StandingConsentHistoryEntry }>) {
  const t = useT().LEITSTAND_ZUSTIMMUNG
  const person = usePerson()
  const zeit = useZeit()
  const weg = (access: StandingConsentAccess | null) => (access === null ? null : t.WEG[access])
  const { end } = eintrag
  let ende: string
  if (end === null) {
    ende = t.BESTEHT
  } else if (end.reason === 'revoked') {
    ende = t.WIDERRUFEN_VON(person(end.name), zeit(end.at), weg(end.access))
  } else {
    ende = t.BEENDET(zeit(end.at), t.GRUND[end.reason])
  }
  return (
    <Box component="li" sx={{ borderLeft: 2, borderColor: RAND, pl: '8px' }}>
      <Box>{t.ZUGESTIMMT_VON(person(eintrag.name), zeit(eintrag.at), t.WEG[eintrag.access])}</Box>
      <Box sx={{ color: 'text.secondary' }}>{ende}</Box>
    </Box>
  )
}

/** Der Dialog vor dem Zustimmen oder Widerrufen mit seinen Hinweisen; Abbrechen ist vorgewählt. */
function HandlungsDialog({
  art,
  offen,
  laeuft,
  fehler,
  onAbbrechen,
  onAbsenden,
}: Readonly<{
  art: Handlung
  offen: boolean
  laeuft: boolean
  fehler: string | null
  onAbbrechen: () => void
  onAbsenden: (handlung: Handlung) => void
}>) {
  const alle = useT()
  const t = alle.LEITSTAND_ZUSTIMMUNG
  const titelId = useId()
  const zustimmen = art === 'zustimmen'
  const hinweise = zustimmen ? t.ZUSTIMMEN_HINWEISE : [t.WIDERRUFEN_HINWEIS]
  return (
    <Dialog open={offen} onClose={onAbbrechen} maxWidth="sm" fullWidth aria-labelledby={titelId}>
      <DialogTitle id={titelId} sx={dialogTitleSx}>
        {zustimmen ? t.ZUSTIMMEN_TITEL : t.WIDERRUFEN_TITEL}
      </DialogTitle>
      <DialogContent>
        <Box component="ul" sx={{ mt: 2, mb: fehler ? 2 : 0, pl: 3, display: 'flex', flexDirection: 'column', gap: 1 }}>
          {hinweise.map((hinweis) => (
            <li key={hinweis}>{hinweis}</li>
          ))}
        </Box>
        {fehler && <Alert severity="error">{fehler}</Alert>}
      </DialogContent>
      <DialogActions>
        <Button onClick={onAbbrechen} disabled={laeuft} autoFocus>
          {alle.ALLGEMEIN.ABBRECHEN}
        </Button>
        <Button variant="contained" disabled={laeuft} onClick={() => onAbsenden(art)}>
          {zustimmen ? t.ZUSTIMMEN_ABSENDEN : t.WIDERRUFEN_ABSENDEN}
        </Button>
      </DialogActions>
    </Dialog>
  )
}
