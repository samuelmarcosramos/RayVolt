import { useEffect, useState } from 'react'
import {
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

  return (
    <section className="technician-tickets" aria-labelledby="technician-tickets-title">
      <header className="page-header">
        <h1 id="technician-tickets-title">My maintenance tickets</h1>
      </header>
      {error && <p className="error-message" role="alert">{error}</p>}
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
