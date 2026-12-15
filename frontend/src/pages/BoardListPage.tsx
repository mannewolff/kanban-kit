import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Chip from '@mui/material/Chip'
import IconButton from '@mui/material/IconButton'
import ListItemIcon from '@mui/material/ListItemIcon'
import ListItemText from '@mui/material/ListItemText'
import Menu from '@mui/material/Menu'
import MenuItem from '@mui/material/MenuItem'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Tooltip from '@mui/material/Tooltip'
import Typography from '@mui/material/Typography'
import type { SxProps, Theme } from '@mui/material/styles'
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward'
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward'
import CheckBoxOutlineBlankOutlinedIcon from '@mui/icons-material/CheckBoxOutlineBlankOutlined'
import CheckBoxOutlinedIcon from '@mui/icons-material/CheckBoxOutlined'
import DragIndicatorIcon from '@mui/icons-material/DragIndicator'
import RestoreOutlinedIcon from '@mui/icons-material/RestoreOutlined'
import { useEffect, useMemo, useRef, useState, type ReactElement } from 'react'
import { useParams } from 'react-router-dom'
import { boardsApi, type Board } from '../api/boards'
import { Breadcrumbs } from '../components/Breadcrumbs'
import { cardsApi, type Card } from '../api/cards'
import { apiErrorMessage } from '../api/client'
import { epicsApi, type Epic } from '../api/epics'
import { artAusTitel, useKitNamen } from '../api/kitNamen'
import { labelsApi, type Label } from '../api/labels'
import { membersApi, type Member } from '../api/members'
import { CardDetailModal } from '../components/CardDetailModal'
import { useSnackbar } from '../components/SnackbarProvider'
import { EpicBadge } from '../components/EpicBadge'
import { LabelErklaerung, LabelErklaerungInfo } from '../components/LabelErklaerung'
import { ablagePosition, activeCardsInColumn } from '../lib/boardOps'
import { epicOfCard } from '../lib/cardEpic'
import { effektivDone } from '../lib/columnMeta'
import { epicToCard } from '../lib/epicToCard'
import { clampExcerptWidth, EXCERPT_DEFAULT_PCT, stripMarkdown } from '../lib/listExcerpt'
import { nextSortState, sortCards, type ColumnKey, type SortState } from '../lib/listSort'
import { useBoardEvents } from '../lib/useBoardEvents'
import { useBoardRole } from '../lib/useBoardRole'
import { useAuth } from '../auth/AuthContext'
import { VorschauGesperrt } from '../components/VorschauGesperrt'
import { useProjectName } from '../lib/useProjectName'
import { useTabletQuer } from '../lib/tabletQuer'
import { useFingerZiehen, type FingerZiehen, type FingerZiel } from '../lib/useFingerZiehen'
import { formatDueDate, isOverdue } from '../lib/dueDate'
import { ARCHIVED_STATUS_COLOR, statusColors } from '../lib/statusColors'
import {
  ETIKETT,
  GRUND_TIEF,
  KUPFER,
  KUPFER_SCHIMMER,
  LED_RING,
  MELDER,
  NUT,
  PANEL_RADIUS,
  PLATTE,
  PLATTE_FUSS,
  PLATTE_HOCH,
  RAND,
  SCHATTEN_NUTE,
  SCHATTEN_PLATTE,
  SCHATTEN_TASTE,
  SCHRIFT_ANZEIGE,
  TABELLENZIFFERN,
  TEXT_SCHWACH,
  ZAHL,
} from '../theme'
import { epicColor } from '../lib/epicMeta'
import { ablageflaecheSx, FINGER_GRIFF_SX, PLATZHALTER_SX } from '../components/boardSurfaceSx'
import { useSprache, useT } from '../i18n/SpracheContext'

const ARCHIVED = 'archived'
type FilterKey = number | typeof ARCHIVED

/**
 * Die Kartenarten der Filtertasten in ihrer Reihenfolge (Issue #2299). `SONSTIGE` fasst jede
 * andere Art (`TASK`, `MENSCH`, `INTAKE`) und Karten ohne Präfix; die Präfixe selbst kennt allein das
 * Namen-Register (`artAusTitel`, Issue #2045).
 */
const KARTENARTEN = ['IDEE', 'FACHLICH', 'PLAN', 'SONSTIGE'] as const
type Kartenart = (typeof KARTENARTEN)[number]
const KARTENART_TEXT = { IDEE: 'IDEEN', FACHLICH: 'FACHPLAENE', PLAN: 'PLAENE', SONSTIGE: 'SONSTIGE' } as const

/** Breiten der Spalten; die Beschriftungen stehen im Wörterbuch unter `LISTE.SPALTE`. */
const COLUMN_META: Record<ColumnKey, { sx: SxProps<Theme> }> = {
  number: { sx: { flexShrink: 0, width: 48 } },
  status: { sx: { flexShrink: 0, width: 108 } },
  epic: { sx: { flexShrink: 0, width: 76 } },
  title: { sx: { flex: 1, minWidth: 0 } },
  excerpt: { sx: { flex: '0 0 30%', minWidth: 0 } },
}
const DEFAULT_ORDER: ColumnKey[] = ['number', 'status', 'epic', 'title', 'excerpt']
const ALL_KEYS = new Set<ColumnKey>(DEFAULT_ORDER)

/** Ob eine Kennung aus dem Fingerzug ein Spaltenschlüssel ist — die Zeilenfläche ist keiner. */
function istSpaltenSchluessel(kennung: string): kennung is ColumnKey {
  return (ALL_KEYS as ReadonlySet<string>).has(kennung)
}

/**
 * Kennung der Zeilenfläche für den Fingerzug (Plan #1707, E12). Der Hook sucht die Ablage über
 * `data-spalte-id`; die Spaltenköpfe tragen dort ihren Schlüssel, die Zeilenfläche diese Kennung.
 */
const ZEILEN_FLAECHE = 'zeilen'

/** Stand des Fingerzugs für das Element `id`, solange er läuft; sonst `undefined`. */
function laufenderZug(zug: FingerZiehen, id: string): string | undefined {
  return zug.gezogenId === id ? zug.zustand : undefined
}

/** Kennung unter dem Finger, solange gezogen wird; sonst `null`. */
function zielKennung(zug: FingerZiehen): string | null {
  return zug.zustand === 'zieht' ? (zug.ziel?.spalteId ?? null) : null
}

/** Ein Wert, den es nur im Tablet-Modus gibt — am Desktop bleibt das Attribut weg (E2). */
function nurImTablet<T>(tablet: boolean, wert: T): T | undefined {
  return tablet ? wert : undefined
}

/** Die Zeile, vor der die gezogene per Finger landet; gezählt ohne die gezogene, wie der Hook zählt. */
function zeileVorAblage(zug: FingerZiehen, angezeigt: readonly Card[]): number | undefined {
  const ziel = zug.zustand === 'zieht' ? zug.ziel : null
  if (ziel?.spalteId !== ZEILEN_FLAECHE) return undefined
  return angezeigt.filter((c) => String(c.id) !== zug.gezogenId).at(ziel.index)?.id
}

