import { requestJson } from './http'

export type KpiPeriod = 'today' | '7d' | '30d'

export type DailyTripCount = {
  date: string
  count: number
}

export type HubTripCount = {
  hubId: number
  hubName: string
  count: number
}

export type FleetUsageKpi = {
  inUseCount: number
  activeFleetCount: number
  usageShare: number
}

export type PenaltyType = 'OVERTIME' | 'NO_HUB' | 'DAMAGE' | 'SPEEDING'

export type PenaltyKpi = {
  type: PenaltyType
  count: number
  totalAmount: number
}

export type SlaKpi = {
  onTimeCount: number
  closedCount: number
  complianceRate: number | null
}

export type BusinessKpisResponse = {
  period: 'TODAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS'
  totalTrips: number
  tripsPerDay: DailyTripCount[]
  tripsPerHub: HubTripCount[]
  fleetUsage: FleetUsageKpi
  penalties: PenaltyKpi[]
  sla: SlaKpi
}

const PERIOD_VALUES: BusinessKpisResponse['period'][] = ['TODAY', 'LAST_7_DAYS', 'LAST_30_DAYS']
const PENALTY_TYPES: PenaltyType[] = ['OVERTIME', 'NO_HUB', 'DAMAGE', 'SPEEDING']

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isDailyTripCount(value: unknown): value is DailyTripCount {
  return isRecord(value)
    && typeof value.date === 'string'
    && isFiniteNumber(value.count) && value.count >= 0
}

function isHubTripCount(value: unknown): value is HubTripCount {
  return isRecord(value)
    && isFiniteNumber(value.hubId)
    && typeof value.hubName === 'string'
    && isFiniteNumber(value.count) && value.count >= 0
}

function isFleetUsageKpi(value: unknown): value is FleetUsageKpi {
  return isRecord(value)
    && isFiniteNumber(value.inUseCount) && value.inUseCount >= 0
    && isFiniteNumber(value.activeFleetCount) && value.activeFleetCount >= 0
    && isFiniteNumber(value.usageShare) && value.usageShare >= 0
}

function isPenaltyKpi(value: unknown): value is PenaltyKpi {
  return isRecord(value)
    && PENALTY_TYPES.some((type) => type === value.type)
    && isFiniteNumber(value.count) && value.count >= 0
    && isFiniteNumber(value.totalAmount) && value.totalAmount >= 0
}

function isSlaKpi(value: unknown): value is SlaKpi {
  return isRecord(value)
    && isFiniteNumber(value.onTimeCount) && value.onTimeCount >= 0
    && isFiniteNumber(value.closedCount) && value.closedCount >= 0
    && (value.complianceRate === null || (isFiniteNumber(value.complianceRate) && value.complianceRate >= 0))
}

function isBusinessKpisResponse(value: unknown): value is BusinessKpisResponse {
  return isRecord(value)
    && PERIOD_VALUES.some((period) => period === value.period)
    && isFiniteNumber(value.totalTrips) && value.totalTrips >= 0
    && Array.isArray(value.tripsPerDay) && value.tripsPerDay.every(isDailyTripCount)
    && Array.isArray(value.tripsPerHub) && value.tripsPerHub.every(isHubTripCount)
    && isFleetUsageKpi(value.fleetUsage)
    && Array.isArray(value.penalties) && value.penalties.every(isPenaltyKpi)
    && isSlaKpi(value.sla)
}

export async function getBusinessKpis(
  period: KpiPeriod,
  signal?: AbortSignal,
): Promise<BusinessKpisResponse> {
  return requestJson<BusinessKpisResponse>(
    `/api/kpis?period=${encodeURIComponent(period)}`,
    isBusinessKpisResponse,
    { signal },
  )
}