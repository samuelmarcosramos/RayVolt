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
  faultRelated: boolean
  closeNote: string | null
  closedAt: string | null
  closedLate: boolean
}

export type TechnicianOption = {
  id: number
  displayName: string
}

export type TechnicianTicket = MaintenanceTicket & {
  scooterType: string
  hubName: string
}

export async function createMaintenanceTicket(
  request: CreateMaintenanceTicketRequest,
): Promise<MaintenanceTicket> {
  const response = await fetch('/api/maintenance-tickets', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(request),
  })
  if (!response.ok) {
    const body = await response.json()
    throw new Error(body.detail || `Failed to create maintenance ticket (HTTP ${response.status})`)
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
    throw new Error(`Failed to assign maintenance ticket (HTTP ${response.status})`)
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function getAssignedMaintenanceTickets(signal?: AbortSignal): Promise<TechnicianTicket[]> {
  const response = await fetch('/api/maintenance-tickets/assigned', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load your maintenance tickets (HTTP ${response.status})`)
  }
  return response.json() as Promise<TechnicianTicket[]>
}

export async function startMaintenanceTicket(ticketId: number): Promise<MaintenanceTicket> {
  const response = await fetch(`/api/maintenance-tickets/${ticketId}/start`, { method: 'PATCH' })
  if (!response.ok) {
    throw new Error(`Failed to start maintenance ticket (HTTP ${response.status})`)
  }
  return response.json() as Promise<MaintenanceTicket>
}

export async function closeMaintenanceTicket(ticketId: number, note: string): Promise<MaintenanceTicket> {
  const response = await fetch(`/api/maintenance-tickets/${ticketId}/close`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ note }),
  })
  if (!response.ok) {
    throw new Error(`Failed to close maintenance ticket (HTTP ${response.status})`)
  }
  return response.json() as Promise<MaintenanceTicket>
}