function filterKey(boardId: number): string {
  return `manban.listFilters.${boardId}`
}
// Spaltenreihenfolge und Beschreibungsbreite gelten global (Issue #432): Wer die Beschreibung
// einmal nach vorne zieht, will sie auf jedem Board vorne haben. Der Spalten-FILTER bleibt dagegen
// board-gebunden — welche Spalten es gibt, unterscheidet sich je Board.
const COLUMN_KEY = 'manban.listColumns'
/** Gruppierung der Liste (#980): nach Vorhaben — der Standard, ausdrücklich gewünscht — oder keine. */
const GRUPPIERUNG_KEY = 'manban.listGruppierung'
type Gruppierung = 'vorhaben' | 'keine'

function readGruppierung(): Gruppierung {
  try {
    return localStorage.getItem(GRUPPIERUNG_KEY) === 'keine' ? 'keine' : 'vorhaben'
  } catch {
    return 'vorhaben'
  }
}

/** Filtertaste der Werkzeugleiste (Entwurf `.chip`, Z. 812–826). */
const chipSx = (aktiv: boolean): SxProps<Theme> => ({
  height: 26,
  borderRadius: '6px',
  fontSize: 11.5,
  fontWeight: 500,
  color: aktiv ? 'text.primary' : 'text.secondary',
  border: `1px solid ${aktiv ? RAND : 'transparent'}`,
  bgcolor: 'transparent',
  ...(aktiv && { background: `linear-gradient(180deg, ${PLATTE_HOCH}, ${PLATTE})`, boxShadow: SCHATTEN_TASTE }),
  '&&:hover': { bgcolor: aktiv ? PLATTE : 'transparent' },
  '& .MuiChip-label': { px: '10px' },
})

/** Eingelassene Gruppe von Filtertasten (Entwurf `.chip-gruppe`). */
const CHIP_GRUPPE_SX = {
  display: 'inline-flex',
  flexWrap: 'wrap',
  gap: '3px',
  p: '3px',
  bgcolor: NUT,
  border: `1px solid ${RAND}`,
  borderRadius: '9px',
  boxShadow: SCHATTEN_NUTE,
} as const
const EXCERPT_KEY = 'manban.listExcerptWidth'
/** Alt-Schlüssel aus der Zeit, als beide Einstellungen pro Board gespeichert wurden. */
const LEGACY_VIEW_KEY = /^manban\.(listColumns|listExcerptWidth)\.\d+$/

/**
 * Entfernt die board-gebundenen Alt-Schlüssel. Bewusst ohne Migration: Sie müsste willkürlich
 * festlegen, welches Board gewinnt — die Einstellung wird einmal auf Standard zurückgesetzt.
 */
function purgeLegacyViewKeys(): void {
  try {
    const stale: string[] = []
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i)
      if (k !== null && LEGACY_VIEW_KEY.test(k)) stale.push(k)
    }
    stale.forEach((k) => localStorage.removeItem(k))
  } catch {
    // localStorage nicht verfügbar — dann gibt es auch nichts aufzuräumen.
  }
}

function readExcerptWidth(): number {
  try {
    const raw = localStorage.getItem(EXCERPT_KEY)
    return raw == null ? EXCERPT_DEFAULT_PCT : clampExcerptWidth(Number.parseFloat(raw))
  } catch {
    return EXCERPT_DEFAULT_PCT
  }
}

/** Liest die gespeicherte Spaltenreihenfolge; unbekannte Keys raus, fehlende hinten anfügen. */
function readColumnOrder(): ColumnKey[] {
  try {
    const raw = localStorage.getItem(COLUMN_KEY)
    if (!raw) return DEFAULT_ORDER
    const stored = (JSON.parse(raw) as string[]).filter((k): k is ColumnKey => ALL_KEYS.has(k as ColumnKey))
    const missing = DEFAULT_ORDER.filter((k) => !stored.includes(k))
    return [...stored, ...missing]
  } catch {
    return DEFAULT_ORDER
  }
}

/**
 * Label-Filter der Werkzeugleiste als Checkbox-Menü wie „Labels“ in der Mehrfachauswahl des Boards
 * (BulkActionBar, Issue #1346): eine Taste statt einer Taste je Label, damit die Leiste Platz für
 * weitere Filter behält.
 */
function LabelFilterMenue({
  labels,
  gewaehlt,
  onToggle,
}: Readonly<{ labels: Label[]; gewaehlt: Set<number>; onToggle: (labelId: number) => void }>) {
  const t = useT()
  const [anker, setAnker] = useState<HTMLElement | null>(null)
  return (
    <Box sx={CHIP_GRUPPE_SX}>
      <Chip
        label={gewaehlt.size === 0 ? t.LISTE.LABELS : t.LISTE.LABELS_ZAHL(gewaehlt.size)}
        aria-label={t.LISTE.LABEL_FILTER}
        aria-haspopup="menu"
        aria-expanded={anker !== null}
        onClick={(e) => setAnker(e.currentTarget)}
        size="small"
        sx={chipSx(gewaehlt.size > 0)}
      />
      <Menu anchorEl={anker} open={anker !== null} onClose={() => setAnker(null)}>
        {labels.map((label) => {
          const aktiv = gewaehlt.has(label.id)
          const Zeichen = aktiv ? CheckBoxOutlinedIcon : CheckBoxOutlineBlankOutlinedIcon
          // Die Erklärung eines Systemlabels hängt rechts am Menüpunkt; sein Fokus bleibt beim Menü
          // (Plan #1668, E6), sodass sie bei den Pfeiltasten erscheint wie beim Darüberfahren. Auf dem
          // Tablet quer wählt Antippen den Eintrag, die Erklärung öffnet das Info-Symbol (Plan #1707, E7).
          return (
            <LabelErklaerung key={label.id} name={label.name} placement="right" eigenerFokus eigeneAktion>
              <MenuItem
                role="menuitemcheckbox"
                aria-checked={aktiv}
                aria-label={t.LISTE.LABEL_FILTER_NAME(label.name)}
                // Das Menü bleibt nach dem Klick offen: Mehrere Labels in einem Zug zu wählen ist der
                // Regelfall, wie beim Setzen in der Mehrfachauswahl.
                onClick={() => onToggle(label.id)}
              >
                <ListItemIcon>
                  <Zeichen fontSize="small" />
                </ListItemIcon>
                <ListItemText primary={label.name} />
                <LabelErklaerungInfo name={label.name} placement="right" />
              </MenuItem>
            </LabelErklaerung>
          )
        })}
      </Menu>
    </Box>
  )
}

