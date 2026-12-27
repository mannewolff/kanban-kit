import { apiFetch } from './client'

/** Eine Person auf der Liste der Freigabeberechtigten (Issue #2317); die Rolle liefert der Server nicht mit. */
export interface PublishApprover {
  userId: number
  displayName: string
  addedAt: string
}

/** Zustand eines Veröffentlichungsauftrags (Vertrag V3). */
export type PublishOrderState = 'open' | 'confirmed' | 'started' | 'rejected' | 'expired'

/** Grund, den das Kit mit dem Stand meldet (Vertrag V5). */
export type PublishOrderReason =
  | 'confirmation-missing'
  | 'confirmation-mismatch'
  | 'confirmer-not-eligible'
  | 'no-approvers'
  | 'shared-login'
  | 'expired'

/** Die Bestätigung eines Auftrags; `eligible` gilt für den Augenblick des Lesens. */
export interface PublishOrderConfirmation {
  userId: number
  name: string
  at: string
  access: 'SESSION' | 'APP'
  /** Ob die Person die Phrase in der Desktop-App getippt hat, statt zu klicken. */
  typed: boolean
  eligible: boolean
}

/** Ein Veröffentlichungsauftrag zum Anzeigen (`PublishOrderEntryView`, Issue #2320). */
export interface PublishOrder {
  id: string
  runId: string
  commit: string
  mergeProduction: boolean
  /** Rechner des Auftrags; fehlt für einen Kunden des Projekts (Plan #2310 E12). */
  requestedOn?: string
  requestedAt: string
  expiresAt: string
  state: PublishOrderState
  reason: PublishOrderReason | null
  /** Satz des Kits, reiner Text. */
  text: string | null
  confirmation: PublishOrderConfirmation | null
  creatorAccess: 'KIT' | 'STANDARD'
  projectId: number
  projectName: string
  boardId: number
  boardName: string
}

/** Weg einer Zustimmung oder eines Widerrufs im Browser-Aufruf: Anmeldung im Browser oder Desktop-App. */
export type StandingConsentAccess = 'SESSION' | 'APP'

/** Die dauerhafte Zustimmung eines Boards (Plan #2477 E7); Person leer bei gelöschtem Konto (E14). */
export interface StandingConsent {
  userId: number | null
  name: string | null
  at: string
  access: StandingConsentAccess
  /** Ob sie jetzt zählt; das entscheidet der Server. */
  eligible: boolean
}

/** Grund, aus dem eine Zustimmung endete. */
export type StandingConsentEndReason = 'revoked' | 'eligibility-lost' | 'board-archived'

/** Das Ende einer Zustimmung; Person und Weg nur beim Widerruf, die Person leer bei gelöschtem Konto. */
export interface StandingConsentEnd {
  userId: number | null
  name: string | null
  at: string
  access: StandingConsentAccess | null
  reason: StandingConsentEndReason
}

/** Ein Eintrag des Verlaufs: Beginn einer Zustimmung und, wenn sie endete, ihr Ende. */
export interface StandingConsentHistoryEntry {
  userId: number | null
  name: string | null
  at: string
  access: StandingConsentAccess
  end: StandingConsentEnd | null
}

/** Stand, Rechte und Verlauf der Zustimmung, wie die lesende Person sie sieht (Issue #2481). */
export interface StandingConsentState {
  approversDefined: boolean
  consent: StandingConsent | null
  /** Falsch bei fremdem und archiviertem Board. */
  available: boolean
  mayConsent: boolean
  mayRevoke: boolean
  /** Jede Zustimmung, jüngste zuerst. */
  history: StandingConsentHistoryEntry[]
}

const pfadZustimmung = (boardId: number) => `/api/boards/${boardId}/publish-standing-consent`

const pfad = (projectId: number) => `/api/projects/${projectId}/publish-approvers`

/** Aufrufe rund um Veröffentlichungsaufträge (Plan #2310): die Einträge und ihre Bestätigung, die Freigabeberechtigten je Projekt. */
export const publishOrdersApi = {
  /** Die 10 jüngsten Einträge des Boards, jüngster zuerst. */
  listByBoard: (boardId: number) => apiFetch<PublishOrder[]>(`/api/boards/${boardId}/publish-orders`),
  /** Die 10 jüngsten Einträge aus allen eigenen Projekten, jüngster zuerst. */
  listMobile: () => apiFetch<PublishOrder[]>('/api/mobil/publish-orders'),
  confirm: (id: string) => apiFetch<void>(`/api/publish-orders/${id}/confirmation`, { method: 'POST' }),
  listApprovers: (projectId: number) => apiFetch<PublishApprover[]>(pfad(projectId)),
  addApprover: (projectId: number, userId: number) =>
    apiFetch<void>(pfad(projectId), { method: 'POST', body: JSON.stringify({ userId }) }),
  removeApprover: (projectId: number, userId: number) =>
    apiFetch<void>(`${pfad(projectId)}/${userId}`, { method: 'DELETE' }),
  /** Die dauerhafte Zustimmung des Boards mit Rechten und Verlauf (Plan #2477 E7). */
  getStandingConsent: (boardId: number) => apiFetch<StandingConsentState>(pfadZustimmung(boardId)),
  /** Stimmt auf Dauer zu, ohne Rumpf; die Antwort ist der Stand wie beim Lesen. */
  giveStandingConsent: (boardId: number) =>
    apiFetch<StandingConsentState>(pfadZustimmung(boardId), { method: 'POST' }),
  revokeStandingConsent: (boardId: number) => apiFetch<void>(pfadZustimmung(boardId), { method: 'DELETE' }),
}
