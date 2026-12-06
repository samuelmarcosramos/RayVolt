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
    const body = await response.json()
    throw new Error(body.detail || `Failed to create maintenance ticket (HTTP ${response.status})`)
  }
  return response.json() as Promise<MaintenanceTicket>
}
