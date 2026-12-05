import { authFetch } from './http'

export type MaintenanceTicketType = 'REPAIR' | 'BATTERY_SWAP'
export type MaintenanceTicketPriority = 'HIGH' | 'MEDIUM' | 'LOW'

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
}

export type TechnicianOption = {
  id: number
  displayName: string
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
  const response = await fetch('/api/maintenance-tickets/open', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load open maintenance tickets (HTTP ${response.status})`)
  }
  return response.json() as Promise<MaintenanceTicket[]>
}

export async function getTechnicians(signal?: AbortSignal): Promise<TechnicianOption[]> {
  const response = await fetch('/api/maintenance-tickets/technicians', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load technician accounts (HTTP ${response.status})`)
  }
  return response.json() as Promise<TechnicianOption[]>
}

export async function assignMaintenanceTicket(
  ticketId: number,
  technicianId: number,
): Promise<MaintenanceTicket> {
  const response = await fetch(`/api/maintenance-tickets/${ticketId}/assignee`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ technicianId }),
  })
  if (!response.ok) {
    throw await responseError(response, 'assign maintenance ticket')
  }
  return response.json() as Promise<MaintenanceTicket>
}
