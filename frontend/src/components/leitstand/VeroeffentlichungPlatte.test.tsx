import type { ReactNode } from 'react'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/client'
import { publishOrdersApi, type PublishOrder, type PublishOrderReason, type PublishOrderState } from '../../api/publishOrders'
import { formatierer } from '../../i18n/format'
import { renderMitSprache } from '../../i18n/renderMitSprache'
import { cssRegel } from '../../test/cssRegel'
import { TEXT_SCHWACH } from '../../theme'
import { VeroeffentlichungPlatte } from './VeroeffentlichungPlatte'

vi.mock('../../api/publishOrders', () => ({ publishOrdersApi: { confirm: vi.fn() } }))
const auth = vi.hoisted(() => ({ vorschau: null as null | Record<string, string> }))
vi.mock('../../auth/AuthContext', () => ({ useAuth: () => ({ vorschau: auth.vorschau }) }))

const confirm = vi.mocked(publishOrdersApi.confirm)

/** Der Verfallszeitpunkt liegt eine Stunde nach der festen Testzeit. */
const JETZT = new Date('2026-12-11T20:30:00Z')

const auftrag = (teil: Partial<PublishOrder> = {}): PublishOrder => ({
  id: '42',
  runId: 'lauf-a',
  commit: '3f2c1a9e7b55',
  mergeProduction: false,
  requestedOn: 'rechner-1',
  requestedAt: '2026-12-11T20:00:00Z',
  expiresAt: '2026-12-11T21:30:00Z',
  state: 'open',
  reason: null,
  text: null,
  confirmation: null,
  creatorAccess: 'KIT',
  projectId: 5,
  projectName: 'Leitstand',
  boardId: 1,
  boardName: 'Produkt',
  ...teil,
})

const bestaetigung = (teil: Partial<NonNullable<PublishOrder['confirmation']>> = {}) => ({
  userId: 7,
  name: 'Erika Muster',
  at: '2026-12-11T20:10:00Z',
  access: 'SESSION' as const,
  typed: false,
  eligible: true,
  ...teil,
})

const neuLaden = vi.fn<() => Promise<void>>()

function platte(
  auftraege: PublishOrder[],
  opts: { mitOrt?: boolean; sprache?: 'de' | 'en'; zustimmung?: ReactNode; auftraegeFehler?: boolean } = {},
) {
  return renderMitSprache(
    <VeroeffentlichungPlatte
      auftraege={auftraege}
      neuLaden={neuLaden}
      mitOrt={opts.mitOrt}
      zustimmung={opts.zustimmung}
      auftraegeFehler={opts.auftraegeFehler}
    />,
    opts.sprache,
  )
}

const knopf = () => screen.queryByRole('button', { name: /^Bestätigen/ })

beforeEach(() => {
  vi.clearAllMocks()
  // Nur die Uhr steht: `findBy` und `waitFor` brauchen die echten Zeitgeber.
  vi.useFakeTimers({ toFake: ['Date'], now: JETZT })
  auth.vorschau = null
  confirm.mockResolvedValue(undefined)
  neuLaden.mockResolvedValue(undefined)
})

afterEach(() => vi.useRealTimers())

