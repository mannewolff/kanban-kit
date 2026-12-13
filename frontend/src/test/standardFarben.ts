import type { StandardLabelGruppe } from '../api/standardLabels'

/**
 * Die sieben Standardfarben, wie `GET /api/admin/standard-labels` sie liefert (Issue #2381): eine
 * Abschrift von `StandardLabelService.Bedeutung` im Backend, das sie vorgibt. Sie steht hier und
 * nicht im Produktionscode, weil das Frontend die Farben vom Server liest; die Tests rechnen an ihr
 * den Kontrast zur Schrift des Labels nach. Beide Stellen gemeinsam ändern.
 */
export const STANDARD_FARBEN: Record<StandardLabelGruppe, string> = {
  HINWEIS: '#1f75cb',
  FEHLER: '#dd2b0e',
  ERLEDIGT: '#108548',
  WARTET: '#ab6100',
  FREIGABE: '#6e49cb',
  EINSTELLUNG: '#0b7285',
  SPERRE: '#737278',
}
