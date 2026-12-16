export const revenueMonth = (month: string) => new Intl.DateTimeFormat('en-GB', {
  month: 'long', year: 'numeric', timeZone: 'UTC',
}).format(new Date(`${month}-01T00:00:00Z`))
export const revenueKm = (km: number) => new Intl.NumberFormat('en-GB', { maximumFractionDigits: 6 }).format(km)
export const revenueEur = (amount: number) => `${amount.toFixed(2)} EUR`
