import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import {
  publishOrdersApi,
  type StandingConsent,
  type StandingConsentHistoryEntry,
  type StandingConsentState,
} from '../../api/publishOrders'
import { formatierer } from '../../i18n/format'
import { renderMitSprache } from '../../i18n/renderMitSprache'
import { DauerhafteZustimmung } from './DauerhafteZustimmung'

vi.mock('../../api/publishOrders', () => ({
  publishOrdersApi: { giveStandingConsent: vi.fn(), revokeStandingConsent: vi.fn() },
}))
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../../auth/AuthContext', () => ({ useAuth: () => ({ vorschau: auth.vorschau }) }))

const geben = vi.mocked(publishOrdersApi.giveStandingConsent)
const widerrufen = vi.mocked(publishOrdersApi.revokeStandingConsent)
const neuLaden = vi.fn<() => Promise<void>>()

const zeitDe = (wert: string) => formatierer('de').datumUhrzeit(wert)
const zeitEn = (wert: string) => formatierer('en').datumUhrzeit(wert)

const zustimmung = (teil: Partial<StandingConsent> = {}): StandingConsent => ({
  userId: 5,
  name: 'Erika Muster',
  at: '2026-12-20T09:15:00Z',
  access: 'SESSION',
  eligible: true,
  ...teil,
})

const stand = (teil: Partial<StandingConsentState> = {}): StandingConsentState => ({
  approversDefined: true,
  consent: null,
  available: true,
  mayConsent: false,
  mayRevoke: false,
  history: [],
  ...teil,
})

function zeigen(s: StandingConsentState, sprache: 'de' | 'en' = 'de') {
  return renderMitSprache(<DauerhafteZustimmung boardId={12} stand={s} neuLaden={neuLaden} />, sprache)
}

const bereich = () => screen.getByRole('region', { name: 'Dauerhafte Zustimmung' })

beforeEach(() => {
  vi.clearAllMocks()
  auth.vorschau = null
  geben.mockResolvedValue(stand())
  widerrufen.mockResolvedValue(undefined)
  neuLaden.mockResolvedValue(undefined)
})

