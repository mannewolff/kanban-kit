import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Dialog from '@mui/material/Dialog'
import DialogActions from '@mui/material/DialogActions'
import DialogContent from '@mui/material/DialogContent'
import DialogContentText from '@mui/material/DialogContentText'
import DialogTitle from '@mui/material/DialogTitle'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import ContentCopyIcon from '@mui/icons-material/ContentCopy'
import { useState } from 'react'
import type { CreatedAccessToken, ZugangsArt } from '../api/accessTokens'
import { apiErrorMessage } from '../api/client'
import { useT } from '../i18n/SpracheContext'

/** Die Art eines Zugangs als eigene Zeile, gleich in allen Listen der Zugänge (Issue #2323). */
export function ZugangsArtZeile({ art }: Readonly<{ art: ZugangsArt }>) {
  const t = useT().ADMINISTRATION
  return (
    <Typography variant="caption" color="text.secondary" sx={{ display: 'block' }}>
      {t.ZUGANGSART_ZEILE(t.ZUGANGSART[art])}
    </Typography>
  )
}

/** Der Klartext eines neuen Zugangs, bis er geschlossen wird. Danach liefert ihn niemand mehr. */
export function ZugangKlartext({
  meldung,
  klartext,
  onSchliessen,
}: Readonly<{ meldung: string; klartext: string; onSchliessen: () => void }>) {
  const ta = useT().ADMINISTRATION
  const [kopiert, setKopiert] = useState(false)

  const kopieren = async () => {
    await navigator.clipboard.writeText(klartext)
    setKopiert(true)
  }

  return (
    <Alert
      severity="success"
      action={
        <Stack direction="row" spacing={0.5}>
          <Button
            color="inherit"
            size="small"
            aria-label={ta.TOKEN_KOPIEREN}
            startIcon={<ContentCopyIcon fontSize="small" />}
            onClick={() => void kopieren()}
          >
            {kopiert ? ta.KOPIERT : ta.KOPIEREN}
          </Button>
          <Button
            color="inherit"
            size="small"
            aria-label={ta.APP_ZUGANG.KLARTEXT_SCHLIESSEN}
            onClick={onSchliessen}
          >
            {ta.APP_ZUGANG.SCHLIESSEN}
          </Button>
        </Stack>
      }
    >
      <Typography variant="body2" sx={{ fontWeight: 600 }}>
        {meldung}
      </Typography>
      <Box
        component="code"
        aria-label={ta.TOKEN_KLARTEXT}
        sx={{ display: 'block', mt: 0.5, fontFamily: 'monospace', wordBreak: 'break-all' }}
      >
        {klartext}
      </Box>
    </Alert>
  )
}

/** Eine angefragte Änderung: was die Rückfrage zeigt und was sie nach dem Ja ausführt. */
export interface ZugangAktion {
  titel: string
  frage: string
  bestaetigen: string
  /** Liefert beim Anlegen und Erneuern den Klartext, beim Widerrufen `null`. */
  ausfuehren: () => Promise<CreatedAccessToken | null>
}

/**
 * Rückfrage vor jeder Änderung. Eine Abweisung bleibt im Dialog stehen, etwa die 409-Meldung mit dem
 * Inhaber; die Zeilen werden trotzdem neu geladen, weil sie dann veraltet sind.
 */
export function ZugangRueckfrage({
  aktion,
  onAbbrechen,
  onErledigt,
  onFehlgeschlagen,
}: Readonly<{
  aktion: ZugangAktion
  onAbbrechen: () => void
  onErledigt: (ergebnis: CreatedAccessToken | null) => void
  onFehlgeschlagen: () => void
}>) {
  const tg = useT()
  const t = tg.ADMINISTRATION.APP_ZUGANG
  const [fehler, setFehler] = useState<string | null>(null)
  const [laeuft, setLaeuft] = useState(false)

  const bestaetigen = async () => {
    setLaeuft(true)
    setFehler(null)
    try {
      onErledigt(await aktion.ausfuehren())
    } catch (e) {
      setFehler(apiErrorMessage(e, t.FEHLGESCHLAGEN))
      setLaeuft(false)
      onFehlgeschlagen()
    }
  }

  return (
    <Dialog open onClose={onAbbrechen} fullWidth maxWidth="sm">
      <DialogTitle>{aktion.titel}</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          {fehler && <Alert severity="error">{fehler}</Alert>}
          <DialogContentText>{aktion.frage}</DialogContentText>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onAbbrechen}>{tg.ALLGEMEIN.ABBRECHEN}</Button>
        <Button variant="contained" disabled={laeuft} onClick={() => void bestaetigen()}>
          {aktion.bestaetigen}
        </Button>
      </DialogActions>
    </Dialog>
  )
}
