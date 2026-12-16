import { requestJson } from './http'

export type Booking = { scooterId: number; riderId: number; expiresAt: string }
export type DepositSettlement = { heldAmount: number; capturedAmount: number; releasedAmount: number }
/** A speeding fee: the zone, the speed telemetry reported and the zone's limit at that time. */
export type SpeedingCharge = { zoneName: string; speedKmh: number; limitKmh: number; amount: number; recordedAt: string }
export type Trip = {
  id: number; scooterId: number; riderId: number; startedAt: string; endedAt: string | null;
  unlockConfirmed: boolean; cancelledAt: string | null; kmRidden: number | null;
  overtimeMinutes: number; overtimeCharge: number | null; noHubCharge: number | null;
  totalCharge: number; depositSettlement: DepositSettlement | null; speedingCharges: SpeedingCharge[];
}
export type RideTerms = {
  depositRequired: boolean; depositAmount: number; maxMinutes: number; graceMinutes: number;
  overtimeRate: number; noHubFee: number; minimumBattery: number; allowedTypes: string[];
}
function record(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}
function isBooking(value: unknown): value is Booking {
  return record(value) && typeof value.scooterId === 'number' && typeof value.riderId === 'number'
    && typeof value.expiresAt === 'string' && Number.isFinite(Date.parse(value.expiresAt))
}
function isSettlement(value: unknown): value is DepositSettlement | null {
  return value === null || record(value) && ['heldAmount', 'capturedAmount', 'releasedAmount']
    .every(key => typeof value[key] === 'number' && Number.isFinite(value[key]) && (value[key] as number) >= 0)
}
function isSpeedingCharge(value: unknown): value is SpeedingCharge {
  return record(value) && typeof value.zoneName === 'string' && typeof value.recordedAt === 'string'
    && ['speedKmh', 'limitKmh', 'amount'].every(key => typeof value[key] === 'number' && Number.isFinite(value[key]))
}
function isTrip(value: unknown): value is Trip {
  return record(value) && typeof value.id === 'number' && typeof value.scooterId === 'number'
    && Number.isInteger(value.overtimeMinutes) && (value.overtimeMinutes as number) >= 0
    && typeof value.riderId === 'number' && typeof value.startedAt === 'string'
    && Number.isFinite(Date.parse(value.startedAt)) && typeof value.unlockConfirmed === 'boolean'
    && typeof value.totalCharge === 'number' && isSettlement(value.depositSettlement)
    && Array.isArray(value.speedingCharges) && value.speedingCharges.every(isSpeedingCharge)
    && (value.endedAt === null || typeof value.endedAt === 'string' && Number.isFinite(Date.parse(value.endedAt))
      && typeof value.kmRidden === 'number' && typeof value.overtimeCharge === 'number' && typeof value.noHubCharge === 'number')
}
function isTerms(value: unknown): value is RideTerms {
  return record(value) && typeof value.depositRequired === 'boolean'
    && ['depositAmount', 'maxMinutes', 'graceMinutes', 'overtimeRate', 'noHubFee', 'minimumBattery']
      .every(key => typeof value[key] === 'number' && Number.isFinite(value[key]) && (value[key] as number) >= 0)
    && Number.isInteger(value.minimumBattery) && (value.minimumBattery as number) <= 100
    && Array.isArray(value.allowedTypes) && value.allowedTypes.every(type => typeof type === 'string')
}
export const getCurrentBooking = (signal: AbortSignal) => requestJson('/api/bookings/current',
  (v): v is Booking | null => v === null || isBooking(v), { signal })
export const getCurrentTrip = (signal: AbortSignal) => requestJson('/api/trips/current',
  (v): v is Trip | null => v === null || isTrip(v), { signal })
export const getRideTerms = (signal: AbortSignal) => requestJson('/api/trips/terms', isTerms, { signal })
export const bookScooter = (scooterId: number) => requestJson('/api/bookings', isBooking,
  { method: 'POST', body: { scooterId } })
export const cancelBooking = (scooterId: number) => requestJson(`/api/bookings/${scooterId}`,
  (v): v is null => v === null, { method: 'DELETE' })
export const startTrip = (scooterId: number) => requestJson('/api/trips', isTrip,
  { method: 'POST', body: { scooterId } })
export const DAMAGE_DESCRIPTION_MAX = 500
export const endTrip = (tripId: number, damageDescription?: string) => requestJson(`/api/trips/${tripId}/end`, isTrip,
  damageDescription === undefined ? { method: 'POST' }
    : { method: 'POST', body: { reportDamage: true, damageDescription } })
export const getTrip = (tripId: number) => requestJson(`/api/trips/${tripId}`, isTrip)

export type TripHistory = { trips: Trip[]; hasNext: boolean }
export const getTripHistory = (page: number, signal: AbortSignal) => requestJson(
  `/api/trips?page=${page}`, (v): v is TripHistory => record(v) && Array.isArray(v.trips)
    && v.trips.every(isTrip) && typeof v.hasNext === 'boolean', { signal })
