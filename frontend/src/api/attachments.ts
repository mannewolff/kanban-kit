// Diese vier Aufrufe laufen bewusst an `apiFetch` vorbei (Multipart-Upload, Blob-Abruf) und
// melden eine `401` deshalb selbst, damit auch hier die Sitzungsregel greift. Die Kopfzeile
// `X-Vorschau` tragen sie wie jeder andere Aufruf (Plan #1914, E8). `upload` liest den Rumpf
// einer Fehlerantwort, damit der Grund des Servers (etwa „Datei zu groß“) ankommt (Issue #2516).
import { ApiError, fehlerAusAntwort, notifyUnauthorized, vorschauKopf } from './client'

export interface Attachment {
  id: number
  cardId: number
  filename: string
  contentType: string
  size: number
  createdAt: string
}

async function listAttachments(cardId: number): Promise<Attachment[]> {
  const res = await fetch(`/api/cards/${cardId}/attachments`, { credentials: 'include', headers: vorschauKopf() })
  if (!res.ok) {
    notifyUnauthorized(res.status)
    throw new ApiError(res.status, res.statusText)
  }
  return res.json()
}

async function upload(cardId: number, file: File): Promise<Attachment> {
  const form = new FormData()
  form.append('file', file)
  const res = await fetch(`/api/cards/${cardId}/attachments`, {
    method: 'POST',
    credentials: 'include',
    headers: vorschauKopf(), // KEIN Content-Type: Den setzt der Browser samt multipart-Boundary
    body: form,
  })
  if (!res.ok) {
    notifyUnauthorized(res.status)
    throw await fehlerAusAntwort(res)
  }
  return res.json()
}

async function remove(id: number): Promise<void> {
  const res = await fetch(`/api/attachments/${id}`, {
    method: 'DELETE',
    credentials: 'include',
    headers: vorschauKopf(),
  })
  if (!res.ok) {
    notifyUnauthorized(res.status)
    throw new ApiError(res.status, res.statusText)
  }
}

/** Lädt den Blob (für die Inline-Vorschau; der Download-Endpunkt liefert Content-Disposition: attachment). */
async function fetchBlob(id: number): Promise<Blob> {
  const res = await fetch(`/api/attachments/${id}`, { credentials: 'include', headers: vorschauKopf() })
  if (!res.ok) {
    notifyUnauthorized(res.status)
    throw new ApiError(res.status, res.statusText)
  }
  return res.blob()
}

export const attachmentsApi = { list: listAttachments, upload, remove, fetchBlob }
export type AttachmentsApi = typeof attachmentsApi
