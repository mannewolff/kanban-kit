import { afterEach, describe, expect, it, vi } from 'vitest'
import { cardsApi } from './cards'

function spyFetch(body = '{}') {
  return vi.spyOn(globalThis, 'fetch').mockResolvedValue({
    ok: true,
    status: 200,
    statusText: 'OK',
    text: () => Promise.resolve(body),
  } as Response)
}

function lastCall(fetchSpy: ReturnType<typeof spyFetch>) {
  const [url, init] = fetchSpy.mock.calls[fetchSpy.mock.calls.length - 1]
  return { url, method: init?.method, body: init?.body }
}

afterEach(() => vi.restoreAllMocks())

const card = {
  id: 1, boardId: 3, columnId: 10, number: 5, title: 'Karte', description: null,
  positionInColumn: 0, archived: false, movedToDoneAt: null, dependencies: [],
  type: 'CARD' as const, parentId: null, shortcode: null, assignees: [], dueDate: null, labels: [],
}

describe('cardsApi', () => {
  it('list ruft GET /api/boards/{id}/cards und liefert die geparste Antwort', async () => {
    const f = spyFetch(JSON.stringify([card]))
    const result = await cardsApi.list(3)
    expect(lastCall(f).url).toBe('/api/boards/3/cards')
    expect(result).toEqual([card])
  })

  it('list reicht die Herkunft der Board-Liste unverändert durch (Issue #1930)', async () => {
    const herkunft = [
      { number: 4, title: '[Plan] P', archived: true, luecke: null },
      { number: 3, title: null, archived: false, luecke: 'PAPIERKORB' },
    ]
    spyFetch(JSON.stringify([{ ...card, herkunft }, { ...card, id: 2, herkunft: [] }]))
    const result = await cardsApi.list(3)
    expect(result.map((c) => c.herkunft)).toEqual([herkunft, []])
  })


  it('openEpic ruft POST /api/cards/{id}/open-epic mit Name, Kürzel und Beschreibung', async () => {
    const f = spyFetch(JSON.stringify({ ...card, id: 400, number: 9, title: 'Vorhaben', type: 'EPIC' }))
    const result = await cardsApi.openEpic(7, 'Vorhaben', 'VOR', 'Ziel')
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/7/open-epic')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ name: 'Vorhaben', kuerzel: 'VOR', beschreibung: 'Ziel' })
    expect(result.type).toBe('EPIC')
  })

  it('openEpic reicht fehlendes Kürzel und fehlende Beschreibung als null durch', async () => {
    // Gegenprobe: Das Kuerzel ist optional (#640) — es darf weder zu '' noch zu undefined werden.
    const f = spyFetch(JSON.stringify(card))
    await cardsApi.openEpic(7, 'Vorhaben', null, null)
    expect(JSON.parse(String(lastCall(f).body))).toEqual({ name: 'Vorhaben', kuerzel: null, beschreibung: null })
  })

  it('epicTree ruft GET /api/boards/{id}/epics/{epicId}/tree und liefert die geparste Antwort', async () => {
    const zeile = {
      number: 5, title: 'Karte', type: 'CARD' as const, derivedFrom: null, depth: 0,
      done: false, inReview: false, blocked: false, dependencies: [], externalDependencies: [],
      externalOrigin: false, broken: false,
    }
    const f = spyFetch(JSON.stringify([zeile]))
    const result = await cardsApi.epicTree(3, 42)
    expect(lastCall(f).url).toBe('/api/boards/3/epics/42/tree')
    // Reiner Lesepfad: kein Verb ausser GET (apiFetch laesst die Methode dafuer weg).
    expect(lastCall(f).method).toBeUndefined()
    expect(result).toEqual([zeile])
  })

  it('cardTree ruft GET /api/cards/{cardId}/tree und liefert die Zeilen des Zweigs', async () => {
    const zeile = {
      number: 1962, title: 'Plan', type: 'CARD' as const, derivedFrom: 1957, depth: 1,
      done: false, inReview: false, blocked: false, dependencies: [], externalDependencies: [],
      externalOrigin: false, broken: false, labels: [],
    }
    const f = spyFetch(JSON.stringify([zeile]))
    const result = await cardsApi.cardTree(42)
    expect(lastCall(f).url).toBe('/api/cards/42/tree')
    // Reiner Lesepfad wie beim Baum des Vorhabens.
    expect(lastCall(f).method).toBeUndefined()
    expect(result).toEqual([zeile])
  })

  it('get ruft GET /api/cards/{id} und liefert die geparste Antwort', async () => {
    const f = spyFetch(JSON.stringify(card))
    const result = await cardsApi.get(7)
    expect(lastCall(f).url).toBe('/api/cards/7')
    expect(result).toEqual(card)
  })

  it('byNumber ruft GET /api/projects/{id}/cards/by-number/{n} und liefert die geparste Antwort', async () => {
    const f = spyFetch(JSON.stringify(card))
    const result = await cardsApi.byNumber(3, 5)
    expect(lastCall(f).url).toBe('/api/projects/3/cards/by-number/5')
    expect(result).toEqual(card)
  })

  it('searchByNumber ruft GET /api/cards/search?number={n} und liefert die geparste Antwort', async () => {
    const hits = [
      {
        card,
        projectId: 2,
        projectName: 'Projekt A',
        boardId: 3,
        boardName: 'Entwicklung',
        boardArchived: false,
        columnId: 10,
        columnName: 'Backlog',
      },
    ]
    const f = spyFetch(JSON.stringify(hits))
    const result = await cardsApi.searchByNumber(345)
    expect(lastCall(f).url).toBe('/api/cards/search?number=345')
    expect(result).toEqual(hits)
  })

  it('getActivity ruft GET /api/cards/{id}/activity und liefert die geparste Antwort', async () => {
    const activity = [{ id: 1, actorUserId: 5, type: 'MOVED', detail: 'Von A nach B', createdAt: '2026-01-01' }]
    const f = spyFetch(JSON.stringify(activity))
    const result = await cardsApi.getActivity(1)
    expect(lastCall(f).url).toBe('/api/cards/1/activity')
    expect(result).toEqual(activity)
  })

  it('getActivity liefert Kennzeichen und Namen des Kit-Zugangs (Issue #2324)', async () => {
    spyFetch(JSON.stringify([
      { id: 1, actorUserId: 9, type: 'MOVED', detail: 'Verschoben', createdAt: '2026-01-01', origin: 'TOKEN', tokenName: 'nachtlauf', agent: null, kitZugang: true },
    ]))
    const [eintrag] = await cardsApi.getActivity(1)
    expect(eintrag.kitZugang).toBe(true)
    expect(eintrag.tokenName).toBe('nachtlauf')
  })

  it('listTrash ruft GET /api/boards/{id}/trash', async () => {
    const f = spyFetch()
    await cardsApi.listTrash(3)
    expect(lastCall(f).url).toBe('/api/boards/3/trash')
  })

  it('restoreDeleted ruft POST /api/cards/{id}/restore-deleted', async () => {
    const f = spyFetch()
    await cardsApi.restoreDeleted(1)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/restore-deleted')
    expect(c.method).toBe('POST')
  })

  it('purge ruft DELETE /api/cards/{id}/purge', async () => {
    const f = spyFetch()
    await cardsApi.purge(1)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/purge')
    expect(c.method).toBe('DELETE')
  })

  it('create ruft POST /api/boards/{id}/cards mit Spalte, Titel, Beschreibung und Epic', async () => {
    const f = spyFetch()
    await cardsApi.create(3, 10, 'Neue Karte', 'Text', 7)
    const c = lastCall(f)
    expect(c.url).toBe('/api/boards/3/cards')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ columnId: 10, title: 'Neue Karte', description: 'Text', parentId: 7 })
  })

  it('createBatch ruft POST /api/boards/{id}/cards/batch mit Spalte und Karten', async () => {
    const f = spyFetch(JSON.stringify([card]))
    const result = await cardsApi.createBatch(3, 10, [
      { title: 'Anmeldung', description: 'Text' },
      { title: 'Registrierung', description: null },
    ])
    const c = lastCall(f)
    expect(c.url).toBe('/api/boards/3/cards/batch')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({
      columnId: 10,
      cards: [
        { title: 'Anmeldung', description: 'Text' },
        { title: 'Registrierung', description: null },
      ],
    })
    expect(result).toEqual([card])
  })

  it('createBatch reicht die Server-Meldung als ApiError durch', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue({
      ok: false,
      status: 400,
      statusText: 'Bad Request',
      text: () => Promise.resolve(JSON.stringify({ detail: 'Höchstens 200 Karten auf einmal.' })),
    } as Response)

    await expect(cardsApi.createBatch(3, 10, [{ title: 'X', description: null }])).rejects.toMatchObject(
      { status: 400, detail: 'Höchstens 200 Karten auf einmal.' },
    )
  })


  it('move ruft POST /api/cards/{id}/move mit Spalte und Position', async () => {
    const f = spyFetch()
    await cardsApi.move(1, 10, 2)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/move')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ columnId: 10, position: 2 })
  })

  it('setStatus ruft PUT /api/cards/{id}/status mit dem Status', async () => {
    const f = spyFetch('')
    await cardsApi.setStatus(1, 'READY')
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/status')
    expect(c.method).toBe('PUT')
    expect(JSON.parse(String(c.body))).toEqual({ status: 'READY' })
  })

  it('transfer ruft POST /api/cards/{id}/transfer mit Ziel-Board und -Spalte', async () => {
    const f = spyFetch()
    await cardsApi.transfer(1, 4, 11)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/transfer')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ targetBoardId: 4, targetColumnId: 11 })
  })

  it('setAssignees ruft PUT /api/cards/{id}/assignees', async () => {
    const f = spyFetch()
    await cardsApi.setAssignees(1, [5, 6])
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/assignees')
    expect(c.method).toBe('PUT')
    expect(JSON.parse(String(c.body))).toEqual({ assignees: [5, 6] })
  })

  it('addLabel ruft POST /api/cards/{id}/labels/{labelId}', async () => {
    const f = spyFetch()
    await cardsApi.addLabel(1, 7)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/labels/7')
    expect(c.method).toBe('POST')
  })

  it('removeLabel ruft DELETE /api/cards/{id}/labels/{labelId}', async () => {
    const f = spyFetch()
    await cardsApi.removeLabel(1, 7)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/labels/7')
    expect(c.method).toBe('DELETE')
  })

  it('setLabels ruft PUT /api/cards/{id}/labels', async () => {
    const f = spyFetch()
    await cardsApi.setLabels(1, [2, 3])
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/labels')
    expect(c.method).toBe('PUT')
    expect(JSON.parse(String(c.body))).toEqual({ labels: [2, 3] })
  })

  it('archive ruft POST /api/cards/{id}/archive', async () => {
    const f = spyFetch()
    await cardsApi.archive(1)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/archive')
    expect(c.method).toBe('POST')
  })

  it('bulkArchive ruft POST /api/cards/bulk-archive mit den Karten-IDs', async () => {
    const f = spyFetch()
    await cardsApi.bulkArchive([1, 2, 3])
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/bulk-archive')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ cardIds: [1, 2, 3] })
  })

  it('bulkTransfer ruft POST /api/cards/bulk-transfer mit IDs, Ziel-Board und -Spalte', async () => {
    const f = spyFetch()
    await cardsApi.bulkTransfer([1, 2], 4, 11)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/bulk-transfer')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ cardIds: [1, 2], targetBoardId: 4, targetColumnId: 11 })
  })

  it('bulkDelete ruft POST /api/cards/bulk-delete mit den Karten-IDs', async () => {
    const f = spyFetch()
    await cardsApi.bulkDelete([1, 2])
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/bulk-delete')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ cardIds: [1, 2] })
  })

  it('bulkLabels ruft POST /api/cards/bulk-labels mit IDs, Label und Richtung', async () => {
    const f = spyFetch(JSON.stringify([card]))
    const result = await cardsApi.bulkLabels([1, 2], 7, 'ADD')
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/bulk-labels')
    expect(c.method).toBe('POST')
    expect(JSON.parse(String(c.body))).toEqual({ cardIds: [1, 2], labelId: 7, action: 'ADD' })
    expect(result).toEqual([card])
  })

  it('bulkLabels reicht REMOVE unverändert durch', async () => {
    const f = spyFetch(JSON.stringify([]))
    await cardsApi.bulkLabels([1], 7, 'REMOVE')
    expect(JSON.parse(String(lastCall(f).body))).toEqual({ cardIds: [1], labelId: 7, action: 'REMOVE' })
  })

  it('restore ruft POST /api/cards/{id}/restore', async () => {
    const f = spyFetch()
    await cardsApi.restore(1)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/restore')
    expect(c.method).toBe('POST')
  })

  it('remove ruft DELETE /api/cards/{id}', async () => {
    const f = spyFetch()
    await cardsApi.remove(1)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1')
    expect(c.method).toBe('DELETE')
  })

  it('update ruft PATCH /api/cards/{id} mit allen Feldern', async () => {
    const f = spyFetch()
    await cardsApi.update(1, 'Titel', 'Beschreibung', [2, 3], 'ABC', 7, '2026-12-31')
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1')
    expect(c.method).toBe('PATCH')
    expect(JSON.parse(String(c.body))).toEqual({
      title: 'Titel', description: 'Beschreibung', dependencies: [2, 3],
      shortcode: 'ABC', parentId: 7, dueDate: '2026-12-31',
    })
  })

  it('update funktioniert auch ohne die optionalen Felder', async () => {
    const f = spyFetch()
    await cardsApi.update(1, 'Titel', null)
    const c = lastCall(f)
    expect(JSON.parse(String(c.body))).toEqual({
      title: 'Titel', description: null, dependencies: undefined,
      shortcode: undefined, parentId: undefined, dueDate: undefined,
    })
  })

  it('assignDerivedFrom ruft den eigenen Endpunkt, nicht den Voll-Update-Pfad (#607)', async () => {
    const f = spyFetch()
    await cardsApi.assignDerivedFrom(1, 42)
    const c = lastCall(f)
    expect(c.url).toBe('/api/cards/1/derived-from')
    expect(c.method).toBe('PATCH')
    expect(JSON.parse(String(c.body))).toEqual({ derivedFrom: 42 })
  })

  it('assignDerivedFrom loescht die Herkunft mit null', async () => {
    const f = spyFetch()
    await cardsApi.assignDerivedFrom(1, null)
    expect(JSON.parse(String(lastCall(f).body))).toEqual({ derivedFrom: null })
  })
})
