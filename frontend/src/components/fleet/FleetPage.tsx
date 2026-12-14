import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { getHubs, type Hub } from '../../api/hubService'
import { useAuth } from '../../auth/useAuth'
import {
  assignMaintenanceTicket,
  createMaintenanceTicket,
  getOpenMaintenanceTickets,
  getTechnicians,
  type MaintenanceTicket,
  type MaintenanceTicketPriority,
  type MaintenanceTicketType,
  type TechnicianOption,
} from '../../api/maintenanceTicketService'
import { getScooterStates, subscribeToScooters, type ScooterRecord } from '../../api/scooterService'
import ActionButton from '../reusable/ActionButton'
import Card from '../reusable/Card'
import Select from '../reusable/Select'
import SiteMap, { type MapHub, type MapScooter } from '../reusable/SiteMap'
import StatCard from '../reusable/StatCard'
import TicketCard from '../reusable/TicketCard'
import HubCards from './HubCards'
import ScooterManagementDialog, { type ScooterAction } from './ScooterManagementDialog'
import {
  batteryColor,
  mergeSnapshot,
  STATUS_LABELS,
  type ScooterLive,
  type ScooterStatus,
  summarize,
  summarizeByHub,
  timeAgo,
  upsert,
  where,
} from '../../utils/fleet'
import { formProblem } from '../../utils/formCheck'
import { isLate } from '../../utils/tickets'
import './Fleet.css'

type Connection = 'connecting' | 'live' | 'reconnecting'

type Filter = 'ALL' | Exclude<ScooterStatus, 'RETIRED'>

const FILTERS: Filter[] = ['ALL', 'AVAILABLE', 'IN_USE', 'RESERVED', 'MAINTENANCE']

type View = 'dashboard' | 'map' | 'tickets'

const VIEW_LABELS: Record<View, string> = { dashboard: 'Dashboard', map: 'Map', tickets: 'Tickets' }

function isAway(scooter: ScooterLive): boolean {
  return scooter.positionStatus === 'MOVING' || scooter.positionStatus === 'OUTSIDE_HUB'
}

function scooterDot(scooter: ScooterLive): MapScooter[] {
  if (scooter.lat === null || scooter.lon === null) return []
  if (!isAway(scooter)) return []
  const parts = [`#${scooter.scooterId}`, scooter.battery === null ? null : `${scooter.battery}%`, where(scooter)]
  if (scooter.fault) parts.push('Fault')
  else if (scooter.lowBattery) parts.push('Low battery')
  return [
    {
      id: scooter.scooterId,
      lat: scooter.lat,
      lon: scooter.lon,
      label: parts.filter((part) => part !== null).join(' · '),
      alert: scooter.fault || scooter.lowBattery,
    },
  ]
}

