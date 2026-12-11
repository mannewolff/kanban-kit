import { apiFetch } from './client'

/** Eine Person auf der Liste der Freigabeberechtigten (Issue #2317); die Rolle liefert der Server nicht mit. */
export interface PublishApprover {
  userId: number
  displayName: string
  addedAt: string
}

const pfad = (projectId: number) => `/api/projects/${projectId}/publish-approvers`

/** Aufrufe rund um Veröffentlichungsaufträge (Plan #2310): die Freigabeberechtigten je Projekt. */
export const publishOrdersApi = {
  listApprovers: (projectId: number) => apiFetch<PublishApprover[]>(pfad(projectId)),
  addApprover: (projectId: number, userId: number) =>
    apiFetch<void>(pfad(projectId), { method: 'POST', body: JSON.stringify({ userId }) }),
  removeApprover: (projectId: number, userId: number) =>
    apiFetch<void>(`${pfad(projectId)}/${userId}`, { method: 'DELETE' }),
}
