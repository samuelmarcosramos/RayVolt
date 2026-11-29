import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useRide } from './useRide'
import RidePanel from './RidePanel'
import ActionButton from '../reusable/ActionButton'
import { getAvailableScooters, type AvailableScooter } from '../../api/availabilityService'
import { getHubs, type Hub } from '../../api/hubService'
import './ScooterAvailabilityPage.css'

type RequestState = 'idle' | 'loading' | 'ready' | 'error'

const SCOOTER_TYPES = ['Standard', 'Cargo', 'Patrol']

function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : 'Unexpected service error.'
}

function ScooterAvailabilityPage() {
  const ride = useRide()
  const [parameters, setParameters] = useSearchParams()
  const [hubs, setHubs] = useState<Hub[]>([])
  const [hubState, setHubState] = useState<RequestState>('loading')
  const [hubError, setHubError] = useState('')
  const selectedHubId = parameters.get('hub') ?? ''
  const selectedType = parameters.get('type') ?? ''
  const [retry, setRetry] = useState(0)
  const query = `${selectedHubId}/${selectedType}/${ride.revision}/${retry}`
  const [result, setResult] = useState<{ query: string; scooters: AvailableScooter[]; error: string }>({
    query: '', scooters: [], error: '',
  })
  const searchState = !selectedHubId ? 'idle' : result.query !== query ? 'loading' : result.error ? 'error' : 'ready'
  const scooters = result.query === query ? result.scooters : []
  const searchError = result.query === query ? result.error : ''

  useEffect(() => {
    const controller = new AbortController()
    void getHubs(controller.signal)
      .then((availableHubs) => {
        if (controller.signal.aborted) return
        setHubs(availableHubs)
        setHubState('ready')
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted && !isAbortError(error)) {
          setHubError(errorMessage(error))
          setHubState('error')
        }
      })

    return () => controller.abort()
  }, [])

  useEffect(() => { document.title = 'Find your ride | RayVolt' }, [])

  useEffect(() => {
    if (!selectedHubId) return
    const controller = new AbortController()
    void getAvailableScooters(selectedHubId, selectedType, controller.signal)
      .then(available => {
        if (!controller.signal.aborted) setResult({ query, scooters: available, error: '' })
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setResult({ query, scooters: [], error: errorMessage(error) })
      })
    return () => controller.abort()
  }, [selectedHubId, selectedType, query])

  const handleHubChange = (hubId: string) => {
    const next = new URLSearchParams(parameters)
    if (hubId) next.set('hub', hubId); else next.delete('hub')
    setParameters(next, { replace: true })
  }
  const handleTypeChange = (type: string) => {
    const next = new URLSearchParams(parameters)
    if (type) next.set('type', type); else next.delete('type')
    setParameters(next, { replace: true })
  }
  const retrySearch = () => setRetry(value => value + 1)

  return (
    <section className="availability" aria-labelledby="availability-title">
      <p className="eyebrow">Move your workplace forward</p>
      <h1 id="availability-title">Find your ride.</h1>
      <p className="intro">
        Choose a hub and find an available scooter with the range you need.
      </p>

      <RidePanel ride={ride} />
      <div className="availability-panel">
        <div className="availability-fields">
          <label className="availability-field">
            <span>Hub</span>
            <select
              aria-label="Hub"
              disabled={hubState !== 'ready' || hubs.length === 0 || !!ride.busy}
              onChange={(event) => handleHubChange(event.target.value)}
              value={selectedHubId}
            >
              <option value="">
                {hubState === 'loading' ? 'Loading hubs...' : 'Choose a hub'}
              </option>
              {hubs.map((hub) => (
                <option key={hub.id} value={hub.id}>
                  {hub.name}
                </option>
              ))}
            </select>
          </label>

          <label className="availability-field">
            <span>Scooter type</span>
            <select
              aria-label="Scooter type"
              disabled={hubState !== 'ready' || hubs.length === 0 || !!ride.busy}
              onChange={(event) => handleTypeChange(event.target.value)}
              value={selectedType}
            >
              <option value="">Any type</option>
              {SCOOTER_TYPES.map((type) => (
                <option key={type} value={type}>
                  {type}
                </option>
              ))}
            </select>
          </label>
        </div>

        <p className="availability-hint">
          Available scooters at this hub.
        </p>

        {hubState === 'loading' && (
          <p className="availability-message" role="status">Loading hubs...</p>
        )}
        {hubState === 'error' && (
          <p className="availability-message availability-error" role="alert">
            Could not load hubs: {hubError}
          </p>
        )}
        {hubState === 'ready' && hubs.length === 0 && (
          <p className="availability-message" role="status">No hubs are available yet.</p>
        )}
        {searchState === 'loading' && (
          <p className="availability-message" role="status">Finding available scooters...</p>
        )}
        {searchState === 'error' && (
          <div className="availability-error-row">
            <p className="availability-message availability-error" role="alert">
              Could not load scooters: {searchError}
            </p>
            <button className="availability-retry" onClick={retrySearch} type="button">
              Try again
            </button>
          </div>
        )}
        {searchState === 'ready' && scooters.length === 0 && (
          <p className="availability-message" role="status">
            No scooters available at this hub.
          </p>
        )}
        {searchState === 'ready' && scooters.length > 0 && (
          <ul className="availability-list" aria-label="Available scooters">
            {scooters.map((scooter) => (
              <li className="availability-scooter" key={scooter.id}>
                <div>
                  <span className="availability-scooter-id">Scooter #{scooter.id}</span>
                  <span className="availability-scooter-type">{scooter.type}</span>
                </div>
                <span className="availability-battery">
                  {scooter.batteryPercent === null ? 'Unknown' : `${scooter.batteryPercent}%`}
                </span>
                <div className="ride-actions">
                  <ActionButton disabled={ride.session !== 'ready' || !!ride.busy || !!ride.booking || !!ride.trip}
                    aria-label={`Book scooter #${scooter.id}`} pending={ride.busy === 'book'} onClick={() => { void ride.book(scooter.id) }}>Book</ActionButton>
                  <ActionButton emphasis="primary" disabled={ride.session !== 'ready' || !!ride.busy || !!ride.booking || !!ride.trip}
                    aria-label={`Start trip on scooter #${scooter.id}`} pending={ride.busy === 'start'} onClick={() => ride.requestStart(scooter.id)}>Start trip</ActionButton>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  )
}

export default ScooterAvailabilityPage
