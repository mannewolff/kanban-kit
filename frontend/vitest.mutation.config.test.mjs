import { execFile } from 'node:child_process'
import { dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { expect, it } from 'vitest'

// Leitplanke zu Issue #2426: Stryker fährt Vitest mit `pool: 'threads'`. Dort erreicht
// `test.env.TZ` aus `vite.config.ts` die Uhr nicht, weil ein Worker-Thread nur eine Kopie der
// Umgebung hat. Auf einer Maschine in UTC scheiterte deshalb der Vorlauf des Mutationslaufs,
// während der Pflichtlauf (eigene Prozesse) grün war; auf einem Rechner in Berliner Zeit fällt das
// nie auf. Der Kindprozess hier startet darum ausdrücklich in UTC und fragt die Zone wie Stryker:
// Konfiguration laden, dann einen Worker-Thread starten. Der Zugriff auf `Date` davor sorgt dafür,
// dass der Prozess seine Zone bereits zwischengespeichert hat.
const SONDE = `
  import { Worker } from 'node:worker_threads'
  import { loadConfigFromFile } from 'vite'
  new Date().toString()
  await loadConfigFromFile({ command: 'serve', mode: 'test' }, 'vitest.mutation.config.ts')
  new Worker(
    "require('node:worker_threads').parentPort.postMessage(new Date('2026-09-14T21:10:00Z').getHours())",
    { eval: true, execArgv: [] },
  ).on('message', (stunde) => console.log('Stunde im Worker: ' + stunde))
`

it('die Konfiguration des Mutationslaufs stellt Worker-Threads auch auf einer UTC-Maschine auf Berliner Zeit', async () => {
  const { stdout } = await promisify(execFile)(
    process.execPath,
    ['--input-type=module', '-e', SONDE],
    { cwd: dirname(fileURLToPath(import.meta.url)), env: { ...process.env, TZ: 'UTC' } },
  )

  expect(stdout).toContain('Stunde im Worker: 23')
})
