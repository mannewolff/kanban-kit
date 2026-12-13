import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import type { KitNamenZustand } from '../api/kitNamen'
import { de } from '../i18n/de'
import { labelErklaerung } from '../lib/labelErklaerung'
import { TabletQuerProvider } from '../lib/tabletQuer'
import { KIT_NAMEN } from '../test/kitNamen'
import { setzeMedien } from '../test/setup'
import { STANDARD_FARBEN } from '../test/standardFarben'
import { standardLabelsApi, type StandardLabel } from '../api/standardLabels'
import { StandardLabelsSection } from './StandardLabelsSection'
import { renderMitSprache } from '../i18n/renderMitSprache'

const authState = vi.hoisted(() => ({
  user: { platformRole: 'ADMIN', memberships: [] } as { platformRole: string; memberships: [] },
  vorschau: null as null | Record<string, string>,
}))
vi.mock('../auth/AuthContext', () => ({ useAuth: () => authState }))
const kitNamen = vi.hoisted(() => ({ zustand: null as KitNamenZustand | null }))
vi.mock('../api/kitNamen', async (original) => ({
  ...(await original<typeof import('../api/kitNamen')>()),
  useKitNamen: (): KitNamenZustand => kitNamen.zustand ?? { status: 'fertig', daten: KIT_NAMEN },
}))
vi.mock('../api/standardLabels', () => ({
  standardLabelsApi: { satz: vi.fn(), anlegen: vi.fn() },
}))

const mApi = standardLabelsApi as unknown as {
  satz: ReturnType<typeof vi.fn>
  anlegen: ReturnType<typeof vi.fn>
}

/** Je Bedeutung mindestens ein Label, in der Reihenfolge des Servers. */
const SATZ: StandardLabel[] = [
  { name: 'run:running', gruppe: 'HINWEIS', farbe: STANDARD_FARBEN.HINWEIS },
  { name: 'kit:hotfix', gruppe: 'FEHLER', farbe: STANDARD_FARBEN.FEHLER },
  { name: 'review:done', gruppe: 'ERLEDIGT', farbe: STANDARD_FARBEN.ERLEDIGT },
  { name: 'kit:clarify', gruppe: 'WARTET', farbe: STANDARD_FARBEN.WARTET },
  { name: 'run:waiting', gruppe: 'WARTET', farbe: STANDARD_FARBEN.WARTET },
  { name: 'kit:night', gruppe: 'FREIGABE', farbe: STANDARD_FARBEN.FREIGABE },
  { name: 'goal:implementation', gruppe: 'EINSTELLUNG', farbe: STANDARD_FARBEN.EINSTELLUNG },
  { name: 'kit:manual', gruppe: 'SPERRE', farbe: STANDARD_FARBEN.SPERRE },
]

const ERGEBNIS = { boards: 3, angelegt: 10, umgefaerbt: 4, uebersprungen: 2 }

const KNOPF = { name: 'Standard-Labels für alle Boards' }

async function dialogOeffnen() {
  await userEvent.click(screen.getByRole('button', KNOPF))
  return screen.findByRole('dialog')
}