describe('VeroeffentlichungPlatte — Angaben (Issue #2326)', () => {
  it('zeigt ohne übergebene Zustimmung und ohne Einträge keine Platte', () => {
    platte([])
    expect(screen.queryByRole('region')).not.toBeInTheDocument()
  })

  it('zeigt ohne Zustimmung auch bei einem Ladefehler der Aufträge keine Platte', () => {
    platte([], { auftraegeFehler: true })
    expect(screen.queryByRole('region')).not.toBeInTheDocument()
  })

  it('zeigt vor dem Klick gekürzten Stand, Lauf, Zusatz, anlegende Zugangsart und Rechner', () => {
    platte([auftrag({ mergeProduction: true })])
    const region = screen.getByRole('region', { name: 'Veröffentlichung' })
    expect(region).toHaveTextContent('Stand3f2c1a9Lauf')
    expect(region).not.toHaveTextContent('3f2c1a9e')
    expect(region).toHaveTextContent('Lauflauf-aProduktionszweiggehört dazu')
    expect(region).toHaveTextContent('Angelegt mitKit-Zugang')
    expect(region).toHaveTextContent('Rechnerrechner-1')
    expect(region).not.toHaveTextContent('Bestätigt von')
  })

  it('nennt den fehlenden Zusatz und den gewöhnlichen Zugang', () => {
    platte([auftrag({ creatorAccess: 'STANDARD' })])
    const region = screen.getByRole('region', { name: 'Veröffentlichung' })
    expect(region).toHaveTextContent('Produktionszweiggehört nicht dazu')
    expect(region).toHaveTextContent('Angelegt mitgewöhnlicher Zugang')
  })

  it('lässt den Rechner weg, wenn er nicht geliefert wird', () => {
    platte([auftrag({ requestedOn: undefined })])
    expect(screen.getByRole('region')).not.toHaveTextContent('Rechner')
    // Es bleiben genau die vier übrigen Angaben, ohne eine leere Zeile an seiner Stelle.
    expect(screen.getAllByRole('term').map((b) => b.textContent)).toEqual(['Stand', 'Lauf', 'Produktionszweig', 'Angelegt mit'])
  })

  it('zeigt jede Angabe als gemeldeten Wert, nicht in der schwachen Farbe', () => {
    platte([auftrag()])
    const werte = screen.getAllByRole('definition')
    expect(werte).toHaveLength(5)
    for (const wert of werte) {
      expect(cssRegel(wert)).not.toContain(TEXT_SCHWACH)
    }
  })

  it.each<[PublishOrderState, string, string]>([
    ['open', 'offen', 'bernst'],
    ['confirmed', 'bestätigt', 'stahl'],
    ['started', 'gestartet', 'gruen'],
    ['rejected', 'abgelehnt', 'zinnob'],
    ['expired', 'verfallen', 'grau'],
  ])('zeigt den Zustand %s als „%s“', (state, text, melder) => {
    platte([auftrag({ state })])
    expect(screen.getByText(text)).toBeInTheDocument()
    expect(screen.getByTestId(`led-${melder}`)).toBeInTheDocument()
  })

  it.each<[PublishOrderReason, string]>([
    ['confirmation-missing', 'Die Bestätigung fehlt noch.'],
    ['confirmation-mismatch', 'Die Bestätigung passt nicht zu diesem Auftrag.'],
    ['confirmer-not-eligible', 'Bestätigt hat eine Person, die nicht freigabeberechtigt ist.'],
    ['no-approvers', 'Für dieses Projekt ist niemand als freigabeberechtigt festgelegt.'],
    ['shared-login', 'Das Kit und der Mensch nutzen dieselbe Anmeldung. Das Kit braucht einen eigenen Zugang.'],
    ['expired', 'Der Auftrag wurde nicht rechtzeitig bestätigt und ist verfallen.'],
  ])('zeigt den Grund %s in Alltagssprache', (reason, text) => {
    platte([auftrag({ reason })])
    expect(screen.getByText(text)).toBeInTheDocument()
  })

  it('zeigt den Satz als reinen Text, ohne HTML und ohne Markdown', () => {
    platte([auftrag({ text: 'Bitte <b>jetzt</b> **bestätigen**.' })])
    // Als HTML oder Markdown gelesen stünde der Satz nicht mehr wörtlich in einem Element.
    expect(screen.getByText('Bitte <b>jetzt</b> **bestätigen**.')).toBeInTheDocument()
  })

  it('setzt den Satz in einen eigenen Absatz, der seine Zeilenumbrüche behält', () => {
    platte([auftrag({ text: 'Bitte bestätigen.' })])
    const satz = screen.getByText('Bitte bestätigen.')
    expect(satz).not.toBe(screen.getByRole('listitem'))
    expect(cssRegel(satz)).toContain('white-space: pre-wrap')
  })

  it('nennt Projekt und Board nur, wenn der Ort gefragt ist', () => {
    const { unmount } = platte([auftrag()])
    expect(screen.queryByText('Leitstand · Produkt')).not.toBeInTheDocument()
    unmount()
    platte([auftrag()], { mitOrt: true })
    expect(screen.getByText('Leitstand · Produkt')).toBeInTheDocument()
  })

  it('zeigt mehrere Einträge in der Reihenfolge des Servers', () => {
    platte([auftrag({ id: '2', runId: 'lauf-b' }), auftrag({ id: '1', runId: 'lauf-a' })])
    const eintraege = within(screen.getByRole('list')).getAllByRole('listitem')
    expect(eintraege).toHaveLength(2)
    expect(eintraege[0]).toHaveTextContent('lauf-b')
    expect(eintraege[1]).toHaveTextContent('lauf-a')
  })

  it('schreibt auf Englisch', () => {
    platte([auftrag({ reason: 'no-approvers', state: 'confirmed', confirmation: bestaetigung({ eligible: false }) })], { sprache: 'en', mitOrt: true })
    expect(screen.getByRole('region', { name: 'Publishing' })).toHaveTextContent('Does not count')
    expect(screen.getByText('confirmed')).toBeInTheDocument()
    expect(screen.getByText('Leitstand · Produkt')).toBeInTheDocument()
    expect(screen.getByText('Nobody has been named as an approver for this project.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Confirm: commit 3f2c1a9, run lauf-a' })).toBeInTheDocument()
  })
})

