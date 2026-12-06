export type Role = 'USER' | 'OPERATOR' | 'TECHNICIAN' | 'CLIENT_MANAGER' | 'ADMIN'

export type CurrentUser = { id: number; name: string; email: string; role: Role }

export type Session = { token: string; expiresAt: string; user: CurrentUser }

export class UnauthorizedError extends Error {}

async function problemDetail(response: Response, fallback: string): Promise<string> {
  try {
    const body = (await response.json()) as { detail?: string }
    return body.detail || fallback
  } catch {
    return fallback
  }
}

export async function login(email: string, password: string): Promise<Session> {
  const response = await fetch('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })
  if (response.status === 401) {
    throw new UnauthorizedError(await problemDetail(response, 'Invalid email or password'))
  }
  if (!response.ok) {
    throw new Error(await problemDetail(response, 'Could not log in. Try again.'))
  }
  return response.json() as Promise<Session>
}

export async function getCurrentUser(token: string, signal?: AbortSignal): Promise<CurrentUser> {
  const response = await fetch('/api/auth/me', { headers: { Authorization: `Bearer ${token}` }, signal })
  if (response.status === 401) {
    throw new UnauthorizedError(await problemDetail(response, 'Login required'))
  }
  if (!response.ok) {
    throw new Error(`Could not check the session (HTTP ${response.status})`)
  }
  return response.json() as Promise<CurrentUser>
}
