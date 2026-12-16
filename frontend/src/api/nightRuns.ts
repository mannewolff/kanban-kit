import type { NightRunErrorClass, NightRunMode, NightRunState, NightRunStuck } from '../lib/nightRunLog'
import { apiFetch } from './client'

/**
 * Anbindung der drei Nachtlauf-Endpunkte (Issue #723).
 *
 * Fehlerklasse, Zustand und Betriebsart kommen aus `lib/nightRunLog.ts` und werden hier
 * **nicht** neu deklariert: Verbindlich ist der Parser (Plan #718, A13), und ein eigener
 * Union-Typ waere eine dritte Kopie, die der Abgleichtest nicht sieht.
 */

/**
 * Die Modi, die der Server kennt — `NIGHTPLAN` bleibt bewusst browser-only (Plan #803,
 * Architektonische Entscheidung 8): Backend-Enum und `ck_night_run_mode` kennen
 * `IMPLEMENTATION`, `REVIEW` und seit Issue #853 `CHAIN`; `NIGHTPLAN` ist der einzige Ausschluss.
 * Diese Verengung erzwingt den Compiler-Schutz in `NightRunPage.tsx` (`istEinlieferbar`) — ein Cast
 * an `mode` hebelte ihn aus. Der Ausschluss ist der einzige Ort, der gepflegt wird: Ein neuer
 * einlieferbarer Modus weitet diesen Typ von selbst.
 *
 * `INTERACTIVE` (Issue #1010, Plan #1007 E23) kommt **hinzu** statt aus `NightRunMode`: Eine
 * interaktive Sitzung hat kein Nachtlauf-Protokoll, der Browser-Parser kann sie nie erzeugen, und
 * eingeliefert wird sie allein vom Hook des Kits. Sie im Parser-Typ zu führen, hieße eine Zeile zu
 * versprechen, die dort nie steht. Wer den Typ erweitert, muss die `Record`-Tabellen darüber
 * pflegen — `LAUF_ART_TEXT` (`KartenAnlaeufe`) und `MODUS` (`lib/leitstand`) brechen sonst `tsc`.
 */
export type NightRunServerMode = Exclude<NightRunMode, 'NIGHTPLAN'> | 'INTERACTIVE'

/**
 * Die Gattung eines Eintrags: **was** er ist — ein Lauf des Runners oder eine Sitzung am Rechner
 * eines Menschen (Issue #1010, Plan #1007). Nicht zu verwechseln mit {@link NightRunServerMode},
 * der **Art** des Laufs, und nicht mit der Herkunft (`origin`), dem **Weg** ans Board.
 */
export type NightRunKind = 'NIGHT' | 'INTERACTIVE'

/**
 * Der gemeldete Verbrauch eines Laufs oder eines Arbeitspakets (Issue #948).
 *
 * Alle Felder sind optional, weil der Browser eine fehlende Angabe **weglaesst** statt `null` zu
 * senden — dieselbe Regel wie bei den uebrigen Submission-Feldern. Der Server liest ein fehlendes
 * Feld als „nicht gemessen", und das ist etwas anderes als eine gemessene Null.
 *
 * Vom Upload-Weg gefuellt wird allein `costUsd`: Die drei Mengen entstehen erst mit der Messung im
 * Runner und kommen ueber den Token-Weg herein.
 */
export interface NightRunUsage {
  costUsd?: number
  inputTokens?: number
  outputTokens?: number
  cachedInputTokens?: number
  /** Rechenzeit des Modells ohne Wartezeiten; am Handweg allein an einem Vorgang (Issue #1948). */
  modelDurationMs?: number
  /** Zahl der Zuege der Sitzung; am Handweg allein an einem Vorgang (Issue #1948). */
  turns?: number
}

/**
 * Ein einzelner Vorgang eines Pakets, wie er an den Server geht (Vertrag V1 aus Plan #1905, Issue
 * #1948): ein Versuch an einer Karte in einer Stufe, in der Pruefung je Pruefer ein Eintrag.
 *
 * `stage` bleibt eine Zeichenkette in Grossschreibung, wie die Ergebnisdatei sie nennt: Eine
 * unbekannte Stufe ist ein Vertragsbruch, und den stellt der Server mit 400 fest (E6), nicht der
 * Browser. Jede optionale Angabe fehlt als Schluessel, wo nichts gemeldet wurde.
 */
export interface NightRunAttempt {
  stage: string
  cardNumber: number
  model?: string
  effort?: string
  succeeded: boolean
  usage?: NightRunUsage
  writtenCards?: number[]
}

