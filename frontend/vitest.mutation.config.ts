import { mergeConfig } from 'vite'
import { mutationTestInclude } from './mutationTestUmfang'
import baseConfig from './vite.config'

// Vitest-Konfiguration nur für den Mutationslauf (`npm run test:mutation`, Issue #1073).
// Identisch zum Pflichtlauf, bis auf `include`: gefahren werden genau die Tests, die zu den in
// `stryker.config.mjs` mutierten Verzeichnissen gehören. Die Liste ist abgeleitet, nicht
// gepflegt — Begründung in `mutationTestUmfang.ts`.
//
// Stryker fährt Vitest mit `pool: 'threads'`, der Pflichtlauf mit eigenen Prozessen. In einem
// Worker-Thread erreicht `test.env.TZ` die Uhr nicht: Er hat nur eine Kopie der Umgebung, und die
// Zone gehört dem Prozess. Auf dem UTC-Runner scheiterte daran der Vorlauf (Issue #2426). Gesetzt
// wird sie deshalb hier, im Prozess und vor dem ersten Worker — mit dem Wert aus `vite.config.ts`.
Object.assign(process.env, baseConfig.test?.env)

export default mergeConfig(baseConfig, {
  test: { include: mutationTestInclude() },
})
