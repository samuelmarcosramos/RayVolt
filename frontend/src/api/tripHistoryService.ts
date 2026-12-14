import { requestJson } from './http'

export type TripChargeReason = 'overtime' | 'no hub' | 'damage' | 'speeding'
export type TripDamageStatus = 'NONE' | 'PENDING' | 'CONFIRMED' | 'REJECTED'
export type TripCharge = { reason: TripChargeReason; amount: number; detail: string | null }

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
  damageStatus: TripDamageStatus
  charges: TripCharge[]
}

export type TripHistoryPage = { trips: TripHistoryItem[]; hasNext: boolean }

const chargeReasons: TripChargeReason[] = ['overtime', 'no hub', 'damage', 'speeding']
const damageStatuses: TripDamageStatus[] = ['NONE', 'PENDING', 'CONFIRMED', 'REJECTED']

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isTripCharge(value: unknown): value is TripCharge {
  if (!isRecord(value)) return false
  return chargeReasons.some(reason => reason === value.reason)
    && isFiniteNumber(value.amount) && value.amount > 0
    && (value.detail === null || typeof value.detail === 'string')
}

function isTripHistoryItem(value: unknown): value is TripHistoryItem {
  if (!isRecord(value)) return false
  return isFiniteNumber(value.id) && isFiniteNumber(value.scooterId)
    && typeof value.startedAt === 'string' && Number.isFinite(Date.parse(value.startedAt))
    && typeof value.endedAt === 'string' && Number.isFinite(Date.parse(value.endedAt))
    && isFiniteNumber(value.startHubId) && typeof value.startHubName === 'string'
    && (value.endHubId === null || isFiniteNumber(value.endHubId)) && typeof value.endHubName === 'string'
    && Number.isInteger(value.durationMinutes) && isFiniteNumber(value.kmRidden) && value.kmRidden >= 0
    && isFiniteNumber(value.totalCharged) && value.totalCharged >= 0
    && damageStatuses.some(status => status === value.damageStatus)
    && Array.isArray(value.charges) && value.charges.every(isTripCharge)
}

function isTripHistoryPage(value: unknown): value is TripHistoryPage {
  return isRecord(value) && Array.isArray(value.trips) && value.trips.every(isTripHistoryItem)
    && typeof value.hasNext === 'boolean'
}

export function fetchMyTrips(page: number, signal?: AbortSignal): Promise<TripHistoryPage> {
  return requestJson<TripHistoryPage>(`/api/trips?page=${page}`, isTripHistoryPage, { signal })
}