/** Ein Arbeitspaket, wie es an den Server geht — der Ausschnitt des Parser-Ergebnisses, den der Server kennt. */
export interface NightRunItemSubmission {
  cardNumber: number
  title: string
  state: NightRunState
  errorClass?: NightRunErrorClass
  durationMs?: number
  commitHash?: string
  excerpt?: string
  usage?: NightRunUsage
  /** Die Angaben eines festgefahrenen Pakets (Issue #1551); der Server uebernimmt sie nur bei `STUCK`. */
  stuck?: NightRunStuck
  /** Die Vorgaenge des Pakets in der Reihenfolge ihrer Ausfuehrung (Issue #1948). */
  attempts?: NightRunAttempt[]
  /**
   * Die drei Angaben einer gleichzeitigen Nacht, flach wie in der Meldung des Kits (Issue #1878,
   * Plan #1876 E8); der Handweg fuehrt sie nur bei `concurrentPackages` > 1, dann an jedem Paket.
   */
  concurrent?: boolean
  checkWaitMs?: number
  deferredAtMerge?: boolean
}

/** Ein einzuliefernder Lauf. */
export interface NightRunSubmission {
  startedAt: string
  mode: NightRunServerMode
  durationMs: number
  processedCount: number
  skippedCount: number
  unparsedCount: number
  unparsedSample?: string
  usage?: NightRunUsage
  items: NightRunItemSubmission[]
}

/** Ergebnis je eingeliefertem Lauf, in Anfragereihenfolge. */
export interface NightRunResult {
  startedAt: string
  created: boolean
}

/**
 * Ein aufbewahrtes Arbeitspaket.
 *
 * Die Felder ohne Wert kommen als `null` und nicht als fehlender Schlüssel: Das Backend hält sie
 * `@Nullable`, und weder `@JsonInclude(NON_NULL)` noch `default-property-inclusion` sind gesetzt.
 * Sie deshalb als `?:` zu deklarieren beschriebe eine Antwort, die es nicht gibt — und weil die
 * Antwort ungeprüft als dieser Typ gilt, bemerkt das niemand, bis eine Seite `.split()` darauf ruft
 * (Issue #734).
 */
export interface NightRunItemView {
  id: number
  cardNumber: number
  title: string
  state: NightRunState
  errorClass: NightRunErrorClass | null
  durationMs: number | null
  commitHash: string | null
  excerpt: string | null
  usage: NightRunUsageView | null
  /**
   * Die Stufen der Kette, die dieser Vorgang durchlaufen hat (Issue #1113) — **leer statt
   * `null`**, anders als die Felder darüber: „dieser Vorgang hatte keine Stufen" ist eine
   * Aussage des Servers, kein fehlender Wert. Ein Lauf, der keine Kette ist, führt sie nie.
   */
  stages: NightRunItemStageView[]
  /** Die Angaben eines festgefahrenen Pakets (Issue #1551); `null` ohne `STUCK` oder ohne jede Angabe. */
  stuck: NightRunStuckView | null
  /**
   * Die geschaetzte gesparte Zeit in Millisekunden — dieselbe Rechnung wie `geschaetztGespart` in
   * `lib/nightRunHandoff.ts`; `null` ohne `STUCK` und ohne Zeitgrenze oder Laufzeit.
   */
  estimatedSavedMs: number | null
  /**
   * Die Angaben einer gleichzeitigen Nacht (Issue #1878, Plan #1876 E8) — verschachtelt wie
   * `stuck`; `null`, wenn das Paket keines der drei Felder gemeldet hat.
   */
  concurrency: NightRunConcurrencyView | null
}

/**
 * Die Angaben einer gleichzeitigen Nacht in der Lesesicht. Eine einzelne Angabe ist `null`, wenn sie
 * fehlte oder ausserhalb ihres Wertebereichs lag — angezeigt als „nicht gemeldet" (Plan #1876, E3).
 */
export interface NightRunConcurrencyView {
  concurrent: boolean | null
  checkWaitMs: number | null
  deferredAtMerge: boolean | null
}

/** Die Angaben eines festgefahrenen Pakets in der Lesesicht — eine fehlende Angabe kommt als `null`. */
export interface NightRunStuckView {
  check: string | null
  error: string | null
  attempts: number | null
  sessionLimitMs: number | null
  sessionId: string | null
}

/** Die vier Stufen, die ein Ketten-Vorgang durchläuft — die Namen des Servers, nicht die der Anzeige. */
export type NightRunStage = 'PLAN' | 'REVIEW' | 'PAKETE' | 'ABDECKUNG'

/**
 * Was ein Vorgang in einer Stufe der Kette gebraucht hat (Issue #1113).
 *
 * Je Vorgang trägt jede Stufe höchstens einen Eintrag; erreicht er eine Stufe nicht, fehlt sie
 * ganz — eine Stufe mit lauter leeren Feldern behauptete einen Durchlauf, den es nicht gab.
 */
export interface NightRunItemStageView {
  stage: NightRunStage
  durationMs: number | null
  usage: NightRunUsageView | null
}

/** Woher die Vorgaben eines Kettenlaufs stammen — nicht zu verwechseln mit {@link NightRunView.origin}, der Herkunft des Laufs. */
export type NightRunBudgetOrigin = 'CONFIGURED' | 'DEFAULTED'

