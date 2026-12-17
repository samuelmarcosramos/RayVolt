import { requestJson } from './http'

export type MonthlyBilling = { month: string; kmRidden: number; amountOwed: number }
function isReport(value: unknown): value is MonthlyBilling[] {
  return Array.isArray(value) && value.length === 12 && value.every(row =>
    typeof row === 'object' && row !== null && typeof row.month === 'string' && /^\d{4}-\d{2}$/.test(row.month)
    && typeof row.kmRidden === 'number' && Number.isFinite(row.kmRidden) && row.kmRidden >= 0
    && typeof row.amountOwed === 'number' && Number.isFinite(row.amountOwed) && row.amountOwed >= 0)
}
export const getMonthlyBilling = (signal?: AbortSignal) => requestJson('/api/billing/monthly', isReport, { signal })


export type BillingBreakdown = { key: string; label: string; kmRidden: number; amountOwed: number }
export type ClientBilling = MonthlyBilling & { byHub: BillingBreakdown[]; byRole: BillingBreakdown[]; byScooterType: BillingBreakdown[] }
function isBreakdown(value: unknown): value is BillingBreakdown[] {
  return Array.isArray(value) && value.every(row => typeof row === 'object' && row !== null
    && typeof row.key === 'string' && typeof row.label === 'string'
    && typeof row.kmRidden === 'number' && Number.isFinite(row.kmRidden) && row.kmRidden >= 0
    && typeof row.amountOwed === 'number' && Number.isFinite(row.amountOwed) && row.amountOwed >= 0)
}
function isClientBilling(value: unknown): value is ClientBilling {
  if (typeof value !== 'object' || value === null) return false
  const v = value as ClientBilling
  return typeof v.month === 'string' && /^[0-9]{4}-(0[1-9]|1[0-2])$/.test(v.month)
    && Number.isFinite(v.kmRidden) && v.kmRidden >= 0 && Number.isFinite(v.amountOwed) && v.amountOwed >= 0
    && isBreakdown(v.byHub) && isBreakdown(v.byRole) && isBreakdown(v.byScooterType)
}
export const getClientBilling = (month?: string, signal?: AbortSignal) => requestJson(
  `/api/billing${month ? `?month=${encodeURIComponent(month)}` : ''}`, isClientBilling, { signal })
