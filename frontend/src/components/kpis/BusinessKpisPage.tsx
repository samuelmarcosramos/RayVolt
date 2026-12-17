import { useEffect, useState } from 'react'
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import {
  getBusinessKpis,
  type BusinessKpisResponse,
  type KpiPeriod,
  type PenaltyType,
} from '../../api/kpiService'
import './BusinessKpisPage.css'

const PERIOD_OPTIONS: { value: KpiPeriod; label: string }[] = [
  { value: 'today', label: 'Today' },
  { value: '7d', label: 'Last 7 days' },
  { value: '30d', label: 'Last 30 days' },
]

const PENALTY_LABELS: Record<PenaltyType, string> = {
  OVERTIME: 'Overtime',
  NO_HUB: 'Outside hub',
  DAMAGE: 'Damage',
  SPEEDING: 'Speeding',
}

const currency = new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' })

function formatPercent(ratio: number): string {
  return `${Math.round(ratio * 100)}%`
}

function formatDay(isoDate: string): string {
  const [, month, day] = isoDate.split('-')
  return `${day}/${month}`
}

export default function BusinessKpisPage() {
  const [period, setPeriod] = useState<KpiPeriod>('7d')
  const [data, setData] = useState<BusinessKpisResponse | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    getBusinessKpis(period, controller.signal)
      .then((response) => {
        if (!controller.signal.aborted) {
          setData(response)
          setError(false)
        }
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setError(true)
        }
      })
    return () => controller.abort()
  }, [period])

  function selectPeriod(next: KpiPeriod) {
    if (next === period) return
    setData(null)
    setError(false)
    setPeriod(next)
  }

  return (
    <section className="kpis-page" aria-labelledby="kpis-title">
      <header className="kpis-header">
        <div>
          <p className="eyebrow">Client backoffice</p>
          <h1 id="kpis-title">Business KPIs</h1>
          <p className="kpis-intro">
            Track ride volume, fleet utilization, penalty charges, and maintenance SLA performance.
          </p>
        </div>

        <div className="kpis-periods" role="group" aria-label="KPI period">
          {PERIOD_OPTIONS.map((option) => (
            <button
              key={option.value}
              type="button"
              className="kpis-period-btn"
              aria-pressed={period === option.value}
              onClick={() => selectPeriod(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>
      </header>

      {error && (
        <p className="error-message" role="alert">
          Business KPIs could not be loaded right now. Try again later.
        </p>
      )}

      {!error && !data && <p className="empty">Loading business KPIs…</p>}

      {!error && data && (
        <>
          <div className="kpis-summary-grid">
            <article className="kpi-card" aria-label="Completed trips">
              <span className="kpi-card-label">Completed trips</span>
              <strong className="kpi-card-value">{data.totalTrips}</strong>
              <span className="kpi-card-detail">In selected period</span>
            </article>

            <article className="kpi-card" aria-label="Fleet usage">
              <span className="kpi-card-label">Fleet usage</span>
              <strong className="kpi-card-value">{formatPercent(data.fleetUsage.usageShare)}</strong>
              <span className="kpi-card-detail">
                {data.fleetUsage.inUseCount} of {data.fleetUsage.activeFleetCount} active scooters in use
              </span>
            </article>

            <article className="kpi-card" aria-label="Maintenance SLA">
              <span className="kpi-card-label">Maintenance SLA</span>
              <strong className="kpi-card-value">
                {data.sla.complianceRate === null ? '—' : formatPercent(data.sla.complianceRate)}
              </strong>
              <span className="kpi-card-detail">
                {data.sla.closedCount === 0
                  ? 'No closed tickets in period'
                  : `${data.sla.onTimeCount} of ${data.sla.closedCount} closed before deadline`}
              </span>
            </article>
          </div>

          <div className="kpis-panels-grid">
            <article className="kpi-panel">
              <h2>Trips per day</h2>
              <div className="kpis-chart" role="group" aria-label="Trips per day chart">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={data.tripsPerDay} margin={{ top: 12, right: 16, bottom: 4, left: 0 }}>
                    <CartesianGrid vertical={false} stroke="var(--border)" />
                    <XAxis
                      dataKey="date"
                      tickFormatter={formatDay}
                      tick={{ fill: 'var(--text-muted)', fontSize: 12 }}
                      tickLine={false}
                      axisLine={false}
                    />
                    <YAxis
                      allowDecimals={false}
                      tick={{ fill: 'var(--text-muted)', fontSize: 12 }}
                      tickLine={false}
                      axisLine={false}
                      width={36}
                    />
                    <Tooltip
                      isAnimationActive={false}
                      cursor={{ fill: 'var(--border)', opacity: 0.35 }}
                      formatter={(value) => [`${value ?? 0} trips`, 'Trips']}
                      labelFormatter={(label) => `Date: ${label}`}
                    />
                    <Bar dataKey="count" fill="var(--primary)" radius={[6, 6, 0, 0]} isAnimationActive={false} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </article>

            <article className="kpi-panel">
              <h2>Trips per hub</h2>
              {data.tripsPerHub.length === 0 ? (
                <p className="kpis-empty-note">No hubs configured.</p>
              ) : (
                <table className="kpis-table" aria-label="Trips per hub">
                  <thead>
                    <tr>
                      <th>Hub</th>
                      <th className="num">Trips</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.tripsPerHub.map((hub) => (
                      <tr key={hub.hubId}>
                        <td>{hub.hubName}</td>
                        <td className="num">{hub.count}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </article>
          </div>

          <article className="kpi-panel">
            <h2>Penalties by type</h2>
            <table className="kpis-table" aria-label="Penalties by type">
              <thead>
                <tr>
                  <th>Penalty type</th>
                  <th className="num">Count</th>
                  <th className="num">Total amount</th>
                </tr>
              </thead>
              <tbody>
                {data.penalties.map((penalty) => (
                  <tr key={penalty.type}>
                    <td>{PENALTY_LABELS[penalty.type]}</td>
                    <td className="num">{penalty.count}</td>
                    <td className="num">{currency.format(penalty.totalAmount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </article>
        </>
      )}
    </section>
  )
}