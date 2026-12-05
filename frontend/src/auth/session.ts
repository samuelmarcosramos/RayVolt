import type { Role, Session } from '../api/authService'

const STORAGE_KEY = 'rayvolt.session'

const HOME_BY_ROLE: Record<Role, string> = {
  USER: '/availability',
  OPERATOR: '/fleet',
  TECHNICIAN: '/',
  CLIENT_MANAGER: '/',
  ADMIN: '/users',
}

export function roleHome(role: Role): string {
  return HOME_BY_ROLE[role]
}

export function loadSession(): Session | null {
  try {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (!stored) return null
    const session = JSON.parse(stored) as Session
    return Date.parse(session.expiresAt) > Date.now() ? session : null
  } catch {
    return null
  }
}

export function saveSession(session: Session | null): void {
  try {
    if (session) localStorage.setItem(STORAGE_KEY, JSON.stringify(session))
    else localStorage.removeItem(STORAGE_KEY)
  } catch {
    // Storage can be blocked; the session then lasts only while the page is open.
  }
}
