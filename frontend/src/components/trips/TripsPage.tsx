import { useEffect, useState } from 'react'
import { getTripHistory, type Trip, type TripHistory } from '../../api/rideService'
import ActionButton from '../reusable/ActionButton'
import './TripsPage.css'

const money = new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' })
const speed = new Intl.NumberFormat('en-GB', { maximumFractionDigits: 1 })

function speedingText(trip: Trip) {
  if (trip.speedingCharges.length === 0) return 'None'
  return trip.speedingCharges.map(charge => `${money.format(charge.amount)} in ${charge.zoneName}, `
    + `${speed.format(charge.speedKmh)} km/h (limit ${charge.limitKmh} km/h)`).join('; ')
}
export default function TripsPage() {
  const [page, setPage] = useState(0)
  const [history, setHistory] = useState<TripHistory | null>(null)
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    getTripHistory(page, controller.signal).then(result => {
      if (!controller.signal.aborted) setHistory(result)
    }).catch(() => {
      if (!controller.signal.aborted) setError('Trips could not be loaded. Please try again.')
    })
    return () => controller.abort()
  }, [page, attempt])
  function load(next: number) { setHistory(null); setError(''); setPage(next); setAttempt(value => value + 1) }
  return <section className="trips-page" aria-labelledby="trips-title">
    <h1 id="trips-title">Your trips</h1>
    <p>Completed trips and their saved charges. Each started minute after the grace period is charged.</p>
    {error ? <div role="alert">{error} <ActionButton onClick={() => load(page)}>Try again</ActionButton></div>
      : !history ? <p role="status">Loading trips…</p>
      : <>
        {history.trips.length === 0 ? <p>No completed trips.</p> : <div className="trips-table">
          <table><caption>Completed trips</caption><thead><tr>
            <th scope="col">Trip</th><th scope="col">Started</th><th scope="col">Ended</th>
            <th scope="col">Extra minutes</th><th scope="col">Overtime charge</th><th scope="col">Outside-hub charge</th>
            <th scope="col">Speeding charges</th>
          </tr></thead><tbody>{history.trips.map(trip => <tr key={trip.id}>
            <th scope="row">#{trip.id}</th><td>{new Date(trip.startedAt).toLocaleString('en-GB')}</td>
            <td>{trip.endedAt && new Date(trip.endedAt).toLocaleString('en-GB')}</td>
            <td>{trip.overtimeMinutes} min</td><td>{money.format(trip.overtimeCharge ?? 0)}</td><td>{money.format(trip.noHubCharge ?? 0)}</td>
            <td>{speedingText(trip)}</td>
          </tr>)}</tbody></table>
        </div>}
        <nav aria-label="Trip history pages">
          <ActionButton disabled={page === 0} onClick={() => load(page - 1)}>Previous</ActionButton>
          <span>Page {page + 1}</span>
          <ActionButton disabled={!history.hasNext} onClick={() => load(page + 1)}>Next</ActionButton>
        </nav>
      </>}
  </section>
}
