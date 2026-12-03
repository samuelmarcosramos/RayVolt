import { useEffect, useState, type FormEvent } from 'react'
import {
  closeMaintenanceTicket,
  getAssignedMaintenanceTickets,
  startMaintenanceTicket,
  type TechnicianTicket,
} from '../../api/maintenanceTicketService'
import './TechnicianTicketsPage.css'

function TechnicianTicketsPage() {
  const [tickets, setTickets] = useState<TechnicianTicket[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [startingTicketId, setStartingTicketId] = useState<number | null>(null)
  const [closingTicketId, setClosingTicketId] = useState<number | null>(null)
  const [closeNotes, setCloseNotes] = useState<Record<number, string>>({})
  const [closeSuccess, setCloseSuccess] = useState<string | null>(null)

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

  async function startWork(ticketId: number) {
    setError(null)
    setStartingTicketId(ticketId)
    try {
      const updated = await startMaintenanceTicket(ticketId)
      setTickets((current) =>
        current.map((ticket) => (ticket.id === updated.id ? { ...ticket, ...updated } : ticket)),
      )
    } catch (cause: unknown) {
      setError(cause instanceof Error ? cause.message : 'Could not start work on the ticket.')
    } finally {
      setStartingTicketId(null)
    }
  }

  async function closeTicket(event: FormEvent<HTMLFormElement>, ticketId: number) {
    event.preventDefault()
    setError(null)
    setCloseSuccess(null)
    setClosingTicketId(ticketId)
    try {
      const closed = await closeMaintenanceTicket(ticketId, closeNotes[ticketId] ?? '')
      if (closed.closedAt === null) {
        throw new Error('Closed ticket response did not include its close time.')
      }
      setTickets((current) => current.filter((ticket) => ticket.id !== closed.id))
      setCloseNotes((current) => ({ ...current, [ticketId]: '' }))
      setCloseSuccess(
        `Ticket #${ticketId} closed${closed.closedLate ? ' late' : ''} at ${new Date(closed.closedAt).toLocaleString()}.`,
      )
    } catch (cause: unknown) {
      setError(cause instanceof Error ? cause.message : 'Could not close the ticket.')
    } finally {
      setClosingTicketId(null)
    }
  }

  return (
    <section className="technician-tickets" aria-labelledby="technician-tickets-title">
      <header className="page-header">
        <h1 id="technician-tickets-title">My maintenance tickets</h1>
      </header>
      {error && <p className="error-message" role="alert">{error}</p>}
      {closeSuccess && <p role="status">{closeSuccess}</p>}
      {loading && <p role="status">Loading your tickets…</p>}
      {!loading && !error && tickets.length === 0 && <p>No assigned maintenance tickets.</p>}
      {tickets.length > 0 && (
        <div className="table-wrap">
          <table className="technician-ticket-table">
            <thead>
              <tr>
                <th scope="col">Scooter</th>
                <th scope="col">Hub</th>
                <th scope="col">Type</th>
                <th scope="col">Priority</th>
                <th scope="col">SLA deadline</th>
                <th scope="col">Status</th>
                <th scope="col">Description</th>
                <th scope="col">Action</th>
              </tr>
            </thead>
            <tbody>
              {tickets.map((ticket) => (
                <tr key={ticket.id}>
                  <th scope="row">#{ticket.scooterId} · {ticket.scooterType}</th>
                  <td>{ticket.hubName}</td>
                  <td>{ticket.type === 'BATTERY_SWAP' ? 'Battery swap' : 'Repair'}</td>
                  <td>{ticket.priority}</td>
                  <td>{new Date(ticket.slaDeadline).toLocaleString()}</td>
                  <td>{ticket.status.replace('_', ' ')}</td>
                  <td>{ticket.description}</td>
                  <td>
                    {ticket.status === 'OPEN' && (
                      <button
                        type="button"
                        className="filter"
                        disabled={startingTicketId === ticket.id}
                        onClick={() => startWork(ticket.id)}
                      >
                        {startingTicketId === ticket.id ? 'Starting…' : `Start ticket #${ticket.id}`}
                      </button>
                    )}
                    {ticket.status === 'IN_PROGRESS' && (
                      <form onSubmit={(event) => closeTicket(event, ticket.id)}>
                        <label htmlFor={`close-note-${ticket.id}`}>Close note for ticket #{ticket.id}</label>
                        <textarea
                          id={`close-note-${ticket.id}`}
                          required
                          maxLength={500}
                          value={closeNotes[ticket.id] ?? ''}
                          onChange={(event) =>
                            setCloseNotes((current) => ({ ...current, [ticket.id]: event.target.value }))
                          }
                        />
                        <button
                          type="submit"
                          className="filter"
                          disabled={closingTicketId === ticket.id}
                        >
                          {closingTicketId === ticket.id ? 'Closing…' : `Close ticket #${ticket.id}`}
                        </button>
                      </form>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

export default TechnicianTicketsPage
