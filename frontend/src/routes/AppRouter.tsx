import type { ReactNode } from 'react'
import { BrowserRouter } from 'react-router-dom'

/**
 * Der Router der ausgelieferten Anwendung (Plan #2357, E4).
 *
 * <p>Liegt bewusst hier statt in `main.tsx`: Jene Datei ist in `vite.config.ts` von der Abdeckung
 * ausgenommen („React-Bootstrap ohne Logik") und wird von keinem Test geladen — eine Einstellung des
 * Routers könnte dort unbemerkt wegfallen. Die Tests der Adressen und Wege laufen in diesem Baustein
 * und prüfen damit, was ausgeliefert wird.
 */
export function AppRouter({ children }: Readonly<{ children: ReactNode }>) {
  return <BrowserRouter>{children}</BrowserRouter>
}
