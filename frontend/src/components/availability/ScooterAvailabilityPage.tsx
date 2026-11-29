import { useEffect, useMemo, useState } from 'react'
import { getAvailableScooters, type AvailableScooter } from '../../api/availabilityService'
import { getHubs, type Hub } from '../../api/hubService'
import { batteryColor } from '../../utils/fleet'
import SiteMap, { type MapHub } from '../reusable/SiteMap'
import './ScooterAvailabilityPage.css'

const TYPE_FILTERS = ['All', 'Standard', 'Cargo', 'Patrol']

function isOfType(scooter: AvailableScooter, type: string) {
  return type === 'All' || scooter.type.toLowerCase() === type.toLowerCase()
}

function ScooterAvailabilityPage() {
  const [hubs, setHubs] = useState<Hub[]>([])
  const [scooters, setScooters] = useState<AvailableScooter[]>([])
  const [loadError, setLoadError] = useState(false)
  const [selectedType, setSelectedType] = useState('All')
  const [selectedHubId, setSelectedHubId] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([getHubs(controller.signal), getAvailableScooters(controller.signal)])
      .then(([loadedHubs, loadedScooters]) => {
        setHubs(loadedHubs)
        setScooters(loadedScooters)
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true)
      })
    return () => controller.abort()
  }, [])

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
                    <button className="ride-book" type="button" disabled>
                      Book
                    </button>
                  </li>
                )
              })}
            </ul>
          )}
        </>
      )}
      <p className="ride-panel-note">
        Only scooters with at least 10% battery are shown.
      </p>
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
          {TYPE_FILTERS.map((type) => (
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

      {loadError && (
        <p className="error-message" role="alert">
          Could not load the hubs and scooters. Try again later.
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