describe('VeroeffentlichungPlatte — Bestätigung (Issue #2326)', () => {
  it.each([
    ['SESSION', false, 'im Board', 'on the board'],
    ['APP', false, 'in der Desktop-App', 'in the desktop app'],
    ['APP', true, 'durch Tippen der Phrase in der Desktop-App', 'by typing the phrase in the desktop app'],
  ] as const)('nennt Person, Zeit und Weg %s, getippt: %s', (access, typed, weg, wegEnglisch) => {
    const auftraege = [auftrag({ state: 'confirmed', confirmation: bestaetigung({ access, typed }) })]
    const zeit = (sprache: 'de' | 'en') => formatierer(sprache).datumUhrzeit('2026-12-11T20:10:00Z')
    const { unmount } = platte(auftraege)
    expect(screen.getByText(`Bestätigt von Erika Muster am ${zeit('de')} ${weg}.`)).toBeInTheDocument()
    expect(screen.getByText('Die Bestätigung zählt.')).toBeInTheDocument()
    expect(screen.queryByText(/Zählt nicht/)).not.toBeInTheDocument()
    unmount()
    platte(auftraege, { sprache: 'en' })
    expect(screen.getByText(`Confirmed by Erika Muster on ${zeit('en')} ${wegEnglisch}.`)).toBeInTheDocument()
    expect(screen.getByText('The confirmation counts.')).toBeInTheDocument()
  })

  it.each([
    ['beim Klick', { access: 'SESSION', typed: false }],
    ['beim Tippen', { access: 'APP', typed: true }],
  ] as const)('sagt %s „zählt nicht“, wenn die Person nicht freigabeberechtigt ist', (_name, anlass) => {
    platte([auftrag({ state: 'confirmed', confirmation: bestaetigung({ ...anlass, eligible: false }) })])
    expect(screen.getByText('Zählt nicht: Die Person ist nicht freigabeberechtigt.')).toBeInTheDocument()
    expect(screen.queryByText('Die Bestätigung zählt.')).not.toBeInTheDocument()
  })
})

