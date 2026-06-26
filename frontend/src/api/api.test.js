import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { nodeApi, taskApi, workerNodeApi } from './api'

function jsonResponse(body, init = {}) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
    ...init,
  })
}

describe('backend api client', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('fetches workers from the backend base url', async () => {
    fetch.mockResolvedValueOnce(jsonResponse([{ id: 'worker-1' }]))

    const workers = await workerNodeApi.getAll()

    expect(workers).toEqual([{ id: 'worker-1' }])
    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/workers',
      expect.objectContaining({
        headers: expect.objectContaining({ 'Content-Type': 'application/json' }),
      }),
    )
  })

  it('posts worker registration payloads', async () => {
    fetch.mockResolvedValueOnce(jsonResponse({ id: 'worker-1' }, { status: 201 }))
    const worker = { name: 'worker', host: 'localhost' }

    await workerNodeApi.register(worker)

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/workers/register',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify(worker),
      }),
    )
  })

  it('supports legacy node endpoints', async () => {
    fetch.mockResolvedValueOnce(jsonResponse([]))

    await nodeApi.getAll()

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/nodes',
      expect.any(Object),
    )
  })

  it('creates tasks and returns null for no-content responses', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ id: 'task-1' }, { status: 201 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))

    const created = await taskApi.create({ prompt: 'hello', taskType: 'CHAT' })
    const deleted = await workerNodeApi.delete('worker-1')

    expect(created).toEqual({ id: 'task-1' })
    expect(deleted).toBeNull()
    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8080/api/tasks',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/workers/worker-1',
      expect.objectContaining({ method: 'DELETE' }),
    )
  })

  it('throws useful errors when the backend rejects a request', async () => {
    fetch.mockResolvedValueOnce(new Response('bad request', { status: 400 }))

    await expect(taskApi.getAll()).rejects.toThrow('bad request')
  })
})
