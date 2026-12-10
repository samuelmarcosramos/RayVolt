import { useEffect, useState, type FormEvent } from 'react'
import {
  closeMaintenanceTicket,
  getAssignedMaintenanceTickets,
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
  const [closed, setClosed] = useState<string | null>(null)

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
    setClosed(null)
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
    setClosed(null)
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
      setClosed(`Ticket #${result.id} closed ${result.closedLate ? 'late' : 'on time'}${when && ` at ${when}`}.`)
      setClosing(null)
    } catch (cause: unknown) {
      setCloseError(cause instanceof Error ? cause.message : 'Could not close the ticket.')
    } finally {
      setCloseBusy(false)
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

      {closed && <p className="success-message" role="status">{closed}</p>}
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
              {ticket.status === 'IN_PROGRESS' && (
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
    </section>
  )
}

export default TechnicianTicketsPage