/**
 * Die Vorgaben, unter denen ein Kettenlauf angetreten ist (Issue #1113).
 *
 * Jedes Feld darf fehlen; `null` heißt „nicht angegeben" und nie 0 — eine 0 behauptete, der Lauf
 * habe für diese Stufe keine Zeit bekommen. Ein Lauf ganz ohne gemeldete Vorgaben trägt gar kein
 * Budget (`null` am Lauf) statt eines Budgets aus lauter leeren Feldern.
 *
 * Die dritte Aussage über die Herkunft — „nicht angegeben" — ist das fehlende {@link origin}
 * selbst und trägt deshalb keinen eigenen Aufzählungswert.
 */
export interface NightRunBudgetView {
  planMin: number | null
  reviewMin: number | null
  paketeMin: number | null
  abdeckungMin: number | null
  kostenUsd: number | null
  origin: NightRunBudgetOrigin | null
  /**
   * Die Felder, die aus den Voreinstellungen des Kits kamen — nur bei `DEFAULTED` gefüllt, sonst
   * leer. Die Namen sind die des Laufs und werden **nicht** eingeengt: Eine ältere oder neuere
   * Kit-Fassung meldet mehr oder andere, und die Anzeige lässt aus, was sie nicht kennt (E11).
   */
  defaultFields: string[]
}

/**
 * Der aufbewahrte Verbrauch, wie der Server ihn schickt (Issue #949).
 *
 * Ein **zweiter** Typ neben {@link NightRunUsage}, und zwar mit `| null` statt `?:` — aus demselben
 * Grund wie bei {@link NightRunItemView}: Der Server sendet ein fehlendes Feld als `null`, nicht
 * als fehlenden Schluessel. Ein `?:` beschriebe hier eine Antwort, die es nicht gibt, und niemand
 * bemerkte es, bis eine Rechnung auf `null` laeuft.
 *
 * `usage` selbst ist `null`, wenn ueberhaupt nichts gemessen wurde.
 */
export interface NightRunUsageView {
  costUsd: number | null
  inputTokens: number | null
  outputTokens: number | null
  cachedInputTokens: number | null
  /**
   * Die Zeit, die das Modell gerechnet hat (Issue #1113) — nicht die Wanduhr-Dauer, die
   * Werkzeugaufrufe und Wartezeiten einschliesst. Sie kann die Dauer uebersteigen, wo mehrere
   * Sitzungen zugleich liefen.
   */
  modelDurationMs: number | null
  /** Zahl der Zuege der Sitzung (Issue #1113). */
  turns: number | null
}

/**
 * Der Ausgang eines Laufs, wie der Server ihn faellt.
 *
 * Ein **Name** fuer die Vereinigung, die {@link NightRunOutcomeView} schon immer trug — damit die
 * Wortliste in `lib/nightRunHandoff.ts` sie als `Record<Verdict, string>` fuehren kann und ein
 * weiterer Ausgang den Build bricht, statt still als leerer Text zu erscheinen. Die Liste bleibt
 * hier, beim Vertrag des Servers: Eine zweite Aufzaehlung derselben Werte liefe beim naechsten
 * Ausgang auseinander.
 *
 * `NO_WORK` kam mit Issue #1121 dazu: ein Lauf, der anlief und nichts Freigegebenes fand. Er ist
 * abgeschlossen und **kein Mangel** — weder rot noch eine Stoerung.
 *
 * `CLOSED` kam mit Issue #1197 dazu: ein haengender Lauf, den ein Plattform-Admin von Hand als
 * beendet gekennzeichnet hat. Auch er ist **kein Mangel** — die Kennzeichnung ersetzt nur die
 * ausgebliebene Abmeldung eines Prozesses, der laengst weg ist.
 *
 * `NOT_STARTED` kam mit Issue #1502 dazu (Server #1499): ein Lauf, der seinen Abbruch selbst
 * meldete, bevor er ein Paket anfasste. **Keine Stoerung** — wer ihn startete, sah den Grund schon
 * auf der Kommandozeile. Der Grund steht in {@link NightRunOutcomeView.abortReason}.
 */
export type Verdict =
  | 'SUCCEEDED'
  | 'FAILED'
  | 'WAITING'
  | 'RUNNING'
  | 'NO_WORK'
  | 'CLOSED'
  | 'NOT_STARTED'

/**
 * Der Befund eines Laufs, wie der Server ihn seit Issue #1078 mitschickt.
 *
 * Der Massstab „nicht vollstaendig gelungen" lebt dort (Plan #1072 E2) — der Browser liest ihn und
 * rechnet ihn nicht nach. Er kommt als **Daten**: kein fertiger Satz, sondern das massgebliche
 * Paket und der Grund eines Laufs ohne Arbeit. Den Text bildet weiterhin `nightRunZustandsText`,
 * damit die Stoerzeile und die Nachtlauf-Auswertung denselben tragen (AK 6 der fachlichen Quelle).
 */
