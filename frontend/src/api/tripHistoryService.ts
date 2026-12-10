import { requestJson } from './http'

export type TripCharge = {
  reason: 'overtime' | 'no hub' | 'damage' | 'speeding' | string
  amount: number
  detail?: string | null
}

export type TripHistoryItem = {
  id: number
  scooterId: number
  startedAt: string
  endedAt: string
  startHubId: number
  startHubName: string
  endHubId: number | null
  endHubName: string
  durationMinutes: number
  kmRidden: number
  totalCharged: number
  charges: TripCharge[]
}

function isTripCharge(value: unknown): value is TripCharge {
  if (typeof value !== 'object' || value === null) return false
  const c = value as Record<string, unknown>
  return (
    typeof c.reason === 'string' &&
    typeof c.amount === 'number' &&
    (c.detail === undefined || c.detail === null || typeof c.detail === 'string')
  )
}

function isTripHistoryItem(value: unknown): value is TripHistoryItem {
  if (typeof value !== 'object' || value === null) return false
  const t = value as Record<string, unknown>
  return (
    typeof t.id === 'number' &&
    typeof t.scooterId === 'number' &&
    typeof t.startedAt === 'string' &&
    typeof t.endedAt === 'string' &&
    typeof t.startHubId === 'number' &&
    typeof t.startHubName === 'string' &&
    (t.endHubId === null || typeof t.endHubId === 'number') &&
    typeof t.endHubName === 'string' &&
    typeof t.durationMinutes === 'number' &&
    typeof t.kmRidden === 'number' &&
    typeof t.totalCharged === 'number' &&
    Array.isArray(t.charges) &&
    t.charges.every(isTripCharge)
  )
}

function isTripHistoryList(value: unknown): value is TripHistoryItem[] {
  return Array.isArray(value) && value.every(isTripHistoryItem)
}

export function fetchMyTrips(signal?: AbortSignal): Promise<TripHistoryItem[]> {
  return requestJson<TripHistoryItem[]>('/api/trips', isTripHistoryList, { signal })
}