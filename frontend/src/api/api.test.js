import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { conversationApi, nodeApi, taskApi, workerNodeApi } from './api'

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
    vi.unstubAllEnvs()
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

  it('sends the API key header when configured', async () => {
    vi.stubEnv('VITE_DEVFORGE_API_KEY', ' secret-key ')
    fetch.mockResolvedValueOnce(jsonResponse([]))

    await workerNodeApi.getAll()

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/workers',
      expect.objectContaining({
        headers: expect.objectContaining({
          'X-DevForge-Api-Key': 'secret-key',
        }),
      }),
    )
  })

  it('supports legacy node endpoints', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse([]))
      .mockResolvedValueOnce(jsonResponse({ id: 'node-1' }))
      .mockResolvedValueOnce(jsonResponse({ id: 'node-1' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))

    await nodeApi.getAll()
    await nodeApi.register({ name: 'node' })
    await nodeApi.heartbeat('node-1')
    await nodeApi.delete('node-1')

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/nodes',
      expect.any(Object),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/nodes/register',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      3,
      'http://localhost:8080/api/nodes/node-1/heartbeat',
      expect.objectContaining({ method: 'POST' }),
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

  it('falls back to a generic backend error when no response body is returned', async () => {
    fetch.mockResolvedValueOnce(new Response('', { status: 500 }))

    await expect(taskApi.getAll()).rejects.toThrow('API request failed')
  })

  it('covers conversation list, detail, rename, and delete helpers', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse([{ id: 'conversation-1' }]))
      .mockResolvedValueOnce(jsonResponse({ id: 'conversation-1', tasks: [] }))
      .mockResolvedValueOnce(jsonResponse({ id: 'conversation-1', title: 'Renamed' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))

    const conversations = await conversationApi.getAll()
    const conversation = await conversationApi.getById('conversation-1')
    const renamed = await conversationApi.rename('conversation-1', 'Renamed')
    const deleted = await conversationApi.delete('conversation-1')

    expect(conversations).toEqual([{ id: 'conversation-1' }])
    expect(conversation).toEqual({ id: 'conversation-1', tasks: [] })
    expect(renamed).toEqual({ id: 'conversation-1', title: 'Renamed' })
    expect(deleted).toBeNull()
    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8080/api/conversations',
      expect.any(Object),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/conversations/conversation-1',
      expect.any(Object),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      3,
      'http://localhost:8080/api/conversations/conversation-1',
      expect.objectContaining({
        method: 'PATCH',
        body: JSON.stringify({ title: 'Renamed' }),
      }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      4,
      'http://localhost:8080/api/conversations/conversation-1',
      expect.objectContaining({ method: 'DELETE' }),
    )
  })

  it('covers task lifecycle and worker heartbeat helpers', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ id: 'worker-1' }))
      .mockResolvedValueOnce(jsonResponse({ id: 'task-1', status: 'RUNNING' }))
      .mockResolvedValueOnce(jsonResponse({ id: 'task-1', status: 'COMPLETED' }))
      .mockResolvedValueOnce(jsonResponse({ id: 'task-1', status: 'FAILED' }))

    await workerNodeApi.heartbeat('worker-1')
    await taskApi.start('task-1', 'worker-1')
    await taskApi.complete('task-1', 'done')
    await taskApi.fail('task-1', 'boom')

    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8080/api/workers/worker-1/heartbeat',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/tasks/task-1/start',
      expect.objectContaining({ body: JSON.stringify({ nodeId: 'worker-1' }) }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      3,
      'http://localhost:8080/api/tasks/task-1/complete',
      expect.objectContaining({ body: JSON.stringify({ result: 'done' }) }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      4,
      'http://localhost:8080/api/tasks/task-1/fail',
      expect.objectContaining({ body: JSON.stringify({ errorMessage: 'boom' }) }),
    )
  })
})