function FleetPage() {
  const { user } = useAuth()
  const isOperator = user?.role === 'OPERATOR'
  const [fleet, setScooters] = useState<ScooterLive[]>([])
  const scooters = fleet.filter(scooter => scooter.status !== 'RETIRED')
  const [scooterAction, setScooterAction] = useState<ScooterAction | null>(null)
  const [managementMessage, setManagementMessage] = useState('')
  const [lastManagedId, setLastManagedId] = useState<number | null>(null)
  const retiredScooter = fleet.find(scooter => scooter.scooterId === lastManagedId && scooter.status === 'RETIRED')
  const [loadError, setLoadError] = useState(false)
  const [connection, setConnection] = useState<Connection>('connecting')
  const [now, setNow] = useState(() => Date.now())
  const [filter, setFilter] = useState<Filter>('ALL')
  const [hubs, setHubs] = useState<Hub[]>([])
  const [hubFilter, setHubFilter] = useState<number | null>(null)
  const [view, setView] = useState<View>('dashboard')
  const [ticketScooterId, setTicketScooterId] = useState('')
  const [ticketType, setTicketType] = useState<MaintenanceTicketType>('REPAIR')
  const [ticketPriority, setTicketPriority] = useState<MaintenanceTicketPriority>('MEDIUM')
  const [ticketDescription, setTicketDescription] = useState('')
  const [ticketSubmitting, setTicketSubmitting] = useState(false)
  const [ticketError, setTicketError] = useState<string | null>(null)
  const [ticketSuccess, setTicketSuccess] = useState<string | null>(null)
  const [openTickets, setOpenTickets] = useState<MaintenanceTicket[]>([])
  const [technicians, setTechnicians] = useState<TechnicianOption[]>([])
  const [ticketAssignees, setTicketAssignees] = useState<Record<number, string>>({})
  const [assignmentLoadError, setAssignmentLoadError] = useState<string | null>(null)
  const [assignmentError, setAssignmentError] = useState<string | null>(null)
  const [assigningTicketId, setAssigningTicketId] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    const unsubscribe = subscribeToScooters({
      onUpdate: (update) => setScooters((current) => upsert(current, update)),
      onOpen: () => setConnection('live'),
      onError: () => setConnection('reconnecting'),
    })

    getScooterStates(controller.signal)
      .then((initial) => setScooters((current) => mergeSnapshot(current, initial)))
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === 'AbortError') {
          return
        }
        setLoadError(true)
      })

    getHubs(controller.signal)
      .then(setHubs)
      .catch(() => setHubs([]))

    return () => {
      controller.abort()
      unsubscribe()
    }
  }, [])

  useEffect(() => {
    if (!isOperator) return
    const controller = new AbortController()
    Promise.all([
      getOpenMaintenanceTickets(controller.signal),
      getTechnicians(controller.signal),
    ])
      .then(([tickets, availableTechnicians]) => {
        setOpenTickets(tickets)
        setTechnicians(availableTechnicians)
        setTicketAssignees(
          Object.fromEntries(
            tickets.map((ticket) => [ticket.id, ticket.assignedTechnicianId?.toString() ?? '']),
          ),
        )
      })
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === 'AbortError') return
        setAssignmentLoadError(
          error instanceof Error ? error.message : 'Could not load ticket assignments.',
        )
      })
    return () => controller.abort()
  }, [isOperator])

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])

  const summary = summarize(scooters)
  const inHub = hubFilter === null ? scooters : scooters.filter((scooter) => scooter.hubId === hubFilter)
  const hubSummary = summarize(inHub)
  const counts: Record<Filter, number> = {
    ALL: hubSummary.total,
    AVAILABLE: hubSummary.available,
    IN_USE: hubSummary.inUse,
    RESERVED: hubSummary.reserved,
    MAINTENANCE: hubSummary.maintenance,
  }
  const mapHubs: MapHub[] = useMemo(
    () =>
      hubs.flatMap((hub) => {
        if (hub.lat === null || hub.lon === null) return []
        const count = scooters.filter((scooter) => scooter.hubId === hub.id && !isAway(scooter)).length
        return [
          {
            id: hub.id,
            name: hub.name,
            lat: hub.lat,
            lon: hub.lon,
            count,
            countLabel: `${count} ${count === 1 ? 'scooter' : 'scooters'}`,
          },
        ]
      }),
    [hubs, scooters],
  )
  const mapScooters = useMemo(() => scooters.flatMap(scooterDot), [scooters])
  const shown = filter === 'ALL' ? inHub : inHub.filter((scooter) => scooter.status === filter)
  const lateTickets = openTickets.filter((ticket) => isLate(ticket.slaDeadline, now)).length

  function savedScooter(saved: ScooterRecord) {
    setLastManagedId(saved.id)
    setScooters(current => {
      const existing = current.find(item => item.scooterId === saved.id)
      return upsert(current, {
        scooterId: saved.id, battery: null, lat: null, lon: null, positionStatus: null,
        fault: false, lastSeen: null, lowBattery: false, ...existing,
        type: saved.type, status: saved.status, hubId: saved.hubId,
        hubName: hubs.find(hub => hub.id === saved.hubId)?.name ?? null,
      })
    })
    setManagementMessage(`Scooter #${saved.id} saved. Status: ${STATUS_LABELS[saved.status]}.`)
  }

  function manage(action: ScooterAction) {
    if (action.kind !== 'history') setManagementMessage('')
    setScooterAction(action)
  }

  async function submitMaintenanceTicket(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setTicketError(null)
    setTicketSuccess(null)
    const problem = ticketScooterId ? formProblem(event.currentTarget) : 'Choose the scooter.'
    if (problem) {
      setTicketError(problem)
      return
    }
    setTicketSubmitting(true)
    try {
      const ticket = await createMaintenanceTicket({
        scooterId: Number(ticketScooterId),
        type: ticketType,
        description: ticketDescription,
        priority: ticketPriority,
      })
      setOpenTickets((current) =>
        [...current, ticket].sort(
          (first, second) => Date.parse(first.slaDeadline) - Date.parse(second.slaDeadline),
        ),
      )
      setTicketAssignees((current) => ({ ...current, [ticket.id]: '' }))
      setTicketDescription('')
      setTicketSuccess(`Ticket #${ticket.id} created.`)
    } catch (error: unknown) {
      setTicketError(error instanceof Error ? error.message : 'Could not create the maintenance ticket.')
    } finally {
      setTicketSubmitting(false)
    }
  }

  async function assignTicket(event: FormEvent<HTMLFormElement>, ticketId: number) {
    event.preventDefault()
    const technicianId = Number(ticketAssignees[ticketId])
    if (!Number.isSafeInteger(technicianId) || technicianId <= 0) return
    setAssignmentError(null)
    setAssigningTicketId(ticketId)
    try {
      const updated = await assignMaintenanceTicket(ticketId, technicianId)
      setOpenTickets((current) => current.map((ticket) => (ticket.id === updated.id ? updated : ticket)))
    } catch (error: unknown) {
      setAssignmentError(error instanceof Error ? error.message : 'Could not assign the ticket.')
    } finally {
      setAssigningTicketId(null)
    }
  }

  return (
    <section aria-labelledby="fleet-title" className="fleet">
      <div className="page-header">
        <h1 id="fleet-title">Fleet</h1>
        {!loadError && (
          <span className={`live live--${connection}`} role="status">
            {connection === 'reconnecting' ? 'Reconnecting…' : connection === 'live' ? 'Live' : 'Connecting…'}
          </span>
        )}
        <div className="filters view-switch" role="group" aria-label="Fleet view">
          {(isOperator ? ['dashboard', 'map', 'tickets'] as View[] : ['dashboard', 'map'] as View[]).map((option) => (
            <button
              key={option}
              type="button"
              className="filter"
              aria-pressed={view === option}
              onClick={() => setView(option)}
            >
              {VIEW_LABELS[option]}
            </button>
          ))}
        </div>
      </div>

      {isOperator && view !== 'tickets' && <div className="fleet-management-toolbar">
        <ActionButton emphasis="primary" onClick={() => manage({ kind: 'add' })}>Add scooter</ActionButton>
        {hubs.length === 0 && <p className="muted">A hub must be available before adding a scooter.</p>}
      </div>}
      {managementMessage && <p className="success-message" role="status">{managementMessage}</p>}
      {managementMessage && retiredScooter && <ActionButton
        aria-label={`State history for retired scooter #${retiredScooter.scooterId}`}
        onClick={() => manage({ kind: 'history', scooter: retiredScooter })}>View retired scooter history</ActionButton>}
      {scooterAction && <ScooterManagementDialog key={`${scooterAction.kind}-${'scooter' in scooterAction ? scooterAction.scooter.scooterId : 'new'}`}
        action={scooterAction} hubs={hubs} onClose={() => setScooterAction(null)} onSaved={savedScooter} />}

      {loadError && (
        <p className="error-message" role="alert">
          Could not load the fleet. Try again later.
        </p>
      )}

      {isOperator && view === 'tickets' && (
        <div className="tickets-view">
          <Card as="section" className="maintenance-ticket-panel">
            <h2 id="maintenance-ticket-title">Create maintenance ticket</h2>
            <form className="maintenance-ticket-form" onSubmit={submitMaintenanceTicket} noValidate>
              <label>
                Scooter
                <Select
                  label="Scooter"
                  placeholder="Select a scooter"
                  value={ticketScooterId}
                  onChange={setTicketScooterId}
                  options={scooters.map((scooter) => ({
                    value: String(scooter.scooterId),
                    label: `#${scooter.scooterId} · ${scooter.type} · ${STATUS_LABELS[scooter.status]}`,
                  }))}
                />
              </label>
              <label>
                Ticket type
                <Select
                  label="Ticket type"
                  value={ticketType}
                  onChange={(value) => {
                    if (value === 'REPAIR' || value === 'BATTERY_SWAP') setTicketType(value)
                  }}
                  options={[
                    { value: 'REPAIR', label: 'Repair' },
                    { value: 'BATTERY_SWAP', label: 'Battery swap' },
                  ]}
                />
              </label>
              <label>
                Priority
                <Select
                  label="Priority"
                  value={ticketPriority}
                  onChange={(value) => {
                    if (value === 'HIGH' || value === 'MEDIUM' || value === 'LOW') setTicketPriority(value)
                  }}
                  options={[
                    { value: 'HIGH', label: 'High · 4 hours' },
                    { value: 'MEDIUM', label: 'Medium · 24 hours' },
                    { value: 'LOW', label: 'Low · 72 hours' },
                  ]}
                />
              </label>
              <label className="maintenance-ticket-description">
                Description
                <textarea
                  required
                  maxLength={500}
                  value={ticketDescription}
                  onChange={(event) => setTicketDescription(event.target.value)}
                  rows={3}
                />
                <span className="ticket-description-count">{ticketDescription.length}/500</span>
              </label>
              <ActionButton type="submit" emphasis="primary" pending={ticketSubmitting} disabled={scooters.length === 0}>
                {ticketSubmitting ? 'Creating…' : 'Create ticket'}
              </ActionButton>
            </form>
            {ticketError && <p className="error-message" role="alert">{ticketError}</p>}
            {ticketSuccess && <p className="success-message" role="status">{ticketSuccess}</p>}
          </Card>

          <section aria-labelledby="open-tickets-title">
            <h2 id="open-tickets-title" className="tickets-heading">
              Open tickets <span className="filter-count">{openTickets.length}</span>
            </h2>
            <dl className="summary">
              <StatCard label="Late" value={lateTickets} />
            </dl>
            {assignmentLoadError && <p className="error-message" role="alert">{assignmentLoadError}</p>}
            {assignmentError && <p className="error-message" role="alert">{assignmentError}</p>}
            {!assignmentLoadError && technicians.length === 0 && (
              <p className="empty">No technician accounts are available.</p>
            )}
            {!assignmentLoadError && openTickets.length === 0 && <p className="empty">No open tickets.</p>}
            <ul className="ticket-list">
              {openTickets.map((ticket) => {
                const scooter = scooters.find((item) => item.scooterId === ticket.scooterId)
                const assigned = technicians.find((technician) => technician.id === ticket.assignedTechnicianId)
                return (
                  <TicketCard key={ticket.id} ticket={ticket} now={now}
                    scooter={scooter ? `#${scooter.scooterId} · ${scooter.type}` : `#${ticket.scooterId}`}
                    hub={scooter?.hubName ?? null} assignee={assigned?.displayName ?? null}>
                    {ticket.status === 'OPEN' && (
                      <form className="ticket-assign" onSubmit={(event) => assignTicket(event, ticket.id)}>
                        <Select
                          label={`Technician for ticket #${ticket.id}`}
                          placeholder="Choose a technician"
                          value={ticketAssignees[ticket.id] ?? ''}
                          onChange={(value) => setTicketAssignees((current) => ({ ...current, [ticket.id]: value }))}
                          options={technicians.map((technician) => ({
                            value: String(technician.id),
                            label: technician.displayName,
                          }))}
                          disabled={technicians.length === 0}
                        />
                        <ActionButton type="submit" emphasis="primary" aria-label={`Assign ticket #${ticket.id}`}
                          pending={assigningTicketId === ticket.id}
                          disabled={technicians.length === 0 || !ticketAssignees[ticket.id]}>
                          {assigningTicketId === ticket.id ? 'Saving…' : assigned ? 'Reassign' : 'Assign'}
                        </ActionButton>
                      </form>
                    )}
                  </TicketCard>
                )
              })}
            </ul>
          </section>
        </div>
      )}

      {view !== 'tickets' && !loadError && scooters.length === 0 && <p className="empty">No scooters yet.</p>}

      {view !== 'tickets' && (scooters.length > 0 || view === 'map') && (
        <>
          <dl className="summary">
            <StatCard label="Scooters" value={summary.total} />
            <StatCard label="Available" value={summary.available} hover="green" />
            <StatCard label="In use" value={summary.inUse} />
            <StatCard
              label="Maintenance"
              value={summary.maintenance}
              hover="orange"
              note={summary.faults > 0 && `${summary.faults} ${summary.faults === 1 ? 'fault' : 'faults'}`}
            />
          </dl>

          {view === 'dashboard' && hubs.length > 0 && (
            <HubCards summaries={summarizeByHub(hubs, scooters)} selected={hubFilter} onSelect={setHubFilter} />
          )}

          {view === 'map' && (
            <div className="fleet-map">
              <SiteMap hubs={mapHubs} scooters={mapScooters} selectedHubId={hubFilter} onSelect={setHubFilter} />
            </div>
          )}

          <div className="filters" role="group" aria-label="Filter by status">
            {FILTERS.map((option) => (
              <button
                key={option}
                type="button"
                className="filter"
                aria-pressed={filter === option}
                onClick={() => setFilter(option)}
              >
                {option === 'ALL' ? 'All' : STATUS_LABELS[option]}
                <span className="filter-count">{counts[option]}</span>
              </button>
            ))}
          </div>

        <div className="table-wrap">
          <table className="fleet-table">
            <thead>
              <tr>
                <th scope="col">Scooter</th>
                <th scope="col">Type</th>
                <th scope="col">Status</th>
                <th scope="col">Battery</th>
                <th scope="col">Hub</th>
                <th scope="col">Where</th>
                <th scope="col">Position</th>
                <th scope="col">Last seen</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {shown.map((scooter) => (
                <tr key={scooter.scooterId}>
                  <th scope="row">#{scooter.scooterId}</th>
                  <td>{scooter.type}</td>
                  <td>
                    <span className={`status status--${scooter.status.toLowerCase()}`}>
                      {STATUS_LABELS[scooter.status]}
                    </span>
                    {scooter.fault && <span className="fault">Fault</span>}
                  </td>
                  <td>
                    {scooter.battery === null ? (
                      '—'
                    ) : (
                      <span className="battery">
                        <span className="battery-bar" aria-hidden="true">
                          <span style={{ width: `${scooter.battery}%`, background: batteryColor(scooter.battery) }} />
                        </span>
                        {scooter.battery}%
                        {scooter.lowBattery && <span className="low-battery">Low</span>}
                      </span>
                    )}
                  </td>
                  <td>
                    <strong className="hub-name">{scooter.hubName ?? '—'}</strong>
                  </td>
                  <td>{where(scooter)}</td>
                  <td className="muted">
                    {scooter.lat === null || scooter.lon === null
                      ? '—'
                      : `${scooter.lat.toFixed(4)}, ${scooter.lon.toFixed(4)}`}
                  </td>
                  <td className="muted">{timeAgo(scooter.lastSeen, now)}</td>
                  <td><div className="scooter-actions">
                    <ActionButton aria-label={`State history for scooter #${scooter.scooterId}`}
                      onClick={() => manage({ kind: 'history', scooter })}>State history</ActionButton>
                    {isOperator && <>
                      <ActionButton aria-label={`Edit scooter #${scooter.scooterId}`}
                        onClick={() => manage({ kind: 'edit', scooter })}>Edit</ActionButton>
                      <ActionButton aria-label={`${scooter.status === 'MAINTENANCE' ? 'Return to available' : 'Send to maintenance'} scooter #${scooter.scooterId}`}
                        onClick={() => manage({ kind: scooter.status === 'MAINTENANCE' ? 'available' : 'maintenance', scooter })}>
                        {scooter.status === 'MAINTENANCE' ? 'Return to available' : 'Send to maintenance'}
                      </ActionButton>
                      <ActionButton aria-label={`Retire scooter #${scooter.scooterId}`}
                        onClick={() => manage({ kind: 'retire', scooter })}>Retire</ActionButton>
                    </>}
                  </div></td>
                </tr>
              ))}
            </tbody>
          </table>
          {shown.length === 0 && <p className="empty">No scooters match these filters.</p>}
        </div>
        </>
      )}
    </section>
  )
}

export default FleetPage