export interface NightRunOutcomeView {
  verdict: Verdict
  /** Das Paket, das den Ausgang bestimmt; `null` bei Erfolg, bei laufendem Lauf und ohne Arbeit. */
  decisiveItem: {
    cardNumber: number
    state: NightRunState
    errorClass: NightRunErrorClass | null
  } | null
  /** Grund, warum der Lauf nichts abgearbeitet hat; `null`, wenn er gearbeitet hat. */
  noWorkReason: string | null
  /**
   * Grund, warum der Lauf hart abgebrochen ist (Issue #1143); `null`, wenn er nicht abbrach.
   *
   * Er schliesst {@link noWorkReason} aus: Der Server setzt beim abgebrochenen Lauf allein diesen
   * (Plan #1139 E6), und die Anzeige darf deshalb nie beide zugleich zeigen. Das massgebliche
   * Paket bleibt daneben stehen — es sagt genauer, woran es lag.
   */
  abortReason: string | null
}

/** Ein aufbewahrter Lauf samt seiner Arbeitspakete. */
export interface NightRunView {
  id: number
  startedAt: string
  mode: NightRunServerMode
  durationMs: number
  processedCount: number
  skippedCount: number
  unparsedCount: number
  /** Auszug der ungedeuteten Zeilen; `null`, wenn es keine gab — siehe {@link NightRunItemView}. */
  unparsedSample: string | null
  createdAt: string
  /** Wie der Lauf hereinkam: `UPLOAD` ueber den Browser, `TOKEN` gemeldet von der Kette selbst. */
  origin: 'UPLOAD' | 'TOKEN'
  /** Der Name des meldenden Tokens; `null` bei einem hochgeladenen Lauf. */
  tokenName: string | null
  /** `false`, solange die Kette den Run noch nicht abgeschlossen gemeldet hat. */
  complete: boolean
  /** Zeitpunkt der letzten Meldung; `null`, wenn der Lauf seit dem Anlegen nicht gemeldet wurde. */
  updatedAt: string | null
  usage: NightRunUsageView | null
  /**
   * Grund, warum der Lauf nichts abgearbeitet hat (Issue #1068). `null` heisst „der Lauf hat
   * gearbeitet" oder „eingeliefert vor der Umstellung" — beides ist kein Befund. Felder ohne Wert
   * kommen als `null` und nicht als fehlender Schluessel (Issue #734).
   */
  noWorkReason: string | null
  /**
   * Grund, warum der Lauf hart abgebrochen ist (Issue #1143); `null` heisst „der Lauf brach nicht
   * ab" — ein Lauf vor der Umstellung eingeschlossen. Er steht am Lauf **und** im Befund: am Lauf
   * fuer die Nachtlauf-Auswertung eines Projekts, im Befund fuer den Plattform-Leitstand, der
   * seine Zeilen allein aus dem Befund bildet.
   */
  abortReason: string | null
  /**
   * Der Befund des Laufs (Issue #1078). **Pflichtfeld**, kein `?:` — optional verschoebe es die eine
   * Wahrheit wieder in den Browser, weil jede Lesestelle einen Rueckfallweg braeuchte.
   */
  outcome: NightRunOutcomeView
  /**
   * Die Vorgaben, unter denen der Lauf angetreten ist (Issue #1113); `null` heisst „nicht
   * angegeben" — ein Lauf vor der Umstellung, ein Lauf des Upload-Wegs (E14) oder eine Lauf-Art
   * ohne Budgets.
   */
  budget: NightRunBudgetView | null
  /**
   * Die Morgenmeldung des Laufs (Issue #1457, #1458, Plan #1447 E12); `null` heißt „keine Meldung“
   * — dann zeigt die Laufplatte keine Kachel und behauptet nichts.
   */
  releasePreparation: ReleasePreparationView | null
  items: NightRunItemView[]
}

/**
 * Ausgang der Morgenmeldung (Plan #1447 E12): `GREEN` von Hand veröffentlichbar, `GREEN_PENDING`
 * grün mit offener Prüfung, `RED` eine Prüfung fehlgeschlagen, `NOT_PREPARED` nichts vorbereitet.
 */
export type ReleasePreparationResult = 'GREEN' | 'GREEN_PENDING' | 'RED' | 'NOT_PREPARED'

/** Eine gemeldete Kartennummer mit Titel; `title` ist `null`, wo es die Nummer im Projekt nicht gibt. */
export interface CardTitleView {
  number: number
  title: string | null
}

/**
 * Die Morgenmeldung „Veröffentlichung vorbereitet“ eines Laufs (Issue #1457, #1458) — Feld für
 * Feld die `ReleasePreparationView` des Servers. Felder ohne Wert kommen als `null`, Listen leer
 * (Issue #734).
 */
export interface ReleasePreparationView {
  result: ReleasePreparationResult
  /** Kennung des vorbereiteten Stands, mit der der Mensch ihn außerhalb des Boards wiederfindet. */
  commitHash: string | null
  /** Beschriftung des Stands, etwa die Versionsnummer. */
  version: string | null
  /** Die fehlgeschlagene Prüfung bei `RED`. */
  redCheck: string | null
  /** Die offenen Prüfungen bei `GREEN_PENDING`; sonst leer. */
  pending: string[]
  /** Eingang der Meldung („gemeldet um“) — die Meldung trägt keinen eigenen Vorbereitungszeitpunkt. */
  receivedAt: string
  /** Die enthaltenen Arbeitspakete in gemeldeter Reihenfolge, auch aus anderen Ketten. */
  cards: CardTitleView[]
  /** Die von der fehlgeschlagenen Prüfung betroffenen Karten. */
  redCards: CardTitleView[]
}

