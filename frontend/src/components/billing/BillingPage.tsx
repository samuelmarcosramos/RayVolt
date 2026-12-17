import { useEffect, useState, type FormEvent } from 'react'
import { getClientBilling, type ClientBilling } from '../../api/billingService'
import { revenueMonth, revenueKm, revenueEur } from '../../utils/revenue'
import Card from '../reusable/Card'
import StatCard from '../reusable/StatCard'
import ActionButton from '../reusable/ActionButton'
import './BillingPage.css'

const LOAD_ERROR = 'Could not load billing. Try again.'
const roleNames: Record<string, string> = { WORKER: 'Worker', SECURITY_GUARD: 'Security guard', CONTRACTOR: 'Contractor', VISITOR: 'Visitor', UNKNOWN: 'Unknown category' }
export default function BillingPage() {
  const [report, setReport] = useState<ClientBilling | null>(null)
  const [draft, setDraft] = useState('')
  const [currentMonth, setCurrentMonth] = useState('')
  const [month, setMonth] = useState<string>()
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    getClientBilling(month, controller.signal).then(result => {
      if (!controller.signal.aborted) { setReport(result); setDraft(result.month); if (!month) setCurrentMonth(result.month) }
    }).catch(() => { if (!controller.signal.aborted) setError(LOAD_ERROR) })
    return () => controller.abort()
  }, [month, attempt])
  function showMonth(event: FormEvent) {
    event.preventDefault()
    if (!/^[0-9]{4}-(0[1-9]|1[0-2])$/.test(draft) || draft.startsWith('0000')) {
      setError('Choose a month from year 0001.'); return
    }
    if (currentMonth && draft > currentMonth) { setError('Choose the current month or an earlier month.'); return }
    setError(''); setReport(null); setMonth(draft); setAttempt(value => value + 1)
  }
  return <section className="billing-page" aria-labelledby="billing-title">
    <header className="page-header"><h1 id="billing-title">Billing</h1></header>
    <p>What Valdren owes RayVolt for completed trips. Each breakdown adds up to the same monthly total.</p>
    <form noValidate onSubmit={showMonth} className="billing-month">
      <label htmlFor="billing-month">Month</label>
      <input id="billing-month" type="month" min="0001-01" max={currentMonth || undefined} value={draft} onChange={event => setDraft(event.target.value)} />
      <ActionButton type="submit" emphasis="primary">Show month</ActionButton>
    </form>
    {error && <div><p className="error-message" role="alert">{error}</p>
      {error === LOAD_ERROR && <ActionButton onClick={() => { setError(''); setReport(null); setAttempt(value => value + 1) }}>Try again</ActionButton>}</div>}
    {!report && !error && <p role="status">Loading billing…</p>}
    {report && <>
      <h2>{revenueMonth(report.month)}</h2>
      <dl className="billing-summary">
        <StatCard label="Kilometres ridden" value={`${revenueKm(report.kmRidden)} km`} />
        <StatCard label="Amount owed" value={revenueEur(report.amountOwed)} />
      </dl>
      {report.byHub.length === 0 && <p>No completed trips in this month.</p>}
      {([
        ['By departure hub', report.byHub, (label: string) => label],
        ['By rider role', report.byRole, (label: string) => roleNames[label] ?? label],
        ['By scooter type', report.byScooterType, (label: string) => label.charAt(0).toUpperCase() + label.slice(1)],
      ] as const).map(([title, rows, label]) => <Card key={title}><div className="billing-table-scroll"><table>
        <caption>{title}</caption>
        <thead><tr><th scope="col">{title.replace('By ', '')}</th><th scope="col">Distance (km)</th><th scope="col">Amount owed (EUR)</th></tr></thead>
        <tbody>{rows.map(row => <tr key={row.key}><th scope="row">{label(row.label)}</th><td>{revenueKm(row.kmRidden)}</td><td>{revenueEur(row.amountOwed)}</td></tr>)}</tbody>
        <tfoot><tr><th scope="row">Total</th><td>{revenueKm(report.kmRidden)}</td><td>{revenueEur(report.amountOwed)}</td></tr></tfoot>
      </table></div></Card>)}
      <p>Months use trip end time in Europe/Lisbon. The current month is still in progress. Each trip uses its saved price per km, rounded to cents before summing. Rider penalties and deposits are excluded.</p>
      <p>Trips are assigned to their departure hub, including trips ending outside a hub. Role means rider category. Names, categories and scooter types reflect their current records; older trips without a rider category appear as unknown.</p>
    </>}
  </section>
}
