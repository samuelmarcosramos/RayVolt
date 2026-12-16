import { requestJson } from './http'

/** A fixed circular zone of the site with its speed limit in km/h (5 to 25). */
export type SpeedZone = {
  id: number; name: string; lat: number; lon: number; radiusMeters: number; speedLimitKmh: number
}

export const MIN_SPEED_LIMIT = 5
export const MAX_SPEED_LIMIT = 25

function isZone(value: unknown): value is SpeedZone {
  if (typeof value !== 'object' || value === null) return false
  const zone = value as Partial<SpeedZone>
  return typeof zone.id === 'number' && typeof zone.name === 'string'
    && [zone.lat, zone.lon, zone.radiusMeters, zone.speedLimitKmh]
      .every(number => typeof number === 'number' && Number.isFinite(number))
}

export function listSpeedZones(signal?: AbortSignal): Promise<SpeedZone[]> {
  return requestJson('/api/rules/zones', (v): v is SpeedZone[] => Array.isArray(v) && v.every(isZone), { signal })
}

export function saveSpeedLimit(zoneId: number, speedLimitKmh: number): Promise<SpeedZone> {
  return requestJson(`/api/rules/zones/${zoneId}/speed-limit`, isZone,
    { method: 'PUT', body: { speedLimitKmh } })
}
