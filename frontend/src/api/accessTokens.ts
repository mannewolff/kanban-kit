import { apiFetch } from './client'

/** Art eines Zugangs. Spiegelt AccessTokenArt im Backend. */
export type ZugangsArt = 'STANDARD' | 'APP' | 'KIT' | 'PRUEFUNG'

/** Persönliches API-Token (ohne Hash/Klartext). Spiegelt AccessTokenView im Backend. */
export interface AccessToken {
  id: number
  name: string
  projectId: number | null
  boardId: number | null
  createdAt: string
  lastUsedAt: string | null
  revoked: boolean
  art: ZugangsArt
}

/** Antwort beim Anlegen: der Klartext wird GENAU EINMAL zurückgegeben. */
export interface CreatedAccessToken {
  id: number
  name: string
  plaintext: string
}

/** Eine Zeile der Verwaltung ohne Zugang: nur das Board ist bekannt. */
interface AppZugangOhneToken {
  tokenId: null
  inhaberName: null
  eigener: false
  createdAt: null
  lastUsedAt: null
  art: ZugangsArt
}

/** Eine Zeile der Verwaltung mit wirksamem Zugang. `eigener`: Der Aufrufer darf erneuern. */
export interface AppZugangMitToken {
  tokenId: number
  projectId: number
  projectName: string
  boardId: number
  boardName: string
  inhaberName: string
  eigener: boolean
  createdAt: string
  lastUsedAt: string | null
  art: ZugangsArt
}

/** Je Board eine Zeile, ohne Klartext. Spiegelt AppZugangZeile im Backend. */
export type AppZugangZeile =
  | (AppZugangOhneToken & Pick<AppZugangMitToken, 'projectId' | 'projectName' | 'boardId' | 'boardName'>)
  | AppZugangMitToken

/** Ein Zugang des Kits an einem Board, ohne Klartext. Spiegelt KitZugangView im Backend. */
export interface KitZugang {
  id: number
  name: string
  projectId: number
  boardId: number
  /** `null`, wenn das Board nicht mehr sichtbar ist. */
  boardName: string | null
  /** Anzeigename der anlegenden Person; `null`, wenn ihr Konto nicht mehr besteht. */
  angelegtVon: string | null
  createdAt: string
  lastUsedAt: string | null
  revoked: boolean
  art: ZugangsArt
}

export const accessTokensApi = {
  list: () => apiFetch<AccessToken[]>('/api/access-tokens'),
  /** Ohne `art` entsteht ein gewöhnliches Token; das Feld fehlt dann im Aufruf. */
  create: (name: string, projectId?: number | null, boardId?: number | null, art?: ZugangsArt) =>
    apiFetch<CreatedAccessToken>('/api/access-tokens', {
      method: 'POST',
      body: JSON.stringify({ name, projectId, boardId, art }),
    }),
  revoke: (id: number) => apiFetch<void>(`/api/access-tokens/${id}`, { method: 'DELETE' }),
  listApp: () => apiFetch<AppZugangZeile[]>('/api/access-tokens/app'),
  createApp: (projectId: number, boardId: number) =>
    apiFetch<CreatedAccessToken>('/api/access-tokens/app', {
      method: 'POST',
      body: JSON.stringify({ projectId, boardId }),
    }),
  renewApp: (id: number) =>
    apiFetch<CreatedAccessToken>(`/api/access-tokens/app/${id}/erneuern`, { method: 'POST' }),
  revokeApp: (id: number) => apiFetch<void>(`/api/access-tokens/app/${id}`, { method: 'DELETE' }),
  listKit: (projectId: number) =>
    apiFetch<KitZugang[]>(`/api/access-tokens/kit?projectId=${projectId}`),
  createKit: (projectId: number, boardId: number, name: string) =>
    apiFetch<CreatedAccessToken>('/api/access-tokens/kit', {
      method: 'POST',
      body: JSON.stringify({ projectId, boardId, name }),
    }),
  revokeKit: (id: number) => apiFetch<void>(`/api/access-tokens/kit/${id}`, { method: 'DELETE' }),
}

export type AccessTokensApi = typeof accessTokensApi
