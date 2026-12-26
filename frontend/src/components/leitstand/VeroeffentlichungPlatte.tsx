import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import { useState, type ReactNode } from 'react'
import { apiErrorMessage } from '../../api/client'
import { publishOrdersApi, type PublishOrder, type PublishOrderConfirmation, type PublishOrderState } from '../../api/publishOrders'
import { formatierer } from '../../i18n/format'
import { useSprache, useT } from '../../i18n/SpracheContext'
import { kurzHash } from '../../lib/leitstand'
import { useJetzt } from '../../lib/useJetzt'
import { RAND } from '../../theme'
import { VorschauGesperrt } from '../VorschauGesperrt'
import { AngabenListe, KlassenMarke, Led, Platte } from './LeitstandBausteine'

/** Der Verfall wird je Minute nachgerechnet; danach verschwindet der Knopf auch ohne Neuladen. */
const TAKT_MS = 60_000

const MELDER = {
  open: 'bernst',
  confirmed: 'stahl',
  started: 'gruen',
  rejected: 'zinnob',
  expired: 'grau',
} as const satisfies Record<PublishOrderState, string>

/**
 * Ob `expiresAt` erreicht ist. Die Zeit steht wörtlich, wie das Kit sie geschickt hat; der Server
 * nimmt auch eine Region dahinter an (`…+01:00[Europe/Berlin]`), die `Date` nicht liest. Ein nicht
 * lesbarer Zeitpunkt gilt wie im Server als erreicht.
 */
function verfallen(expiresAt: string, jetzt: number): boolean {
  return !(jetzt < Date.parse(expiresAt.replace(/\[.*\]$/, '')))
}

/**
 * Die Platte „Veröffentlichung“ (Issue #2326, Plan #2310 E12, E14): die jüngsten
 * Veröffentlichungsaufträge mit Stand, Grund und Bestätigung und dem Knopf zum Bestätigen. Sie steht
 * im Board-Leitstand und, mit Projekt und Board je Eintrag, oben auf der mobilen Läufe-Seite. Ob eine
 * Bestätigung zählt, sagt der Server.
 *
 * <p>Im Board-Leitstand trägt sie unter den Einträgen die dauerhafte Zustimmung (Issue #2485, Plan
 * #2477 E11); mit ihr steht die Platte auch ohne Einträge. Ohne Zustimmung — auf der mobilen Seite
 * und bei einem fremden Board — steht ohne Einträge keine Platte.
 */
export function VeroeffentlichungPlatte({
  auftraege,
  neuLaden,
  mitOrt = false,
  zustimmung,
  auftraegeFehler = false,
}: Readonly<{
  auftraege: readonly PublishOrder[]
  /** Holt die Einträge neu; läuft nach jedem Klick, auch nach einem abgewiesenen. */
  neuLaden: () => Promise<void>
  /** Nennt je Eintrag Projekt und Board — dort, wo die Einträge aus mehreren Projekten kommen. */
  mitOrt?: boolean
  /** Der Baustein der dauerhaften Zustimmung oder die Meldung, dass sie sich nicht laden ließ. */
  zustimmung?: ReactNode
  /** Ob sich die Einträge nicht laden ließen; dann steht an ihrer Stelle die Meldung (E12). */
  auftraegeFehler?: boolean
}>) {
  const t = useT().LEITSTAND_VEROEFFENTLICHUNG
  const jetzt = useJetzt(TAKT_MS)
  const [laeuft, setLaeuft] = useState(false)
  const [fehler, setFehler] = useState<string | null>(null)

  const bestaetigen = async (id: string) => {
    setLaeuft(true)
    setFehler(null)
    let meldung: string | null = null
    try {
      await publishOrdersApi.confirm(id)
    } catch (e) {
      meldung = apiErrorMessage(e, t.BESTAETIGEN_FEHLER)
    }
    // Auch nach einer Abweisung: Dann hat sich der Eintrag meist inzwischen geändert.
    try {
      await neuLaden()
    } catch {
      meldung ??= t.NEU_LADEN_FEHLER
    }
    setFehler(meldung)
    setLaeuft(false)
  }

  if (auftraege.length === 0 && zustimmung === undefined) {
    return null
  }
  return (
    <Platte titel={t.TITEL}>
      {fehler && <Alert severity="error">{fehler}</Alert>}
      {auftraegeFehler ? (
        <Box sx={{ px: '16px', py: '14px' }}>
          <Alert severity="error">{t.LADEN_FEHLER}</Alert>
        </Box>
      ) : (
        auftraege.length > 0 && (
          // Spalten nach dem Platz der Platte, nicht des Fensters: Der mobile Rahmen bleibt auch dort schmal.
          <Box
            component="ul"
            sx={{ listStyle: 'none', m: 0, mt: '-1px', p: 0, display: 'grid', gridTemplateColumns: 'repeat(auto-fill,minmax(min(100%,340px),1fr))' }}
          >
            {auftraege.map((auftrag) => (
              <Eintrag
                key={auftrag.id}
                auftrag={auftrag}
                verfallszeitVorbei={verfallen(auftrag.expiresAt, jetzt)}
                mitOrt={mitOrt}
                gesperrt={laeuft}
                onBestaetigen={() => void bestaetigen(auftrag.id)}
              />
            ))}
          </Box>
        )
      )}
      {/* Wie bei der Liste: Steht nichts davor, deckt die Kopfzeile den oberen Rand ab; sonst fällt er in den Innenabstand davor. */}
      {zustimmung !== undefined && <Box sx={{ mt: '-1px' }}>{zustimmung}</Box>}
    </Platte>
  )
}