/** Gruppenkopf als eingelassene Nut (Entwurf `.gruppe`, Z. 941–953): Mal, Name, Fortschritt. */
function GruppenKopf({ epic, zahl }: Readonly<{ epic: Epic | null; zahl: number }>) {
  const t = useT()
  const farbe = epic === null ? TEXT_SCHWACH : epicColor(epic.id)
  const name = epic?.title ?? t.LISTE.OHNE_VORHABEN
  return (
    <Box
      role="heading"
      aria-level={3}
      aria-label={name}
      data-testid={`gruppe-${epic?.id ?? 'ohne'}`}
      sx={{ display: 'flex', alignItems: 'center', gap: '10px', px: '12px', py: '8px', color: farbe, borderBottom: `1px solid ${RAND}`, background: `linear-gradient(180deg, ${NUT}, color-mix(in srgb, ${NUT} 82%, var(--mb-palette-warte-grund)))`, boxShadow: SCHATTEN_NUTE }}
    >
      <Box component="span" aria-hidden sx={{ width: 8, height: 8, borderRadius: '2px', bgcolor: 'currentColor', flex: 'none' }} />
      <Box component="span" sx={{ fontFamily: SCHRIFT_ANZEIGE, fontStretch: '112%', fontSize: 11.5, fontWeight: 700, letterSpacing: '.04em', color: 'text.primary' }}>
        {name}
      </Box>
      <Box component="span" sx={{ ...ZAHL, fontSize: 11, color: TEXT_SCHWACH }}>
        {epic === null ? t.LISTE.KARTEN(zahl) : t.LISTE.FORTSCHRITT(epic.done, epic.total)}
      </Box>
      {epic !== null && epic.total > 0 && (
        <Box sx={{ width: 96, height: 5, borderRadius: '3px', ml: 'auto', bgcolor: `color-mix(in srgb, ${GRUND_TIEF} 70%, transparent)`, boxShadow: SCHATTEN_NUTE, overflow: 'hidden' }}>
          <Box data-testid={`gruppe-fortschritt-${epic.id}`} sx={{ height: '100%', width: `${Math.round((epic.done / epic.total) * 100)}%`, borderRadius: '3px', bgcolor: 'currentColor', boxShadow: '0 0 7px -2px currentColor' }} />
        </Box>
      )}
    </Box>
  )
}

/**
 * Wiederherstellen einer archivierten Zeile: außerhalb der Vorschau mit seinem Tooltip, in der
 * „Ansicht als XY“ gesperrt mit dem Hinweis „Vorschau“ an dessen Stelle (Plan #1914, E15).
 */
function WiederherstellenTaste({ titel, vorschau, children }: Readonly<{ titel: string; vorschau: boolean; children: ReactElement }>) {
  if (vorschau) {
    return <VorschauGesperrt>{children}</VorschauGesperrt>
  }
  return <Tooltip title={titel}>{children}</Tooltip>
}

