/**
 * Führt `pruefung` so aus, als säße der Leser in `zone`: Ein `Intl.DateTimeFormat` ohne eigene
 * `timeZone` formatiert darin, eines mit eigener `timeZone` behält sie.
 *
 * Nicht über `process.env.TZ`: Stryker fährt Vitest in Worker-Threads, und ein Worker hat nur eine
 * Kopie der Umgebung — die Uhr des Prozesses bleibt dort stehen. Ein Test, der die Zone so wechselt,
 * ist im Pflichtlauf grün und scheitert im Vorlauf des Mutationslaufs, oder er prüft dort nichts
 * (Issue #2508, zuvor #2426).
 *
 * Grenze: `Date` selbst (`getDate()`, `toLocaleDateString()`) bleibt in der Zone des Prozesses. Die
 * Oberfläche formatiert Zeitpunkte über `Intl.DateTimeFormat`.
 */
export function inZeitzone(zone: string, pruefung: () => void): void {
  const original = Intl.DateTimeFormat
  Intl.DateTimeFormat = new Proxy(original, {
    construct: (ziel, [gebietsschema, optionen]: ConstructorParameters<typeof Intl.DateTimeFormat>) =>
      new ziel(gebietsschema, { timeZone: zone, ...optionen }),
  })
  try {
    pruefung()
  } finally {
    Intl.DateTimeFormat = original
  }
}
