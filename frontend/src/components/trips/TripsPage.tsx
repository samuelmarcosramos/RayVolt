import { useEffect, useState } from 'react'
import { fetchMyTrips, type TripHistoryPage, type TripChargeReason, type TripDamageStatus} from '../../api/tripHistoryService'
import ActionButton from '../reusable/ActionButton'
import './TripsPage.css'

const money = new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' })
const chargeLabels: Record<TripChargeReason, string> = {
  overtime: 'Overtime',
  'no hub': 'No hub',
  damage: 'Damage',
  speeding: 'Speeding',
}

const damageStatusLabels: Record<TripDamageStatus, string> = {
  NONE: 'No damage',
  PENDING: 'Under review',
  CONFIRMED: 'Confirmed',
  REJECTED: 'Rejected',
}

function formatDate(iso: string): string {
  return new Date(iso).toLocaleString('en-GB')
}

function formatDuration(minutes: number): string {
  const hours = Math.floor(minutes / 60)
  const remainingMinutes = minutes % 60
  return hours === 0 ? `${remainingMinutes} min` : `${hours} h ${remainingMinutes} min`
}

export default function TripsPage() {
  const [page, setPage] = useState(0)
  const [history, setHistory] = useState<TripHistoryPage | null>(null)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetchMyTrips(page, controller.signal).then(result => {
      if (!controller.signal.aborted) {
        setHistory(result)
        setError('')
      }
    }).catch(() => {
      if (!controller.signal.aborted) setError('Trips could not be loaded. Please try again.')
    })
    return () => controller.abort()
  }, [page, attempt])

  function load(nextPage: number) {
    setHistory(null)
    setError('')
    setPage(nextPage)
    setAttempt(value => value + 1)
  }

  return (
    <section className="trips-page" aria-labelledby="trips-title">
      <header className="trips-header">
        <h1 id="trips-title">My trips</h1>
        <p>Review your past rides, distance travelled, and any applied charges.</p>
      </header>

      {error ? (
        <div className="trips-error" role="alert">
          {error} <ActionButton onClick={() => load(page)}>Try again</ActionButton>
        </div>
      ) : !history ? (
        <p className="trips-state" role="status">Loading trips…</p>
      ) : history.trips.length === 0 ? (
        <p className="trips-empty">No trips yet</p>
      ) : (
        <div className="trips-list">
          {history.trips.map(trip => (
            <article key={trip.id} className="trip-card" aria-label={`Trip #${trip.id}`}>
              <div className="trip-card-top">
                <div>
                  <span className="trip-date">Started {formatDate(trip.startedAt)}</span>
                  <h2 className="trip-route">{trip.startHubName} → {trip.endHubName}</h2>
                  <span className="trip-date">Ended {formatDate(trip.endedAt)}</span>
                </div>
                <span className="trip-total">{money.format(trip.totalCharged)}</span>
              </div>

              <dl className="trip-metrics">
                <div><dt>Duration</dt><dd>{formatDuration(trip.durationMinutes)}</dd></div>
                <div><dt>Distance</dt><dd>{trip.kmRidden.toFixed(2)} km</dd></div>
                <div><dt>Scooter</dt><dd>#{trip.scooterId}</dd></div>
                <div><dt>Damage</dt><dd>{damageStatusLabels[trip.damageStatus]}</dd></div>
              </dl>

              <div className="trip-charges">
                <h3>Charges</h3>
                {trip.charges.length === 0 ? (
                  <p className="no-charges">No charges applied</p>
                ) : (
                  <ul className="charges-list">
                    {trip.charges.map((charge, index) => (
                      <li key={`${trip.id}-${charge.reason}-${index}`} className="charge-item">
                        <span className="charge-reason">{chargeLabels[charge.reason]}</span>
                        {charge.detail && <span className="charge-detail">({charge.detail})</span>}
                        <span className="charge-amount">{money.format(charge.amount)}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </article>
          ))}
        </div>
      )}

      {history && (
        <nav className="trips-pagination" aria-label="Trip history pages">
          <ActionButton disabled={page === 0} onClick={() => load(page - 1)}>Previous</ActionButton>
          <span>Page {page + 1}</span>
          <ActionButton disabled={!history.hasNext} onClick={() => load(page + 1)}>Next</ActionButton>
        </nav>
      )}
    </section>
  )
}
