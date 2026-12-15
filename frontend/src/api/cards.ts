import { apiFetch } from './client'

export type CardType = 'CARD' | 'EPIC'

/**
 * Prozesszustand eines Arbeitspakets, als Konstantenname des Servers (Plan #1294, E24). Nur
 * Arbeitspakete tragen ihn; Vorhaben und die Dokumentarten haben `null` — für sie zählt die Spalte.
 */
export type CardStatus = 'BACKLOG' | 'READY' | 'IN_PROGRESS' | 'IN_REVIEW' | 'DONE'

/**
 * Richtung der Label-Massenaktion: Das Label wird allen gewählten Karten hinzugefügt oder allen
 * abgenommen. Die übrigen Labels jeder Karte bleiben stehen (Issue #994).
 */
export type LabelAction = 'ADD' | 'REMOVE'

export interface Card {
  id: number
  boardId: number
  columnId: number
  number: number
  title: string
  /**
   * Volle Markdown-Beschreibung. Aus `GET /boards/{id}/cards` immer `null`; den Volltext liefert
   * nur der Einzelabruf (`GET /cards/{id}`).
   */
  description: string | null
  /**
   * Erste 200 Zeichen der rohen Beschreibung, nur in der Board-Liste gesetzt, sonst `null`.
   */
  excerpt: string | null
  positionInColumn: number
  archived: boolean
  movedToDoneAt: string | null
  dependencies: number[]
  type: CardType
  parentId: number | null
  shortcode: string | null
  assignees: number[]
  dueDate: string | null
  labels: number[]
  /** Projektweite Nummer der Karte, aus der diese hervorgegangen ist (Issue #601 ff.). */
  derivedFrom: number | null
  /**
   * Eigener Status der Karte; `null` heißt „kein Arbeitspaket" (Vorhaben, `[Idee]`, `[Fachlich]`,
   * `[Plan]`, `[Intake]`). Woran eine Karte als Arbeitspaket gilt, entscheidet allein der Server (Plan #1294, E16).
   */
  status: CardStatus | null
  /**
   * Ob der Betrachter den Status setzen darf — `CARD_MOVE` auf dem Board **dieser** Karte, nicht
   * das Recht der aufrufenden Ansicht (Plan #1294, E10). Ohne eigenen Status immer `false`.
   */
  canSetStatus: boolean
  /**
   * Herkunft bis zum Ursprung, nächster Vorfahr zuerst (Issue #1930). Nur die Board-Liste rechnet
   * sie; `null` heißt „nicht berechnet", `[]` „ohne Herkunft".
   */
  herkunft: HerkunftsGlied[] | null
  /**
   * Adresse der Karte im fremden System (Issue #2162, #2170), Ziel von „In GitLab öffnen“; `null`
   * bei jeder eigenen Karte. Optional, weil Karten aus dem Frontend selbst (`epicToCard`) keine haben.
   */
  externUrl?: string | null
}

/**
 * Ein Vorfahr in der Herkunft einer Karte. Bei einer Lücke fehlt der Titel: `PAPIERKORB` — die
 * Kette geht über ihn weiter —, `GELOESCHT` — sie endet.
 */
export type HerkunftsGlied =
  | { number: number; title: string; archived: boolean; luecke: null }
  | { number: number; title: null; archived: false; luecke: 'PAPIERKORB' | 'GELOESCHT' }

/**
 * Strukturelle Karten-Form, die das CardDetailModal tatsächlich liest — die Teilmenge der `Card`,
 * die ohne Board-Kontext auskommt. Board-spezifische Felder (`boardId`/`columnId`/
 * `positionInColumn`/`movedToDoneAt`) nutzt das Modal nicht und stehen deshalb bewusst nicht hier.
 */
export interface CardDetail {
  id: number
  number: number
  title: string
  description: string | null
  type: CardType
  dependencies: number[]
  assignees: number[]
  labels: number[]
  parentId: number | null
  shortcode: string | null
  dueDate: string | null
  archived: boolean
  derivedFrom: number | null
  /**
   * Eigener Status der Karte; `null` heißt „kein Arbeitspaket" (Vorhaben, `[Idee]`, `[Fachlich]`,
   * `[Plan]`, `[Intake]`). Woran eine Karte als Arbeitspaket gilt, entscheidet allein der Server (Plan #1294, E16).
   */
  status: CardStatus | null
  /**
   * Ob der Betrachter den Status setzen darf — `CARD_MOVE` auf dem Board **dieser** Karte, nicht
   * das Recht der aufrufenden Ansicht (Plan #1294, E10). Ohne eigenen Status immer `false`.
   */
  canSetStatus: boolean
  /**
   * Adresse der Karte im fremden System (Issue #2162, #2170), Ziel von „In GitLab öffnen“; `null`
   * bei jeder eigenen Karte. Optional, weil Karten aus dem Frontend selbst (`epicToCard`) keine haben.
   */
  externUrl?: string | null
}