/** Ein Auftrag. Satz und Angaben sind Fremdtext des Kits und stehen als reiner Text (CLAUDE-security.md). */
function Eintrag({
  auftrag,
  verfallszeitVorbei,
  mitOrt,
  gesperrt,
  onBestaetigen,
}: Readonly<{
  auftrag: PublishOrder
  verfallszeitVorbei: boolean
  mitOrt: boolean
  gesperrt: boolean
  onBestaetigen: () => void
}>) {
  const t = useT().LEITSTAND_VEROEFFENTLICHUNG
  const { state, reason, text, confirmation, requestedOn } = auftrag
  const stand = kurzHash(auftrag.commit)
  const angabe = (begriff: string, wert: string) => ({ begriff, wert, nichtGemeldet: false })
  const angaben = [
    angabe(t.STAND, stand),
    angabe(t.LAUF, auftrag.runId),
    angabe(t.PRODUKTIONSZWEIG, auftrag.mergeProduction ? t.ZUSATZ_JA : t.ZUSATZ_NEIN),
    angabe(t.ANGELEGT_MIT, t.ZUGANG[auftrag.creatorAccess]),
    // Ein Kunde bekommt den Rechner nicht geliefert (E12); dann fehlt die Zeile.
    ...(requestedOn === undefined ? [] : [angabe(t.RECHNER, requestedOn)]),
  ]
  const bestaetigbar = (state === 'open' || state === 'confirmed') && !verfallszeitVorbei
  return (
    <Box
      component="li"
      sx={{ display: 'flex', flexDirection: 'column', gap: '8px', px: '16px', py: '14px', fontSize: 13, minWidth: 0, borderTop: 1, borderColor: RAND }}
    >
      <Box sx={{ display: 'flex', alignItems: 'center', flexWrap: 'wrap', gap: '8px' }}>
        <Led melder={MELDER[state]} />
        <KlassenMarke melder={MELDER[state]}>{t.ZUSTAND[state]}</KlassenMarke>
        {mitOrt && <Box component="span">{t.ORT(auftrag.projectName, auftrag.boardName)}</Box>}
      </Box>
      <AngabenListe zeilen={angaben} />
      {reason && <Box>{t.GRUND[reason]}</Box>}
      {text && <Box sx={{ color: 'text.secondary', whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{text}</Box>}
      {confirmation && <Bestaetigung bestaetigung={confirmation} />}
      {state === 'open' && verfallszeitVorbei && <Box>{t.FRIST_VORBEI}</Box>}
      {bestaetigbar && (
        <Box>
          <VorschauGesperrt>
            <Button
              size="small"
              variant="contained"
              disabled={gesperrt}
              aria-label={t.BESTAETIGEN_ARIA(stand, auftrag.runId)}
              onClick={onBestaetigen}
            >
              {t.BESTAETIGEN}
            </Button>
          </VorschauGesperrt>
        </Box>
      )}
    </Box>
  )
}

/** Wer bestätigt hat, wann und auf welchem Weg, und ob es jetzt zählt. */
function Bestaetigung({ bestaetigung }: Readonly<{ bestaetigung: PublishOrderConfirmation }>) {
  const t = useT().LEITSTAND_VEROEFFENTLICHUNG
  const { sprache } = useSprache()
  const zeit = formatierer(sprache).datumUhrzeit(bestaetigung.at)
  const weg = bestaetigung.typed ? t.WEG_GETIPPT : t.WEG[bestaetigung.access]
  return (
    <Box>
      <Box>{t.BESTAETIGT_VON(bestaetigung.name, zeit, weg)}</Box>
      <Box sx={{ fontWeight: bestaetigung.eligible ? 400 : 600 }}>{bestaetigung.eligible ? t.ZAEHLT : t.ZAEHLT_NICHT}</Box>
    </Box>
  )
}
