import { afterEach, describe, expect, it, vi } from 'vitest'
import { standardLabelsApi } from './standardLabels'

afterEach(() => vi.restoreAllMocks())

function antwort(body: unknown) {
  return vi.spyOn(globalThis, 'fetch').mockResolvedValue({
    ok: true,
    status: 200,
    statusText: 'OK',
    text: () => Promise.resolve(JSON.stringify(body)),
  } as Response)
}

describe('standardLabelsApi', () => {
  it('satz ruft GET /api/admin/standard-labels', async () => {
    const satz = [{ name: 'kit:night', gruppe: 'FREIGABE', farbe: '#6e49cb' }]
    const spy = antwort(satz)

    expect(await standardLabelsApi.satz()).toEqual(satz)
    expect(spy.mock.calls[0][0]).toBe('/api/admin/standard-labels')
  })

  it.each([true, false])('anlegen sendet POST mit defaultfarben = %s', async (defaultfarben) => {
    const ergebnis = { boards: 3, angelegt: 40, umgefaerbt: 5, uebersprungen: 15 }
    const spy = antwort(ergebnis)

    expect(await standardLabelsApi.anlegen(defaultfarben)).toEqual(ergebnis)
    expect(spy.mock.calls[0][0]).toBe('/api/admin/standard-labels/anlegen')
    expect(spy.mock.calls[0][1]).toMatchObject({ method: 'POST', body: JSON.stringify({ defaultfarben }) })
  })
})