/**
 * Ergebnis des projektweiten Nummer-Lookups: die Karte zu einer projektweit vergebenen `number`,
 * samt ihrer Board-Bindung. Mehr als die `CardDetail`-Felder plus Board-Bindung braucht das
 * Detail-Modal für einen `#N`-Verweis nicht; die Bindung dient dort nur dazu, den Spaltennamen des
 * fremden Boards aufzulösen.
 */
export interface CardByNumber extends CardDetail {
  boardId: number
  columnId: number
}

/**
 * Treffer der projektübergreifenden Nummernsuche (#489): die Karte plus die Angabe, wo sie liegt.
 * Gesucht wird ausschließlich in den Projekten des Aufrufers; die leere Antwort steht sowohl für
 * „Nummer existiert nirgends" als auch für „Nummer existiert nur in fremden Projekten" — sie ist
 * deshalb kein Beleg dafür, dass es die Karte nicht gibt.
 *
 * Kartennummern sind projektweit eindeutig, nicht global — dieselbe Nummer kann also in mehreren
 * Projekten liegen. Deshalb eine Liste und kein einzelner Treffer.
 *
 * Jede Karte liegt auf einem Board in einer Spalte. `boardArchived` unterscheidet ein archiviertes
 * von einem aktiven Board — die Karte bleibt auffindbar, also soll ihr Ort auch dann benannt
 * werden.
 */
export interface CardSearchHit {
  card: CardByNumber
  projectId: number
  projectName: string
  boardId: number
  boardName: string
  boardArchived: boolean
  columnId: number
  /** Leer, wenn der Spaltenname nicht aufgelöst werden konnte — dann entfällt das Ortssegment. */
  columnName: string | null
}

export interface CardActivity {
  id: number
  actorUserId: number | null
  type: string
  detail: string
  createdAt: string
  /** Server-verifizierte Herkunft; null bei Alt-Einträgen vor der Erfassung (#517). */
  origin: 'SESSION' | 'TOKEN' | null
  /** Anzeigename des Tokens (verifiziert); nur bei origin=TOKEN gesetzt. */
  tokenName: string | null
  /** Modell-Selbstauskunft des Clients (X-Agent-Model) — Angabe, keine Tatsache. */
  agent: string | null
  /** Ob ein Zugang des Kits die Änderung schrieb, vom Server geprüft; sein Name steht in `tokenName` (Issue #2324). */
  kitZugang: boolean
}

/**
 * Eine Zeile des Herkunftsbaums (Backend #609). Die Liste kommt flach in Praeorder — jede Wurzel
 * unmittelbar gefolgt von ihrem Teilbaum —, damit sich der Baum allein aus `depth` rekonstruieren
 * laesst. `depth` ist 0-basiert; ARIA zaehlt ab 1, `aria-level` ist also `depth + 1`.
 */
export interface DerivationNode {
  number: number
  title: string
  type: CardType
  /** Nummer des Vorfahren; `null` ohne Herkunft. Bei `broken` bleibt sie gesetzt. */
  derivedFrom: number | null
  depth: number
  done: boolean
  /** Die Karte traegt den Status In review — implementiert, noch nicht abgenommen (Issue #1608). */
  inReview: boolean
  /** Eine board-interne Abhaengigkeit liegt noch nicht in Done. Abgeleitet, nie gepflegt. */
  blocked: boolean
  dependencies: number[]
  /** Nummern, die keine Karte dieses Boards traegt — bewusst nicht aufgeloest. */
  externalDependencies: number[]
  externalOrigin: boolean
  /** Die Zeile haengt an einem Herkunftsring, der nur an der API vorbei entstehen kann. */
  broken: boolean
  /**
   * Die Labels dieser Karte, die auf der Vorhaben-Kachel gezaehlt werden (`countOnEpicTile`,
   * Issue #659) — aufsteigend nach Label-ID. Nur gezaehlte reisen mit.
   */
  labels: LabelMark[]
}

/** Ein Label als Marke im Herkunftsbaum: Name als Text, Farbe als Chip-Flaeche (Issue #661). */
export interface LabelMark {
  name: string
  color: string
}

