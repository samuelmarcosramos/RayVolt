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

export class ApiError extends Error {
  readonly status: number
  constructor(status: number, message: string) { super(message); this.status = status }
}

function friendlyMessage(status: number, detail: string): string {
  if (status === 401) return 'Sign in to book or start a ride.'
  if (detail.includes('SCOOTER_FAULT')) return 'The scooter reported a fault. Choose another scooter.'
  if (detail.includes('NO_BATTERY')) return 'The scooter battery is empty. Choose another scooter.'
  if (detail.includes('stationary telemetry')) return 'The scooter position is still updating. Wait a moment and try again.'
  return detail || `The service responded with HTTP ${status}.`
}

export async function requestJson<T>(
  url: string, isExpected: (value: unknown) => value is T,
  options: { method?: string; body?: unknown; signal?: AbortSignal } = {},
): Promise<T> {
  try {
    const timeout = AbortSignal.timeout(15000)
    const response = await authFetch(url, {
      method: options.method ?? 'GET', credentials: 'same-origin',
      headers: options.body === undefined ? { Accept: 'application/json' }
        : { Accept: 'application/json', 'Content-Type': 'application/json' },
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal ? AbortSignal.any([options.signal, timeout]) : timeout,
    })
    const body: unknown = response.status === 204 ? null : await response.json()
    if (!response.ok) {
      const detail = typeof body === 'object' && body !== null && 'detail' in body && typeof body.detail === 'string'
        ? body.detail : ''
      throw new ApiError(response.status, friendlyMessage(response.status, detail))
    }
    if (!isExpected(body)) throw new Error('The service returned an unexpected response. Refresh your ride status.')
    return body
  } catch (error) {
    if (error instanceof ApiError || options.signal?.aborted) throw error
    throw new Error('Could not confirm the action. Refresh your ride status before trying again.')
  }
}
