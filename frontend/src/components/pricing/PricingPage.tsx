import { useEffect, useState, type FormEvent } from 'react'
import { getClientPrice, saveClientPrice, type ClientPrice } from '../../api/pricingService'
import { formProblem } from '../../utils/formCheck'
import ActionButton from '../reusable/ActionButton'
import Card from '../reusable/Card'
import './PricingPage.css'

export default function PricingPage() {
  const [price, setPrice] = useState<ClientPrice | null>(null)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  const [busy, setBusy] = useState(false)
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    getClientPrice(controller.signal).then(result => { setPrice(result); setDraft(result.pricePerKm.toFixed(2)) })
      .catch(() => { if (!controller.signal.aborted) setError('Could not load the client price. Try again.') })
    return () => controller.abort()
  }, [attempt])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setSaved(false)
    const problem = formProblem(event.currentTarget)
    if (problem) { setError(problem); return }
    setBusy(true); setError('')
    try {
      const result = await saveClientPrice(Number(draft))
      setPrice(result); setDraft(result.pricePerKm.toFixed(2)); setSaved(true)
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Could not save the price.') }
    finally { setBusy(false) }
  }

  return <section className="pricing-page" aria-labelledby="pricing-title">
    <header className="page-header"><h1 id="pricing-title">Pricing</h1></header>
    <p>Set the price Valdren pays RayVolt for each kilometre ridden.</p>
    {!price && !error && <p role="status">Loading price…</p>}
    {error && <p className="error-message" role="alert">{error}</p>}
    {!price && error && <ActionButton onClick={() => { setError(''); setAttempt(value => value + 1) }}>Try again</ActionButton>}
    {price && <Card>
      <h2>Client price per km</h2>
      <p>The new price applies to trips that finish after you save. Completed trips keep their price.</p>
      <p>This price is separate from rider penalties and deposits.</p>
      <form className="pricing-form" onSubmit={submit} noValidate>
        <label>Price per km (EUR)
          <input type="number" required min="0.01" max="9999999999.99" step="0.01" value={draft} disabled={busy}
            onChange={event => { setDraft(event.target.value); setSaved(false) }} />
        </label>
        <ActionButton type="submit" emphasis="primary" pending={busy}
          disabled={draft === price.pricePerKm.toFixed(2)}>{busy ? 'Saving…' : 'Save price'}</ActionButton>
      </form>
      {saved && <p className="success-message" role="status">Price saved. Trips finishing from now on use this price.</p>}
    </Card>}
  </section>
}
