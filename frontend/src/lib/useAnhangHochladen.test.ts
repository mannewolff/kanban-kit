import { act, renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import type { Attachment } from '../api/attachments'
import { ApiError } from '../api/client'
import { useAnhangHochladen } from './useAnhangHochladen'

const pdf: Attachment = { id: 8, cardId: 100, filename: 'neu.pdf', contentType: 'application/pdf', size: 100, createdAt: '' }
const bild: Attachment = { id: 9, cardId: 100, filename: 'foto.png', contentType: 'image/png', size: 100, createdAt: '' }

function apiMit(upload: ReturnType<typeof vi.fn>, fetchBlob: ReturnType<typeof vi.fn> = vi.fn()) {
  return { upload, fetchBlob }
}

describe('useAnhangHochladen', () => {
  it('lädt eine Datei an die Karte und liefert den Anhang ohne Vorschau, wenn es kein Bild ist', async () => {
    const api = apiMit(vi.fn().mockResolvedValue(pdf))
    const { result } = renderHook(() => useAnhangHochladen(api))
    const datei = new File(['x'], 'neu.pdf', { type: 'application/pdf' })

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, datei)
    })

    expect(api.upload).toHaveBeenCalledWith(100, datei)
    expect(api.fetchBlob).not.toHaveBeenCalled()
    expect(ergebnis).toEqual({ anhang: pdf, vorschauUrl: null })
    expect(result.current.fehler).toBeNull()
  })

  it('holt bei einem Bild die Vorschau gleich mit', async () => {
    // jsdom kennt createObjectURL nicht.
    URL.createObjectURL = vi.fn(() => 'blob:vorschau')
    const api = apiMit(vi.fn().mockResolvedValue(bild), vi.fn().mockResolvedValue(new Blob(['x'])))
    const { result } = renderHook(() => useAnhangHochladen(api))

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, new File(['x'], 'foto.png', { type: 'image/png' }))
    })

    expect(api.fetchBlob).toHaveBeenCalledWith(9)
    expect(ergebnis).toEqual({ anhang: bild, vorschauUrl: 'blob:vorschau' })
  })

  it('holt ohne Vorschau-Wunsch auch bei einem Bild keine Vorschau', async () => {
    const api = apiMit(vi.fn().mockResolvedValue(bild))
    const { result } = renderHook(() => useAnhangHochladen(api))

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, new File(['x'], 'foto.png'), { vorschau: false })
    })

    expect(api.fetchBlob).not.toHaveBeenCalled()
    expect(ergebnis).toEqual({ anhang: bild, vorschauUrl: null })
  })

  it('meldet einen gescheiterten Upload und liefert nichts', async () => {
    const api = apiMit(vi.fn().mockRejectedValue(new Error('boom')))
    const { result } = renderHook(() => useAnhangHochladen(api))

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, new File(['x'], 'neu.pdf'))
    })

    expect(ergebnis).toBeNull()
    expect(result.current.fehler).toBe(
      'Upload fehlgeschlagen: Die Datei ist zu groß, oder die Karte hat schon die Höchstzahl an Anhängen.',
    )
  })

  it('Szenario: Datei über 10 MB — nennt die Abweisung des Servers als Grund und liefert keinen Anhang', async () => {
    const zuGross = new ApiError(413, 'Die Datei ist zu groß.', undefined, 'Die Datei ist zu groß.')
    const api = apiMit(vi.fn().mockRejectedValue(zuGross))
    const { result } = renderHook(() => useAnhangHochladen(api))
    const datei = new File(['x'], 'gross.pdf', { type: 'application/pdf' })

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, datei)
    })

    expect(ergebnis).toBeNull()
    expect(result.current.fehler).toBe('Die Datei ist zu groß.')
  })

  it('meldet den Grund eines gescheiterten Uploads an den Aufrufer, der ihn wissen will', async () => {
    const voll = new ApiError(409, 'Höchstzahl erreicht.', undefined, 'Höchstzahl erreicht.')
    const api = apiMit(vi.fn().mockRejectedValueOnce(voll).mockRejectedValueOnce(new Error('roh')))
    const { result } = renderHook(() => useAnhangHochladen(api))
    const beiFehler = vi.fn()

    await act(async () => {
      await result.current.hochladen(100, new File(['x'], 'a.pdf'), { beiFehler })
    })
    await act(async () => {
      await result.current.hochladen(100, new File(['x'], 'b.pdf'), { beiFehler })
    })

    expect(beiFehler).toHaveBeenNthCalledWith(1, 'Höchstzahl erreicht.')
    expect(beiFehler).toHaveBeenNthCalledWith(
      2,
      'Upload fehlgeschlagen: Die Datei ist zu groß, oder die Karte hat schon die Höchstzahl an Anhängen.',
    )
  })

  it('meldet einen Grund nur bei gescheitertem Upload, nicht bei gescheiterter Vorschau', async () => {
    const api = apiMit(vi.fn().mockResolvedValue(bild), vi.fn().mockRejectedValue(new Error('boom')))
    const { result } = renderHook(() => useAnhangHochladen(api))
    const beiFehler = vi.fn()

    await act(async () => {
      await result.current.hochladen(100, new File(['x'], 'foto.png'), { beiFehler })
    })

    expect(beiFehler).not.toHaveBeenCalled()
  })

  it('meldet eine gescheiterte Vorschau getrennt und liefert den Anhang trotzdem', async () => {
    const api = apiMit(vi.fn().mockResolvedValue(bild), vi.fn().mockRejectedValue(new Error('boom')))
    const { result } = renderHook(() => useAnhangHochladen(api))

    let ergebnis: Awaited<ReturnType<typeof result.current.hochladen>> = null
    await act(async () => {
      ergebnis = await result.current.hochladen(100, new File(['x'], 'foto.png'))
    })

    expect(ergebnis).toEqual({ anhang: bild, vorschauUrl: null })
    expect(result.current.fehler).toBe('Anhang hochgeladen, Vorschau konnte nicht geladen werden.')
  })

  it('räumt einen alten Fehler beim nächsten Hochladen ab', async () => {
    const upload = vi.fn().mockRejectedValueOnce(new Error('boom')).mockResolvedValueOnce(pdf)
    const { result } = renderHook(() => useAnhangHochladen(apiMit(upload)))

    await act(async () => {
      await result.current.hochladen(100, new File(['x'], 'neu.pdf'))
    })
    expect(result.current.fehler).not.toBeNull()
    await act(async () => {
      await result.current.hochladen(100, new File(['x'], 'neu.pdf'))
    })
    expect(result.current.fehler).toBeNull()
  })

  it('lässt den Fehler von außen setzen', () => {
    const { result } = renderHook(() => useAnhangHochladen(apiMit(vi.fn())))
    act(() => result.current.setFehler('anders'))
    expect(result.current.fehler).toBe('anders')
  })
})
