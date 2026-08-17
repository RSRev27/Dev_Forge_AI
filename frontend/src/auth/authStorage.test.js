import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import {
  canManageUsers,
  canManageWorkers,
  canSubmitPrompts,
  clearSession,
  getStoredUser,
  getToken,
  storeSession,
} from './authStorage'

describe('authStorage', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  afterEach(() => {
    localStorage.clear()
  })

  it('returns empty state when nothing is stored', () => {
    expect(getToken()).toBe('')
    expect(getStoredUser()).toBeNull()
  })

  it('round-trips a stored session and clears it again', () => {
    storeSession('token-abc', { username: 'admin', role: 'ADMIN' })

    expect(getToken()).toBe('token-abc')
    expect(getStoredUser()).toEqual({ username: 'admin', role: 'ADMIN' })

    clearSession()

    expect(getToken()).toBe('')
    expect(getStoredUser()).toBeNull()
  })

  it('treats a corrupted stored user as signed out rather than crashing', () => {
    localStorage.setItem('devforge.authUser', 'not-json')

    expect(getStoredUser()).toBeNull()
  })

  it('grants prompt submission to operators and admins only', () => {
    expect(canSubmitPrompts({ role: 'ADMIN' })).toBe(true)
    expect(canSubmitPrompts({ role: 'OPERATOR' })).toBe(true)
    expect(canSubmitPrompts({ role: 'VIEWER' })).toBe(false)
    expect(canSubmitPrompts(null)).toBe(false)
  })

  it('restricts worker and user management to admins', () => {
    expect(canManageWorkers({ role: 'ADMIN' })).toBe(true)
    expect(canManageWorkers({ role: 'OPERATOR' })).toBe(false)
    expect(canManageUsers({ role: 'ADMIN' })).toBe(true)
    expect(canManageUsers({ role: 'VIEWER' })).toBe(false)
    expect(canManageUsers(null)).toBe(false)
  })
})
