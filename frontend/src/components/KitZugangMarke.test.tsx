import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { renderMitSprache } from '../i18n/renderMitSprache'
import { KitZugangMarke } from './KitZugangMarke'

describe('KitZugangMarke (Issue #2324)', () => {
  it('nennt den Namen des Zugangs', () => {
    renderMitSprache(<KitZugangMarke zugang="nachtlauf" />)
    expect(screen.getByTestId('kit-zugang-marke')).toHaveTextContent(/^Kit-Zugang · nachtlauf$/)
  })

  it('bleibt ohne überlieferten Namen bei „Kit-Zugang“', () => {
    renderMitSprache(<KitZugangMarke zugang={null} />)
    expect(screen.getByTestId('kit-zugang-marke')).toHaveTextContent(/^Kit-Zugang$/)
  })

  it('steht auf Englisch als „Kit access“', () => {
    const { unmount } = renderMitSprache(<KitZugangMarke zugang="nachtlauf" />, 'en')
    expect(screen.getByTestId('kit-zugang-marke')).toHaveTextContent(/^Kit access · nachtlauf$/)
    unmount()
    renderMitSprache(<KitZugangMarke zugang={null} />, 'en')
    expect(screen.getByTestId('kit-zugang-marke')).toHaveTextContent(/^Kit access$/)
  })
})
