import { useCallback, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import * as authApi from '../api/authService'
import { UNAUTHORIZED_EVENT } from '../api/http'
import type { Session } from '../api/authService'
import { AuthContext } from './authContextValue'
import type { AuthState } from './authContextValue'
import { loadSession, saveSession } from './session'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession)
  const [checking, setChecking] = useState(session !== null)

  const update = useCallback((next: Session | null) => {
    saveSession(next)
    setSession(next)
  }, [])

  const logout = useCallback(() => update(null), [update])

  const login = useCallback(async (email: string, password: string) => {
    const next = await authApi.login(email, password)
    update(next)
    return next.user
  }, [update])

  // A stored token may belong to a deleted or expired account: confirm it once on load.
  const token = session?.token
  useEffect(() => {
    if (!checking || !token) return
    const controller = new AbortController()
    authApi.getCurrentUser(token, controller.signal)
      .then(user => setSession(current => current && { ...current, user }))
      .catch(error => { if (error instanceof authApi.UnauthorizedError) update(null) })
      .finally(() => { if (!controller.signal.aborted) setChecking(false) })
    return () => controller.abort()
  }, [checking, token, update])

  useEffect(() => {
    window.addEventListener(UNAUTHORIZED_EVENT, logout)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, logout)
  }, [logout])

  const expiresAt = session?.expiresAt
  useEffect(() => {
    if (!expiresAt) return
    const timer = setTimeout(logout, Math.max(0, Date.parse(expiresAt) - Date.now()))
    return () => clearTimeout(timer)
  }, [expiresAt, logout])

  const value = useMemo<AuthState>(() => ({
    user: session?.user ?? null,
    token: session?.token ?? null,
    checking,
    login,
    logout,
  }), [session, checking, login, logout])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
