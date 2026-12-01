import { loadSession } from '../auth/session'

/** Fired when the API rejects the stored token, so the app can log the user out. */
export const UNAUTHORIZED_EVENT = 'rayvolt:unauthorized'

export function currentToken(): string | null {
  return loadSession()?.token ?? null
}

export async function authFetch(input: string, init: RequestInit = {}): Promise<Response> {
  const token = currentToken()
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  const response = await fetch(input, { ...init, headers })
  if (response.status === 401) window.dispatchEvent(new Event(UNAUTHORIZED_EVENT))
  return response
}
