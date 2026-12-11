import type { ReactNode } from 'react'
import type { MaintenanceTicket } from '../../api/maintenanceTicketService'
import { DAMAGE_LABELS, dueText, formatDeadline, isAtRisk, isLate, PRIORITY_LABELS, STATUS_LABELS, TYPE_LABELS } from '../../utils/tickets'
import Card from './Card'
import './TicketCard.css'

type Props = {
  ticket: Pick<MaintenanceTicket, 'id' | 'type' | 'priority' | 'status' | 'slaDeadline' | 'description'>
    & Partial<Pick<MaintenanceTicket, 'damageStatus'>>
  scooter: string
  hub?: string | null
  assignee?: string | null
  now: number
  children?: ReactNode
}

export default function TicketCard({ ticket, scooter, hub, assignee, now, children }: Props) {
  const late = isLate(ticket.slaDeadline, now)
  const atRisk = isAtRisk(ticket.slaDeadline, now)
  return <Card as="li" interactive className="ticket-card">
    <article aria-labelledby={`ticket-${ticket.id}-title`}>
      <header className="ticket-card-header">
        <h3 id={`ticket-${ticket.id}-title`}>Ticket #{ticket.id} · {TYPE_LABELS[ticket.type]}</h3>
        <span className={`ticket-priority ticket-priority--${ticket.priority.toLowerCase()}`}>
          {PRIORITY_LABELS[ticket.priority]}
        </span>
      </header>
      <p className="ticket-card-description">{ticket.description}</p>
      <dl className="ticket-card-facts">
        <div><dt>Scooter</dt><dd>{scooter}</dd></div>
        {hub !== undefined && <div><dt>Hub</dt><dd>{hub ?? '—'}</dd></div>}
        <div><dt>Status</dt><dd><span className={`ticket-status ticket-status--${ticket.status.toLowerCase()}`}>{STATUS_LABELS[ticket.status]}</span></dd></div>
        {assignee !== undefined && <div><dt>Technician</dt><dd>{assignee ?? 'Not assigned'}</dd></div>}
        <div><dt>SLA deadline</dt><dd>{formatDeadline(ticket.slaDeadline)}
          <span className={late ? 'ticket-due ticket-due--late' : 'ticket-due'}>{dueText(ticket.slaDeadline, now)}</span>
          {atRisk && <span className="ticket-risk">At risk</span>}</dd></div>
        {ticket.damageStatus && <div className="ticket-card-damage"><dt>Damage</dt><dd>
          <span className={`ticket-damage ticket-damage--${ticket.damageStatus.toLowerCase()}`}>{DAMAGE_LABELS[ticket.damageStatus]}</span></dd></div>}
      </dl>
      {children && <div className="ticket-card-actions">{children}</div>}
    </article>
  </Card>
}
