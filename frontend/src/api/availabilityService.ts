import { requestJson } from './http'

export type AvailableScooter = {
  id: number
  type: string
  hubId: number
  status: string
  batteryPercent: number | null
}

function isScooter(value: unknown): value is AvailableScooter {
  return typeof value === 'object' && value !== null &&
    'id' in value && typeof value.id === 'number' &&
    'type' in value && typeof value.type === 'string' &&
    'hubId' in value && typeof value.hubId === 'number' &&
    'status' in value && typeof value.status === 'string' &&
    'batteryPercent' in value &&
    (typeof value.batteryPercent === 'number' || value.batteryPercent === null)
}

export function getAvailableScooters(
  signal: AbortSignal,
  filters: { hubId?: number; type?: string } = {},
): Promise<AvailableScooter[]> {
  const parameters = new URLSearchParams()
  if (filters.hubId !== undefined) parameters.set('hubId', String(filters.hubId))
  if (filters.type) parameters.set('type', filters.type)
  const query = parameters.toString()
  return requestJson(`/api/scooters/available${query ? `?${query}` : ''}`, (value): value is AvailableScooter[] =>
    Array.isArray(value) && value.every(isScooter), { signal })
}
