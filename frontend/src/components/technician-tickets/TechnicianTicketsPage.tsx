import { useEffect, useState, type FormEvent } from 'react'
import {
  closeMaintenanceTicket,
  confirmDamage,
  getAssignedMaintenanceTickets,
  rejectDamage,
  startMaintenanceTicket,
  type TechnicianTicket,
} from '../../api/maintenanceTicketService'
import { formProblem } from '../../utils/formCheck'
import { isLate } from '../../utils/tickets'
import ActionButton from '../reusable/ActionButton'
import Dialog from '../reusable/Dialog'
import StatCard from '../reusable/StatCard'
import TicketCard from '../reusable/TicketCard'
import './TechnicianTicketsPage.css'

const timeFormat = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' })
const currency = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' })

type DamageDecision = { ticket: TechnicianTicket, confirm: boolean }

function TechnicianTicketsPage() {
  const [tickets, setTickets] = useState<TechnicianTicket[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [now, setNow] = useState(() => Date.now())
  const [startingTicketId, setStartingTicketId] = useState<number | null>(null)
  const [closing, setClosing] = useState<TechnicianTicket | null>(null)
  const [closeNote, setCloseNote] = useState('')
  const [closeBusy, setCloseBusy] = useState(false)
  const [closeError, setCloseError] = useState<string | null>(null)
  const [deciding, setDeciding] = useState<DamageDecision | null>(null)
  const [fee, setFee] = useState('')
  const [decideBusy, setDecideBusy] = useState(false)
  const [decideError, setDecideError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    getAssignedMaintenanceTickets(controller.signal)
      .then(setTickets)
      .catch((cause: unknown) => {
        if (cause instanceof DOMException && cause.name === 'AbortError') return
        setError(cause instanceof Error ? cause.message : 'Could not load your tickets.')
      })
      .finally(() => setLoading(false))
    return () => controller.abort()
  }, [])

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 30000)
    return () => window.clearInterval(timer)
  }, [])

  async function startWork(ticketId: number) {
    setError(null)
    setSuccess(null)
    setStartingTicketId(ticketId)
    try {
      const updated = await startMaintenanceTicket(ticketId)
      setTickets((current) => current.map((ticket) => (ticket.id === updated.id ? { ...ticket, ...updated } : ticket)))
    } catch (cause: unknown) {
      setError(cause instanceof Error ? cause.message : 'Could not start work on the ticket.')
    } finally {
      setStartingTicketId(null)
    }
  }

  function openClose(ticket: TechnicianTicket) {
    setSuccess(null)
    setCloseError(null)
    setCloseNote('')
    setClosing(ticket)
  }

  async function confirmClose(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!closing) return
    const problem = closeNote.trim() ? formProblem(event.currentTarget) : 'Fill in the close note.'
    if (problem) {
      setCloseError(problem)
      return
    }
    setCloseBusy(true)
    setCloseError(null)
    try {
      const result = await closeMaintenanceTicket(closing.id, closeNote)
      setTickets((current) => current.filter((ticket) => ticket.id !== result.id))
      const when = result.closedAt ? timeFormat.format(new Date(result.closedAt)) : ''
      setSuccess(`Ticket #${result.id} closed ${result.closedLate ? 'late' : 'on time'}${when && ` at ${when}`}.`)
      setClosing(null)
    } catch (cause: unknown) {
      setCloseError(cause instanceof Error ? cause.message : 'Could not close the ticket.')
    } finally {
      setCloseBusy(false)
    }
  }

  function openDecision(ticket: TechnicianTicket, confirm: boolean) {
    setSuccess(null)
    setDecideError(null)
    setFee('')
    setDeciding({ ticket, confirm })
  }

  async function saveDecision(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!deciding) return
    const problem = deciding.confirm ? formProblem(event.currentTarget) : null
    if (problem) {
      setDecideError(problem)
      return
    }
    setDecideBusy(true)
    setDecideError(null)
    try {
      const { ticket, confirm } = deciding
      const result = confirm ? await confirmDamage(ticket.id, Number(fee)) : await rejectDamage(ticket.id)
      setTickets((current) => current.map((item) => (item.id === result.id
        ? { ...item, damageStatus: result.damageStatus, maxDamageFee: null } : item)))
      setSuccess(confirm
        ? `Damage on ticket #${ticket.id} confirmed. The rider is charged ${currency.format(Number(fee))}.`
        : `Damage on ticket #${ticket.id} not confirmed. The rider is not charged.`)
      setDeciding(null)
    } catch (cause: unknown) {
      setDecideError(cause instanceof Error ? cause.message : 'Could not save the damage decision.')
    } finally {
      setDecideBusy(false)
    }
  }

  const toStart = tickets.filter((ticket) => ticket.status === 'OPEN').length
  const inProgress = tickets.filter((ticket) => ticket.status === 'IN_PROGRESS').length
  const overdue = tickets.filter((ticket) => isLate(ticket.slaDeadline, now)).length
  const closingLate = closing ? isLate(closing.slaDeadline, now) : false

  return (
    <section className="technician-tickets" aria-labelledby="technician-tickets-title">
      <div className="page-header">
        <h1 id="technician-tickets-title">My maintenance tickets</h1>
      </div>

      {success && <p className="success-message" role="status">{success}</p>}
      {error && <p className="error-message" role="alert">{error}</p>}
      {loading && <p className="empty" role="status">Loading your tickets…</p>}

      {!loading && !error && (
        <dl className="summary">
          <StatCard label="To start" value={toStart} />
          <StatCard label="In progress" value={inProgress} hover="orange" />
          <StatCard label="Overdue" value={overdue} note={overdue > 0 ? 'Past SLA deadline' : undefined} />
        </dl>
      )}

      {!loading && !error && tickets.length === 0 && <p className="empty">No tickets assigned to you. Nice work.</p>}

      {tickets.length > 0 && (
        <ul className="ticket-list" aria-label="My tickets">
          {tickets.map((ticket) => (
            <TicketCard key={ticket.id} ticket={ticket} now={now}
              scooter={`#${ticket.scooterId} · ${ticket.scooterType}`} hub={ticket.hubName}>
              {ticket.status === 'OPEN' && (
                <ActionButton emphasis="primary" pending={startingTicketId === ticket.id}
                  aria-label={`Start work on ticket #${ticket.id}`} onClick={() => { void startWork(ticket.id) }}>
                  {startingTicketId === ticket.id ? 'Starting…' : 'Start work'}
                </ActionButton>
              )}
              {ticket.damageStatus === 'PENDING' && <div className="ticket-damage-actions">
                <ActionButton emphasis="primary" aria-label={`Confirm damage on ticket #${ticket.id}`}
                  onClick={() => openDecision(ticket, true)}>
                  Confirm damage
                </ActionButton>
                <ActionButton aria-label={`Reject damage on ticket #${ticket.id}`} onClick={() => openDecision(ticket, false)}>
                  Reject damage
                </ActionButton>
              </div>}
              {ticket.status === 'IN_PROGRESS' && ticket.damageStatus !== 'PENDING' && (
                <ActionButton emphasis="primary" aria-label={`Close ticket #${ticket.id}`} onClick={() => openClose(ticket)}>
                  Close ticket
                </ActionButton>
              )}
            </TicketCard>
          ))}
        </ul>
      )}

      <Dialog open={closing !== null} busy={closeBusy} onClose={() => setClosing(null)}
        title={closing ? `Close ticket #${closing.id}?` : 'Close ticket'}>
        {closing && (
          <form className="close-ticket-form" onSubmit={confirmClose} noValidate>
            <p>
              Scooter #{closing.scooterId} · {closing.scooterType} at {closing.hubName}: {closing.description}
            </p>
            {closingLate && (
              <p className="close-ticket-late" role="note">
                This ticket is past its SLA deadline. It will be saved as closed late.
              </p>
            )}
            <label>
              What did you do?
              <textarea data-autofocus required maxLength={500} rows={4} value={closeNote} disabled={closeBusy}
                onChange={(event) => setCloseNote(event.target.value)} />
              <span className="close-ticket-count">{closeNote.length}/500</span>
            </label>
            {closeError && <p className="error-message" role="alert">{closeError}</p>}
            <div className="dialog-actions">
              <button className="action-button" type="button" disabled={closeBusy} onClick={() => setClosing(null)}>
                Keep working
              </button>
              <ActionButton type="submit" emphasis="primary" pending={closeBusy}>
                {closeBusy ? 'Closing…' : 'Close ticket'}
              </ActionButton>
            </div>
          </form>
        )}
      </Dialog>

      <Dialog open={deciding !== null} busy={decideBusy} onClose={() => setDeciding(null)}
        title={deciding ? `${deciding.confirm ? 'Confirm' : 'Reject'} the damage on ticket #${deciding.ticket.id}?` : 'Damage'}>
        {deciding && (
          <form className="damage-form" onSubmit={saveDecision} noValidate>
            <p>Rider's report: {deciding.ticket.description}</p>
            {deciding.confirm && (deciding.ticket.maxDamageFee ?? 0) > 0 && (
              <label>
                Damage fee (EUR)
                <input data-autofocus type="number" required min="0.01" max={deciding.ticket.maxDamageFee ?? undefined}
                  step="0.01" inputMode="decimal" value={fee} disabled={decideBusy}
                  onChange={(event) => setFee(event.target.value)} />
                <span className="damage-form-hint">At most {currency.format(deciding.ticket.maxDamageFee ?? 0)}, set by the client manager.</span>
              </label>
            )}
            {deciding.confirm && (deciding.ticket.maxDamageFee ?? 0) <= 0 && (
              <p className="error-message" role="alert">The client manager has not set a damage fee yet, so this damage cannot be charged.</p>
            )}
            {!deciding.confirm && <p>The rider will not be charged for this damage.</p>}
            {decideError && <p className="error-message" role="alert">{decideError}</p>}
            <div className="dialog-actions">
              <button className="action-button" type="button" disabled={decideBusy} onClick={() => setDeciding(null)}
                data-autofocus={deciding.confirm ? undefined : true}>
                Go back
              </button>
              <ActionButton type="submit" emphasis="primary" pending={decideBusy}
                disabled={deciding.confirm && (deciding.ticket.maxDamageFee ?? 0) <= 0}>
                {deciding.confirm ? 'Charge the rider' : 'No charge'}
              </ActionButton>
            </div>
          </form>
        )}
      </Dialog>
    </section>
  )
}

export default TechnicianTicketsPage