describe('DauerhafteZustimmung — Anzeige (Issue #2484)', () => {
  it('sagt ausdrücklich „keine Zustimmung“, wenn keine besteht', () => {
    zeigen(stand())
    expect(bereich()).toHaveTextContent('Keine Zustimmung.')
  })

  it('nennt Person, Zeitpunkt und Weg und dass die Zustimmung zählt', () => {
    zeigen(stand({ consent: zustimmung() }))
    expect(bereich()).toHaveTextContent(`Zugestimmt von Erika Muster am ${zeitDe('2026-12-20T09:15:00Z')} im Browser.`)
    expect(bereich()).toHaveTextContent('Die Zustimmung zählt.')
    expect(bereich()).not.toHaveTextContent('Keine Zustimmung.')
  })

  it('nennt den Weg über die Desktop-App und eine Zustimmung, die nicht mehr zählt', () => {
    zeigen(stand({ consent: zustimmung({ access: 'APP', eligible: false }) }))
    expect(bereich()).toHaveTextContent('in der Desktop-App.')
    expect(bereich()).toHaveTextContent('Die Zustimmung zählt nicht mehr. Sie muss neu gegeben werden.')
    expect(bereich()).not.toHaveTextContent('Die Zustimmung zählt.')
  })

  it('schreibt bei gelöschtem Konto „gelöschtes Konto“', () => {
    zeigen(stand({ consent: zustimmung({ userId: null, name: null, eligible: false }) }))
    expect(bereich()).toHaveTextContent('Zugestimmt von gelöschtes Konto am')
  })

  it('zeigt ohne Recht keinen Knopf', () => {
    zeigen(stand({ consent: zustimmung() }))
    expect(screen.queryByRole('button', { name: 'Zustimmen' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Widerrufen' })).not.toBeInTheDocument()
  })

  it('lässt ohne Knöpfe keinen leeren Behälter stehen, der den Abstand verdoppelt', () => {
    zeigen(stand())
    // eslint-disable-next-line testing-library/no-node-access -- ein leerer Behälter hat weder Rolle noch Text
    const teile = Array.from(bereich().children)
    expect(teile).toHaveLength(2)
    for (const teil of teile) {
      expect(teil).not.toBeEmptyDOMElement()
    }
  })

  it('zeigt das Zustimmen nur mit mayConsent und das Widerrufen nur mit mayRevoke', () => {
    const { unmount } = zeigen(stand({ mayConsent: true }))
    expect(screen.getByRole('button', { name: 'Zustimmen' })).toBeEnabled()
    expect(screen.queryByRole('button', { name: 'Widerrufen' })).not.toBeInTheDocument()
    unmount()

    zeigen(stand({ consent: zustimmung(), mayRevoke: true }))
    expect(screen.getByRole('button', { name: 'Widerrufen' })).toBeEnabled()
    expect(screen.queryByRole('button', { name: 'Zustimmen' })).not.toBeInTheDocument()
  })

  it('bietet kein Zustimmen an, solange eine Zustimmung zählt, wohl aber, wenn sie nicht mehr zählt', () => {
    const { unmount } = zeigen(stand({ consent: zustimmung(), mayConsent: true }))
    expect(screen.queryByRole('button', { name: 'Zustimmen' })).not.toBeInTheDocument()
    unmount()

    zeigen(stand({ consent: zustimmung({ eligible: false }), mayConsent: true }))
    expect(screen.getByRole('button', { name: 'Zustimmen' })).toBeInTheDocument()
  })

  it('bietet kein Widerrufen an, wenn es nichts zu widerrufen gibt', () => {
    zeigen(stand({ mayRevoke: true }))
    expect(screen.queryByRole('button', { name: 'Widerrufen' })).not.toBeInTheDocument()
  })

  it('sperrt beide Knöpfe in der „Ansicht als XY“', () => {
    auth.vorschau = { rolle: 'VIEWER' }
    zeigen(stand({ consent: zustimmung({ eligible: false }), mayConsent: true, mayRevoke: true }))
    const knoepfe = within(bereich()).getAllByRole('button', { name: 'Vorschau' })
    expect(knoepfe).toHaveLength(2)
    for (const knopf of knoepfe) {
      expect(knopf).toBeDisabled()
    }
  })
})

describe('DauerhafteZustimmung — Zustimmen', () => {
  it('öffnet einen Dialog mit allen vier Hinweisen und schickt noch nichts', async () => {
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))

    const dialog = screen.getByRole('dialog', { name: 'Dem Veröffentlichen auf Dauer zustimmen' })
    expect(dialog).toHaveTextContent('Die Zustimmung gilt nur für diese Tafel.')
    expect(dialog).toHaveTextContent(
      'Für die Produktion gilt sie nie: Ein Auftrag mit dem Zusatz für die Produktion wartet als Ganzes auf seine eigene Bestätigung.',
    )
    expect(dialog).toHaveTextContent('Sie wirkt erst, wenn das eingesetzte Kit sie nutzt. Bis dahin hält die Tafel sie nur fest.')
    expect(dialog).toHaveTextContent(
      'Ein veröffentlichter Stand kann auch Arbeit anderer Tafeln enthalten, die denselben Projektcode nutzen.',
    )
    expect(geben).not.toHaveBeenCalled()
    // Vorgewählt ist Abbrechen: Wer Enter drückt, ohne zu lesen, stimmt nicht zu.
    await waitFor(() => expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toHaveFocus())
  })

  it('schickt den Aufruf erst mit dem Knopf im Dialog, schließt ihn und lädt neu', async () => {
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Auf Dauer zustimmen' }))

    await waitFor(() => expect(neuLaden).toHaveBeenCalledTimes(1))
    expect(geben).toHaveBeenCalledWith(12)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('schickt beim Abbrechen nichts', async () => {
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Abbrechen' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(geben).not.toHaveBeenCalled()
    expect(neuLaden).not.toHaveBeenCalled()
  })

  it('sperrt beide Knöpfe und das Schließen, solange der Aufruf läuft', async () => {
    let fertig: (s: StandingConsentState) => void = () => {}
    geben.mockReturnValue(new Promise((erledigt) => (fertig = erledigt)))
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    const dialog = screen.getByRole('dialog')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Auf Dauer zustimmen' }))

    expect(within(dialog).getByRole('button', { name: 'Auf Dauer zustimmen' })).toBeDisabled()
    expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toBeDisabled()
    // Ein schließender Dialog blendet sofort aus und wäre damit nicht mehr sichtbar.
    fireEvent.keyDown(dialog, { key: 'Escape' })
    expect(dialog).toBeVisible()

    fertig(stand())
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(geben).toHaveBeenCalledTimes(1)
  })

  it('gibt die Knöpfe nach dem Zustimmen für den nächsten Dialog wieder frei', async () => {
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Auf Dauer zustimmen' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    const dialog = screen.getByRole('dialog')
    expect(within(dialog).getByRole('button', { name: 'Auf Dauer zustimmen' })).toBeEnabled()
    await waitFor(() => expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toHaveFocus())
  })

  it('lässt den Dialog bei einem Fehler offen und nennt den Fehler des Servers', async () => {
    geben.mockRejectedValue(new ApiError(403, 'Forbidden', undefined, 'Du stehst nicht auf der Liste.'))
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Auf Dauer zustimmen' }))

    const dialog = screen.getByRole('dialog')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Du stehst nicht auf der Liste.')
    // Ein zweiter Versuch und das Abbrechen bleiben möglich.
    expect(within(dialog).getByRole('button', { name: 'Auf Dauer zustimmen' })).toBeEnabled()
    expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toBeEnabled()
    expect(neuLaden).not.toHaveBeenCalled()
  })

  it('nennt ohne Angabe des Servers einen eigenen Fehlertext', async () => {
    geben.mockRejectedValue(new Error('Netz weg'))
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Auf Dauer zustimmen' }))

    expect(await within(screen.getByRole('dialog')).findByRole('alert')).toHaveTextContent(
      'Die Zustimmung ließ sich nicht geben.',
    )
  })

  it('meldet, wenn die Anzeige nach dem Zustimmen nicht neu lädt', async () => {
    neuLaden.mockRejectedValue(new Error('weg'))
    zeigen(stand({ mayConsent: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Zustimmen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Auf Dauer zustimmen' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(await within(bereich()).findByRole('alert')).toHaveTextContent(
      'Die Änderung ist gespeichert, aber die Anzeige ließ sich nicht neu laden. Bitte lade die Seite neu.',
    )
  })
})

describe('DauerhafteZustimmung — Widerrufen', () => {
  it('öffnet einen Dialog mit dem Hinweis auf laufende Läufe und schickt noch nichts', async () => {
    zeigen(stand({ consent: zustimmung(), mayRevoke: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Widerrufen' }))

    const dialog = screen.getByRole('dialog', { name: 'Zustimmung widerrufen' })
    expect(dialog).toHaveTextContent('Der Widerruf hält einen schon laufenden Lauf nicht an. Den brichst du eigens ab.')
    expect(widerrufen).not.toHaveBeenCalled()
    await waitFor(() => expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toHaveFocus())
  })

  it('widerruft erst mit dem Knopf im Dialog und lädt neu', async () => {
    zeigen(stand({ consent: zustimmung(), mayRevoke: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Widerrufen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Zustimmung widerrufen' }))

    await waitFor(() => expect(neuLaden).toHaveBeenCalledTimes(1))
    expect(widerrufen).toHaveBeenCalledWith(12)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('lässt den Dialog bei einem Fehler offen und nennt den Fehler', async () => {
    widerrufen.mockRejectedValue(new Error('Netz weg'))
    zeigen(stand({ consent: zustimmung(), mayRevoke: true }))
    fireEvent.click(screen.getByRole('button', { name: 'Widerrufen' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Zustimmung widerrufen' }))

    expect(await within(screen.getByRole('dialog')).findByRole('alert')).toHaveTextContent(
      'Die Zustimmung ließ sich nicht widerrufen.',
    )
    expect(neuLaden).not.toHaveBeenCalled()
  })
})

describe('DauerhafteZustimmung — Verlauf', () => {
  const verlauf: StandingConsentHistoryEntry[] = [
    { userId: 5, name: 'Erika Muster', at: '2026-12-20T09:15:00Z', access: 'SESSION', end: null },
    {
      userId: 7,
      name: 'Max Muster',
      at: '2026-12-15T08:00:00Z',
      access: 'APP',
      end: { userId: 9, name: 'Uta Owner', at: '2026-12-18T12:00:00Z', access: 'SESSION', reason: 'revoked' },
    },
    {
      userId: null,
      name: null,
      at: '2026-12-10T08:00:00Z',
      access: 'SESSION',
      end: { userId: null, name: null, at: '2026-12-12T12:00:00Z', access: null, reason: 'eligibility-lost' },
    },
    {
      userId: 5,
      name: 'Erika Muster',
      at: '2026-12-01T08:00:00Z',
      access: 'SESSION',
      end: { userId: null, name: null, at: '2026-12-05T12:00:00Z', access: null, reason: 'board-archived' },
    },
    {
      userId: 5,
      name: 'Erika Muster',
      at: '2026-11-20T08:00:00Z',
      access: 'SESSION',
      end: { userId: null, name: null, at: '2026-11-21T12:00:00Z', access: 'APP', reason: 'revoked' },
    },
  {
      userId: 5,
      name: 'Erika Muster',
      at: '2026-11-10T08:00:00Z',
      access: 'SESSION',
      end: { userId: 9, name: 'Uta Owner', at: '2026-11-11T12:00:00Z', access: null, reason: 'revoked' },
    },
  ]

  it('ist zugeklappt und zeigt nach dem Knopf alle Einträge in der gelieferten Reihenfolge', () => {
    zeigen(stand({ consent: zustimmung(), history: verlauf }))
    const knopf = screen.getByRole('button', { name: 'Verlauf zeigen (6)' })
    expect(knopf).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByRole('list', { name: 'Verlauf' })).not.toBeInTheDocument()

    fireEvent.click(knopf)

    expect(screen.getByRole('button', { name: 'Verlauf verbergen' })).toHaveAttribute('aria-expanded', 'true')
    const eintraege = within(screen.getByRole('list', { name: 'Verlauf' })).getAllByRole('listitem')
    expect(eintraege).toHaveLength(6)
    expect(eintraege[0]).toHaveTextContent(`Zugestimmt von Erika Muster am ${zeitDe('2026-12-20T09:15:00Z')} im Browser.`)
    expect(eintraege[0]).toHaveTextContent('Besteht.')
    expect(eintraege[1]).toHaveTextContent('in der Desktop-App.')
    expect(eintraege[1]).toHaveTextContent(`Widerrufen von Uta Owner am ${zeitDe('2026-12-18T12:00:00Z')} im Browser.`)
    expect(eintraege[2]).toHaveTextContent('Zugestimmt von gelöschtes Konto')
    expect(eintraege[2]).toHaveTextContent(
      `Beendet am ${zeitDe('2026-12-12T12:00:00Z')}: Die Person hat ihre Berechtigung verloren.`,
    )
    expect(eintraege[3]).toHaveTextContent(`Beendet am ${zeitDe('2026-12-05T12:00:00Z')}: Die Tafel wurde archiviert.`)
    expect(eintraege[4]).toHaveTextContent(`Widerrufen von gelöschtes Konto am ${zeitDe('2026-11-21T12:00:00Z')} in der Desktop-App.`)
    // Ohne Weg endet der Satz nach der Zeit, ohne Lücke vor dem Punkt.
    expect(eintraege[5]).toHaveTextContent(`Widerrufen von Uta Owner am ${zeitDe('2026-11-11T12:00:00Z')}.`)

    fireEvent.click(screen.getByRole('button', { name: 'Verlauf verbergen' }))
    expect(screen.queryByRole('list', { name: 'Verlauf' })).not.toBeInTheDocument()
  })

  it('hält zwei Einträge desselben Zeitpunkts an der Person auseinander', () => {
    const fehler = vi.spyOn(console, 'error').mockImplementation(() => {})
    const [erster, zweiter] = verlauf
    zeigen(stand({ history: [erster, { ...zweiter, at: erster.at }] }))
    fireEvent.click(screen.getByRole('button', { name: 'Verlauf zeigen (2)' }))

    expect(within(screen.getByRole('list', { name: 'Verlauf' })).getAllByRole('listitem')).toHaveLength(2)
    // Ein doppelter Schlüssel wäre ein React-Fehler in der Konsole.
    expect(fehler).not.toHaveBeenCalledWith(expect.stringContaining('same key'), expect.anything(), expect.anything())
    fehler.mockRestore()
  })

  it('zeigt ohne Verlauf keinen Knopf dafür', () => {
    zeigen(stand())
    expect(screen.queryByRole('button', { name: /^Verlauf/ })).not.toBeInTheDocument()
  })
})

describe('DauerhafteZustimmung — Englisch', () => {
  const verlauf: StandingConsentHistoryEntry[] = [
    {
      userId: 7,
      name: 'Max Muster',
      at: '2026-12-15T08:00:00Z',
      access: 'APP',
      end: { userId: 9, name: 'Uta Owner', at: '2026-12-18T12:00:00Z', access: 'SESSION', reason: 'revoked' },
    },
    {
      userId: null,
      name: null,
      at: '2026-12-10T08:00:00Z',
      access: 'SESSION',
      end: { userId: null, name: null, at: '2026-12-12T12:00:00Z', access: null, reason: 'eligibility-lost' },
    },
    {
      userId: 5,
      name: 'Erika Muster',
      at: '2026-12-01T08:00:00Z',
      access: 'SESSION',
      end: { userId: null, name: null, at: '2026-12-05T12:00:00Z', access: null, reason: 'board-archived' },
    },
    {
      userId: 5,
      name: 'Erika Muster',
      at: '2026-11-10T08:00:00Z',
      access: 'SESSION',
      end: { userId: 9, name: 'Uta Owner', at: '2026-11-11T12:00:00Z', access: null, reason: 'revoked' },
    },
  ]

  it('zeigt Stand, Verlauf und beide Dialoge auf Englisch', async () => {
    zeigen(stand({ consent: zustimmung({ eligible: false }), mayConsent: true, mayRevoke: true, history: verlauf }), 'en')
    const region = screen.getByRole('region', { name: 'Standing consent' })
    expect(region).toHaveTextContent(`Consented by Erika Muster on ${zeitEn('2026-12-20T09:15:00Z')} in the browser.`)
    expect(region).toHaveTextContent('The consent no longer counts. It has to be given again.')

    fireEvent.click(screen.getByRole('button', { name: 'Show history (4)' }))
    const eintraege = within(screen.getByRole('list', { name: 'History' })).getAllByRole('listitem')
    expect(eintraege[0]).toHaveTextContent(`Revoked by Uta Owner on ${zeitEn('2026-12-18T12:00:00Z')} in the browser.`)
    expect(eintraege[1]).toHaveTextContent('Consented by deleted account')
    expect(eintraege[1]).toHaveTextContent('The person lost their approval right.')
    expect(eintraege[2]).toHaveTextContent('The board was archived.')
    expect(eintraege[3]).toHaveTextContent(`Revoked by Uta Owner on ${zeitEn('2026-11-11T12:00:00Z')}.`)

    fireEvent.click(screen.getByRole('button', { name: 'Consent' }))
    const zustimmen = screen.getByRole('dialog', { name: 'Consent to publishing permanently' })
    expect(zustimmen).toHaveTextContent('The consent applies to this board only.')
    expect(zustimmen).toHaveTextContent(
      'It never applies to production: an order that includes production waits as a whole for its own confirmation.',
    )
    expect(zustimmen).toHaveTextContent('It only takes effect once the kit in use makes use of it. Until then the board only records it.')
    expect(zustimmen).toHaveTextContent('A published state can also contain work from other boards that use the same project code.')
    fireEvent.click(within(zustimmen).getByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(geben).not.toHaveBeenCalled()
  })

  it('zeigt den Hinweis beim Widerruf und „no consent“ auf Englisch', async () => {
    const { unmount } = zeigen(stand(), 'en')
    expect(screen.getByRole('region', { name: 'Standing consent' })).toHaveTextContent('No consent.')
    unmount()

    zeigen(stand({ consent: zustimmung(), mayRevoke: true }), 'en')
    fireEvent.click(screen.getByRole('button', { name: 'Revoke' }))
    const dialog = screen.getByRole('dialog', { name: 'Revoke consent' })
    expect(dialog).toHaveTextContent('Revoking does not stop a run that is already in progress. You cancel that separately.')
    await waitFor(() => expect(within(dialog).getByRole('button', { name: 'Cancel' })).toHaveFocus())
    expect(widerrufen).not.toHaveBeenCalled()
  })
})
