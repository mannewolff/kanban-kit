import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { lazy, Suspense } from 'react'
import { Link, Navigate, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it } from 'vitest'
import { AppRouter } from './AppRouter'

/**
 * Hält fest, wie sich Seitenwechsel und Verlauf in der ausgelieferten Router-Einstellung verhalten
 * (Plan #2357, E3 und E5). Die Tests laufen darum in `AppRouter` und am echten Verlauf des Browsers,
 * nicht in einem `MemoryRouter`.
 */
describe('AppRouter', () => {
  beforeEach(() => {
    window.history.pushState(null, '', '/')
  })

  it('zeigt beim Wechsel auf eine noch nicht geladene Seite sofort die Ladeanzeige statt der alten Seite', async () => {
    let ladenBeenden = () => {}
    const NeueSeite = lazy(
      () =>
        new Promise<{ default: () => React.JSX.Element }>((fertig) => {
          ladenBeenden = () => fertig({ default: () => <h1>Neue Seite</h1> })
        }),
    )
    render(
      <AppRouter>
        <Suspense fallback={<p>Lädt …</p>}>
          <Routes>
            <Route path="/" element={<><h1>Alte Seite</h1><Link to="/neu">Weiter</Link></>} />
            <Route path="/neu" element={<NeueSeite />} />
          </Routes>
        </Suspense>
      </AppRouter>,
    )
    expect(screen.getByRole('heading', { name: 'Alte Seite' })).toBeVisible()

    await userEvent.click(screen.getByRole('link', { name: 'Weiter' }))

    // Das Laden ist noch angehalten: Was jetzt zu sehen ist, sieht der Benutzer während des Ladens.
    expect(window.location.pathname).toBe('/neu')
    expect(screen.getByText('Lädt …')).toBeVisible()
    // Die Suche nach der Rolle lässt ausgeblendete Elemente aus, auch von Suspense versteckte.
    expect(screen.queryByRole('heading', { name: 'Alte Seite' })).not.toBeInTheDocument()

    await act(async () => ladenBeenden())

    expect(await screen.findByRole('heading', { name: 'Neue Seite' })).toBeVisible()
    expect(screen.queryByText('Lädt …')).not.toBeInTheDocument()
  })

  it('führt mit „Zurück“ und „Vor“ durch dieselben Schritte, eine Weiterleitung mit replace ist keiner', async () => {
    render(
      <AppRouter>
        <Routes>
          <Route path="/" element={<><h1>Start</h1><Link to="/mitte">Weiter</Link></>} />
          <Route path="/mitte" element={<><h1>Mitte</h1><Link to="/frueher">Weiter</Link></>} />
          <Route path="/frueher" element={<Navigate to="/ende" replace />} />
          <Route path="/ende" element={<h1>Ende</h1>} />
        </Routes>
      </AppRouter>,
    )
    const schritteVorher = window.history.length

    await userEvent.click(screen.getByRole('link', { name: 'Weiter' }))
    expect(await screen.findByRole('heading', { name: 'Mitte' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: 'Weiter' }))
    expect(await screen.findByRole('heading', { name: 'Ende' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/ende')
    expect(window.history.length).toBe(schritteVorher + 2)

    window.history.back()
    expect(await screen.findByRole('heading', { name: 'Mitte' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/mitte')
    window.history.back()
    expect(await screen.findByRole('heading', { name: 'Start' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/')

    window.history.forward()
    expect(await screen.findByRole('heading', { name: 'Mitte' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/mitte')
    window.history.forward()
    expect(await screen.findByRole('heading', { name: 'Ende' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/ende')
  })
})
