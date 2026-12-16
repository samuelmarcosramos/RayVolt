import { requestJson } from './http'

export type MonthlyBilling = { month: string; kmRidden: number; amountOwed: number }
function isReport(value: unknown): value is MonthlyBilling[] {
  return Array.isArray(value) && value.length === 12 && value.every(row =>
    typeof row === 'object' && row !== null && typeof row.month === 'string' && /^\d{4}-\d{2}$/.test(row.month)
    && typeof row.kmRidden === 'number' && Number.isFinite(row.kmRidden) && row.kmRidden >= 0
    && typeof row.amountOwed === 'number' && Number.isFinite(row.amountOwed) && row.amountOwed >= 0)
}
export const getMonthlyBilling = (signal?: AbortSignal) => requestJson('/api/billing/monthly', isReport, { signal })