describe('StandardLabelsSection', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    kitNamen.zustand = null
    authState.user = { platformRole: 'ADMIN', memberships: [] }
    authState.vorschau = null
    mApi.satz.mockResolvedValue(SATZ)
    mApi.anlegen.mockResolvedValue(ERGEBNIS)
  })

  it('zeigt einem Nicht-Admin keinen Abschnitt', () => {
    authState.user = { platformRole: 'USER', memberships: [] }
    const { container } = render(<StandardLabelsSection />)

    expect(container).toBeEmptyDOMElement()
    expect(mApi.satz).not.toHaveBeenCalled()
  })

  it('sperrt den Knopf in der Vorschau mit dem Hinweis „Vorschau“', async () => {
    authState.vorschau = { kennung: 'vk-1', zielName: 'Grace', adminName: 'Ada', laeuftAbAm: '2026-10-27T10:30:00Z' }
    renderMitSprache(<StandardLabelsSection />)

    const knopf = screen.getByRole('button', { name: 'Vorschau' })
    expect(knopf).toBeDisabled()
    expect(knopf).toHaveTextContent('Standard-Labels für alle Boards')
    fireEvent.click(knopf)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(mApi.satz).not.toHaveBeenCalled()
  })

  it('zeigt dem Admin den Knopf und lädt den Satz erst beim Öffnen', () => {
    render(<StandardLabelsSection />)

    expect(screen.getByRole('heading', { name: 'Standard-Labels' })).toBeInTheDocument()
    expect(screen.getByRole('button', KNOPF)).toBeInTheDocument()
    expect(mApi.satz).not.toHaveBeenCalled()
  })

  it('zeigt zu jedem Label des Satzes seine Erklärung als Text, in derselben Reihenfolge (#1672)', async () => {
    render(<StandardLabelsSection />)

    const dialog = await dialogOeffnen()

    await within(dialog).findByText(SATZ[0].name)
    const eintraege = within(dialog).getAllByRole('listitem')
    expect(eintraege).toHaveLength(SATZ.length)
    SATZ.forEach((label, i) => {
      const teile = labelErklaerung(KIT_NAMEN, label.name, de) ?? []
      expect(teile).not.toHaveLength(0)
      // Zuerst das Label, darunter seine Erklärung Teil für Teil.
      expect(within(eintraege[i]).getAllByText(/.+/).map((e) => e.textContent)).toEqual([
        label.name,
        ...teile.map((teil) => teil.text),
      ])
    })
  })

  it('legt das Tooltip mit der Erklärung um jedes Label des Satzes (#1672)', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()

    await userEvent.hover(await within(dialog).findByText('kit:clarify'))

    expect(await screen.findByRole('tooltip')).toHaveTextContent(de.LABEL_ERKLAERUNG.SACHEN.KLAEREN.handlung)
  })

  it('öffnet auf dem Tablet quer die Erklärung eines Labels per Antippen (Plan #1707, E7)', async () => {
    setzeMedien({ tabletQuer: true })
    render(
      <TabletQuerProvider>
        <StandardLabelsSection />
      </TabletQuerProvider>,
    )
    const dialog = await dialogOeffnen()

    fireEvent.click(await within(dialog).findByText('kit:clarify'))

    expect(screen.getByRole('tooltip')).toHaveTextContent(de.LABEL_ERKLAERUNG.SACHEN.KLAEREN.handlung)
    expect(screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') })).not.toBeInTheDocument()
  })

  it('zeigt am Desktop kein Info-Symbol und die Erklärung beim Darüberfahren wie heute (AK 7)', async () => {
    render(
      <TabletQuerProvider>
        <StandardLabelsSection />
      </TabletQuerProvider>,
    )
    const dialog = await dialogOeffnen()
    const label = await within(dialog).findByText('kit:clarify')

    fireEvent.click(label)
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: de.ERKLAERUNG_INFO.ZEIGEN('kit:clarify') })).not.toBeInTheDocument()

    await userEvent.hover(label)
    expect(await screen.findByRole('tooltip')).toHaveTextContent(de.LABEL_ERKLAERUNG.SACHEN.KLAEREN.handlung)
  })

  it('zeigt die Labels ohne Erklärung, solange das Namen-Register lädt (#1672)', async () => {
    kitNamen.zustand = { status: 'laden' }
    render(<StandardLabelsSection />)

    const dialog = await dialogOeffnen()

    expect(await within(dialog).findByText('kit:clarify')).toBeInTheDocument()
    expect(within(dialog).queryByText(de.LABEL_ERKLAERUNG.SACHEN.KLAEREN.bedeutung)).not.toBeInTheDocument()
  })

  it('der Dialog zeigt jedes Label des Satzes nach Bedeutung und erklärt die Wirkung', async () => {
    render(<StandardLabelsSection />)

    const dialog = await dialogOeffnen()

    for (const label of SATZ) {
      expect(await within(dialog).findByText(label.name)).toBeInTheDocument()
    }
    expect(within(dialog).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Hinweis: so ist die Karte entstanden oder das passiert gerade',
      'Fehler oder Störung',
      'Erledigter Schritt',
      'Wartet auf einen Menschen',
      'Freigabe für den unbeaufsichtigten Lauf',
      'Einstellung des Laufs',
      'Sperre: der Automat fasst die Karte nicht an',
    ])
    expect(within(dialog).getByText(/allen nicht archivierten Boards aller Projekte/))
      .toBeInTheDocument()
    expect(within(dialog).getByText(/Vorhandene Labels bleiben unverändert/)).toBeInTheDocument()
    expect(mApi.anlegen).not.toHaveBeenCalled()
  })

  it('erst das Bestätigen legt an und zeigt die Rückmeldung', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }))

    expect(mApi.anlegen.mock.calls).toEqual([[false]])
    expect(
      await screen.findByText('Auf 3 Boards: 10 Labels neu angelegt, 4 umgefärbt, 2 unverändert.'),
    ).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('der Haken „Defaultfarben setzen“ ist anfangs aus und warnt vor dem Verlust eigener Farben (#2381)', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()

    const haken = within(dialog).getByRole('checkbox', { name: 'Defaultfarben setzen' })
    expect(haken).not.toBeChecked()
    expect(haken).toHaveAccessibleDescription(/Von Hand geänderte Farben dieser Labels gehen dabei verloren/)
    expect(within(dialog).getByText(de.STANDARD_LABELS.DEFAULTFARBEN_HINWEIS)).toBeVisible()
  })

  it('mit gesetztem Haken legt das Bestätigen mit Defaultfarben an (#2381)', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Defaultfarben setzen' }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }))

    expect(mApi.anlegen.mock.calls).toEqual([[true]])
  })

  it('beim nächsten Öffnen ist der Haken wieder aus (#2381)', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Defaultfarben setzen' }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Abbrechen' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    const erneut = await dialogOeffnen()

    expect(within(erneut).getByRole('checkbox', { name: 'Defaultfarben setzen' })).not.toBeChecked()
  })

  it('Abbrechen schließt den Dialog, ohne anzulegen', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.click(within(dialog).getByRole('button', { name: 'Abbrechen' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(mApi.anlegen).not.toHaveBeenCalled()
  })

  it('Escape schließt den Dialog, ohne anzulegen', async () => {
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.keyboard('{Escape}')

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(mApi.anlegen).not.toHaveBeenCalled()
  })

  it('ein Fehler beim Anlegen steht im Dialog, der offen bleibt', async () => {
    mApi.anlegen.mockRejectedValue(new ApiError(403, 'Forbidden', undefined, 'Der Aufrufer ist kein Plattform-Admin.'))
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }))

    expect(
      await within(dialog).findByText('Der Aufrufer ist kein Plattform-Admin.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: 'Anlegen' })).toBeEnabled()
  })

  it('ohne Meldung des Servers steht der eigene Fehlertext im Dialog', async () => {
    mApi.anlegen.mockRejectedValue(new Error('Netz weg'))
    render(<StandardLabelsSection />)
    const dialog = await dialogOeffnen()
    await within(dialog).findByText('kit:night')

    await userEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }))

    expect(
      await within(dialog).findByText('Die Standard-Labels konnten nicht angelegt werden.'),
    ).toBeInTheDocument()
  })

  it('ein Fehler beim Laden des Satzes steht im Dialog, Anlegen bleibt gesperrt', async () => {
    mApi.satz.mockRejectedValue(new Error('Netz weg'))
    render(<StandardLabelsSection />)

    const dialog = await dialogOeffnen()

    expect(
      await within(dialog).findByText('Die Standard-Labels konnten nicht geladen werden.'),
    ).toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: 'Anlegen' })).toBeDisabled()
  })
})

