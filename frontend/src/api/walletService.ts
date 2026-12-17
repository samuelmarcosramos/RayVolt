import { requestJson } from './http'

export type RiderCategory = 'WORKER' | 'SECURITY_GUARD' | 'CONTRACTOR' | 'VISITOR'

export type WalletSummary = {
  category: RiderCategory
  hasCard: boolean
  cardToken: string | null
  cardLast4: string | null
  availableBalance: number
  pendingCharge: number
}

const CATEGORIES: RiderCategory[] = ['WORKER', 'SECURITY_GUARD', 'CONTRACTOR', 'VISITOR']

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isWalletSummary(value: unknown): value is WalletSummary {
  return isRecord(value)
    && CATEGORIES.some((category) => category === value.category)
    && typeof value.hasCard === 'boolean'
    && (value.cardToken === null || typeof value.cardToken === 'string')
    && (value.cardLast4 === null || typeof value.cardLast4 === 'string')
    && isFiniteNumber(value.availableBalance) && value.availableBalance >= 0
    && isFiniteNumber(value.pendingCharge) && value.pendingCharge >= 0
}

export function getWallet(signal?: AbortSignal): Promise<WalletSummary> {
  return requestJson<WalletSummary>('/api/wallet', isWalletSummary, { signal })
}

export function linkCompanyCard(cardNumber: string, expiry: string, cvc: string): Promise<WalletSummary> {
  return requestJson<WalletSummary>('/api/wallet/card', isWalletSummary, {
    method: 'POST',
    body: { cardNumber, expiry, cvc },
  })
}

export function topUpWallet(amount: number): Promise<WalletSummary> {
  return requestJson<WalletSummary>('/api/wallet/top-up', isWalletSummary, {
    method: 'POST',
    body: { amount },
  })
}