/**
 * Ein Anlauf an einer Karte — ein Arbeitspaket aus irgendeinem Lauf, auch einem verdrängten
 * (Issue #967). Felder ohne Wert kommen als `null` und nicht als fehlender Schlüssel — derselbe
 * Grund wie bei {@link NightRunItemView} (Issue #734).
 */
export interface NightRunAnlauf {
  startedAt: string
  mode: NightRunServerMode
  /**
   * Die Gattung des Anlaufs (Issue #1015). `null` steht für eine Antwort, die das Feld noch nicht
   * führt — ein Server vor der Migration `V34`: Der heutige Endpunkt schickt die Gattung immer und
   * liest einen Anlauf ohne eigene Gattung selbst schon als `NIGHT`. Der Typ lässt das Fehlen
   * trotzdem zu, damit die Anzeige den Fall behandeln **muss**, statt ihn ungeprüft als Sitzung
   * oder als leere Beschriftung durchzureichen.
   */
  kind: NightRunKind | null
  state: NightRunState
  errorClass: NightRunErrorClass | null
  durationMs: number | null
  commitHash: string | null
  usage: NightRunUsageView | null
}

/** Ob sich die Karten eines Laufs überhaupt zuordnen lassen (Issue #1376, Plan #1372 E3). */
export type ProgressAssignment = 'OK' | 'UNBEKANNT'

/** Die Stufen des Wegs einer Kette in ihrer Reihenfolge — die Namen des Servers (Plan #1372 E4). */
export type ProgressStage = 'PLAN' | 'REVIEW' | 'PAKETE' | 'ABDECKUNG' | 'UMSETZUNG'

/** Zustand einer Stufe im Weg einer Kette. */
export type StageState = 'OFFEN' | 'LAEUFT' | 'ERREICHT'

/** Zustand eines Arbeitspakets im Lauf, aus dem heutigen Status seiner Karte (Plan #1372 E6). */
export type PackageState = 'ANGELEGT' | 'GEZOGEN' | 'IN_UMSETZUNG' | 'FERTIG' | 'ZURUECKGESTELLT'

/** Verweis auf eine Karte: Nummer, Titel und Board — nie Beschreibung oder Kommentare (E10). */
export interface CardRefView {
  number: number
  title: string
  boardId: number
}

/** Ein Arbeitspaket des Laufs mit seinem Zustand. */
export interface PackageProgressView {
  karte: CardRefView
  zustand: PackageState
}

/** Eine Stufe im Weg einer Kette. */
export interface StageProgressView {
  stufe: ProgressStage
  zustand: StageState
  /** Beginn der laufenden Stufe (Issue #1883, Plan #1882 E1); `null` an jeder anderen Stufe. */
  seit: string | null
}

/**
 * Eine Kette des Laufs (Issue #1376). Die Felder ohne Wert kommen als `null` — derselbe Grund wie
 * bei {@link NightRunItemView} (Issue #734).
 */
export interface ChainProgressView {
  anforderung: CardRefView
  /** Der Plan der Kette; `null`, solange keiner bekannt ist. */
  plan: CardRefView | null
  pakete: PackageProgressView[]
  /** Der Weg in seiner Reihenfolge — `UMSETZUNG` nur in Variante B (`kit:durchziehen`, E12). */
  stufen: StageProgressView[]
  /** Die aktuelle Stelle; `null`, wenn das Ende des Wegs erreicht ist. */
  aktuelleStufe: ProgressStage | null
  /** Ob jede Stufe des Wegs erreicht ist — in Variante A nach der Abdeckung. */
  endeErreicht: boolean
}

/**
 * Der Fortschritt eines Laufs, wie ihn `GET …/night-runs/{runId}/progress` liefert (Issue #1375,
 * #1376) — Feld für Feld die `NightRunProgressView` des Servers.
 */
export interface NightRunProgressView {
  zuordnung: ProgressAssignment
  /** Die Ketten des Laufs; leer in der Umsetzungsnacht. */
  ketten: ChainProgressView[]
  /** Alle Arbeitspakete des Laufs. */
  pakete: PackageProgressView[]
  /** Karten, deren Zuordnung sich nicht feststellen lässt. */
  unbekannt: CardRefView[]
  /** Ob Karten unter „unbekannt" stehen, weil ein Lauf ohne Ausweis sie geändert hat (Issue #1429). */
  unbekanntOhneAusweis: boolean
  /** Karten mit einer offenen Frage an den Menschen. */
  offeneFragen: CardRefView[]
}

/**
 * Die Stationen der Stufenleiste (Issue #1453, Plan #1447): der Weg einer Kette und dazu die
 * Vorbereitung der Veröffentlichung, die nur im Kettenstand einer Karte vorkommt.
 */
