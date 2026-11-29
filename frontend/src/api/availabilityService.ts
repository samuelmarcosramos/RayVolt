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
  hubId: string,
  type: string,
  signal: AbortSignal,
): Promise<AvailableScooter[]> {
  const parameters = new URLSearchParams({ hubId })
  if (type) parameters.set('type', type)
  return requestJson(`/api/scooters/available?${parameters.toString()}`, (value): value is AvailableScooter[] =>
    Array.isArray(value) && value.every(isScooter), { signal })
}
