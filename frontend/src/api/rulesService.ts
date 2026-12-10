import { ApiError, requestJson } from './http'

export type RuleValues = {
  minimumBattery: number
  graceMinutes: number
  overtimeRate: number
  noHubFee: number
  damageFee: number
  speedingFee: number
  depositAmount: number
}
export type TripRules = { id: number; values: RuleValues; changedBy: string; changedAt: string }

function isRules(value: unknown): value is TripRules {
  if (typeof value !== 'object' || value === null) return false
  const rule = value as Partial<TripRules>
  const fields: (keyof RuleValues)[] = ['minimumBattery', 'graceMinutes', 'overtimeRate', 'noHubFee', 'damageFee', 'speedingFee', 'depositAmount']
  return typeof rule.id === 'number' && typeof rule.changedBy === 'string' && typeof rule.changedAt === 'string'
    && typeof rule.values === 'object' && rule.values !== null
    && fields.every(key => typeof rule.values?.[key] === 'number' && Number.isFinite(rule.values[key]))
}

export function getRules(signal?: AbortSignal): Promise<TripRules> {
  return requestJson('/api/rules', isRules, { signal })
}
export async function saveRules(values: RuleValues): Promise<TripRules> {
  try {
    return await requestJson('/api/rules', isRules, { method: 'PUT', body: values })
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      throw new Error('Sign in as a client manager to change the rules.')
    }
    throw error
  }
}
