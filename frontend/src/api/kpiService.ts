import { authFetch } from './http'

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

export type PenaltyType = 'OVERTIME' | 'NO_HUB' | 'DAMAGE'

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

export async function getBusinessKpis(
  period: KpiPeriod,
  signal?: AbortSignal,
): Promise<BusinessKpisResponse> {
  const response = await authFetch(`/api/kpis?period=${encodeURIComponent(period)}`, { signal })
  if (!response.ok) {
    throw new Error(`Failed to load business KPIs (HTTP ${response.status})`)
  }
  return response.json() as Promise<BusinessKpisResponse>
}