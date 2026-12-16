import { requestJson } from './http'

export type ClientPrice = { pricePerKm: number; changedAt: string }
function isPrice(value: unknown): value is ClientPrice {
  return typeof value === 'object' && value !== null && 'pricePerKm' in value
    && typeof value.pricePerKm === 'number' && Number.isFinite(value.pricePerKm) && value.pricePerKm > 0
    && 'changedAt' in value && typeof value.changedAt === 'string'
}
export const getClientPrice = (signal?: AbortSignal) => requestJson('/api/pricing', isPrice, { signal })
export const saveClientPrice = (pricePerKm: number) => requestJson('/api/pricing', isPrice,
  { method: 'PUT', body: { pricePerKm } })
