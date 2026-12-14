import type { WeeklyThroughput } from '../api/dashboard'
import type { Strenge } from '../api/projects'
import type { NightRunErrorClassCounts, NightRunItemView, NightRunOutcomeView, NightRunServerMode, NightRunView } from '../api/nightRuns'
import type { NightRunErrorClass, NightRunState } from './nightRunLog'
import { NIGHT_RUN_VERDICT_TEXT } from './nightRunHandoff'
import { formatierer } from '../i18n/format'
import { woerterbuch, type Sprache } from '../i18n/woerterbuch'

/**
 * Die Rechnung des Leitstands (#979, Entwurf `docs/entwurf-leitstand.html` Z. 1200–1678): aus den
 * Antworten der vorhandenen Endpunkte die Aussagen von Laufband, Kacheln und Platten. Ohne React
 * und ohne Netzzugriff.
 *
 * **Was keine Datenquelle hat, erscheint nicht** (CLAUDE-design.md, „Vorlage und Abnahme"): kein
 * Budget, keine Stufen der laufenden Kette, kein Verlauf von Durchlauf- und Implementierungszeit. Die
 * Funktionen liefern dort `null`, und die Ansicht lässt die Stelle weg.
 */

/** Die Melder des Entwurfs als Namen — die Werte liegen im Theme. */
export type Melder = 'gruen' | 'bernst' | 'zinnob' | 'stahl' | 'grau' | 'braun'

// Die Formatierer entstehen je Aufruf aus der Sprache (Plan #1638, A7): Deutsch bleibt bei der
// bisherigen Schreibweise, Englisch nimmt die US-Form mit Dezimalpunkt und AM/PM.
const zahl1 = (wert: number, sprache: Sprache) =>
  formatierer(sprache).zahl(wert, { minimumFractionDigits: 1, maximumFractionDigits: 1 })
