import type { DamageStatus, MaintenanceTicketPriority, MaintenanceTicketType } from '../api/maintenanceTicketService'

export const TYPE_LABELS: Record<MaintenanceTicketType, string> = {
  REPAIR: 'Repair',
  BATTERY_SWAP: 'Battery swap',
}

export const PRIORITY_LABELS: Record<MaintenanceTicketPriority, string> = {
  HIGH: 'High',
  MEDIUM: 'Medium',
  LOW: 'Low',
}

export const STATUS_LABELS = {
  OPEN: 'To start',
  IN_PROGRESS: 'In progress',
  CLOSED: 'Closed',
} as const

export const DAMAGE_LABELS: Record<DamageStatus, string> = {
  PENDING: 'Reported by the rider, to check',
  CONFIRMED: 'Confirmed, rider charged',
  REJECTED: 'Not confirmed, no charge',
}

const deadlineFormat = new Intl.DateTimeFormat('en-GB', {
  weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit',
})

export function formatDeadline(iso: string): string {
  return deadlineFormat.format(new Date(iso))
}

function roundedMinutes(ms: number): number {
  return Math.round(Math.abs(ms) / 60000)
}

function span(ms: number): string {
  const minutes = roundedMinutes(ms)
  if (minutes < 60) return `${minutes} min`
  const hours = Math.floor(minutes / 60)
  if (hours < 48) return `${hours} h ${minutes % 60} min`
  return `${Math.floor(hours / 24)} days`
}

const AT_RISK_MS = 60 * 60000

export function isLate(iso: string, now: number): boolean {
  return Date.parse(iso) < now
}

export function isAtRisk(iso: string, now: number): boolean {
  const left = Date.parse(iso) - now
  return left >= 0 && left < AT_RISK_MS
}

export function dueText(iso: string, now: number): string {
  const left = Date.parse(iso) - now
  return left < 0 ? `Late by ${span(left)}` : `Due in ${span(left)}`
}
