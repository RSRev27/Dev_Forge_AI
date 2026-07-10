import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { workerApi } from './workerApi'

function jsonResponse(body, init = {}) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
    ...init,
  })
}

describe('python worker api client', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('starts auto worker mode', async () => {
    fetch.mockResolvedValueOnce(jsonResponse({ running: true }))

    const result = await workerApi.startAuto('worker-1')

    expect(result.running).toBe(true)
    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8001/worker/start-auto/worker-1',
      expect.objectContaining({ method: 'POST' }),
    )
  })

  it('loads worker status and execution history', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ running: true }))
      .mockResolvedValueOnce(jsonResponse([{ taskId: 'task-1' }]))

    await workerApi.getStatus('worker-1')
    const history = await workerApi.getHistory()

    expect(history).toEqual([{ taskId: 'task-1' }])
    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8001/worker/status/worker-1',
      expect.any(Object),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8001/worker/executions',
      expect.any(Object),
    )
  })

  it('sends the API key header when configured', async () => {
    vi.stubEnv('VITE_DEVFORGE_API_KEY', ' worker-secret ')
    fetch.mockResolvedValueOnce(jsonResponse({ running: true }))

    await workerApi.getStatus('worker-1')

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8001/worker/status/worker-1',
      expect.objectContaining({
        headers: expect.objectContaining({
          'X-DevForge-Api-Key': 'worker-secret',
        }),
      }),
    )
  })

  it('throws response text on worker errors', async () => {
    fetch.mockResolvedValueOnce(new Response('worker failed', { status: 502 }))

    await expect(workerApi.stopAuto('worker-1')).rejects.toThrow('worker failed')
  })

  it('falls back to status text when the worker returns an empty error body', async () => {
    fetch.mockResolvedValueOnce(new Response('', { status: 503 }))

    await expect(workerApi.getHistory()).rejects.toThrow('Request failed: 503')
  })
})