export type KettenStation = ProgressStage | 'VORBEREITUNG'

/** Zustand einer Station der Stufenleiste — die sieben des Servers (Plan #1447 E5). */
export type StationsZustand =
  | 'ERLEDIGT'
  | 'LAEUFT'
  | 'WARTET'
  | 'ABGEBROCHEN'
  | 'STEHT_AUS'
  | 'NICHT_VORGESEHEN'
  | 'VOR_DEM_LAUF_ERBRACHT'

/** Eine Station mit Zustand und fertigem Text, etwa „läuft (2 Prüfer)“ oder „Ziel erreicht“. */
export interface NightChainStationView {
  station: KettenStation
  zustand: StationsZustand
  text: string
  /** Grund bei `WARTET` und `ABGEBROCHEN`, wörtlich; sonst `null`. */
  grund: string | null
}

/**
 * Der Kettenstand einer Karte, wie ihn `GET /api/cards/{cardId}/night-chain` liefert (Issue #1452,
 * #1453) — fertig abgeleitet; der Client rechnet nichts nach (E5).
 */
export interface KettenStand {
  /** Gewähltes Ziel; `null` ohne Ziel — dann endet die Kette nach der Abdeckung. */
  ziel: KettenStation | null
  /** Gewählte Prüferzahl; `null` ohne Wahl. */
  pruefer: number | null
  zielErreicht: boolean
  /** Die Projektgrenze vor dem Ziel; `null` ohne Grenze. */
  grenze: { stufe: KettenStation; grund: string | null } | null
  stationen: NightChainStationView[]
  /** Ob ein Runner die Karte übernommen hat (E15). */
  uebernommen: boolean
  /** Ob der Plan dieser fachlichen Anforderung schon `Plan-Review:` trägt (E14). */
  planReviewVorhanden: boolean
  /** Start des zugrunde gelegten Laufs; `null`, solange keiner die Karte angefasst hat. */
  lauf: string | null
}

/**
 * Eine zur Übernahme freigegebene, noch nicht übernommene Karte, wie sie
 * `GET /api/projects/{projectId}/night-runs/tonight` liefert (Issue #1454, #1455).
 */
export interface HeuteNachtKarte {
  number: number
  title: string
  boardName: string
  /** `FACHPLAN`: die Kette beginnt beim Plan; `PLAN`: Plan und Prüfung sind vor dem Lauf erbracht. */
  start: 'FACHPLAN' | 'PLAN'
  /** Die Zielstation: `PLAN`, `PAKETE`, `UMSETZUNG` oder `VORBEREITUNG`. */
  ziel: KettenStation
  /** Gewählte Prüferzahl; `null` ohne Wahl und an einem Plan. */
  pruefer: number | null
}

/**
 * Der Zustand des Runners als Ganzes, wie ihn `GET /api/projects/{projectId}/night-runs/now`
 * liefert (Issue #1727, #1729): `AKTIV`, solange ein Lauf läuft oder verstummt ist, sonst
 * `KEIN_RUNNER` — oder `NIE`, wenn im Projekt noch kein Lauf gestartet wurde.
 */
export type RunnerGesamt = 'AKTIV' | 'KEIN_RUNNER' | 'NIE'

/** `LAEUFT`: innerhalb der Stillefrist gemeldet; `VERSTUMMT`: länger nicht. */
export type RunnerLaufZustand = 'LAEUFT' | 'VERSTUMMT'

/**
 * Eine Stufe, die ein Lauf gerade fährt (Plan #1724, Vertrag V1). `stage` und `step` sind Codes
 * des Runners; einen unbekannten zeigt die Anzeige wörtlich (E5).
 */
export interface RunnerStufe {
  cardNumber: number
  /** Heute `PLAN`, `REVIEW`, `PAKETE`, `ABDECKUNG`, `UMSETZUNG` oder `VORBEREITUNG`. */
  stage: string
  startedAt: string
  /** Ende der Frist; `null` heißt „keine Frist vorgesehen“ (E6). */
  deadline: string | null
  /** Heute `SESSION`, `WAITING_FOR_IMPLEMENTATION` oder `RELEASE_CHECKS`. */
  step: string
  holdsImplementation: boolean
}

/** Ein Lauf, der läuft oder verstummt ist. */
export interface RunnerLauf {
  runId: number
  mode: NightRunServerMode
  startedAt: string
  /** Das Token, unter dem der Lauf gemeldet wurde; `null`, wenn er keines trägt (Issue #1742). */
  tokenName: string | null
  /** Letztes Lebenszeichen: die letzte Meldung, ohne sie der Beginn. */
  lastReportAt: string
  state: RunnerLaufZustand
  stages: RunnerStufe[]
  /** Nur bei `VERSTUMMT`: die zuletzt begonnene Stufe; sonst und ohne gemeldete Stufe `null`. */
  lastStage: RunnerStufe | null
}

