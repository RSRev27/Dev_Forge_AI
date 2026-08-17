import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiError,
  authApi,
  conversationApi,
  taskApi,
  userApi,
  workerNodeApi,
} from './api'
import { storeSession, clearSession } from '../auth/authStorage'

function jsonResponse(body, init = {}) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
    ...init,
  })
}

describe('backend api client', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    localStorage.clear()
  })

  it('sends no Authorization header when signed out', async () => {
    fetch.mockResolvedValueOnce(jsonResponse([{ id: 'worker-1' }]))

    const workers = await workerNodeApi.getAll()

    expect(workers).toEqual([{ id: 'worker-1' }])
    const [, options] = fetch.mock.calls[0]
    expect(options.headers).not.toHaveProperty('Authorization')
    expect(options.headers).toMatchObject({ 'Content-Type': 'application/json' })
  })

  it('attaches the stored bearer token once signed in', async () => {
    storeSession('token-abc', { username: 'admin', role: 'ADMIN' })
    fetch.mockResolvedValueOnce(jsonResponse([]))

    await workerNodeApi.getAll()

    expect(fetch).toHaveBeenCalledWith(
      'http://localhost:8080/api/workers',
      expect.objectContaining({
        headers: expect.objectContaining({ Authorization: 'Bearer token-abc' }),
      }),
    )
  })

  it('drops the bearer token after signing out', async () => {
    storeSession('token-abc', { username: 'admin', role: 'ADMIN' })
    clearSession()
    fetch.mockResolvedValueOnce(jsonResponse([]))

    await workerNodeApi.getAll()

    const [, options] = fetch.mock.calls[0]
    expect(options.headers).not.toHaveProperty('Authorization')
  })

  it('logs in and reads the current profile', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ token: 'token-abc', username: 'admin', role: 'ADMIN' }))
      .mockResolvedValueOnce(jsonResponse({ username: 'admin', role: 'ADMIN' }))

    const session = await authApi.login('admin', 'secret')
    const profile = await authApi.me()

    expect(session.token).toBe('token-abc')
    expect(profile.role).toBe('ADMIN')
    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8080/api/auth/login',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ username: 'admin', password: 'secret' }),
      }),
    )
    expect(fetch).toHaveBeenNthCalledWith(2, 'http://localhost:8080/api/auth/me', expect.any(Object))
  })

  it('covers the user management helpers', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse([{ username: 'admin' }]))
      .mockResolvedValueOnce(jsonResponse({ username: 'alice' }, { status: 201 }))
      .mockResolvedValueOnce(jsonResponse({ username: 'alice', role: 'OPERATOR' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))

    const users = await userApi.getAll()
    await userApi.create({ username: 'alice', password: 'password123', role: 'VIEWER' })
    await userApi.updateRole('alice', 'OPERATOR')
    const deleted = await userApi.delete('alice')

    expect(users).toEqual([{ username: 'admin' }])
    expect(deleted).toBeNull()
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/users',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      3,
      'http://localhost:8080/api/users/alice/role',
      expect.objectContaining({
        method: 'PATCH',
        body: JSON.stringify({ role: 'OPERATOR' }),
      }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      4,
      'http://localhost:8080/api/users/alice',
      expect.objectContaining({ method: 'DELETE' }),
    )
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
      3,
      'http://localhost:8080/api/conversations/conversation-1',
      expect.objectContaining({
        method: 'PATCH',
        body: JSON.stringify({ title: 'Renamed' }),
      }),
    )
  })

  it('creates and lists tasks', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ id: 'task-1' }, { status: 201 }))
      .mockResolvedValueOnce(jsonResponse([{ id: 'task-1' }]))

    const created = await taskApi.create({ prompt: 'hello', taskType: 'CHAT' })
    const all = await taskApi.getAll()

    expect(created).toEqual({ id: 'task-1' })
    expect(all).toEqual([{ id: 'task-1' }])
  })

  it('registers, heartbeats, and deletes workers', async () => {
    fetch
      .mockResolvedValueOnce(jsonResponse({ id: 'worker-1' }, { status: 201 }))
      .mockResolvedValueOnce(jsonResponse({ id: 'worker-1' }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))

    await workerNodeApi.register({ name: 'worker' })
    await workerNodeApi.heartbeat('worker-1')
    await workerNodeApi.delete('worker-1')

    expect(fetch).toHaveBeenNthCalledWith(
      1,
      'http://localhost:8080/api/workers/register',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      'http://localhost:8080/api/workers/worker-1/heartbeat',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      3,
      'http://localhost:8080/api/workers/worker-1',
      expect.objectContaining({ method: 'DELETE' }),
    )
  })

  it('throws an ApiError carrying the status code', async () => {
    fetch.mockResolvedValueOnce(new Response('bad request', { status: 400 }))

    await expect(taskApi.getAll()).rejects.toThrow(ApiError)
  })

  it('exposes 401 so the app can force a re-login', async () => {
    fetch.mockResolvedValueOnce(new Response('Authentication required', { status: 401 }))

    await expect(taskApi.getAll()).rejects.toMatchObject({ status: 401 })
  })

  it('falls back to a generic backend error when no response body is returned', async () => {
    fetch.mockResolvedValueOnce(new Response('', { status: 500 }))

    await expect(taskApi.getAll()).rejects.toThrow('API request failed')
  })
})
