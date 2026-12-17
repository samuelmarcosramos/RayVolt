import { useEffect, useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useRide } from './useRide'
import RidePanel from './RidePanel'
import ActionButton from '../reusable/ActionButton'
import { getAvailableScooters, type AvailableScooter } from '../../api/availabilityService'
import { getHubs, type Hub } from '../../api/hubService'
import { batteryColor } from '../../utils/fleet'
import SiteMap, { type MapHub } from '../reusable/SiteMap'
import { SCOOTER_TYPES } from '../../utils/scooterTypes'
import { getWallet, type WalletSummary } from '../../api/walletService'
import './ScooterAvailabilityPage.css'

const currency = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' })

function isOfType(scooter: AvailableScooter, type: string) {
  return type === 'All' || scooter.type.toLowerCase() === type.toLowerCase()
}

function ScooterAvailabilityPage() {
  const [hubs, setHubs] = useState<Hub[]>([])
  const [scooters, setScooters] = useState<AvailableScooter[]>([])
  const [wallet, setWallet] = useState<WalletSummary | null>(null)
  const [loadError, setLoadError] = useState(false)
  const ride = useRide()
  const [parameters, setParameters] = useSearchParams()
  const allowedTypes = ride.terms?.allowedTypes
  const typeFilters = useMemo(() => {
    const types = allowedTypes ? SCOOTER_TYPES.filter((type) => allowedTypes.includes(type.toLowerCase())) : SCOOTER_TYPES
    return types.length > 1 ? ['All', ...types] : [...types]
  }, [allowedTypes])
  const requestedType = parameters.get('type') || 'All'
  const selectedType = typeFilters.includes(requestedType) ? requestedType : typeFilters[0]
  const hubParameter = parameters.get('hub')
  const selectedHubId = hubParameter ? Number(hubParameter) : null
  const [retry, setRetry] = useState(0)
  const [loading, setLoading] = useState(true)
  const setSelectedHubId = (id: number | null) => {
    const next = new URLSearchParams(parameters)
    if (id === null) next.delete('hub'); else next.set('hub', String(id))
    setParameters(next, { replace: true })
  }
  const setSelectedType = (type: string) => {
    const next = new URLSearchParams(parameters)
    if (type === 'All') next.delete('type'); else next.set('type', type)
    setParameters(next, { replace: true })
  }

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([getHubs(controller.signal), getAvailableScooters(controller.signal), getWallet(controller.signal).catch(() => null)])
      .then(([loadedHubs, loadedScooters, loadedWallet]) => {
        if (controller.signal.aborted) return
        setLoadError(false)
        setLoading(false)
        setHubs(loadedHubs)
        setScooters(loadedScooters)
        setWallet(loadedWallet)
      })
      .catch(() => {
        if (!controller.signal.aborted) { setLoadError(true); setLoading(false) }
      })
    return () => controller.abort()
  }, [ride.revision, retry])

  const pendingCharge = wallet?.pendingCharge ?? 0
  const hasPendingCharge = pendingCharge > 0

  const scootersOfType = useMemo(
    () => scooters.filter((scooter) => isOfType(scooter, selectedType)),
    [scooters, selectedType],
  )

  const mapHubs: MapHub[] = useMemo(
    () =>
      hubs.flatMap((hub) =>
        {
          if (hub.lat === null || hub.lon === null) return []
          const count = scootersOfType.filter((scooter) => scooter.hubId === hub.id).length
          return [
            {
              id: hub.id,
              name: hub.name,
              lat: hub.lat,
              lon: hub.lon,
              count,
              countLabel: `${count} available ${count === 1 ? 'scooter' : 'scooters'}`,
            },
          ]
        },
      ),
    [hubs, scootersOfType],
  )

  const selectedHub = hubs.find((hub) => hub.id === selectedHubId) ?? null
  const hubScooters = scootersOfType.filter((scooter) => scooter.hubId === selectedHubId)

  const typeCount = (type: string) => scooters.filter((scooter) => isOfType(scooter, type)).length

  const panel = (
    <aside className="ride-panel" aria-live="polite">
      {selectedHub === null ? (
        <div className="ride-panel-hint">
          <h2>Choose a hub</h2>
          <p>Tap a hub on the map to see its available scooters.</p>
        </div>
      ) : (
        <>
          <header className="ride-panel-header">
            <h2>{selectedHub.name}</h2>
            <span className="ride-panel-count">
              {hubScooters.length} available
              {selectedType === 'All' ? '' : ` · ${selectedType}`}
            </span>
          </header>
          {hubScooters.length === 0 ? (
            <p className="ride-panel-empty">No scooters of this type here right now.</p>
          ) : (
            <ul className="ride-list" aria-label={`Available scooters at ${selectedHub.name}`}>
              {hubScooters.map((scooter) => {
                const battery = scooter.batteryPercent ?? 0
                return (
                  <li className="ride-scooter" key={scooter.id}>
                    <div className="ride-scooter-info">
                      <span className="ride-scooter-id">#{scooter.id}</span>
                      <span className="ride-scooter-type">{scooter.type}</span>
                    </div>
                    <span className="ride-battery">
                      <span className="ride-battery-bar" aria-hidden="true">
                        <span style={{ width: `${battery}%`, background: batteryColor(battery) }} />
                      </span>
                      {scooter.batteryPercent === null ? 'Unknown' : `${battery}%`}
                    </span>
                    <div className="ride-actions">
                      <ActionButton disabled={ride.session !== 'ready' || !!ride.busy || !!ride.booking || !!ride.trip || loadError}
                        aria-label={`Book scooter #${scooter.id}`} pending={ride.busy === 'book'}
                        onClick={() => { void ride.book(scooter.id) }}>Book</ActionButton>
                      <ActionButton emphasis="primary" disabled={ride.session !== 'ready' || !!ride.busy || !!ride.booking || !!ride.trip || loadError || hasPendingCharge}
                        aria-label={`Start trip on scooter #${scooter.id}`} pending={ride.busy === 'start'}
                        onClick={() => ride.requestStart(scooter.id)}>Start trip</ActionButton>
                    </div>
                  </li>
                )
              })}
            </ul>
          )}
        </>
      )}
      {ride.terms && <p className="ride-panel-note">
        Only scooters with at least {ride.terms.minimumBattery}% battery are shown.
      </p>}
    </aside>
  )

  return (
    <section className="availability" aria-labelledby="availability-title">
      <header className="ride-header">
        <div className="ride-heading">
          <p className="eyebrow">Move your workplace forward</p>
          <h1 id="availability-title">Find your ride.</h1>
          <p className="intro">Pick a hub on the map to see the scooters you can ride from there.</p>
        </div>

        <div className="ride-filters" role="group" aria-label="Filter by scooter type">
          {typeFilters.map((type) => (
            <button
              key={type}
              type="button"
              className="ride-filter"
              aria-pressed={selectedType === type}
              onClick={() => setSelectedType(type)}
            >
              {type}
              <span className="ride-filter-count">{typeCount(type)}</span>
            </button>
          ))}
        </div>
      </header>

      {hasPendingCharge && (
        <p className="error-message" role="alert" data-testid="pending-charge-banner">
          Pending penalty charge: {currency.format(pendingCharge)}. You cannot start a new trip until it is paid.{' '}
          <Link to="/wallet">Top up company card</Link>
        </p>
      )}

      <RidePanel ride={ride} startBlocked={hasPendingCharge} />
      {loading && <p role="status">Loading hubs and scooters...</p>}
      {loadError && (
        <p className="error-message" role="alert">
          Could not load the hubs and scooters.
          <button type="button" onClick={() => setRetry(value => value + 1)}>Try again</button>
        </p>
      )}

      <div className="ride-layout">
        <SiteMap hubs={mapHubs} selectedHubId={selectedHubId} onSelect={setSelectedHubId} />
        {panel}
      </div>
    </section>
  )
}

export default ScooterAvailabilityPage