/** Der zuletzt beendete Lauf. */
export interface RunnerLetzterLauf {
  runId: number
  mode: NightRunServerMode
  startedAt: string
  /** Von Hand beendet: die Beendigung; sonst Beginn plus Dauer. */
  endedAt: string
  outcome: Verdict
  noWorkReason: string | null
}

/** Was der Runner des Projekts jetzt tut (Issue #1727, #1729). */
export interface RunnerJetzt {
  state: RunnerGesamt
  runs: RunnerLauf[]
  /** Steht auch neben laufenden Läufen (Plan #1724 E14); `null`, wenn keiner beendet ist. */
  lastRun: RunnerLetzterLauf | null
}

/**
 * Ein Grund, den das Board aus den Läufen ableitet (Issue #1728, Plan #1724 E8):
 * `KEINE_UMSETZUNGSNACHT`, `VERSTUMMT` (mit letzter Meldung und zuletzt begonnener Stufe) oder
 * `BELEGT` (mit Art, Karte und Stufe des haltenden Laufs).
 */
export type WartegrundAusLauf =
  | { code: 'KEINE_UMSETZUNGSNACHT'; since: null; stage: null; runMode: null; cardNumber: null }
  | {
      code: 'VERSTUMMT'
      /** Die letzte Meldung des verstummten Laufs. */
      since: string
      /** Die zuletzt begonnene Stufe; `null`, wenn keine gemeldet ist. */
      stage: string | null
      runMode: NightRunServerMode
      cardNumber: null
    }
  | { code: 'BELEGT'; since: null; stage: string; runMode: NightRunServerMode; cardNumber: number }

/**
 * Ein Grund des Runners aus seiner jüngsten Bewertung (Vertrag V2), wie gemeldet. `code` ist heute
 * `NO_LABEL`, `NOT_A_WORK_PACKAGE`, `CLARIFY`, `PROTECTED_LABEL`, `PROTECTED_FILE`,
 * `REVIEW_MISSING` oder `DEPENDENCY`; einen unbekannten zeigt die Anzeige mit `text`.
 */
export interface Wartegrund {
  code: string
  kind: string | null
  cardNumbers: number[]
  paths: string[]
  text: string
}

/** Ein Vermerk über das Alter der Bewertung (E9) — kein Wartegrund. */
export interface WartegrundVermerk {
  code: 'NICHT_BEWERTET' | 'SEIT_BEWERTUNG_GEAENDERT'
  /** Zeitpunkt der jüngsten Bewertung; `null`, wenn es keine gibt. */
  assessedAt: string | null
}

/** Warum eine Karte in Ready wartet, wie `GET /api/cards/{cardId}/night-wait` es liefert. */
export interface Wartegruende {
  runReasons: WartegrundAusLauf[]
  cardReasons: Wartegrund[]
  /** Startbare Pakete vor der Karte (`position − 1`, E11); `null` ohne Position. */
  packagesAhead: number | null
  notes: WartegrundVermerk[]
  /** Kein Hinderungsgrund festgestellt (E10). */
  startable: boolean
}

/**
 * Zustand einer Gruppe in einem Wochenfenster der Platte „Nacharbeit“ (Issue #1759, Plan #1752 AK 14):
 * vor dem Datenbeginn, Daten ohne bearbeitete Karte, oder eine Quote.
 */
export type NightRunReworkState = 'KEINE_DATEN' | 'KEINE_KARTE' | 'QUOTE'

/** Eine Karte der Kartenliste: wie oft der Rückzug bzw. Halt geschah (E9). */
export interface NightRunReworkCard {
  number: number
  title: string
  count: number
}

/** Eine Zeile der Platte über alle Wochen mit Daten. */
export interface NightRunReworkLine {
  /** Ab wann die Gruppe Daten hat; `null` ohne aufbewahrten Lauf. */
  dataSince: string | null
  affected: number
  processed: number
  /** Nach Anzahl absteigend, dann nach Nummer. */
  cards: NightRunReworkCard[]
}

/** Wert einer Gruppe in einer Woche. */
export interface NightRunReworkWeekValue {
  state: NightRunReworkState
  affected: number
  processed: number
}

/** Ein Wochenfenster des Verlaufs. */
export interface NightRunReworkWeek {
  weekStart: string
  packages: NightRunReworkWeekValue
  documents: NightRunReworkWeekValue
}

/** Antwort von `GET /api/boards/{boardId}/night-run-rework` (Issue #1757). */
export interface NightRunRework {
  dataSince: string | null
  runsInPeriod: boolean
  packages: NightRunReworkLine
  documents: NightRunReworkLine
  /** Die zwölf Wochenfenster, das älteste zuerst. */
  weeks: NightRunReworkWeek[]
}

