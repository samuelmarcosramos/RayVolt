import { authFetch } from './http'

export type MaintenanceTicketType = 'REPAIR' | 'BATTERY_SWAP'
export type MaintenanceTicketPriority = 'HIGH' | 'MEDIUM' | 'LOW'
export type DamageStatus = 'PENDING' | 'CONFIRMED' | 'REJECTED'

export type CreateMaintenanceTicketRequest = {
  scooterId: number
  type: MaintenanceTicketType
  description: string
  priority: MaintenanceTicketPriority
}

export type MaintenanceTicket = {
  id: number
  scooterId: number
  type: MaintenanceTicketType
  description: string
  priority: MaintenanceTicketPriority
  createdAt: string
  slaDeadline: string
  status: 'OPEN' | 'IN_PROGRESS' | 'CLOSED'
  assignedTechnicianId: number | null
  faultRelated: boolean
  closeNote: string | null
  closedAt: string | null
  closedLate: boolean
  tripId: number | null
  damageStatus: DamageStatus | null
}

export type TechnicianOption = {
  id: number
  displayName: string
}

export type TechnicianTicket = MaintenanceTicket & {
  scooterType: string
  hubName: string
  maxDamageFee: number | null
}

async function responseError(response: Response, action: string): Promise<Error> {
  const fallback = `Failed to ${action} (HTTP ${response.status})`
  let body: unknown
  try {
    body = await response.json()
  } catch {
    return new Error(fallback)
  }
  if (typeof body === 'object' && body !== null && 'detail' in body
      && typeof body.detail === 'string' && body.detail.length > 0) {
    return new Error(body.detail)
  }
  return new Error(fallback)
}

export async function createMaintenanceTicket(
  request: CreateMaintenanceTicketRequest,
): Promise<MaintenanceTicket> {
  const response = await authFetch('/api/maintenance-tickets', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(request),
  })
  if (!response.ok) {
    throw await responseError(response, 'create maintenance ticket')
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function getOpenMaintenanceTickets(signal?: AbortSignal): Promise<MaintenanceTicket[]> {
  const response = await authFetch('/api/maintenance-tickets/open', { signal })
  if (!response.ok) {
    throw await responseError(response, 'load open maintenance tickets')
  }
  return response.json() as Promise<MaintenanceTicket[]>
}

export async function getTechnicians(signal?: AbortSignal): Promise<TechnicianOption[]> {
  const response = await authFetch('/api/maintenance-tickets/technicians', { signal })
  if (!response.ok) {
    throw await responseError(response, 'load technician accounts')
  }
  return response.json() as Promise<TechnicianOption[]>
}

export async function assignMaintenanceTicket(
  ticketId: number,
  technicianId: number,
): Promise<MaintenanceTicket> {
  const response = await authFetch(`/api/maintenance-tickets/${ticketId}/assignee`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ technicianId }),
  })
  if (!response.ok) {
    throw await responseError(response, 'assign maintenance ticket')
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function getAssignedMaintenanceTickets(signal?: AbortSignal): Promise<TechnicianTicket[]> {
  const response = await authFetch('/api/maintenance-tickets/assigned', { signal })
  if (!response.ok) {
    throw await responseError(response, 'load your maintenance tickets')
  }
  return response.json() as Promise<TechnicianTicket[]>
}

export async function startMaintenanceTicket(ticketId: number): Promise<MaintenanceTicket> {
  const response = await authFetch(`/api/maintenance-tickets/${ticketId}/start`, { method: 'PATCH' })
  if (!response.ok) {
    throw await responseError(response, 'start maintenance ticket')
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function closeMaintenanceTicket(ticketId: number, note: string): Promise<MaintenanceTicket> {
  const response = await authFetch(`/api/maintenance-tickets/${ticketId}/close`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ note }),
  })
  if (!response.ok) {
    throw await responseError(response, 'close maintenance ticket')
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function confirmDamage(ticketId: number, fee: number): Promise<MaintenanceTicket> {
  const response = await authFetch(`/api/maintenance-tickets/${ticketId}/damage/confirm`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ fee }),
  })
  if (!response.ok) {
    throw await responseError(response, 'confirm the damage')
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function rejectDamage(ticketId: number): Promise<MaintenanceTicket> {
  const response = await authFetch(`/api/maintenance-tickets/${ticketId}/damage/reject`, { method: 'POST' })
  if (!response.ok) {
    throw await responseError(response, 'reject the damage')
  }
  return response.json() as Promise<MaintenanceTicket>
}
