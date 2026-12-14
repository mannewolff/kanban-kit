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
}