describe('VeroeffentlichungPlatte — Bestätigen (Issue #2326)', () => {
  it.each<PublishOrderState>(['open', 'confirmed'])('bietet den Knopf bei %s an', (state) => {
    platte([auftrag({ state })])
    expect(knopf()).toBeEnabled()
    expect(screen.queryByText(/kann nicht mehr bestätigt werden/)).not.toBeInTheDocument()
  })

  it.each<PublishOrderState>(['started', 'rejected', 'expired'])('bietet den Knopf bei %s nicht an', (state) => {
    platte([auftrag({ state })])
    expect(knopf()).not.toBeInTheDocument()
    expect(screen.queryByText(/kann nicht mehr bestätigt werden/)).not.toBeInTheDocument()
  })

  it.each([
    ['genau zum Verfallszeitpunkt', '2026-12-11T20:30:00Z'],
    ['mit Versatz geschrieben und vorbei', '2026-12-11T21:00:00+01:00'],
    ['nicht lesbar', 'demnächst'],
    ['Region nicht am Ende, also nicht lesbar', '2026-12-11T22:30:00[Europe/Berlin]+01:00'],
  ])('zeigt nach expiresAt statt des Knopfs den Hinweis: %s', (_name, expiresAt) => {
    platte([auftrag({ expiresAt })])
    expect(knopf()).not.toBeInTheDocument()
    expect(screen.getByText('Die Frist ist vorbei. Dieser Auftrag kann nicht mehr bestätigt werden.')).toBeInTheDocument()
  })

  it('liest einen Verfallszeitpunkt mit Region, wie ihn der Server annimmt', () => {
    platte([auftrag({ expiresAt: '2026-12-11T22:30:00+01:00[Europe/Berlin]' })])
    expect(knopf()).toBeInTheDocument()
  })

  it('zeigt an einem bestätigten Eintrag nach expiresAt weder Knopf noch Hinweis', () => {
    platte([auftrag({ state: 'confirmed', expiresAt: '2026-12-11T20:00:00Z', confirmation: bestaetigung() })])
    expect(knopf()).not.toBeInTheDocument()
    expect(screen.queryByText(/kann nicht mehr bestätigt werden/)).not.toBeInTheDocument()
  })

  it('bestätigt per Klick genau diesen Eintrag, lädt danach neu und sperrt solange alle Knöpfe', async () => {
    let fertig: () => void = () => undefined
    confirm.mockReturnValue(new Promise<void>((resolve) => { fertig = resolve }))
    platte([auftrag(), auftrag({ id: '43', runId: 'lauf-b' })])
    fireEvent.click(screen.getByRole('button', { name: 'Bestätigen: Stand 3f2c1a9, Lauf lauf-b' }))
    expect(confirm).toHaveBeenCalledWith('43')
    for (const k of screen.getAllByRole('button')) {
      expect(k).toBeDisabled()
    }
    expect(neuLaden).not.toHaveBeenCalled()

    fertig()
    await waitFor(() => expect(neuLaden).toHaveBeenCalledTimes(1))
    await waitFor(() => expect(screen.getAllByRole('button')[0]).toBeEnabled())
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('meldet eine Abweisung mit dem Text des Servers und lädt trotzdem neu', async () => {
    confirm.mockRejectedValueOnce(new ApiError(409, 'x', undefined, 'Der Auftrag ist schon gestartet.'))
    platte([auftrag()])
    fireEvent.click(knopf()!)
    expect(await screen.findByRole('alert')).toHaveTextContent('Der Auftrag ist schon gestartet.')
    expect(neuLaden).toHaveBeenCalledTimes(1)

    // Ein neuer Klick nimmt die alte Meldung weg.
    fireEvent.click(knopf()!)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    await waitFor(() => expect(knopf()).toBeEnabled())
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('nennt ohne Servertext den festen Satz, auch wenn danach das Neuladen scheitert', async () => {
    confirm.mockRejectedValue(new Error('offline'))
    neuLaden.mockRejectedValue(new Error('offline'))
    platte([auftrag()])
    fireEvent.click(knopf()!)
    expect(await screen.findByRole('alert')).toHaveTextContent('Der Auftrag ließ sich nicht bestätigen.')
  })

  it('sagt, dass bestätigt ist, wenn nur das Neuladen scheitert', async () => {
    neuLaden.mockRejectedValue(new Error('offline'))
    platte([auftrag()])
    fireEvent.click(knopf()!)
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Der Auftrag ist bestätigt, aber die Anzeige ließ sich nicht neu laden. Bitte lade die Seite neu.',
    )
    expect(knopf()).toBeEnabled()
  })

  it('sperrt den Knopf in der „Ansicht als XY“', () => {
    auth.vorschau = { name: 'XY' }
    platte([auftrag()])
    expect(screen.getByRole('button')).toBeDisabled()
  })
})

describe('VeroeffentlichungPlatte — dauerhafte Zustimmung (Issue #2485, Plan #2477 E11, E12)', () => {
  const baustein = <p>Baustein der Zustimmung</p>

  it('steht mit übergebener Zustimmung auch ohne Einträge und zeigt sie', () => {
    platte([], { zustimmung: baustein })
    const region = screen.getByRole('region', { name: 'Veröffentlichung' })
    expect(within(region).getByText('Baustein der Zustimmung')).toBeInTheDocument()
    // Auch keine leere Liste: Eine Vorlesehilfe sagte sie sonst an.
    expect(within(region).queryByRole('list')).not.toBeInTheDocument()
    expect(within(region).queryByRole('alert')).not.toBeInTheDocument()
  })

  it('lässt ohne Zustimmung keinen leeren Behälter unter den Einträgen stehen', () => {
    platte([auftrag()])
    // eslint-disable-next-line testing-library/no-node-access -- ein leerer Behälter hat weder Rolle noch Text
    expect(screen.getByRole('region').lastElementChild).toBe(screen.getByRole('list'))
  })

  it('stellt die Zustimmung unter die Einträge', () => {
    platte([auftrag()], { zustimmung: baustein })
    const eintrag = screen.getByRole('listitem')
    const text = screen.getByText('Baustein der Zustimmung')
    expect(eintrag.compareDocumentPosition(text) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('nennt an Stelle der Einträge, dass sie sich nicht laden ließen, und zeigt die Zustimmung weiter', () => {
    platte([], { zustimmung: baustein, auftraegeFehler: true })
    const region = screen.getByRole('region', { name: 'Veröffentlichung' })
    expect(within(region).getByRole('alert')).toHaveTextContent('Die Veröffentlichungsaufträge ließen sich nicht laden.')
    expect(within(region).getByText('Baustein der Zustimmung')).toBeInTheDocument()
    expect(within(region).queryByRole('list')).not.toBeInTheDocument()
  })

  it('nennt den Ladefehler auf Englisch', () => {
    platte([], { zustimmung: baustein, auftraegeFehler: true, sprache: 'en' })
    expect(screen.getByRole('alert')).toHaveTextContent('The publishing orders could not be loaded.')
  })
})
