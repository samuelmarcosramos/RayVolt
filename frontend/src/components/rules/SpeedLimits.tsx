import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { listSpeedZones, MAX_SPEED_LIMIT, MIN_SPEED_LIMIT, saveSpeedLimit } from '../../api/speedZoneService'
import type { SpeedZone } from '../../api/speedZoneService'
import Card from '../reusable/Card'
import ActionButton from '../reusable/ActionButton'
import SiteMap from '../reusable/SiteMap'

const RANGE = `Speed limit must be between ${MIN_SPEED_LIMIT} and ${MAX_SPEED_LIMIT} km/h.`

/** The rule broken by a speed limit input, or null when the value can be saved. */
function limitProblem(input: HTMLInputElement): string | null {
  const { validity } = input
  if (validity.valueMissing || validity.badInput) return 'Fill in the speed limit.'
  if (validity.rangeUnderflow || validity.rangeOverflow) return RANGE
  if (validity.stepMismatch) return 'Speed limit must be a whole number of km/h.'
  return null
}

/** Speed limit of each fixed zone of the site, shown on the map and saved one zone at a time. */
export default function SpeedLimits() {
  const [zones, setZones] = useState<SpeedZone[] | null>(null)
  const [draft, setDraft] = useState<Partial<Record<number, string>>>({})
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [pending, setPending] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    listSpeedZones(controller.signal).then(setZones).catch(() => {
      if (!controller.signal.aborted) setError('Could not load the speed zones. Try again.')
    })
    return () => controller.abort()
  }, [])

  const value = (zone: SpeedZone) => draft[zone.id] ?? String(zone.speedLimitKmh)

  async function save(event: FormEvent<HTMLFormElement>, zone: SpeedZone) {
    event.preventDefault()
    const input = event.currentTarget.elements.namedItem('limit') as HTMLInputElement
    const problem = limitProblem(input)
    setMessage('')
    if (problem) {
      input.focus()
      setError(problem)
      return
    }
    setPending(zone.id)
    setError('')
    try {
      const saved = await saveSpeedLimit(zone.id, Number(value(zone)))
      setZones(current => current?.map(item => item.id === saved.id ? saved : item) ?? null)
      setDraft(current => {
        const next = { ...current }
        delete next[zone.id]
        return next
      })
      setMessage(`Speed limit of ${saved.name} saved: ${saved.speedLimitKmh} km/h.`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the speed limit. Try again.')
    } finally {
      setPending(null)
    }
  }

  return <>
    <h2 className="rules-section">Speed limits per zone</h2>
    <Card className="rules-zones">
    <p className="rules-hint">Riders going faster than the limit inside a zone are charged the speeding fee,
      at most once per zone in each trip. Limits go from {MIN_SPEED_LIMIT} to {MAX_SPEED_LIMIT} km/h.</p>
    {error && <p role="alert">{error}</p>}
    {!zones && !error && <p role="status">Loading speed zones…</p>}
    {zones && <>
      <SiteMap hubs={[]} selectedHubId={null} onSelect={() => undefined} zones={zones.map(zone => ({
        id: zone.id, name: zone.name, lat: zone.lat, lon: zone.lon, radiusMeters: zone.radiusMeters,
        label: `${zone.name} · ${zone.speedLimitKmh} km/h`,
      }))} />
      <ul className="rules-zones-list" aria-label="Speed limits per zone">{zones.map(zone =>
        <li key={zone.id}>
          <h3>{zone.name}</h3>
          <form noValidate onSubmit={event => save(event, zone)}>
            <label>
              <span>Speed limit</span>
              <span className="rules-unit">
                <input name="limit" type="number" min={MIN_SPEED_LIMIT} max={MAX_SPEED_LIMIT} step="1" required
                  aria-label={`Speed limit for ${zone.name} (km/h)`} value={value(zone)} disabled={pending !== null}
                  onChange={event => setDraft(current => ({ ...current, [zone.id]: event.target.value }))} /> km/h
              </span>
            </label>
            <ActionButton type="submit" pending={pending === zone.id}
              disabled={value(zone) === String(zone.speedLimitKmh)}
              aria-label={`Save speed limit for ${zone.name}`}>Save</ActionButton>
          </form>
        </li>)}
      </ul>
    </>}
    {message && <p role="status">{message}</p>}
    </Card>
  </>
}