describe('StandardLabelsSection auf Englisch', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.user = { platformRole: 'ADMIN', memberships: [] }
    mApi.satz.mockResolvedValue(SATZ)
    mApi.anlegen.mockResolvedValue(ERGEBNIS)
  })

  it('zeigt Abschnitt, Dialog und Ergebnis auf Englisch, Labelnamen unverändert', async () => {
    renderMitSprache(<StandardLabelsSection />, 'en')

    expect(screen.getByRole('heading', { name: 'Standard labels' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Standard labels for all boards' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText(/non-archived boards of all projects/)).toBeInTheDocument()
    expect(await within(dialog).findByText('kit:night')).toBeInTheDocument()
    expect(within(dialog).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Note: how the card came about or what is happening right now',
      'Error or disruption',
      'Completed step',
      'Waiting for a human',
      'Approval for the unattended run',
      'Run setting',
      'Lock: the automation does not touch the card',
    ])
    expect(within(dialog).getByRole('checkbox', { name: 'Set default colours' })).toHaveAccessibleDescription(
      /changed by hand are lost/,
    )
    expect(within(dialog).getByRole('button', { name: 'Cancel' })).toBeInTheDocument()

    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await screen.findByText('On 3 boards: 10 labels created, 4 recoloured, 2 unchanged.')).toBeInTheDocument()
  })

  it('meldet Ladefehler und Anlegefehler auf Englisch', async () => {
    mApi.satz.mockRejectedValueOnce(new Error('503'))
    renderMitSprache(<StandardLabelsSection />, 'en')

    await userEvent.click(screen.getByRole('button', { name: 'Standard labels for all boards' }))
    const dialog = await screen.findByRole('dialog')
    expect(await within(dialog).findByText('The standard labels could not be loaded.')).toBeInTheDocument()
  })

  it('fällt beim Anlegen auf Englisch ohne Server-Meldung auf den englischen Text zurück', async () => {
    mApi.anlegen.mockRejectedValue(new TypeError('Failed to fetch'))
    renderMitSprache(<StandardLabelsSection />, 'en')

    await userEvent.click(screen.getByRole('button', { name: 'Standard labels for all boards' }))
    const dialog = await screen.findByRole('dialog')
    await within(dialog).findByText('kit:night')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create' }))

    expect(await within(dialog).findByText('The standard labels could not be created.')).toBeInTheDocument()
  })
})
