import Chip from '@mui/material/Chip'
import { useT } from '../i18n/SpracheContext'

/**
 * Marke eines Eintrags, den ein Zugang des Kits schrieb (Issue #2324, Plan #2310 E4): „Kit-Zugang ·
 * ‹Name des Zugangs›“. Der Aufrufer zeigt sie allein bei `kitZugang` — nie nach dem Anzeigenamen,
 * damit ein Mensch namens „Kit“ nichts vortäuscht. Gefüllt in der Leitfarbe und damit anders als
 * das Kennzeichen eines gewöhnlichen Zugangs, dessen Name frei wählbar ist.
 *
 * @param zugang Name des Zugangs; `null`, wenn keiner überliefert ist
 */
export function KitZugangMarke({ zugang }: Readonly<{ zugang: string | null }>) {
  const t = useT()
  return (
    <Chip
      data-testid="kit-zugang-marke"
      size="small"
      color="primary"
      label={t.KIT_MARKE.MARKE(zugang)}
      sx={{ height: 18, fontSize: '0.65rem' }}
    />
  )
}