export const cardsApi = {
  /**
   * Eröffnet an dieser Karte einen Vorgang (Issue #640): Das Vorhaben entsteht, die Karte wird
   * seine Anforderung und ist ihm zugeordnet — in einem Aufruf. Zurück kommt das neue Vorhaben.
   * Die Beschreibung ist die im Dialog eingegebene (Issue #1932), `null` heißt keine.
   */
  openEpic: (cardId: number, name: string, kuerzel: string | null, beschreibung: string | null) =>
    apiFetch<Card>(`/api/cards/${cardId}/open-epic`, {
      method: 'POST',
      body: JSON.stringify({ name, kuerzel, beschreibung }),
    }),
  /** Herkunftsbaum eines Vorhabens (Issue #643). */
  epicTree: (boardId: number, epicId: number) =>
    apiFetch<DerivationNode[]>(`/api/boards/${boardId}/epics/${epicId}/tree`),
  /**
   * Der Zweig einer Karte im Herkunftsbaum (Issue #1985, #1986): ab der obersten Anforderung ihrer
   * Herkunftslinie abwärts. Eine leere Liste heißt „keine Kette“ — der Client braucht keine eigene Regel.
   */
  cardTree: (cardId: number) => apiFetch<DerivationNode[]>(`/api/cards/${cardId}/tree`),
  list: (boardId: number) => apiFetch<Card[]>(`/api/boards/${boardId}/cards`),
  get: (cardId: number) => apiFetch<Card>(`/api/cards/${cardId}`),
  getActivity: (cardId: number) => apiFetch<CardActivity[]>(`/api/cards/${cardId}/activity`),
  // Löst eine projektweite Kartennummer board-übergreifend zu ihrer Karte auf (404, wenn es sie
  // nicht gibt oder der Nutzer nicht Projektmitglied ist). Bewusst nicht `getByNumber`: dieser
  // Name kollidiert in Tests mit der Testing-Library-Query-Konvention (`no-await-sync-queries`).
  byNumber: (projectId: number, number: number) =>
    apiFetch<CardByNumber>(`/api/projects/${projectId}/cards/by-number/${number}`),
  // Löst eine Kartennummer ohne Projektkontext auf — über alle Projekte, in denen der Aufrufer
  // lesen darf (#489). Antwort ist stets eine Liste, auch leer.
  searchByNumber: (number: number) => apiFetch<CardSearchHit[]>(`/api/cards/search?number=${number}`),
  listTrash: (boardId: number) => apiFetch<Card[]>(`/api/boards/${boardId}/trash`),
  restoreDeleted: (cardId: number) =>
    apiFetch<Card>(`/api/cards/${cardId}/restore-deleted`, { method: 'POST' }),
  purge: (cardId: number) => apiFetch<void>(`/api/cards/${cardId}/purge`, { method: 'DELETE' }),
  create: (
    boardId: number,
    columnId: number,
    title: string,
    description?: string,
    parentId?: number | null,
    // Inhaltlicher Zusatz-Feldsatz beim atomaren Anlegen (Backend #325); leer/weggelassen = wie bisher.
    extra?: {
      dependencies?: number[]
      dueDate?: string | null
      assigneeIds?: number[]
      labelIds?: number[]
    },
  ) =>
    apiFetch<Card>(`/api/boards/${boardId}/cards`, {
      method: 'POST',
      body: JSON.stringify({ columnId, title, description, parentId, ...extra }),
    }),
  /**
   * Legt mehrere Karten in einem Zug am Ende einer Spalte dieses Boards an (Backend #1200) — Ziel
   * des Spezifikations-Imports (#1201). Alles-oder-nichts: Verletzt ein Element die Feldgrenzen des
   * Servers (Titel > 300, Beschreibung zu lang, mehr als 200 Elemente), entsteht keine einzige
   * Karte. Antwort: die angelegten Karten in Eingabereihenfolge, jeweils mit `id` und `number`.
   */
  createBatch: (
    boardId: number,
    columnId: number,
    cards: ReadonlyArray<{ title: string; description: string | null }>,
  ) =>
    apiFetch<Card[]>(`/api/boards/${boardId}/cards/batch`, {
      method: 'POST',
      body: JSON.stringify({ columnId, cards }),
    }),
  /**
   * Setzt den Status eines Arbeitspakets, ohne die Karte zu verschieben (Plan #1294, E9). Der
   * Server antwortet ohne Rumpf; die neue Sicht holt der Aufrufer über seine Liste.
   */
  setStatus: (cardId: number, status: CardStatus) =>
    apiFetch<void>(`/api/cards/${cardId}/status`, { method: 'PUT', body: JSON.stringify({ status }) }),
  move: (cardId: number, columnId: number, position: number) =>
    apiFetch<Card>(`/api/cards/${cardId}/move`, { method: 'POST', body: JSON.stringify({ columnId, position }) }),
  transfer: (cardId: number, targetBoardId: number, targetColumnId: number) =>
    apiFetch<Card>(`/api/cards/${cardId}/transfer`, {
      method: 'POST',
      body: JSON.stringify({ targetBoardId, targetColumnId }),
    }),
  setAssignees: (cardId: number, assignees: number[]) =>
    apiFetch<Card>(`/api/cards/${cardId}/assignees`, {
      method: 'PUT',
      body: JSON.stringify({ assignees }),
    }),
  setLabels: (cardId: number, labels: number[]) =>
    apiFetch<Card>(`/api/cards/${cardId}/labels`, {
      method: 'PUT',
      body: JSON.stringify({ labels }),
    }),
  /**
   * Setzt bzw. nimmt genau ein Label; die übrigen bleiben unberührt. Anders als `setLabels` kann
   * ein veralteter Stand der Seite so kein inzwischen abgenommenes Label zurückschreiben
   * (Issue #1512).
   */
  addLabel: (cardId: number, labelId: number) =>
    apiFetch<Card>(`/api/cards/${cardId}/labels/${labelId}`, { method: 'POST' }),
  removeLabel: (cardId: number, labelId: number) =>
    apiFetch<Card>(`/api/cards/${cardId}/labels/${labelId}`, { method: 'DELETE' }),
  archive: (cardId: number) => apiFetch<Card>(`/api/cards/${cardId}/archive`, { method: 'POST' }),
  bulkArchive: (cardIds: number[]) =>
    apiFetch<Card[]>(`/api/cards/bulk-archive`, { method: 'POST', body: JSON.stringify({ cardIds }) }),
  bulkTransfer: (cardIds: number[], targetBoardId: number, targetColumnId: number) =>
    apiFetch<Card[]>(`/api/cards/bulk-transfer`, {
      method: 'POST',
      body: JSON.stringify({ cardIds, targetBoardId, targetColumnId }),
    }),
  bulkDelete: (cardIds: number[]) =>
    apiFetch<void>(`/api/cards/bulk-delete`, { method: 'POST', body: JSON.stringify({ cardIds }) }),
  /**
   * Setzt ein Label an mehreren Karten oder nimmt es ihnen ab — eine Transaktion,
   * alles-oder-nichts. Die übrigen Labels jeder Karte bleiben unberührt (Issue #994).
   */
  bulkLabels: (cardIds: number[], labelId: number, action: LabelAction) =>
    apiFetch<Card[]>(`/api/cards/bulk-labels`, {
      method: 'POST',
      body: JSON.stringify({ cardIds, labelId, action }),
    }),
  restore: (cardId: number) => apiFetch<Card>(`/api/cards/${cardId}/restore`, { method: 'POST' }),
  remove: (cardId: number) => apiFetch<void>(`/api/cards/${cardId}`, { method: 'DELETE' }),
  update: (
    cardId: number,
    title: string,
    description: string | null,
    dependencies?: number[],
    shortcode?: string | null,
    parentId?: number | null,
    dueDate?: string | null,
  ) =>
    apiFetch<Card>(`/api/cards/${cardId}`, {
      method: 'PATCH',
      body: JSON.stringify({ title, description, dependencies, shortcode, parentId, dueDate }),
    }),

  /**
   * Setzt die Herkunft einer Karte oder löscht sie (`null`).
   *
   * Eigener Endpunkt statt eines Feldes in `update`: Jener Pfad ist ein Voll-Update, und ein
   * fehlendes Feld ist dort nicht von `null` zu unterscheiden — jeder bestehende Aufrufer hätte
   * die Herkunft gelöscht, `toggleTask` bei jedem Checkbox-Klick (Issue #607, Entscheidung D1a).
   */
  assignDerivedFrom: (cardId: number, derivedFrom: number | null) =>
    apiFetch<Card>(`/api/cards/${cardId}/derived-from`, {
      method: 'PATCH',
      body: JSON.stringify({ derivedFrom }),
    }),
}

export type CardsApi = typeof cardsApi
