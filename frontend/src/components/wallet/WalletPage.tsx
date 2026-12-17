import { useEffect, useState, type FormEvent } from 'react'
import { getWallet, linkCompanyCard, topUpWallet, type WalletSummary } from '../../api/walletService'
import { formProblem } from '../../utils/formCheck'
import ActionButton from '../reusable/ActionButton'
import './WalletPage.css'

const currency = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' })
const money = (amount: number) => currency.format(amount)

export default function WalletPage() {
  const [wallet, setWallet] = useState<WalletSummary | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [cardNumber, setCardNumber] = useState('')
  const [expiry, setExpiry] = useState('')
  const [cvc, setCvc] = useState('')
  const [cardError, setCardError] = useState('')
  const [cardMessage, setCardMessage] = useState('')
  const [linkingCard, setLinkingCard] = useState(false)

  const [amount, setAmount] = useState('25.00')
  const [topUpError, setTopUpError] = useState('')
  const [topUpMessage, setTopUpMessage] = useState('')
  const [toppingUp, setToppingUp] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    getWallet(controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return
        setWallet(data)
        setLoading(false)
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) return
        setLoadError(err instanceof Error ? err.message : 'Could not load company card balance.')
        setLoading(false)
      })
    return () => controller.abort()
  }, [])

  async function handleLinkCard(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (linkingCard) return
    setCardMessage('')
    const problem = formProblem(event.currentTarget)
    if (problem) { setCardError(problem); return }
    setLinkingCard(true)
    setCardError('')
    try {
      const updated = await linkCompanyCard(cardNumber, expiry, cvc)
      setWallet(updated)
      setCardNumber('')
      setExpiry('')
      setCvc('')
      setCardMessage('Company card linked in the payment sandbox.')
    } catch (err) {
      setCardError(err instanceof Error ? err.message : 'Could not link the sandbox card.')
    } finally {
      setLinkingCard(false)
    }
  }

  async function handleTopUp(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (toppingUp) return
    setTopUpMessage('')
    const problem = formProblem(event.currentTarget)
    if (problem) { setTopUpError(problem); return }
    const parsed = Number(amount)
    setToppingUp(true)
    setTopUpError('')
    try {
      const updated = await topUpWallet(parsed)
      setWallet(updated)
      setTopUpMessage(`Balance topped up by ${money(parsed)}.`)
    } catch (err) {
      setTopUpError(err instanceof Error ? err.message : 'Could not top up balance.')
    } finally {
      setToppingUp(false)
    }
  }

  return (
    <section className="wallet-page" aria-labelledby="wallet-title">
      <header className="wallet-header">
        <p className="eyebrow">Payments sandbox</p>
        <h1 id="wallet-title">Company card</h1>
        <p>Link your company card in the sandbox and top up your balance to cover trip penalties.</p>
      </header>

      {loading && <p role="status">Loading company card balance…</p>}
      {loadError && <p role="alert" className="wallet-error">{loadError}</p>}

      {wallet && wallet.category !== 'WORKER' && (
        <p className="wallet-notice" role="status">
          Company card linking is only available for worker accounts. Your current category is {wallet.category}.
        </p>
      )}

      {wallet && wallet.category === 'WORKER' && (
        <>
          {wallet.pendingCharge > 0 && (
            <div className="wallet-pending-alert" role="alert">
              <strong>Pending penalty charge: {money(wallet.pendingCharge)}</strong>
              <p>Your balance was too low to cover a penalty. Top up at least {money(wallet.pendingCharge)} to clear this charge and unlock new trips.</p>
            </div>
          )}

          <div className="wallet-summary-grid">
            <article className="wallet-card-box" aria-label="Sandbox balance">
              <h2>Available balance</h2>
              <p className="wallet-balance" data-testid="wallet-balance">{money(wallet.availableBalance)}</p>
              <p className="wallet-muted">
                Pending penalties: <strong data-testid="wallet-pending">{money(wallet.pendingCharge)}</strong>
              </p>
            </article>

            <article className="wallet-card-box" aria-label="Linked card status">
              <h2>Linked card</h2>
              {wallet.hasCard ? (
                <>
                  <p className="wallet-linked-badge" data-testid="wallet-card-status">
                    Card ending in <strong>•••• {wallet.cardLast4}</strong>
                  </p>
                  <p className="wallet-token">Sandbox token: <code>{wallet.cardToken}</code></p>
                </>
              ) : (
                <p className="wallet-muted" data-testid="wallet-card-status">No company card linked yet.</p>
              )}
            </article>
          </div>

          <div className="wallet-forms-grid">
            <form className="wallet-form" onSubmit={(e) => { void handleLinkCard(e) }} aria-labelledby="link-card-heading" noValidate>
              <h2 id="link-card-heading">{wallet.hasCard ? 'Replace company card' : 'Link company card'}</h2>
              <p className="wallet-muted">
                Sandbox test cards: <code>4242 4242 4242 4242</code> (valid) or <code>4000 0000 0000 0002</code> (refused). Only the sandbox token is stored.
              </p>

              <label htmlFor="card-number">Card number</label>
              <input
                id="card-number"
                name="cardNumber"
                type="text"
                inputMode="numeric"
                autoComplete="off"
                placeholder="4242 4242 4242 4242"
                value={cardNumber}
                disabled={linkingCard}
                onChange={(e) => setCardNumber(e.target.value)}
                required
              />

              <div className="wallet-form-row">
                <div>
                  <label htmlFor="card-expiry">Expiry (MM/YY)</label>
                  <input
                    id="card-expiry"
                    name="expiry"
                    type="text"
                    autoComplete="off"
                    placeholder="12/29"
                    value={expiry}
                    disabled={linkingCard}
                    onChange={(e) => setExpiry(e.target.value)}
                    required
                  />
                </div>
                <div>
                  <label htmlFor="card-cvc">CVC</label>
                  <input
                    id="card-cvc"
                    name="cvc"
                    type="text"
                    inputMode="numeric"
                    autoComplete="off"
                    placeholder="123"
                    value={cvc}
                    disabled={linkingCard}
                    onChange={(e) => setCvc(e.target.value)}
                    required
                  />
                </div>
              </div>

              {cardError && <p role="alert" className="wallet-error">{cardError}</p>}
              {!cardError && cardMessage && <p role="status" className="wallet-success">{cardMessage}</p>}

              <ActionButton type="submit" emphasis="primary" pending={linkingCard}>
                Link sandbox card
              </ActionButton>
            </form>

            <form className="wallet-form" onSubmit={(e) => { void handleTopUp(e) }} aria-labelledby="top-up-heading" noValidate>
              <h2 id="top-up-heading">Top up balance</h2>
              <p className="wallet-muted">Add sandbox funds to your linked company card. Any pending penalties are paid automatically.</p>

              <div className="wallet-presets" role="group" aria-label="Quick top-up amounts">
                {['10.00', '25.00', '50.00'].map((preset) => (
                  <button
                    key={preset}
                    type="button"
                    className="wallet-preset"
                    disabled={!wallet.hasCard || toppingUp}
                    onClick={() => setAmount(preset)}
                  >
                    +€{preset}
                  </button>
                ))}
              </div>

              <label htmlFor="top-up-amount">Amount (EUR)</label>
              <input
                id="top-up-amount"
                name="amount"
                type="number"
                min="0.01"
                max="500"
                step="0.01"
                value={amount}
                disabled={!wallet.hasCard || toppingUp}
                onChange={(e) => setAmount(e.target.value)}
                required
              />

              {topUpError && <p role="alert" className="wallet-error">{topUpError}</p>}
              {!topUpError && topUpMessage && <p role="status" className="wallet-success">{topUpMessage}</p>}

              <ActionButton type="submit" emphasis="primary" disabled={!wallet.hasCard} pending={toppingUp}>
                Top up balance
              </ActionButton>
            </form>
          </div>
        </>
      )}
    </section>
  )
}
