import { ApiError, requestJson } from './http'
import type { RiderCategory } from './userService'

export type RuleValues = {
  minimumBattery: number
  graceMinutes: number
  overtimeRate: number
  noHubFee: number
  damageFee: number
  speedingFee: number
  depositAmount: number
}
export type TripRules = { id: number; values: RuleValues; changedBy: string; changedByName: string; changedAt: string }

function isRules(value: unknown): value is TripRules {
  if (typeof value !== 'object' || value === null) return false
  const rule = value as Partial<TripRules>
  const fields: (keyof RuleValues)[] = ['minimumBattery', 'graceMinutes', 'overtimeRate', 'noHubFee', 'damageFee', 'speedingFee', 'depositAmount']
  return typeof rule.id === 'number' && typeof rule.changedBy === 'string' && typeof rule.changedByName === 'string' && typeof rule.changedAt === 'string'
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

export type CategoryRules = {
  category: RiderCategory; maxMinutes: number; allowedFrom: string; allowedUntil: string; timeZone: string
  allowedTypes: string[]
}

/** Rider roles as the Rules page names them. */
export const ROLE_NAMES: Record<RiderCategory, string> = {
  WORKER: 'Worker',
  SECURITY_GUARD: 'Security guard',
  CONTRACTOR: 'Contractor',
  VISITOR: 'Visitor',
}

function isCategoryRules(value: unknown): value is CategoryRules {
  if (typeof value !== 'object' || value === null) return false
  const rules = value as Partial<CategoryRules>
  return typeof rules.category === 'string' && rules.category in ROLE_NAMES
    && typeof rules.maxMinutes === 'number' && Number.isInteger(rules.maxMinutes)
    && typeof rules.allowedFrom === 'string' && typeof rules.allowedUntil === 'string'
    && typeof rules.timeZone === 'string'
    && Array.isArray(rules.allowedTypes) && rules.allowedTypes.every(type => typeof type === 'string')
}

function isCategoryRulesList(value: unknown): value is CategoryRules[] {
  return Array.isArray(value) && value.every(isCategoryRules)
}

export function listCategoryRules(signal?: AbortSignal): Promise<CategoryRules[]> {
  return requestJson('/api/rules/categories', isCategoryRulesList, { signal })
}

export function saveMaxMinutes(category: RiderCategory, maxMinutes: number): Promise<CategoryRules> {
  return requestJson(`/api/rules/categories/${category}/max-minutes`, isCategoryRules,
    { method: 'PUT', body: { maxMinutes } })
}

/** allowedFrom and allowedUntil are times of day (HH:mm); the same time means all day. */
export function saveHours(category: RiderCategory, allowedFrom: string, allowedUntil: string): Promise<CategoryRules> {
  return requestJson(`/api/rules/categories/${category}/hours`, isCategoryRules,
    { method: 'PUT', body: { allowedFrom, allowedUntil } })
}

/** types are lower case (standard, cargo, patrol), at least one. */
export function saveTypes(category: RiderCategory, types: string[]): Promise<CategoryRules> {
  return requestJson(`/api/rules/categories/${category}/types`, isCategoryRules,
    { method: 'PUT', body: { types } })
}
