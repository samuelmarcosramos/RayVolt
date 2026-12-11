import type { Role } from './authService'
import { authFetch } from './http'

export type RiderCategory = 'WORKER' | 'SECURITY_GUARD' | 'CONTRACTOR' | 'VISITOR'

export type Account = {
  id: number; name: string; email: string; role: Role; endDate: string | null
  riderCategory: RiderCategory | null; paysDeposit: boolean
}

export type NewAccount = {
  name: string; email: string; password: string; role: Role; endDate: string | null
  riderCategory: RiderCategory | null
}

export const RIDER_CATEGORY_LABELS: Record<RiderCategory, string> = {
  WORKER: 'Worker',
  SECURITY_GUARD: 'Security guard',
  CONTRACTOR: 'Contractor',
  VISITOR: 'Visitor',
}

/** Contractors and visitors pay a deposit, so their access must end on a set date. */
export function needsEndDate(category: RiderCategory | null): boolean {
  return category === 'CONTRACTOR' || category === 'VISITOR'
}

export const ROLE_LABELS: Record<Role, string> = {
  USER: 'User',
  OPERATOR: 'Operator',
  TECHNICIAN: 'Technician',
  CLIENT_MANAGER: 'Client manager',
  ADMIN: 'Admin',
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await authFetch(path, { ...init, headers: { ...init.headers, 'Content-Type': 'application/json' } })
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

export function listAccounts(signal?: AbortSignal): Promise<Account[]> {
  return request('/api/users', { signal })
}

export function createAccount(account: NewAccount): Promise<Account> {
  return request('/api/users', { method: 'POST', body: JSON.stringify(account) })
}

export function changeRole(id: number, role: Role): Promise<Account> {
  return request(`/api/users/${id}/role`, { method: 'PUT', body: JSON.stringify({ role }) })
}
