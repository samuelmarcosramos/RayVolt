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

async function getJson<T>(
  url: string,
  signal: AbortSignal,
  isExpectedData: (value: unknown) => value is T,
): Promise<T> {
  const response = await fetch(url, { signal })
  if (!response.ok) {
    throw new Error(`The service responded with HTTP ${response.status}.`)
  }
  const body: unknown = await response.json()
  if (!isExpectedData(body)) {
    throw new Error('The service returned an unexpected response.')
  }
  return body
}

export function getAvailableScooters(
  signal: AbortSignal,
  filters: { hubId?: number; type?: string } = {},
): Promise<AvailableScooter[]> {
  const parameters = new URLSearchParams()
  if (filters.hubId !== undefined) parameters.set('hubId', String(filters.hubId))
  if (filters.type) parameters.set('type', filters.type)
  const query = parameters.toString()
  return getJson(`/api/scooters/available${query ? `?${query}` : ''}`, signal, (value): value is AvailableScooter[] =>
    Array.isArray(value) && value.every(isScooter))
}
