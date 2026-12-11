import { afterEach, describe, expect, it, vi } from 'vitest'
import { publishOrdersApi } from './publishOrders'

function spyFetch(status = 204, body = '') {
  return vi.spyOn(globalThis, 'fetch').mockResolvedValue({
    ok: true,
    status,
    statusText: 'OK',
    text: () => Promise.resolve(body),
  } as Response)
}

afterEach(() => vi.restoreAllMocks())

describe('publishOrdersApi', () => {
  it('listApprovers liest GET /api/projects/{id}/publish-approvers', async () => {
    const liste = [{ userId: 5, displayName: 'Erika Muster', addedAt: '2026-12-11T10:00:00Z' }]
    const f = spyFetch(200, JSON.stringify(liste))

    expect(await publishOrdersApi.listApprovers(3)).toEqual(liste)

    const [url, init] = f.mock.calls[0]
    expect(url).toBe('/api/projects/3/publish-approvers')
    expect(init?.method ?? 'GET').toBe('GET')
  })

  it('addApprover schickt die Person per POST', async () => {
    const f = spyFetch()

    await publishOrdersApi.addApprover(3, 5)

    const [url, init] = f.mock.calls[0]
    expect(url).toBe('/api/projects/3/publish-approvers')
    expect(init?.method).toBe('POST')
    expect(JSON.parse(String(init?.body))).toEqual({ userId: 5 })
  })

  it('removeApprover nimmt die Person per DELETE von der Liste', async () => {
    const f = spyFetch()

    await publishOrdersApi.removeApprover(3, 5)

    const [url, init] = f.mock.calls[0]
    expect(url).toBe('/api/projects/3/publish-approvers/5')
    expect(init?.method).toBe('DELETE')
  })

  it.each([
    ['listByBoard', () => publishOrdersApi.listByBoard(12), '/api/boards/12/publish-orders'],
    ['listMobile', () => publishOrdersApi.listMobile(), '/api/mobil/publish-orders'],
  ])('%s liest die Einträge per GET', async (_name, abruf, pfad) => {
    const liste = [{ id: '42', state: 'open' }]
    const f = spyFetch(200, JSON.stringify(liste))

    expect(await abruf()).toEqual(liste)

    const [url, init] = f.mock.calls[0]
    expect(url).toBe(pfad)
    expect(init?.method ?? 'GET').toBe('GET')
  })

  it('confirm bestätigt per POST ohne Rumpf', async () => {
    const f = spyFetch()

    await publishOrdersApi.confirm('42')

    const [url, init] = f.mock.calls[0]
    expect(url).toBe('/api/publish-orders/42/confirmation')
    expect(init?.method).toBe('POST')
    expect(init?.body).toBeUndefined()
  })
})
