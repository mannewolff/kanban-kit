import { apiFetch } from './client'

/** Was ein Standard-Label für die Karte bedeutet (Issue #2381); die Überschrift steht im Wörterbuch. */
export type StandardLabelGruppe =
  | 'HINWEIS'
  | 'FEHLER'
  | 'ERLEDIGT'
  | 'WARTET'
  | 'FREIGABE'
  | 'EINSTELLUNG'
  | 'SPERRE'

/** Ein Label des Standardsatzes (Issue #1485): Name, Bedeutung und die Farbe dieser Bedeutung. */
export interface StandardLabel {
  name: string
  gruppe: StandardLabelGruppe
  farbe: string
}

/** Ergebnis des Anlegens über alle nicht archivierten Boards aller Projekte. */
export interface StandardLabelErgebnis {
  boards: number
  angelegt: number
  /** Vorhandene Labels, deren Farbe sich geändert hat; ohne „Defaultfarben“ immer 0. */
  umgefaerbt: number
  /** Vorhandene Labels, die unverändert blieben. */
  uebersprungen: number
}

/** Standard-Labels der Installation (nur Plattform-Admin, Issue #1486). */
export const standardLabelsApi = {
  satz: () => apiFetch<StandardLabel[]>('/api/admin/standard-labels'),
  /** `defaultfarben` gibt auch den vorhandenen Labels des Satzes ihre Standardfarbe. */
  anlegen: (defaultfarben: boolean) =>
    apiFetch<StandardLabelErgebnis>('/api/admin/standard-labels/anlegen', {
      method: 'POST',
      body: JSON.stringify({ defaultfarben }),
    }),
}