const zahl2 = (wert: number, sprache: Sprache) =>
  formatierer(sprache).zahl(wert, { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const ganz = (wert: number, sprache: Sprache) => formatierer(sprache).zahl(wert, { maximumFractionDigits: 0 })

const TAG_ZEIT: Readonly<Record<Sprache, Intl.DateTimeFormatOptions>> = {
  de: { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' },
  en: { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' },
}

const ZEIT: Readonly<Record<Sprache, Intl.DateTimeFormatOptions>> = {
  de: { hour: '2-digit', minute: '2-digit' },
  en: { hour: 'numeric', minute: '2-digit' },
}

const zeitFormat = (optionen: Readonly<Record<Sprache, Intl.DateTimeFormatOptions>>, sprache: Sprache) =>
  new Intl.DateTimeFormat(formatierer(sprache).gebietsschema, optionen[sprache])

/** Der Zustand eines Arbeitspakets als Melder (Entwurf: LED grün, gelb, rot, grau). */
export const MELDER_JE_ZUSTAND: Record<NightRunState, Melder> = {
  GREEN: 'gruen',
  YELLOW: 'bernst',
  RED: 'zinnob',
  GREY: 'grau',
}

/**
 * Die Farbe einer Fehlerklasse (Entwurf Z. 632–634, 1612–1651): Rot heißt „die Arbeit ist
 * gescheitert", Bernstein „sie wartet auf etwas", Grau „ein Werkzeug der Prüfung fiel aus".
 */
export const MELDER_JE_FEHLERKLASSE: Record<NightRunErrorClass, Melder> = {
  CHECKS_RED: 'zinnob',
  CHECKS_NOT_STARTED: 'zinnob',
  UNEXPECTED_STATE: 'zinnob',
  HARD_ABORT: 'zinnob',
  TIME_BUDGET_EXCEEDED: 'zinnob',
  STUCK: 'zinnob',
  AWAITING_DECISION: 'bernst',
  DEPENDENCY_UNMET: 'bernst',
  REVIEWER_FAILED: 'grau',
}

/**
 * Der Name der Betriebsart eines Laufs. Das Wörterbuch führt ihn als Eintrag über
 * `NightRunServerMode` — ein neuer Modus ohne Eintrag bricht `tsc`. `INTERACTIVE` steht seit Issue
 * #1016 dabei, damit der Typ vollständig gepflegt ist; die Platte „Letzter Lauf" des Leitstands
 * liest ihre Läufe weiterhin aus der serverseitig auf Nachtläufe beschränkten Laufliste
 * (`NightRunService.list`, Issue #1012) und zeigt das Wort deshalb heute nicht.
 */
export function modusName(mode: NightRunServerMode, sprache: Sprache = 'de'): string {
  return woerterbuch(sprache).LEITSTAND_RECHNUNG.MODUS[mode]
}

/** „1 Vorgang" bzw. „n Vorgänge". */
export function vorgaenge(anzahl: number, sprache: Sprache = 'de'): string {
  return woerterbuch(sprache).LEITSTAND_RECHNUNG.VORGAENGE(anzahl)
}

/** Der jüngste Lauf nach Startzeit; `null` ohne Lauf. Die Reihenfolge der Antwort ist nicht zugesichert. */
export function juengsterLauf(laeufe: readonly NightRunView[]): NightRunView | null {
  if (laeufe.length === 0) {
    return null
  }
  return laeufe.reduce((a, b) => (b.startedAt > a.startedAt ? b : a))
}

/**
 * Der Melder eines ganzen Laufs: läuft er noch, stahl; sonst der schlechteste Zustand seiner Pakete.
 *
 * <p>Die Form ist absichtlich schmal — `complete` und die Zustände. Die Server-Sicht erfüllt sie,
 * und das Anzeigemodell der Nachtlauf-Seite (#988) ebenso; eine zweite Rechenstelle für dieselbe
 * Frage liefe beim nächsten Zustand auseinander.
 *
 * <p><b>Kein Zweig für den Lauf ohne Arbeit</b> (Issue #1186): Trägt der Lauf einen Befund, sagt
 * `NO_WORK` es schon. Der einzige Lauf ohne Befund ist der im Browser geparste, und der kann nach
 * Plan #1181 E10 keinen Grund tragen — ein Zweig hier wäre von keinem Aufrufer erreichbar. Wer die
 * Auskunft „nichts zu tun" braucht, nimmt {@link auskunftOhneArbeit}.
 *
 * <p><b>Kein Zweig für den Abbruchgrund</b> (Issue #1144): Trägt der Lauf einen Befund, entscheidet
 * {@link melderAusBefund} und der Abbruch ist dort behandelt; ohne Befund ist es der eben im
 * Browser geparste Lauf der Nachtlauf-Seite, und der kann nach Plan #1139 E7 nie einen
 * Abbruchgrund tragen. Ein Zweig hier wäre von keinem Aufrufer erreichbar.
 */
export function laufMelder(lauf: {
  complete: boolean
  items: readonly { state: NightRunState; errorClass?: NightRunErrorClass | null }[]
  outcome?: NightRunOutcomeView | null
}): Melder {
  // Traegt der Lauf den Befund des Servers, gilt er. Nur der eben im Browser geparste Lauf der
  // Nachtlauf-Seite hat keinen (#988, Plan #1072 E28) — er ist noch nicht eingeliefert.
  if (lauf.outcome != null) {
    return melderAusBefund(lauf.outcome)
  }
  // Ein laufender Lauf hat noch nichts zu melden und wird nicht rot (Vorspann der fachlichen
  // Kriterien, #1060).
  if (!lauf.complete) {
    return 'stahl'
  }
  // Dieselbe Rangfolge wie NightRunOutcome im Server (#1078): rot vor gelb vor
  // grau-mit-Fehlerklasse. Grau ohne Fehlerklasse ist ein uebergangenes Paket und kein Mangel.
  if (lauf.items.some((item) => item.state === 'RED')) {
    return 'zinnob'
  }
  if (lauf.items.some((item) => item.state === 'YELLOW')) {
    return 'bernst'
  }
  const zurueckgestellt = lauf.items.some(
    (item) => item.state === 'GREY' && item.errorClass != null,
  )
  return zurueckgestellt ? MELDER_JE_ZUSTAND.GREY : 'gruen'
}

/**
 * Der Melder eines Laufs aus dem Befund des Servers.
 *
 * Gelesen wird der **Zustand des massgeblichen Pakets**, nicht das Urteil: Der Server fasst rot und
 * gelb beide zu `FAILED` zusammen, die Anzeige unterscheidet sie aber seit jeher (zinnober gegen
 * bernstein). Ueber `MELDER_JE_ZUSTAND` bleibt die Darstellung deshalb Zeichen fuer Zeichen die von
 * vorher — die Verlagerung aendert den Ort der Rechnung, nicht das Bild.
 *
 * **Ohne massgebliches Paket entscheidet das Urteil** (Issue #1092). Bis #1091 hiess „kein Paket
 * und kein Grund" zwangslaeufig `SUCCEEDED`; seit der Stillefrist trifft es auch den verstummten
 * Lauf — ein `FAILED` ohne Paket und ohne Grund. Der Rueckfall auf Gruen gehoert deshalb allein dem
 * gelungenen Lauf, sonst zeigte die Anzeige einen nicht gelungenen Lauf gruen.
 *
 * <p><b>Oeffentlich seit Issue #1096:</b> Beide Zeilen des Plattform-Leitstands — die laufende und
 * die durchgefuehrte — beziehen ihren Melder hierher. Eine zweite Zuordnung von Ausgang auf Melder
 * waere die zweite Rechnung fuer dieselbe Frage.
 */
export function melderAusBefund(befund: NightRunOutcomeView): Melder {
  if (befund.verdict === 'RUNNING') {
    return 'stahl'
  }
  // Der Lauf, der nicht anlief (Issue #1502), traegt einen Abbruchgrund und steht deshalb **vor**
  // dem Zweig darunter: Er ist keine Stoerung, sondern braun — der Mensch sah den Grund schon.
  if (befund.verdict === 'NOT_STARTED') {
    return 'braun'
  }
  // Der selbst gemeldete Abbruch (Issue #1144) schlaegt das massgebliche Paket: Ein Lauf, der
  // abbrach, ist nie gelungen — auch nicht, wenn sein massgebliches Paket nur zurueckgestellt
  // (grau) oder gelb ist. Ausdruecklich nicht das Grau des Laufs ohne Arbeit: Dort gab es nichts
  // zu tun, hier riss etwas.
  if (befund.abortReason != null) {
    return 'zinnob'
  }
  // Der Lauf, der nichts zu tun fand (Issue #1121): dasselbe Grau wie ein uebergangenes Paket — er
  // ist abgeschlossen und kein Mangel. Den Sinn traegt das Wort daneben, nicht die Farbe. Seit
  // #1185 gilt das fuer jeden Grund: Der Zweig „Rueckfalltext bleibt rot" ist mit #1186 entfallen,
  // weil kein Befund mehr neben einem Grund `FAILED` traegt und er unerreichbar geworden waere.
  // Derselbe neutrale Grauton fuer den von Hand beendeten Lauf (Issue #1197): Er ist keine
  // Stoerung, und was mit ihm geschah, traegt das Wort daneben — nicht die Farbe.
  if (befund.verdict === 'NO_WORK' || befund.verdict === 'CLOSED') {
    return 'grau'
  }
  if (befund.decisiveItem != null) {
    return MELDER_JE_ZUSTAND[befund.decisiveItem.state]
  }
  return befund.verdict === 'SUCCEEDED' ? 'gruen' : 'zinnob'
}

/**
 * Die Auskunft eines Laufs, der nichts zu tun fand — sein Grund; `null` bei jedem anderen Ausgang
 * (Issue #1186, Plan #1181 E10).
 *
 * <p><b>Sie liest allein den Ausgang.</b> `NO_WORK` heisst „nichts zu tun gefunden", gleich ob der
 * Runner seinen Grund meldete oder der Server auf seinen Rueckfalltext zurueckfiel (#1185). Wer
 * stattdessen `noWorkReason` am Datensatz liest, nennt den Grund auch am Lauf, der alle Pakete
 * zurueckstellte — der traegt den Rueckfalltext, ist aber „mit Vorbehalt" und hat nicht nichts
 * gefunden (E11).
 *
 * <p><b>Kein Zweig ohne Befund.</b> Der einzige Lauf ohne Befund ist der eben im Browser geparste
 * der Nachtlauf-Seite, und der traegt nie einen Grund — ein Rueckfall hier waere unerreichbar.
 *
 * <p>Die Form ist absichtlich schmal: Die Sicht eines Laufs und die Zeile des Plattform-Leitstands
 * reichen verschiedene Typen herein und fragen dasselbe.
 */
export function auskunftOhneArbeit(lauf: { outcome?: NightRunOutcomeView | null }): string | null {
  return lauf.outcome?.verdict === 'NO_WORK' ? lauf.outcome.noWorkReason : null
}

/**
 * Ob der Lauf noch unterwegs ist — die eine Stelle, an der Puls, „seit HH:MM" und die Marke
 * „unvollstaendig gemeldet" ihre Aussage holen (Issue #1092).
 *
 * <p>**Nicht `!complete`.** Ein verstummter Lauf hat sich nie abgeschlossen gemeldet und traegt
 * `complete = false` fuer immer; laufen tut er trotzdem nicht. `complete` bleibt wahr in dem, was
 * es sagt — „hat sich abgeschlossen gemeldet" —, aber der **Ausgang** steht seit #1091 im Befund,
 * und nach AK 10 der fachlichen Quelle (#1086) gibt es darueber genau eine Wahrheit.
 *
 * <p>Ohne Befund bleibt `complete` der Massstab: Der eben im Browser geparste Lauf der
 * Nachtlauf-Seite war bei keinem Server (Plan #1072 E28) — dieselbe Grenze, die {@link laufMelder}
 * zieht.
 */
export function laeuftNoch(lauf: {
  complete: boolean
  outcome?: NightRunOutcomeView | null
}): boolean {
  return lauf.outcome == null ? !lauf.complete : lauf.outcome.verdict === 'RUNNING'
}

/** Die Aussage des Laufbands (Entwurf Z. 1203–1230). */
export interface Laufband {
  titel: string
  melder: Melder
  laeuft: boolean
  /** Der jüngste Vorgang; `null`, solange der Lauf keinen gemeldet hat. */
  vorgang: { nummer: number; titel: string } | null
  zeitpunkt: string
  minuten: number
  /** Kosten in Dollar ohne Einheit; `null`, wenn der Verbrauch nicht gemessen wurde. */
  kosten: string | null
}

export function laufband(lauf: NightRunView, sprache: Sprache = 'de'): Laufband {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  const modus = modusName(lauf.mode, sprache)
  const gesamt = lauf.items.length
  const letzter = lauf.items.at(-1)
  // Die Auskunft kommt aus dem Befund und nicht aus `lauf.noWorkReason` (Issue #1186): Ein Lauf, der
  // alle Pakete zurueckstellte, traegt den Rueckfalltext am Datensatz, ist aber „mit Vorbehalt" —
  // sein Titel bleibt der regulaere (Plan #1181 E11).
  const ohneArbeit = auskunftOhneArbeit(lauf)
  let titel: string
  if (lauf.abortReason != null) {
    // Der Abbruchgrund steht vor allem anderen (Issue #1144, Plan #1139 E6): Er verdraengt den
    // Rueckfalltext „Nichts abgearbeitet — Grund unbekannt" ebenso wie die Zahl der Vorgaenge —
    // die sagt an einem abgebrochenen Lauf nicht, woran er starb.
    titel = abbruchText(lauf, lauf.abortReason)
  } else if (ohneArbeit != null) {
    // Der Grund steht statt „abgeschlossen — 0 Vorgaenge": Die Zahl sagt dasselbe noch einmal,
    // der Grund sagt, warum.
    titel = ohneArbeit
  } else if (lauf.complete) {
    titel = t.LAUF_ABGESCHLOSSEN(modus, vorgaenge(gesamt, sprache))
  } else if (gesamt === 0) {
    titel = t.LAUF_LAEUFT(modus)
  } else {
    const bearbeitet = lauf.items.filter((item) => item.state !== 'GREY').length
    titel = t.LAUF_LAEUFT_VORGANG(modus, bearbeitet, gesamt)
  }
  // Puls und Zeitpunkt kommen aus dem Befund, nicht aus `complete` (#1092): Ein verstummter Lauf
  // pulste sonst gruen mit „seit HH:MM" weiter, waehrend der Plattform-Leitstand ihn als nicht
  // gelungen fuehrt.
  const laeuft = laeuftNoch(lauf)
  return {
    titel,
    melder: laufMelder(lauf),
    laeuft,
    vorgang: letzter ? { nummer: letzter.cardNumber, titel: letzter.title } : null,
    zeitpunkt: laeuft ? t.SEIT(uhrzeit(lauf.startedAt, sprache)) : t.BEGINN(tagZeit(lauf.startedAt, sprache)),
    minuten: Math.round(lauf.durationMs / 60_000),
    kosten: lauf.usage?.costUsd == null ? null : dollar(lauf.usage.costUsd, sprache),
  }
}

/** Ein Dollarbetrag mit zwei Nachkommastellen, ohne Einheit. */
export function dollar(usd: number, sprache: Sprache = 'de'): string {
  return zahl2(usd, sprache)
}

/** Dollar mit zwei Nachkommastellen und Einheit; `null` bleibt `null` — nicht gemessen ist nicht 0. */
export function kostenText(usd: number | null, sprache: Sprache = 'de'): string | null {
  return usd === null ? null : woerterbuch(sprache).LEITSTAND_RECHNUNG.KOSTEN(dollar(usd, sprache))
}

/** Die Teile einer Paketdauer: `mm`/`h`, `mm`, `ss` — Grundlage beider Schreibweisen. */
function paketDauerTeile(ms: number): { h: number; m: number; s: number } {
  const sekunden = Math.round(ms / 1000)
  return { h: Math.floor(sekunden / 3600), m: Math.floor((sekunden % 3600) / 60), s: sekunden % 60 }
}

/**
 * Dauer eines Arbeitspakets wie im Entwurf: `mm:ss`, ab einer Stunde `h:mm:ss`; ohne Messung `—`.
 *
 * <p>Wert und Einheit stehen getrennt wie bei {@link laufDauerGeteilt} (#1245): Nackt neben der
 * Startzeit im Kopf las sich „12:56" wie eine Uhrzeit. Die Einheit steht klein hinter dem Wert und
 * macht die Angabe als Dauer erkennbar, ohne die Spalten zu verschieben. Ohne Messung bleibt die
 * Einheit leer — „—" zählt nichts, was eine Einheit hätte.
 */
export function paketDauer(ms: number | null): { wert: string; einheit: string } {
  if (ms === null) {
    return { wert: '—', einheit: '' }
  }
  const { h, m, s } = paketDauerTeile(ms)
  const ss = String(s).padStart(2, '0')
  return h > 0
    ? { wert: `${h}:${String(m).padStart(2, '0')}:${ss}`, einheit: 'h' }
    : { wert: `${String(m).padStart(2, '0')}:${ss}`, einheit: 'min' }
}

/**
 * Dieselbe Dauer ausgeschrieben als Beschriftung für Maus und Vorlesewerkzeug (#1245): „Dauer
 * 12 min 56 s", ab einer Stunde „Dauer 1 h 2 min 10 s", ohne Messung „Dauer nicht gemessen".
 * Ausgeschrieben statt `mm:ss`, weil ein Vorlesewerkzeug „12:56" als Uhrzeit spricht.
 */
export function paketDauerBeschriftung(ms: number | null, sprache: Sprache = 'de'): string {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  if (ms === null) {
    return t.DAUER_NICHT_GEMESSEN
  }
  const { h, m, s } = paketDauerTeile(ms)
  return h > 0 ? t.DAUER_STUNDEN(h, m, s) : t.DAUER_MINUTEN(m, s)
}

/**
 * Die Wartezeit eines Pakets auf einen freien Platz für seinen Prüflauf (Issue #1878, Plan #1876
 * E15): „12 min 56 s", ab einer Stunde „1 h 2 min 10 s", eine gemeldete 0 als „0 min 0 s". Ohne
 * Präfix wie {@link paketDauerBeschriftung} und sekundengenau statt {@link laufDauer}: Sonst wäre
 * eine gemeldete 0 von 25 Sekunden nicht zu unterscheiden.
 */
export function wartezeit(ms: number, sprache: Sprache = 'de'): string {
  const t = woerterbuch(sprache).GLEICHZEITIGKEIT
  const { h, m, s } = paketDauerTeile(ms)
  return h > 0 ? t.WARTEZEIT_STUNDEN(h, m, s) : t.WARTEZEIT_MINUTEN(m, s)
}

/** Dauer eines Laufs als „4 h 12 min" bzw. „12 min". */
export function laufDauer(ms: number, sprache: Sprache = 'de'): string {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  const minuten = Math.round(ms / 60_000)
  const h = Math.floor(minuten / 60)
  return h > 0 ? t.LAUFDAUER_STUNDEN(h, minuten % 60) : t.LAUFDAUER_MINUTEN(minuten)
}

/**
 * Dieselbe Dauer in Wert und Einheit getrennt, für das Instrument „Dauer" der Laufplatte (#988,
 * Mockup `docs/mockup-nachtlauf-lauf.html` Z. 397: „4:12 h"). Nicht {@link laufDauer}: Ein
 * Instrument setzt die Einheit klein hinter den Wert, und „4 h 12 min" ließe sich dafür nicht
 * teilen. Nicht {@link paketDauer}: Die zählt Sekunden mit, und über vier Stunden sagt „4:12:00"
 * nichts, was „4:12 h" nicht kürzer sagte.
 */
export function laufDauerGeteilt(ms: number): { wert: string; einheit: string } {
  const minuten = Math.round(ms / 60_000)
  const h = Math.floor(minuten / 60)
  return h > 0
    ? { wert: `${h}:${String(minuten % 60).padStart(2, '0')}`, einheit: 'h' }
    : { wert: String(minuten), einheit: 'min' }
}

/**
 * Ein Zeitpunkt als Tag und Uhrzeit („14.09. 23:10", englisch „Sep 14, 11:10 PM") — Beginn eines
 * Laufs in Notiz und Metazeile.
 */
export function tagZeit(iso: string, sprache: Sprache = 'de'): string {
  return zeitFormat(TAG_ZEIT, sprache).format(new Date(iso))
}

/**
 * Ein Zeitpunkt als blosse Uhrzeit („02:41") — das „seit HH:MM" an einem laufenden Vorgang
 * (Entwurf `docs/entwurf-leitstand.html` Z. 1164–1165, 1205–1207).
 *
 * <p>Exportiert seit Issue #1098: Die laufende Zeile des Plattform-Leitstands sagt „läuft seit
 * HH:MM" und {@link laufband} sagt „seit HH:MM" — zwei Stellen, ein Format. Ein zweiter
 * `Intl.DateTimeFormat` daneben liefe beim naechsten Feinschliff auseinander.
 */
export function uhrzeit(iso: string, sprache: Sprache = 'de'): string {
  return zeitFormat(ZEIT, sprache).format(new Date(iso))
}

/**
 * Die Laufzeit eines laufenden Runs als `HH:MM:SS` („läuft seit 01:23:22", #1246) — sekundengenau,
 * weil der Plattform-Leitstand sie jede Sekunde auffrischt.
 *
 * <p>Angefangene Sekunden werden abgeschnitten, nicht gerundet: Sonst spränge die Anzeige bei einem
 * Takt, der nicht genau auf der Sekundengrenze liegt, um eine Sekunde vor. Über 24 Stunden zählt
 * die Stunde weiter, und ein Uhrversatz zwischen Server und Browser bleibt bei `00:00:00`.
 */
export function laufzeitUhr(ms: number): string {
  const sekunden = Math.max(0, Math.floor(ms / 1000))
  const zwei = (n: number) => String(n).padStart(2, '0')
  return `${zwei(Math.floor(sekunden / 3600))}:${zwei(Math.floor((sekunden % 3600) / 60))}:${zwei(sekunden % 60)}`
}

/**
 * Der Abbruchgrund, wie Band und Notiz ihn zeigen: beim Lauf, der nicht anlief, mit dem Wort davor
 * (Issue #1502, Plan #1498 E9) — sonst stuende die braune LED neben einem Grund, der wie jeder
 * andere Abbruch klingt. Die uebrigen Abbrueche bleiben beim blossen Grund.
 */
function abbruchText(lauf: NightRunView, grund: string): string {
  return lauf.outcome.verdict === 'NOT_STARTED' ? `${NIGHT_RUN_VERDICT_TEXT.NOT_STARTED} — ${grund}` : grund
}

/** Die Notiz im Kopf der Platte „Letzter Run": Beginn, Dauer, Zahl der Pakete. */
export function laufNotiz(lauf: NightRunView, sprache: Sprache = 'de'): string {
  const pakete = woerterbuch(sprache).LEITSTAND_RECHNUNG.PAKETE(lauf.items.length)
  const stand = `${tagZeit(lauf.startedAt, sprache)} · ${laufDauer(lauf.durationMs, sprache)} · ${pakete}`
  // Der Abbruchgrund haengt an derselben Stelle wie die Auskunft eines Laufs ohne Arbeit und hat
  // Vorrang vor ihr (Issue #1144, Plan #1139 E6) — beide zugleich gibt es nicht. Die Auskunft kommt
  // aus dem Befund (Issue #1186): Der Lauf mit zurueckgestellten Paketen traegt den Rueckfalltext,
  // hat aber nicht nichts gefunden — in seiner Notiz steht kein Grund (Plan #1181 E11).
  const grund = lauf.abortReason == null ? auskunftOhneArbeit(lauf) : abbruchText(lauf, lauf.abortReason)
  return grund == null ? stand : `${stand} · ${grund}`
}

/**
 * Der Anteil des Zwischenspeichers an der Eingabe in Prozent (#988, Instrument „Cache-Quote");
 * `null`, wo eine der beiden Zahlen fehlt oder die Eingabe null ist.
 *
 * <p><b>Dieselbe Formel wie am Server</b> (`NightRunUsage#cachedInputSharePercent`): Zwischenspeicher
 * mal hundert geteilt durch Eingabe, `null` ohne eine der beiden Zahlen oder bei Eingabe null. Die
 * Sicht eines Laufs (`api/nightRuns.ts`) führt den fertigen Anteil nicht — nur die Verbrauchs-Sicht
 * tut das. Gerechnet wird hier deshalb, aber nicht anders.
 *
 * <p><b>Ohne Bezugsgröße kein Prozentwert.</b> „0 %" behauptete eine gemessene Quote von null,
 * „100 %" eine vollständige Wiederverwendung — beides sind Aussagen über eine Division, die es
 * nicht gibt. Eine gemessene Null im Zwischenspeicher ist dagegen ein Wert: Dort lief die Messung
 * und ergab nichts.
 */
export function cacheQuote(zwischenspeicher: number | null, eingabe: number | null): number | null {
  if (zwischenspeicher === null || eingabe === null || eingabe === 0) {
    return null
  }
  return Math.round((zwischenspeicher / eingabe) * 100)
}

/** Ob ein Arbeitspaket ein Abbruch ist — der Filter „Nur Abbrüche" (Entwurf Z. 1419). */
export function istAbbruch(item: NightRunItemView): boolean {
  return item.state === 'RED' || item.state === 'YELLOW'
}

/** Kurzer Commit-Hash wie im Entwurf (sieben Zeichen). */
export function kurzHash(hash: string): string
export function kurzHash(hash: string | null): string | null
export function kurzHash(hash: string | null): string | null {
  return hash === null ? null : hash.slice(0, 7)
}

/** Die erste Zeile eines Auszugs — die Zeile unter dem Titel ist einzeilig. */
export function ersteZeile(text: string | null): string | null {
  const zeile = text?.split('\n').find((z) => z.trim() !== '')
  return zeile === undefined ? null : zeile.trim()
}

// ---------------------------------------------------------------------------------------------
// Kacheln
// ---------------------------------------------------------------------------------------------

/** Die Richtung eines Deltas: gut (grün), schlecht (zinnober) oder neutral. */
export type DeltaArt = 'gut' | 'schlecht' | 'neutral'

export interface Delta {
  text: string
  art: DeltaArt
}

export interface Kachel {
  /** `null` ohne Datenbasis — die Ansicht zeigt dann einen Leerwert, keine Null. */
  wert: string | null
  einheit: string
  basis: string
  /** Werte der Sparkline; `null`, wenn es keinen Verlauf gibt. */
  verlauf: readonly number[] | null
  delta: Delta | null
}

/** Durchsatz · Woche (Entwurf Z. 1236–1258): letzte Woche, Verlauf über zwölf, Delta zur Vorwoche. */
export function durchsatzKachel(wochen: readonly WeeklyThroughput[], sprache: Sprache = 'de'): Kachel {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  const werte = wochen.map((w) => w.doneCount)
  if (werte.every((w) => w === 0)) {
    return { wert: null, einheit: t.KARTEN, basis: t.WOCHEN(werte.length), verlauf: null, delta: null }
  }
  const letzte = werte.at(-1)!
  const vorige = werte.at(-2) ?? 0
  return {
    wert: ganz(letzte, sprache),
    einheit: letzte === 1 ? t.KARTE : t.KARTEN,
    basis: t.WOCHEN(werte.length),
    verlauf: werte,
    delta: wochenDelta(letzte, vorige, sprache),
  }
}

function wochenDelta(letzte: number, vorige: number, sprache: Sprache): Delta {
  if (letzte === vorige) {
    return { text: '± 0', art: 'neutral' }
  }
  // Gleichstand kehrt oben schon zurueck; `>` und `>=` sind hier darum gleichwertig, und ein Test
  // dagegen koennte nur einen Fall pinnen, den diese Zeile nie sieht (#1245).
  // Stryker disable next-line EqualityOperator: gleichwertiger Mutant — Gleichstand ist oben abgefangen
  const art: DeltaArt = letzte > vorige ? 'gut' : 'schlecht'
  // Stryker disable next-line EqualityOperator: gleichwertiger Mutant — Gleichstand ist oben abgefangen
  const pfeil = letzte > vorige ? '▲' : '▼'
  if (vorige === 0) {
    return { text: woerterbuch(sprache).LEITSTAND_RECHNUNG.ZUR_VORWOCHE(pfeil, letzte), art }
  }
  return { text: `${pfeil} ${ganz(Math.round((Math.abs(letzte - vorige) / vorige) * 100), sprache)} %`, art }
}

/** Durchlaufzeit in Tagen (Entwurf Z. 1260–1282). Kein Verlauf, kein Delta: Die Antwort trägt nur den Schnitt. */
export function durchlaufKachel(sekunden: number | null, stichprobe: number, sprache: Sprache = 'de'): Kachel {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  return {
    wert: sekunden === null ? null : zahl1(sekunden / 86_400, sprache),
    einheit: t.TAGE,
    basis: t.KARTEN_ANZAHL(stichprobe),
    verlauf: null,
    delta: null,
  }
}

/**
 * Implementierungszeit (Entwurf Z. 1284–1306): wie lange eine erledigte Karte in In Progress lag.
 * Unter einer Stunde in Minuten — KI-Umsetzungen dauern oft weniger, und „0,3 Stunden" liest sich
 * schlecht.
 */
export function implementierungKachel(sekunden: number | null, stichprobe: number, sprache: Sprache = 'de'): Kachel {
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  const basis = t.KARTEN_ANZAHL(stichprobe)
  if (sekunden === null || stichprobe === 0) {
    return { wert: null, einheit: t.STUNDEN, basis, verlauf: null, delta: null }
  }
  // Die Grenze liegt bei den gerundeten Minuten: 3570 s wären sonst „60 Minuten" statt „1,0 Stunden".
  const minuten = Math.round(sekunden / 60)
  const inMinuten = minuten < 60
  return {
    wert: inMinuten ? ganz(minuten, sprache) : zahl1(sekunden / 3600, sprache),
    einheit: inMinuten ? t.MINUTEN : t.STUNDEN,
    basis,
    verlauf: null,
    delta: null,
  }
}

/** Anteil grüner Pakete über die aufbewahrten Läufe (Entwurf Z. 1308–1323); graue zählen nicht. */
export interface GruenAnteil {
  prozent: number | null
  gruen: number
  gelb: number
  rot: number
  gesamt: number
}

export function gruenAnteil(laeufe: readonly NightRunView[]): GruenAnteil {
  const gezaehlt = paketZaehlung(laeufe.flatMap((lauf) => lauf.items))
  return {
    prozent: gezaehlt.gesamt === 0 ? null : Math.round((gezaehlt.gruen / gezaehlt.gesamt) * 100),
    ...gezaehlt,
  }
}

/**
 * Die Pakete einer Menge nach Zustand gezählt — grün, gelb, rot und ihre Summe. **Graue zählen
 * nicht mit**: Ein übergangener Vorgang lief nie, und ihn in die Summe zu nehmen machte aus der
 * Auswahlregel eines Laufs einen Mangel. Dieselbe Grenze, die `processedCount` zieht.
 *
 * <p>Sie nimmt nur den Zustand und nicht die ganze Server-Sicht: Der Anteil des Leitstands
 * ({@link gruenAnteil}) und das Instrument „Pakete" der Laufplatte (#988) reichen verschiedene
 * Formen herein, zählen aber dasselbe.
 */
export function paketZaehlung(
  pakete: readonly { state: NightRunState }[],
): { gruen: number; gelb: number; rot: number; gesamt: number } {
  const gruen = pakete.filter((p) => p.state === 'GREEN').length
  const gelb = pakete.filter((p) => p.state === 'YELLOW').length
  const rot = pakete.filter((p) => p.state === 'RED').length
  return { gruen, gelb, rot, gesamt: gruen + gelb + rot }
}

/**
 * Punkte einer Sparkline im Rahmen 124 × 36 des Entwurfs: links 2, rechts 122, oben 4, unten 30.
 * Ein einzelner Wert oder lauter gleiche Werte liegen auf halber Höhe.
 */
export function funkenPunkte(werte: readonly number[]): Array<{ x: number; y: number }> {
  const min = Math.min(...werte)
  const max = Math.max(...werte)
  const schritt = werte.length > 1 ? 120 / (werte.length - 1) : 0
  return werte.map((wert, i) => ({
    x: Math.round((2 + i * schritt) * 10) / 10,
    y: max === min ? 17 : Math.round((30 - ((wert - min) / (max - min)) * 26) * 10) / 10,
  }))
}

/** Die Kalenderwoche nach ISO 8601 eines Wochenbeginns — Beschriftung unter dem Balkenwerk. */
export function kalenderwoche(iso: string): number {
  const datum = new Date(iso)
  const tag = new Date(Date.UTC(datum.getUTCFullYear(), datum.getUTCMonth(), datum.getUTCDate()))
  const wochentag = tag.getUTCDay() || 7
  tag.setUTCDate(tag.getUTCDate() + 4 - wochentag)
  const jahresbeginn = new Date(Date.UTC(tag.getUTCFullYear(), 0, 1))
  return Math.ceil(((tag.getTime() - jahresbeginn.getTime()) / 86_400_000 + 1) / 7)
}

/** Höhen der Balken in Prozent des höchsten Werts; ohne Wert über null steht jeder Balken bei 0. */
export function balkenHoehen(werte: readonly number[]): number[] {
  const max = Math.max(0, ...werte)
  return werte.map((wert) => (max === 0 ? 0 : Math.round((wert / max) * 100)))
}

/**
 * Balkenhöhen für Werte mit Lücken (Issue #1542, E6): Eine Woche ohne Messung bleibt `null` und
 * bekommt keinen Balken; eine gemessene steht mindestens bei 3 %, damit ein kleiner Mittelwert neben
 * einem großen nicht wie eine Lücke aussieht.
 */
export function balkenHoehenMitLuecken(werte: readonly (number | null)[]): (number | null)[] {
  // Stryker disable next-line ConditionalExpression,MethodExpression: gleichwertig — Math.max nimmt null als 0, und die 0 steht schon als Untergrenze
  const max = Math.max(0, ...werte.filter((wert) => wert !== null))
  return werte.map((wert) => {
    if (wert === null) return null
    const anteil = max === 0 ? 0 : Math.round((wert / max) * 100)
    return Math.max(3, anteil)
  })
}

/** Eine Zeile der Abbruchgründe (Entwurf Z. 1606–1653): Klasse, Zahl, Breite relativ zur häufigsten. */
export interface Klassenzeile {
  klasse: NightRunErrorClass
  zahl: number
  breite: number
  melder: Melder
}

export function abbruchgruende(zaehler: NightRunErrorClassCounts): Klassenzeile[] {
  const eintraege = (Object.entries(zaehler) as Array<[NightRunErrorClass, number]>).filter(([, zahl]) => zahl > 0)
  const max = Math.max(0, ...eintraege.map(([, zahl]) => zahl))
  return eintraege
    .toSorted((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
    .map(([klasse, zahl]) => ({
      klasse,
      zahl,
      breite: Math.round((zahl / max) * 100),
      melder: MELDER_JE_FEHLERKLASSE[klasse],
    }))
}

/** Eine Token-Menge in der Einheit des Entwurfs: „4,82 Mio", „186 Tsd" oder die Zahl selbst. */
export function tokenMenge(anzahl: number | null, sprache: Sprache = 'de'): { wert: string; einheit: string } | null {
  if (anzahl === null) {
    return null
  }
  const t = woerterbuch(sprache).LEITSTAND_RECHNUNG
  if (anzahl >= 1_000_000) {
    return { wert: zahl2(anzahl / 1_000_000, sprache), einheit: t.MIO }
  }
  if (anzahl >= 1000) {
    return { wert: ganz(Math.round(anzahl / 1000), sprache), einheit: t.TSD }
  }
  return { wert: ganz(anzahl, sprache), einheit: t.TOKEN }
}

/** Die Eintraege **eines** Projekts, in der Reihenfolge der Server-Antwort (#1087). */
export interface Projektgruppe<T> {
  projectId: number
  projectName: string
  /** Die zuletzt vom Kit gemeldete Strenge-Stufe des Projekts (Issue #2014), aus dem ersten Eintrag. */
  strictness?: Strenge | null
  eintraege: T[]
}

/**
 * Gruppiert die Antwort nach Projekt, **ohne** neu zu sortieren (#1087).
 *
 * Der Server liefert `started_at DESC, id DESC`, und eine `Map` behaelt die Einfuegereihenfolge:
 * Die Gruppen stehen damit in der Reihenfolge ihres jeweils ersten — und deshalb juengsten —
 * Eintrags, und innerhalb einer Gruppe bleibt die Reihenfolge der Antwort erhalten. Ein zweites
 * Sortieren im Browser waere eine zweite Fassung von „juengste zuoberst"; sie liefe auseinander,
 * sobald der Server seine Sortierung aendert.
 */
export function nachProjekt<
  T extends { projectId: number; projectName: string; strictness?: Strenge | null },
>(
  liste: readonly T[],
): Projektgruppe<T>[] {
  const gruppen = new Map<number, Projektgruppe<T>>()
  for (const eintrag of liste) {
    const gruppe = gruppen.get(eintrag.projectId)
    if (gruppe === undefined) {
      gruppen.set(eintrag.projectId, {
        projectId: eintrag.projectId,
        projectName: eintrag.projectName,
        strictness: eintrag.strictness,
        eintraege: [eintrag],
      })
    } else {
      gruppe.eintraege.push(eintrag)
    }
  }
  return [...gruppen.values()]
}

/** Eine Token-Menge als Fließtext („3,66 Mio", „710 Tsd"). */
export function tokenText(anzahl: number, sprache: Sprache = 'de'): string {
  const menge = tokenMenge(anzahl, sprache)!
  return `${menge.wert} ${menge.einheit}`
}