/** Eine Zeile der Platte „Modelle“: ein Modell mit einer Denktiefe in einer Stufe (Issue #1949, Plan #1905 E12). */
export interface NightRunModelRow {
  /** Das Modell, wie gemeldet. */
  model: string
  /** Die Denktiefe, wie gemeldet; `null` ohne Denktiefe. */
  effort: string | null
  attempts: number
  succeeded: number
  /** Erst ab fünf Vorgängen steht eine Erfolgsquote; die Schwelle steht im Backend (E10). */
  enoughData: boolean
  /** Median der Kosten je Vorgang in USD; `null`, wenn kein Vorgang sie trägt. */
  costMedianUsd: number | null
  /** Zahl der Vorgänge, die Kosten tragen. */
  costFrom: number
  /** Median der Modellzeit je Vorgang in Millisekunden; `null`, wenn kein Vorgang sie trägt. */
  modelTimeMedianMs: number | null
  /** Zahl der Vorgänge, die eine Modellzeit tragen. */
  modelTimeFrom: number
  /**
   * Median der Gesamtdauer je Paket in Millisekunden, nur Stufe Umsetzung; `null` sonst oder ohne
   * Daten (Issue #2452). Wanduhr-Dauer mit Prüfläufen, nicht nur die Rechenzeit des Modells.
   */
  packageDurationMedianMs: number | null
  /** Zahl der Pakete, die in den Median der Dauer eingehen; 0 außerhalb der Umsetzung. */
  packageDurationFrom: number
  /** Zahl der Pakete mit einem Vorgang dieser Zeile, nur Stufe Umsetzung; sonst 0. */
  packages: number
}

/** Eine Stufe der Kette mit ihren Zeilen, nach Namen geordnet; leer ohne Vorgang. */
export interface NightRunModelStage {
  stage: ProgressStage
  rows: NightRunModelRow[]
}

/** Antwort von `GET /api/boards/{boardId}/night-run-models` (Issue #1947, `NightRunModelsView`). */
export interface NightRunModels {
  /** Frühester Laufstart eines gezählten Vorgangs mit Modell; `null` ohne einen. */
  dataSince: string | null
  /** Ob der Datenbeginn im ältesten der zwölf Wochenfenster liegt (E11). */
  lastTwelveWeeks: boolean
  /** Gezählte Vorgänge ohne Modell ab dem Datenbeginn. */
  withoutModel: number
  /** Gezählte Vorgänge mit Modell. */
  attemptsInPeriod: number
  /** Die fünf Stufen in der Reihenfolge der Kette, auch ohne Vorgang. */
  stages: NightRunModelStage[]
}

/** Je Fehlerklasse die Zahl der aufbewahrten Laeufe, in denen sie vorkam; fehlende Klassen kamen nie vor. */
export type NightRunErrorClassCounts = Partial<Record<NightRunErrorClass, number>>

export const nightRunsApi = {
  submit: (projectId: number, runs: NightRunSubmission[]) =>
    apiFetch<NightRunResult[]>(`/api/projects/${projectId}/night-runs`, {
      method: 'POST',
      body: JSON.stringify({ runs }),
    }),
  list: (projectId: number) => apiFetch<NightRunView[]>(`/api/projects/${projectId}/night-runs`),
  errorClassCounts: (projectId: number) =>
    apiFetch<NightRunErrorClassCounts>(`/api/projects/${projectId}/night-runs/error-class-counts`),
  /** Die Anläufe einer Karte über alle Läufe, jüngster zuerst (Issue #967). */
  anlaeufeDerKarte: (projectId: number, cardNumber: number) =>
    apiFetch<NightRunAnlauf[]>(
      `/api/projects/${projectId}/night-runs/items?cardNumber=${encodeURIComponent(cardNumber)}`,
    ),
  /** Der Fortschritt eines Laufs, ermittelt aus dem Board (Issue #1376, Plan #1372). */
  progress: (projectId: number, runId: number) =>
    apiFetch<NightRunProgressView>(`/api/projects/${projectId}/night-runs/${runId}/progress`),
  /** Der Kettenstand einer Karte für die Stufenleiste (Issue #1453, Plan #1447). */
  kettenstand: (cardId: number) => apiFetch<KettenStand>(`/api/cards/${cardId}/night-chain`),
  /** Die freigegebenen, noch nicht übernommenen Karten des Projekts (Issue #1455, Plan #1447). */
  heuteNacht: (projectId: number) =>
    apiFetch<HeuteNachtKarte[]>(`/api/projects/${projectId}/night-runs/tonight`),
  /** Was der Runner des Projekts jetzt tut (Issue #1729, Plan #1724). */
  jetzt: (projectId: number) => apiFetch<RunnerJetzt>(`/api/projects/${projectId}/night-runs/now`),
  /** Warum eine Karte in Ready wartet (Issue #1730, Plan #1724); 404 außerhalb von Ready. */
  wartegrund: (cardId: number) => apiFetch<Wartegruende>(`/api/cards/${cardId}/night-wait`),
  /** Die Nacharbeit der Runs an einem Board (Issue #1759, Plan #1752). */
  rework: (boardId: number) => apiFetch<NightRunRework>(`/api/boards/${boardId}/night-run-rework`),
  /** Der Modellvergleich der Runs an einem Board (Issue #1949, Plan #1905). */
  models: (boardId: number) => apiFetch<NightRunModels>(`/api/boards/${boardId}/night-run-models`),
}

export type NightRunsApi = typeof nightRunsApi
