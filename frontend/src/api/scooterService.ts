import type { ScooterLive } from '../utils/fleet'
import { authFetch, currentToken } from './http'

export async function getScooterStates(signal?: AbortSignal): Promise<ScooterLive[]> {
  const response = await authFetch('/api/scooters/state', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load the fleet (HTTP ${response.status})`)
  }
  return response.json() as Promise<ScooterLive[]>
}

type StreamHandlers = {
  onUpdate: (scooter: ScooterLive) => void
  onOpen: () => void
  onError: () => void
}

export function subscribeToScooters({ onUpdate, onOpen, onError }: StreamHandlers): () => void {
  // EventSource cannot send headers, so the stream takes the token as a query parameter.
  const token = encodeURIComponent(currentToken() ?? '')
  const source = new EventSource(`/api/scooters/stream?access_token=${token}`)
  source.onopen = onOpen
  source.onerror = onError
  source.onmessage = (event: MessageEvent<string>) => onUpdate(JSON.parse(event.data) as ScooterLive)
  return () => source.close()
}

export type ScooterRecord = {
  id: number
  type: string
  hubId: number
  status: ScooterLive['status']
}

export type ScooterChange = {
  id: number
  fromStatus: ScooterLive['status'] | null
  toStatus: ScooterLive['status']
  changedAt: string
  cause: 'USER' | 'OPERATOR' | 'TICKET' | 'TELEMETRY' | 'SYSTEM'
}

async function managementRequest(path: string, method: string, body?: unknown, signal?: AbortSignal): Promise<Response> {
  const response = await authFetch(`/api/scooters${path}`, {
    method, signal,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    const problem: unknown = await response.json().catch(() => null)
    const detail = problem && typeof problem === 'object' && 'detail' in problem ? problem.detail : null
    throw new Error(typeof detail === 'string' ? detail : `Could not update the scooter (HTTP ${response.status}).`)
  }
  return response
}

export async function saveScooter(id: number | null, type: string, hubId: number): Promise<ScooterRecord> {
  return (await managementRequest(id === null ? '' : `/${id}`, id === null ? 'POST' : 'PUT', { type, hubId })).json()
}

export async function retireScooter(id: number): Promise<void> {
  await managementRequest(`/${id}`, 'DELETE')
}

export async function changeScooterStatus(id: number, status: 'MAINTENANCE' | 'AVAILABLE'): Promise<ScooterRecord> {
  return (await managementRequest(`/${id}/state`, 'PATCH', { status })).json()
}

export async function getScooterHistory(id: number, signal?: AbortSignal): Promise<ScooterChange[]> {
  return (await managementRequest(`/${id}/state-history`, 'GET', undefined, signal)).json()
}
