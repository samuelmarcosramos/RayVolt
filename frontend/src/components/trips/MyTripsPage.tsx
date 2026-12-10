import { useEffect, useState } from 'react'
import { fetchMyTrips, type TripHistoryItem } from '../../api/tripHistoryService'
import './MyTripsPage.css'

function formatDate(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  return date.toLocaleString(undefined, {
    year: 'numeric',
    month: 'short',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  })
}

function formatEur(amount: number): string {
  return `${Number(amount).toFixed(2)} EUR`
}

function MyTripsPage() {
  const [trips, setTrips] = useState<TripHistoryItem[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    setLoading(true)
    fetchMyTrips()
      .then(data => {
        if (!active) return
        setTrips(data)
        setError(null)
      })
      .catch(err => {
        if (!active) return
        setError(err instanceof Error ? err.message : 'Could not load your trips.')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [])

  return (
    <section className="trips-page" aria-labelledby="my-trips-heading">
      <header className="trips-header">
        <h1 id="my-trips-heading">My trips</h1>
        <p className="trips-subtitle">
          Review your past rides, distance travelled, and any applied charges.
        </p>
      </header>

      {loading && <p className="trips-state">Loading trips...</p>}

      {!loading && error && (
        <div className="trips-error" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && trips.length === 0 && (
        <div className="trips-empty">
          <p>No trips yet</p>
        </div>
      )}

      {!loading && !error && trips.length > 0 && (
        <div className="trips-list">
          {trips.map(trip => (
            <article key={trip.id} className="trip-card" aria-label={`Trip #${trip.id}`}>
              <div className="trip-card-top">
                <div>
                  <span className="trip-date">{formatDate(trip.startedAt)}</span>
                  <h2 className="trip-route">
                    {trip.startHubName} &rarr; {trip.endHubName}
                  </h2>
                </div>
                <span className={`trip-total ${trip.totalCharged > 0 ? 'has-charge' : ''}`}>
                  {trip.totalCharged > 0 ? formatEur(trip.totalCharged) : '0.00 EUR'}
                </span>
              </div>

              <dl className="trip-metrics">
                <div>
                  <dt>Duration</dt>
                  <dd>{trip.durationMinutes} min</dd>
                </div>
                <div>
                  <dt>Distance</dt>
                  <dd>{trip.kmRidden.toFixed(2)} km</dd>
                </div>
                <div>
                  <dt>Scooter</dt>
                  <dd>#{trip.scooterId}</dd>
                </div>
              </dl>

              <div className="trip-charges">
                <h3>Charges</h3>
                {trip.charges.length === 0 ? (
                  <p className="no-charges">No charges applied</p>
                ) : (
                  <ul className="charges-list">
                    {trip.charges.map((charge, idx) => (
                      <li key={`${trip.id}-${charge.reason}-${idx}`} className="charge-item">
                        <span className="charge-reason">{charge.reason}</span>
                        {charge.detail && <span className="charge-detail">({charge.detail})</span>}
                        <span className="charge-amount">{formatEur(charge.amount)}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </section>
  )
}

export default MyTripsPage