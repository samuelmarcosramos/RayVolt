import { authFetch } from './http'

export type Hub = {
  id: number
  name: string
}

export async function getHubs(signal?: AbortSignal): Promise<Hub[]> {
  const response = await authFetch('/api/hubs', { signal })
  if (!response.ok) {
    throw new Error(`Failed to load the hubs (HTTP ${response.status})`)
  }
  return response.json() as Promise<Hub[]>
}
