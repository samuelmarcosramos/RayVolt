import type { Role } from './authService'

export type Account = { id: number; name: string; email: string; role: Role; endDate: string | null }

export type NewAccount = { name: string; email: string; password: string; role: Role; endDate: string | null }

export const ROLE_LABELS: Record<Role, string> = {
  USER: 'User',
  OPERATOR: 'Operator',
  TECHNICIAN: 'Technician',
  CLIENT_MANAGER: 'Client manager',
  ADMIN: 'Admin',
}

async function request<T>(token: string, path: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: { ...init.headers, Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
  })
  if (!response.ok) {
    let detail = ''
    try {
      detail = ((await response.json()) as { detail?: string }).detail ?? ''
    } catch {
      // Keep the generic message below.
    }
    throw new Error(detail || `Request failed (HTTP ${response.status})`)
  }
  return response.json() as Promise<T>
}

export function listAccounts(token: string, signal?: AbortSignal): Promise<Account[]> {
  return request(token, '/api/users', { signal })
}

export function createAccount(token: string, account: NewAccount): Promise<Account> {
  return request(token, '/api/users', { method: 'POST', body: JSON.stringify(account) })
}

export function changeRole(token: string, id: number, role: Role): Promise<Account> {
  return request(token, `/api/users/${id}/role`, { method: 'PUT', body: JSON.stringify({ role }) })
}
