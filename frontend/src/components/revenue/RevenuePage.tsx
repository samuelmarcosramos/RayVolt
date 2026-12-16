import { useEffect, useState } from 'react'
import { getMonthlyBilling, type MonthlyBilling } from '../../api/billingService'
import { revenueMonth, revenueKm, revenueEur } from '../../utils/revenue'
import Card from '../reusable/Card'
import StatCard from '../reusable/StatCard'
import ActionButton from '../reusable/ActionButton'
import './RevenuePage.css'

export default function RevenuePage() {
  const [months, setMonths] = useState<MonthlyBilling[] | null>(null)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    getMonthlyBilling(controller.signal).then(result => { if (!controller.signal.aborted) setMonths(result) })
      .catch(() => { if (!controller.signal.aborted) setError('Could not load monthly revenue. Try again.') })
    return () => controller.abort()
  }, [attempt])

  const current = months?.[0]
  return <section className="revenue-page" aria-labelledby="revenue-title">
    <header className="page-header"><h1 id="revenue-title">Revenue</h1></header>
    <p>Kilometres ridden and the amount Valdren owes RayVolt over the last 12 months.</p>
    {!months && !error && <p role="status">Loading monthly revenue…</p>}
    {error && <div><p className="error-message" role="alert">{error}</p>
      <ActionButton onClick={() => { setError(''); setAttempt(value => value + 1) }}>Try again</ActionButton></div>}
    {months && current && <>
      <h2>This month · {revenueMonth(current.month)}</h2>
      <dl className="revenue-summary">
        <StatCard label="Kilometres ridden" value={`${revenueKm(current.kmRidden)} km`} />
        <StatCard label="Amount owed" value={revenueEur(current.amountOwed)} note="Month to date" />
      </dl>
      <Card><div className="revenue-table-scroll"><table>
        <caption>Monthly revenue</caption>
        <thead><tr><th scope="col">Month</th><th scope="col">Distance (km)</th><th scope="col">Amount owed (EUR)</th></tr></thead>
        <tbody>{months.map(month => <tr key={month.month}>
          <th scope="row">{revenueMonth(month.month)}</th><td>{revenueKm(month.kmRidden)}</td><td>{revenueEur(month.amountOwed)}</td>
        </tr>)}</tbody>
      </table></div></Card>
      <p>Only completed trips count, grouped by the month they finished in Europe/Lisbon. The current month is still in progress.</p>
      <p>Each trip uses its saved price per km, rounded to cents before summing. Rider penalties and deposits are excluded.</p>
    </>}
  </section>
}