export function BoardListPage() {
  const { sprache } = useSprache()
  const t = useT()
  const { boardId } = useParams()
  const id = Number.parseInt(boardId ?? '', 10)
  const validId = Number.isInteger(id) && id > 0
  const notify = useSnackbar()
  const [board, setBoard] = useState<Board | null>(null)
  const [cards, setCards] = useState<Card[]>([])
  const [epics, setEpics] = useState<Epic[]>([])
  const [labels, setLabels] = useState<Label[]>([])
  const [labelFilter, setLabelFilter] = useState<Set<number>>(new Set())
  const [members, setMembers] = useState<Member[]>([])
  const [gruppierung, setGruppierung] = useState<Gruppierung>(() => readGruppierung())
  const [nurUeberfaellig, setNurUeberfaellig] = useState(false)
  // Wie „Überfällig“ nicht gespeichert (Issue #2045, #2299): leer heißt ungefiltert.
  const [kartenarten, setKartenarten] = useState<ReadonlySet<Kartenart>>(new Set())
  const kitNamen = useKitNamen()
  const [zustaendig, setZustaendig] = useState<number | null>(null)
  const [filters, setFilters] = useState<Set<FilterKey> | null>(null)
  const [order, setOrder] = useState<ColumnKey[]>(() => readColumnOrder())
  const [detailCard, setDetailCard] = useState<Card | null>(null)
  const [rowDrag, setRowDrag] = useState<number | null>(null)
  const [rowOver, setRowOver] = useState<number | null>(null)
  // Darstellung der bewegten Zeile (AK 7, AK 8, #957): einen Takt nach Ziehbeginn gesetzt, damit
  // das Ziehbild des Browsers die Zeile zeigt und nicht schon den Platzhalter.
  const [bewegteZeile, setBewegteZeile] = useState<number | null>(null)
  // Ohne Argument: Unter `@types/react` 18.3 wählt `useRef<T>()` dieselbe Überladung, der Typ
  // bleibt `MutableRefObject<T | undefined>` (S4623). React 19 verlangt das Argument wieder.
  const zugTakt = useRef<ReturnType<typeof setTimeout>>()
  useEffect(() => () => clearTimeout(zugTakt.current), [])
  const [colDrag, setColDrag] = useState<ColumnKey | null>(null)
  const [colOver, setColOver] = useState<ColumnKey | null>(null)
  const [excerptWidth, setExcerptWidth] = useState<number>(() => readExcerptWidth())
  // Die Sortierung nach Spalteninhalt ist ein Blick, keine Einrichtung: Sie wird bewusst nicht in
  // localStorage gehalten und beim Board-Wechsel zurückgesetzt (Issue #700).
  const [sort, setSort] = useState<SortState>(null)
  const viewRef = useRef<HTMLDivElement>(null)
  const resizingRef = useRef(false)
  const headerDragRef = useRef(false)
  const resizeCleanupRef = useRef<(() => void) | null>(null)

  const reloadCards = () => {
    void cardsApi.list(id).then(setCards)
  }

  // Live-Updates: bei einer Änderung durch andere die Kartenliste neu laden.
  useBoardEvents(id, reloadCards)

  // `reloadCards()` läuft im `finally`: Nach einem Konflikt zeigt die Liste sonst weiter den Stand
  // von vor dem Fehlschlag, obwohl der Server einen anderen hält.
  const restoreCard = async (cardId: number) => {
    try {
      await cardsApi.restore(cardId)
    } catch (e) {
      notify(apiErrorMessage(e, t.LISTE.WIEDERHERSTELLEN_FEHLER), 'error')
    } finally {
      reloadCards()
    }
  }

  useEffect(() => {
    if (!validId) {
      return
    }
    let active = true
    // Zuständige für den Filter „Zuständig" (#980); ohne sie bleibt der Filter weg.
    const ladeMitglieder = async (projectId: number) => {
      try {
        const ms = await membersApi.list(projectId)
        if (active) setMembers(ms)
      } catch {
        if (active) setMembers([])
      }
    }
    void boardsApi.get(id).then((b) => {
      if (!active) return
      setBoard(b)
      let initial: Set<FilterKey> | null = null
      try {
        const raw = localStorage.getItem(filterKey(id))
        if (raw) initial = new Set(JSON.parse(raw) as FilterKey[])
      } catch {
        initial = null
      }
      setFilters(initial ?? new Set<FilterKey>(b.columns.map((c) => c.id)))
      void ladeMitglieder(b.projectId)
    })
    void cardsApi.list(id).then((cs) => {
      if (active) setCards(cs)
    })
    void epicsApi.list(id).then((es) => {
      if (active) setEpics(es)
    })
    void labelsApi.list(id).then((ls) => {
      if (active) setLabels(ls)
    })
    return () => {
      active = false
    }
  }, [id, validId])

  // Alt-Schlüssel aus der Pro-Board-Zeit einmalig aufräumen (Issue #432).
  useEffect(purgeLegacyViewKeys, [])

  // Beim Board-Wechsel bleibt die Komponente gemountet (Route `/boards/:boardId/list`) — ohne
  // dieses Zurücksetzen wirkte die Sortierung des vorigen Boards weiter und blockierte dort still
  // das Umordnen per Drag.
  useEffect(() => {
    setSort(null)
  }, [id])

  // Laufenden Resize-Drag bei Unmount abräumen.
  useEffect(() => () => resizeCleanupRef.current?.(), [])

  // Maus am Desktop und Finger im Tablet-Modus (Plan #1707, E12) teilen sich die Breitenberechnung;
  // sie unterscheiden sich nur in den Ereignissen, die den Zug tragen.
  const beginneBreitenzug = (startX: number, bewegung: 'mousemove' | 'pointermove', ende: 'mouseup' | 'pointerup') => {
    const width = viewRef.current?.getBoundingClientRect().width ?? 0
    const startPct = excerptWidth
    resizingRef.current = true
    const onMove = (ev: MouseEvent) => {
      if (!width) return
      // Nach links ziehen verbreitert die Beschreibungs-Spalte.
      setExcerptWidth(clampExcerptWidth(startPct + ((startX - ev.clientX) / width) * 100))
    }
    const detach = () => {
      document.removeEventListener(bewegung, onMove)
      document.removeEventListener(ende, onUp)
      resizeCleanupRef.current = null
    }
    const onUp = () => {
      detach()
      setExcerptWidth((w) => {
        try {
          localStorage.setItem(EXCERPT_KEY, String(w))
        } catch {
          // localStorage nicht verfügbar
        }
        return w
      })
      // Flag erst nach dem Click-Event zurücksetzen, damit kein Detail-Modal aufgeht.
      setTimeout(() => {
        resizingRef.current = false
      }, 0)
    }
    document.addEventListener(bewegung, onMove)
    document.addEventListener(ende, onUp)
    resizeCleanupRef.current = detach
  }

  const startResize = (e: React.MouseEvent) => beginneBreitenzug(e.clientX, 'mousemove', 'mouseup')

  // Nur der Finger nimmt diesen Weg; Maus und Stift bleiben bei `onMouseDown`. `stopPropagation`
  // hält den Fingerzug des Spaltenkopfs fern, `preventDefault` die zusätzlichen Maus-Ereignisse.
  const startResizeFinger = (e: React.PointerEvent) => {
    e.stopPropagation()
    if (e.pointerType !== 'touch') return
    e.preventDefault()
    beginneBreitenzug(e.clientX, 'pointermove', 'pointerup')
  }

  /**
   * Beschriftung einer Kopfzelle. Das Präfix `Spalte <Label>` bleibt unangetastet und der
   * Sortierzustand hängt hinten an — `aria-sort` scheidet aus, weil es eine
   * `role="columnheader"`-Struktur voraussetzt, die den Zeilen ihre eigene Button-Rolle nähme.
   */
  const headerLabel = (key: ColumnKey): string => {
    const label = t.LISTE.SPALTE_ARIA(t.LISTE.SPALTE[key])
    if (sort?.key !== key) return label
    return t.LISTE.SORTIERT_ARIA(label, sort.dir === 'asc')
  }

  const toggleSort = (key: ColumnKey) => setSort((prev) => nextSortState(prev, key))

  const cellSx = (key: ColumnKey): SxProps<Theme> =>
    key === 'excerpt' ? { ...COLUMN_META.excerpt.sx, flex: `0 0 ${excerptWidth}%` } : COLUMN_META[key].sx

  const { canEdit, canModerate } = useBoardRole(board)
  const { vorschau } = useAuth()
  const projectName = useProjectName(board?.projectId ?? null)

  const columns = useMemo(() => [...(board?.columns ?? [])].sort((a, b) => a.position - b.position), [board])
  const columnById = useMemo(() => new Map(columns.map((c) => [c.id, c])), [columns])

  const toggleFilter = (key: FilterKey) => {
    setFilters((prev) => {
      const next = new Set(prev ?? [])
      if (next.has(key)) next.delete(key)
      else next.add(key)
      try {
        localStorage.setItem(filterKey(id), JSON.stringify([...next]))
      } catch {
        // localStorage nicht verfügbar
      }
      return next
    })
  }

  const reorderColumns = (from: ColumnKey, to: ColumnKey) => {
    if (from === to) return
    setOrder((prev) => {
      const next = prev.filter((k) => k !== from)
      next.splice(next.indexOf(to), 0, from)
      try {
        localStorage.setItem(COLUMN_KEY, JSON.stringify(next))
      } catch {
        // localStorage nicht verfügbar
      }
      return next
    })
  }

  const toggleLabel = (labelId: number) => {
    setLabelFilter((prev) => {
      const next = new Set(prev)
      if (next.has(labelId)) next.delete(labelId)
      else next.add(labelId)
      return next
    })
  }

  // filters ist nur bis zum ersten Board-Load null; sobald das Board (und damit die Spalten-Chips)
  // gerendert werden, ist es gesetzt. Der Null-Fall wird hier einmal zentral abgefangen, damit die
  // einzelnen Zugriffe (Filterleiste, Sichtbarkeit, Spalten-Chips) ohne eigenen Null-Guard auskommen.
  const activeFilters = filters ?? new Set<FilterKey>()
  const archiveActive = activeFilters.has(ARCHIVED)
  // Die Liste zeigt nur aktive Karten; archivierte erst mit gesetztem Archiv-Filter.
  const istUeberfaellig = (c: Card) =>
    !c.archived && isOverdue(c.dueDate, effektivDone(c, columnById.get(c.columnId)?.name ?? ''))
  const ueberfaelligZahl = cards.filter((c) => istUeberfaellig(c)).length
  // Die Tasten gibt es erst mit dem Register; ohne es wirkt auch keine Auswahl.
  const passtZurKartenart = (c: Card) => {
    if (kartenarten.size === 0 || kitNamen.status !== 'fertig') return true
    const art = artAusTitel(kitNamen.daten, c.title)
    return kartenarten.has(KARTENARTEN.find((k) => k === art) ?? 'SONSTIGE')
  }
  const toggleKartenart = (art: Kartenart) =>
    setKartenarten((prev) => {
      const next = new Set(prev)
      if (!next.delete(art)) next.add(art)
      return next
    })
  // Die Zählzeile nennt alle Karten des Boards, archivierte nur mit gewähltem Archiv-Filter.
  const gesamtZahl = cards.filter((c) => !c.archived || archiveActive).length
  const inBoardOrder = cards
    .filter((c) => (c.archived ? archiveActive : activeFilters.has(c.columnId)))
    .filter((c) => labelFilter.size === 0 || c.labels.some((l) => labelFilter.has(l)))
    .filter((c) => !nurUeberfaellig || istUeberfaellig(c))
    .filter(passtZurKartenart)
    .filter((c) => zustaendig === null || c.assignees.includes(zustaendig))
    .sort((a, b) => {
      const pa = columnById.get(a.columnId)?.position ?? 0
      const pb = columnById.get(b.columnId)?.position ?? 0
      return pa - pb || a.positionInColumn - b.positionInColumn
    })
  // Die Board-Reihenfolge bleibt der Grundzustand und der Gleichstand-Anker; die Sortierung nach
  // Spalteninhalt legt sich darüber.
  const visible = sortCards(inBoardOrder, sort, { columnById, epics })

  // Umsortieren per Drag nur, wenn genau eine echte Spalte gefiltert ist: die Liste zeigt sonst
  // mehrere Spalten gemischt und ein Cross-Spalten-Drop wäre mehrdeutig (und würde den Status
  // ändern). Archiv zählt nicht (archivierte Karten haben keine aktive Position). Unter einer
  // aktiven Sortierung ebenfalls nicht: Der Zeilen-Drop schreibt `target.positionInColumn` und
  // verlässt sich damit darauf, dass die angezeigte Reihenfolge die gespeicherte ist — sonst
  // landete die Karte woanders als dort, wohin gezogen wurde.
  const activeColumns = columns.filter((c) => activeFilters.has(c.id))
  const sortable = canEdit && !archiveActive && activeColumns.length === 1 && sort === null && gruppierung === 'keine'
  // In der „Ansicht als XY“ verschiebt Ziehen nichts (Plan #1914, E15): kein Griff, keine Ablage.
  const ziehbar = sortable && vorschau === null

  const gruppierungWaehlen = (wert: Gruppierung) => {
    setGruppierung(wert)
    try {
      localStorage.setItem(GRUPPIERUNG_KEY, wert)
    } catch {
      // localStorage nicht verfügbar
    }
  }

  // Gruppen nach Vorhaben (Entwurf Z. 941–953, 1893–1904): je Vorhaben mit sichtbaren Karten eine
  // Gruppe in der Reihenfolge der Vorhaben-Liste, Karten ohne Vorhaben am Ende.
  const gruppen: Array<{ epic: Epic | null; karten: Card[] }> =
    gruppierung === 'keine'
      ? [{ epic: null, karten: visible }]
      : [
          ...epics.map((epic) => ({ epic, karten: visible.filter((c) => epicOfCard(c, epics)?.id === epic.id) })),
          { epic: null, karten: visible.filter((c) => epicOfCard(c, epics) === undefined) },
        ].filter((g) => g.karten.length > 0)

  // Nur im sortierbaren Zustand (genau eine echte Spalte) ist ein Zeilen-Drop gültig. Dort liegen
  // alle sichtbaren Karten in derselben, nicht-archivierten Spalte — die frühere Spalten-/Archiv-
  // Prüfung ist damit redundant; es bleibt: ein laufender Drag, nicht auf sich selbst.
  const validRowDrop = (target: Card): boolean =>
    ziehbar && rowDrag !== null && rowDrag !== target.id

  const tabletQuer = useTabletQuer()

  // Ablage per Finger (Plan #1707, E12): anders als der Mauspfad zählt `position` wie der Server
  // ohne die Karte selbst — dieselbe Regel wie auf dem Board. Liegt sie schon dort, gibt es nichts zu tun.
  const zeileAbgelegtAn = async (cardId: number, columnId: number, position: number) => {
    if (activeCardsInColumn(cards, columnId).findIndex((c) => c.id === cardId) === position) return
    try {
      await cardsApi.move(cardId, columnId, position)
    } catch (e) {
      notify(apiErrorMessage(e, t.LISTE.VERSCHIEBEN_FEHLER), 'error')
    } finally {
      reloadCards()
    }
  }

  // Zeilen per Finger, unter derselben Bedingung wie per Maus (`sortable`): genau eine Spalte, alle
  // angezeigten Zeilen liegen darin. Der Hook zählt die Stelle unter den angezeigten Zeilen; ein
  // Filter kann Karten verdecken, die der Server mitzählt.
  const zeilenGriff = tabletQuer && ziehbar
  const zeilenZug = useFingerZiehen({
    aktiv: zeilenGriff,
    onAblage: (zeilenId: string, ziel: FingerZiel) => {
      if (ziel.spalteId !== ZEILEN_FLAECHE) return
      const cardId = Number(zeilenId)
      const columnId = activeColumns[0].id
      const ohneZeile = (liste: Card[]) => liste.filter((c) => c.id !== cardId)
      void zeileAbgelegtAn(cardId, columnId, ablagePosition(ohneZeile(activeCardsInColumn(cards, columnId)), ohneZeile(visible), ziel.index))
    },
  })
  const kopfZug = useFingerZiehen({
    aktiv: tabletQuer,
    onAblage: (von: string, ziel: FingerZiel) => {
      // Gegriffen wird nur ein Kopf; abgelegt werden kann der Finger auch über den Zeilen.
      if (istSpaltenSchluessel(ziel.spalteId)) reorderColumns(von as ColumnKey, ziel.spalteId)
    },
  })
  // Die Ablagestelle per Finger zeigt die Zeile, vor der die gezogene landet, und den Kopf unter dem Finger.
  const fingerAblageZeile = zeileVorAblage(zeilenZug, visible)
  const fingerAblageKopf = zielKennung(kopfZug)

  const onRowDrop = async (target: Card) => {
    const dragId = rowDrag
    const ok = validRowDrop(target)
    setRowOver(null)
    if (!ok || dragId == null) return
    try {
      await cardsApi.move(dragId, target.columnId, target.positionInColumn)
    } catch (e) {
      notify(apiErrorMessage(e, t.LISTE.VERSCHIEBEN_FEHLER), 'error')
    } finally {
      reloadCards()
    }
  }

  /** Statusfarbe einer Zeile; archiviert schlaegt die Spaltenfarbe. */
  const rowStatusColor = (card: Card) =>
    (card.archived ? ARCHIVED_STATUS_COLOR : statusColors(columnById.get(card.columnId)?.name ?? '')).dot

  const renderCell = (key: ColumnKey, card: Card) => {
    const col = columnById.get(card.columnId)
    switch (key) {
      case 'number':
        // Zahlen untereinander: rechtsbündig in Tabellenziffern (AK 10).
        return (
          <Typography variant="caption" sx={{ ...ZAHL, display: 'block', textAlign: 'right', color: TEXT_SCHWACH, ...TABELLENZIFFERN }}>
            #{card.number}
          </Typography>
        )
      case 'status': {
        // Die Farbe traegt allein die linke Zeilenkante; der Text bleibt, weil Farbe nie
        // alleiniger Informationstraeger sein darf (#650).
        const label = card.archived ? t.LISTE.ARCHIV : col?.name ?? ''
        // Zustandsplakette des Entwurfs (`.zustand`, Z. 955–965): LED in der Statusfarbe und Name.
        return (
          <Box
            component="span"
            data-testid={`zustand-${card.id}`}
            sx={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: 11.5, color: 'text.secondary', pl: '6px', pr: '8px', py: '2px', borderRadius: '6px', border: `1px solid ${RAND}`, bgcolor: NUT, boxShadow: SCHATTEN_NUTE, whiteSpace: 'nowrap', maxWidth: '100%', overflow: 'hidden', textOverflow: 'ellipsis' }}
          >
            <Box component="span" aria-hidden data-testid={`zustand-led-${card.id}`} sx={{ width: 9, height: 9, borderRadius: '50%', flex: 'none', bgcolor: rowStatusColor(card), color: rowStatusColor(card), boxShadow: `${LED_RING}, 0 0 8px -1px currentColor` }} />
            {label}
          </Box>
        )
      }
      case 'epic': {
        const epic = epicOfCard(card, epics)
        return epic ? (
          <EpicBadge
            epicId={epic.id}
            title={epic.title}
            shortcode={epic.shortcode}
            // Der Sprung öffnet das Vorhaben an Ort und Stelle im vorhandenen Detail-Dialog
            // (Plan #682, E4) — derselbe Zustand, über den die Liste auch Karten öffnet.
            onOpen={() => setDetailCard(epicToCard(epic, id))}
          />
        ) : null
      }
      case 'title': {
        const overdue = isOverdue(card.dueDate, effektivDone(card, col?.name ?? ''))
        return (
          // Fälligkeit neben dem Titel statt darunter: eine Zeile weniger je fälliger Karte (AK 12).
          // Reicht der Platz nicht, bricht sie um, statt den Titel zu kürzen.
          <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'baseline', columnGap: 1 }}>
            {/* Ohne `noWrap`: Der Titel wird nicht abgeschnitten (AK 12). Der Auszug daneben bleibt
                bewusst einzeilig (Plan #932 E16). */}
            <Typography variant="body2" sx={{ fontSize: 12.5, fontWeight: 500, overflowWrap: 'anywhere' }}>{card.title}</Typography>
            {card.dueDate != null && (
              <Typography
                variant="caption"
                aria-label={t.LISTE.FAELLIG_ARIA(card.title)}
                data-ueberfaellig={overdue ? 'ja' : undefined}
                sx={{ ...ZAHL, whiteSpace: 'nowrap', fontSize: 11, fontWeight: overdue ? 600 : 400, color: overdue ? MELDER.zinnob : TEXT_SCHWACH }}
              >
                {t.LISTE.FAELLIG(formatDueDate(card.dueDate, sprache))}
              </Typography>
            )}
          </Box>
        )
      }
      case 'excerpt':
        return <Typography variant="caption" color="text.secondary" noWrap sx={{ display: 'block' }}>{stripMarkdown(card.excerpt ?? '')}</Typography>
    }
  }

  if (!validId) {
    return <Alert severity="error">{t.LISTE.UNGUELTIGE_BOARD_ID}</Alert>
  }

  // Der Hinweis unter den Filtern: bei aktiver Sortierung erklärt er sie, sonst — und nur, wo das
  // Umordnen überhaupt zusteht — wie man die Kartenreihenfolge ändert. Die Reihenfolge der Prüfung
  // bleibt: unter einer Sortierung kommt der Umordnen-Hinweis nie zusätzlich.
  // Die Richtung trägt das Pfeil-Icon und das aria-label der Kopfzelle, nicht dieser Satz.
  // Das Umordnen kommt nur zur Sprache, wo es überhaupt zusteht: Sortieren ist eine
  // Ansichtsfunktion und steht auch Nur-Lesern offen.
  let listHint: string | null = null
  if (sort !== null) {
    listHint = t.LISTE.HINWEIS_SORTIERT(t.LISTE.SPALTE[sort.key], canEdit)
  } else if (canEdit && gruppierung === 'vorhaben') {
    listHint = t.LISTE.HINWEIS_GRUPPIERUNG
  } else if (canEdit && !sortable) {
    listHint = t.LISTE.HINWEIS_FILTER
  }

  return (
    <Box ref={viewRef}>
      <Box sx={{ mb: 2 }}>
        <Breadcrumbs
          items={[
            { label: t.RAHMEN.NAV_PROJEKTE, to: '/projects' },
            ...(board && projectName ? [{ label: projectName, to: `/projects/${board.projectId}` }] : []),
            ...(board ? [{ label: board.name, to: `/boards/${id}` }] : []),
            { label: t.RAHMEN.NAV_LISTE },
          ]}
        />
      </Box>

      {/* Werkzeugleiste (Entwurf `.werkzeugleiste`, Z. 797–842, 1867–1885). */}
      <Box
        sx={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap', mb: '14px', px: '11px', py: '9px', borderRadius: '10px', border: `1px solid ${RAND}`, background: `linear-gradient(180deg, ${PLATTE_HOCH}, ${PLATTE_FUSS})`, boxShadow: SCHATTEN_PLATTE }}
      >
        <Box role="group" aria-label={t.LISTE.STATUS_FILTER} sx={CHIP_GRUPPE_SX}>
          {columns.map((col) => {
            const aktiv = activeFilters.has(col.id)
            return (
              <Chip key={col.id} label={col.name} aria-label={t.LISTE.FILTER(col.name)} aria-pressed={aktiv}
                onClick={() => toggleFilter(col.id)} size="small" sx={chipSx(aktiv)} />
            )
          })}
          <Chip label={t.LISTE.ARCHIV} aria-label={t.LISTE.FILTER(t.LISTE.ARCHIV)} aria-pressed={archiveActive}
            onClick={() => toggleFilter(ARCHIVED)} size="small" sx={chipSx(archiveActive)} />
        </Box>
        <Box sx={CHIP_GRUPPE_SX}>
          <Chip
            label={
              <Box component="span" sx={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}>
                {t.LISTE.UEBERFAELLIG}
                {ueberfaelligZahl > 0 && (
                  <Box component="span" sx={{ ...ZAHL, fontSize: 10, px: '4px', borderRadius: '4px', color: MELDER.zinnob, bgcolor: `color-mix(in srgb, ${MELDER.zinnob} 18%, transparent)` }}>
                    {ueberfaelligZahl}
                  </Box>
                )}
              </Box>
            }
            aria-label={t.LISTE.FILTER(t.LISTE.UEBERFAELLIG)}
            aria-pressed={nurUeberfaellig}
            onClick={() => setNurUeberfaellig((v) => !v)}
            size="small"
            sx={chipSx(nurUeberfaellig)}
          />
          {/* Erst mit dem Namen-Register: Es ist die eine Quelle der Titel-Präfixe (Issue #2045, #2299). */}
          {kitNamen.status === 'fertig' &&
            KARTENARTEN.map((art) => {
              const name = t.LISTE[KARTENART_TEXT[art]]
              const aktiv = kartenarten.has(art)
              return (
                <Chip key={art} label={name} aria-label={t.LISTE.FILTER(name)} aria-pressed={aktiv}
                  onClick={() => toggleKartenart(art)} size="small" sx={chipSx(aktiv)} />
              )
            })}
        </Box>
        {members.length > 0 && (
          /* Wähler ohne sichtbare Beschriftung (Entwurf `.waehler`, Z. 833–842): Die Benennung trägt
             der Wert („Zuständig: …"), der zugängliche Name bleibt am Feld (Issue #986). */
          <TextField
            select
            size="small"
            value={zustaendig ?? ''}
            onChange={(e) => setZustaendig(e.target.value === '' ? null : Number(e.target.value))}
            slotProps={{ htmlInput: { 'aria-label': t.LISTE.ZUSTAENDIG }, select: { native: true } }}
            sx={{
              '& .MuiOutlinedInput-root': { bgcolor: NUT, boxShadow: SCHATTEN_NUTE, borderRadius: '7px', fontSize: '11.5px', fontWeight: 500, color: 'text.secondary' },
              '& .MuiNativeSelect-select': { py: '4px', pl: '9px' },
            }}
          >
            <option value="">{t.LISTE.ZUSTAENDIG_ALLE}</option>
            {members.map((m) => (
              <option key={m.userId} value={m.userId}>
                {t.LISTE.ZUSTAENDIG_NAME(m.displayName)}
              </option>
            ))}
          </TextField>
        )}
        {labels.length > 0 && <LabelFilterMenue labels={labels} gewaehlt={labelFilter} onToggle={toggleLabel} />}
        <Box sx={{ ml: 'auto', display: 'flex', alignItems: 'center', gap: '8px' }}>
          <Typography component="span" sx={{ fontSize: 11.5, color: 'text.secondary' }}>
            {t.LISTE.GRUPPIEREN}
          </Typography>
          <Box role="group" aria-label={t.LISTE.GRUPPIEREN} sx={CHIP_GRUPPE_SX}>
            <Chip label={t.LISTE.GRUPPE_VORHABEN} aria-pressed={gruppierung === 'vorhaben'} onClick={() => gruppierungWaehlen('vorhaben')} size="small" sx={chipSx(gruppierung === 'vorhaben')} />
            <Chip label={t.LISTE.GRUPPE_KEINE} aria-pressed={gruppierung === 'keine'} onClick={() => gruppierungWaehlen('keine')} size="small" sx={chipSx(gruppierung === 'keine')} />
          </Box>
        </Box>
      </Box>

      <Typography variant="caption" color="text.secondary" aria-live="polite" sx={{ display: 'block', mb: 1 }}>
        {t.LISTE.ZAEHLUNG(visible.length, gesamtZahl)}
      </Typography>

      {listHint !== null && (
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mb: 1 }}>
          {listHint}
        </Typography>
      )}

      {visible.length === 0 ? (
        <Typography variant="body2" color="text.secondary" sx={{ py: 2 }}>
          {t.LISTE.KEINE_KARTEN}
        </Typography>
      ) : (
        <Box
          component="section"
          aria-label={t.LISTE.KARTEN_ALS_LISTE}
          sx={{ borderRadius: `${PANEL_RADIUS}px`, border: `1px solid ${RAND}`, bgcolor: PLATTE, boxShadow: SCHATTEN_PLATTE, overflow: 'clip' }}
        >
        {/* Kopfzeile: erhaben und mitlaufend (Entwurf `.tafel thead th`, Z. 880–893); Spalten per Drag
            umsortierbar (Excel-artig), per Klick nach Inhalt sortierbar. */}
        <Box
          data-testid="list-header"
          sx={{ display: 'flex', alignItems: 'center', gap: 1.5, px: 1.5, py: '10px', position: 'sticky', top: 'var(--app-content-top, 0px)', zIndex: 5, background: `linear-gradient(180deg, ${PLATTE_HOCH}, ${PLATTE_FUSS})`, borderBottom: `1px solid ${RAND}` }}
        >
          <Box sx={{ width: 20, flexShrink: 0 }} />
          {order.map((key) => (
            <Box
              key={key}
              // Auf dem Tablet quer greift der Finger über Pointer-Ereignisse (E3); natives Ziehen
              // bleibt dort aus, damit iPadOS-Safari kein zweites Ziehen daneben startet.
              draggable={!tabletQuer}
              {...kopfZug.griff(key)}
              data-spalte-id={nurImTablet(tabletQuer, key)}
              data-zieh-zustand={laufenderZug(kopfZug, key)}
              data-ablage={fingerAblageKopf === key ? 'aktiv' : undefined}
              role="button"
              tabIndex={0}
              aria-label={headerLabel(key)}
              // Der Guard entspricht dem `resizingRef` beim Breiten-Ziehen (siehe `startResize`):
              // Ein HTML5-Drag löst zwar üblicherweise keinen Click aus, aber die Sortierung soll
              // sich darauf nicht verlassen. Kein zweites Muster für dasselbe Problem.
              onClick={() => { if (!headerDragRef.current) toggleSort(key) }}
              onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); toggleSort(key) } }}
              onDragStart={(e) => { e.stopPropagation(); headerDragRef.current = true; setColDrag(key) }}
              onDragOver={(e) => { if (colDrag && colDrag !== key) { e.preventDefault(); setColOver(key) } }}
              onDrop={(e) => { e.preventDefault(); if (colDrag) { reorderColumns(colDrag, key) } setColDrag(null); setColOver(null) }}
              onDragEnd={() => {
                setColDrag(null)
                setColOver(null)
                // Flag erst nach einem etwaigen Click-Event zurücksetzen — wie beim Resize.
                setTimeout(() => { headerDragRef.current = false }, 0)
              }}
              sx={{
                ...cellSx(key),
                display: 'flex',
                alignItems: 'center',
                justifyContent: key === 'number' ? 'flex-end' : undefined,
                cursor: 'grab',
                userSelect: 'none',
                borderBottom: '2px solid',
                borderColor: colOver === key || fingerAblageKopf === key ? KUPFER : 'transparent',
                ...(tabletQuer ? FINGER_GRIFF_SX : {}),
              }}
            >
              {key === 'excerpt' && (
                <Box
                  role="separator"
                  aria-label={t.LISTE.BREITER_ZIEHEN}
                  onMouseDown={(e) => { e.stopPropagation(); e.preventDefault(); startResize(e) }}
                  {...(tabletQuer ? { onPointerDown: startResizeFinger } : {})}
                  onDragStart={(e) => e.preventDefault()}
                  onClick={(e) => e.stopPropagation()}
                  sx={{
                    alignSelf: 'stretch',
                    width: '6px',
                    flexShrink: 0,
                    mr: 0.5,
                    cursor: 'col-resize',
                    borderRight: '2px solid',
                    borderColor: 'divider',
                    '&:hover': { borderColor: 'primary.main' },
                    // Auf dem Tablet zieht der Finger am Griff, statt die Seite zu scrollen (E12).
                    ...(tabletQuer && { touchAction: 'none' }),
                  }}
                />
              )}
              <Typography component="span" sx={{ ...ETIKETT, fontStretch: '116%', letterSpacing: '.13em', color: sort?.key === key ? KUPFER : TEXT_SCHWACH }}>
                {t.LISTE.SPALTE[key]}
              </Typography>
              {sort?.key === key &&
                (sort.dir === 'asc'
                  ? <ArrowUpwardIcon fontSize="inherit" sx={{ ml: 0.5, color: KUPFER }} />
                  : <ArrowDownwardIcon fontSize="inherit" sx={{ ml: 0.5, color: KUPFER }} />)}
            </Box>
          ))}
        </Box>

        {/* Dichte (AK 12, Plan #932 E16 a): Die Liste ist keine MUI-Tabelle, ihre Dichte steht deshalb
            hier. Vor #957 zeigte sie auf 1440 x 900 13 Zeilen bei 8 px Polsterung und 6 px Abstand. */}
        <Stack spacing={0.25} useFlexGap data-testid="listen-zeilen" data-spalte-id={nurImTablet(zeilenGriff, ZEILEN_FLAECHE)}>
          {gruppen.map((gruppe) => [
            gruppierung === 'vorhaben' && <GruppenKopf key={`gruppe-${gruppe.epic?.id ?? 'ohne'}`} epic={gruppe.epic} zahl={gruppe.karten.length} />,
            ...gruppe.karten.map((card) => (
            <Box
              key={card.id}
              role="button"
              tabIndex={0}
              aria-label={t.LISTE.DETAIL_OEFFNEN(card.title)}
              draggable={ziehbar && !tabletQuer}
              {...zeilenZug.griff(String(card.id))}
              data-karte-id={nurImTablet(zeilenGriff, card.id)}
              onDragStart={(e) => {
                setRowDrag(card.id)
                e.dataTransfer.setData('text/plain', String(card.id))
                clearTimeout(zugTakt.current)
                zugTakt.current = setTimeout(() => setBewegteZeile(card.id), 0)
              }}
              onDragOver={(e) => { if (validRowDrop(card)) { e.preventDefault(); setRowOver(card.id) } }}
              onDrop={(e) => { e.preventDefault(); void onRowDrop(card) }}
              onDragEnd={() => {
                clearTimeout(zugTakt.current)
                setRowDrag(null)
                setRowOver(null)
                setBewegteZeile(null)
              }}
              data-zieh-zustand={laufenderZug(zeilenZug, String(card.id)) ?? (bewegteZeile === card.id ? 'bewegt' : undefined)}
              data-ablage={rowOver === card.id || fingerAblageZeile === card.id ? 'aktiv' : undefined}
              onClick={() => { if (!resizingRef.current) setDetailCard(card) }}
              onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setDetailCard(card) } }}
              sx={{
                display: 'flex',
                alignItems: 'center',
                gap: 1.5,
                // Papierfläche als Token: schaltet mit dem Erscheinungsbild (#957).
                // Zeile der Tafel (Entwurf `.tafel td`, Z. 900–905): Haarlinie unten statt eigenem
                // Kasten; der Status steht als Plakette in der Zeile, nicht als Kante.
                bgcolor: 'background.paper',
                borderBottom: `1px solid color-mix(in srgb, ${RAND} 50%, transparent)`,
                px: 1.5,
                py: 0.25,
                cursor: 'pointer',
                userSelect: 'none',
                transition: 'background 120ms ease',
                '&:hover': { background: `color-mix(in srgb, ${PLATTE_HOCH} 80%, ${KUPFER_SCHIMMER})` },
                // Dieselben Bausteine wie auf dem Board: Platzhalter an der verlassenen Stelle,
                // Ablagefläche an der Zeile, an deren Platz die bewegte landet.
                ...(bewegteZeile === card.id || laufenderZug(zeilenZug, String(card.id)) === 'zieht' ? PLATZHALTER_SX : {}),
                ...ablageflaecheSx(rowOver === card.id || fingerAblageZeile === card.id),
                ...(zeilenGriff ? FINGER_GRIFF_SX : {}),
              }}
            >
              {ziehbar && (
                <DragIndicatorIcon
                  fontSize="small"
                  aria-label={t.LISTE.REIHENFOLGE_AENDERN}
                  sx={{ flexShrink: 0, color: 'action.disabled' }}
                />
              )}
              {order.map((key) => (
                <Box key={key} sx={{ ...cellSx(key), overflow: 'hidden' }}>
                  {renderCell(key, card)}
                </Box>
              ))}
              {canEdit && card.archived && (
                <WiederherstellenTaste titel={t.ALLGEMEIN.WIEDERHERSTELLEN} vorschau={vorschau !== null}>
                  <IconButton
                    size="small"
                    aria-label={t.LISTE.KARTE_WIEDERHERSTELLEN(card.title)}
                    onClick={(e) => {
                      e.stopPropagation()
                      void restoreCard(card.id)
                    }}
                    sx={{ flexShrink: 0 }}
                  >
                    <RestoreOutlinedIcon fontSize="small" />
                  </IconButton>
                </WiederherstellenTaste>
              )}
            </Box>
            )),
          ])}
        </Stack>
        </Box>
      )}

      {detailCard && (
        <CardDetailModal
          key={detailCard.id}
          card={detailCard}
          canEdit={canEdit}
          projectId={board?.projectId}
          canModerateComments={canModerate}
          epics={epics}
          columnName={columnById.get(detailCard.columnId)?.name}
          location={
            // Ohne geladenes Board gibt es keinen Ort zu nennen; die Liste zeigt dann ohnehin
            // keine Karten, aus denen sich das Modal öffnen ließe.
            board && {
              projectId: board.projectId,
              projectName,
              board: { id: board.id, name: board.name, columnName: columnById.get(detailCard.columnId)?.name },
            }
          }
          onClose={() => setDetailCard(null)}
          onChanged={() => { reloadCards(); void epicsApi.list(id).then(setEpics) }}
        />
      )}
    </Box>
  )
}
