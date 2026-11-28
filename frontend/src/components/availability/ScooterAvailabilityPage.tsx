import { useMemo, useState } from 'react'
import { batteryColor } from '../../utils/fleet'
import SiteMap, { type MapHub } from './SiteMap'
import {
  MOCK_AVAILABLE_SCOOTERS,
  MOCK_HUBS,
  MOCK_MINIMUM_BATTERY_PERCENT,
  MOCK_SCOOTER_TYPES,
} from './mockData'
import './ScooterAvailabilityPage.css'

const TYPE_FILTERS = ['All', ...MOCK_SCOOTER_TYPES]

function ScooterAvailabilityPage() {
  const [selectedType, setSelectedType] = useState('All')
  const [selectedHubId, setSelectedHubId] = useState<number | null>(null)

  const scootersOfType = useMemo(
    () =>
      selectedType === 'All'
        ? MOCK_AVAILABLE_SCOOTERS
        : MOCK_AVAILABLE_SCOOTERS.filter((scooter) => scooter.type === selectedType),
    [selectedType],
  )

  const mapHubs: MapHub[] = useMemo(
    () =>
      MOCK_HUBS.map((hub) => ({
        ...hub,
        available: scootersOfType.filter((scooter) => scooter.hubId === hub.id).length,
      })),
    [scootersOfType],
  )

  const selectedHub = MOCK_HUBS.find((hub) => hub.id === selectedHubId) ?? null
  const hubScooters = scootersOfType.filter((scooter) => scooter.hubId === selectedHubId)

  const typeCount = (type: string) =>
    type === 'All'
      ? MOCK_AVAILABLE_SCOOTERS.length
      : MOCK_AVAILABLE_SCOOTERS.filter((scooter) => scooter.type === type).length

  return (
    <section className="availability" aria-labelledby="availability-title">
      <p className="eyebrow">Move your workplace forward</p>
      <h1 id="availability-title">Find your ride.</h1>
      <p className="intro">Pick a hub on the map to see the scooters you can ride from there.</p>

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

      <div className="ride-layout">
        <SiteMap hubs={mapHubs} selectedHubId={selectedHubId} onSelect={setSelectedHubId} />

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
                          <span className="ride-scooter-id">Scooter #{scooter.id}</span>
                          <span className="ride-scooter-type">{scooter.type}</span>
                        </div>
                        <span className="ride-battery">
                          <span className="ride-battery-bar" aria-hidden="true">
                            <span style={{ width: `${battery}%`, background: batteryColor(battery) }} />
                          </span>
                          {battery}%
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
            Only scooters with at least {MOCK_MINIMUM_BATTERY_PERCENT}% battery are shown.
          </p>
        </aside>
      </div>
    </section>
  )
}

export default ScooterAvailabilityPage
