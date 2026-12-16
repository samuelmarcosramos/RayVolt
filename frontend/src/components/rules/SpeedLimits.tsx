import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { listSpeedZones, MAX_SPEED_LIMIT, MIN_SPEED_LIMIT, saveSpeedLimit } from '../../api/speedZoneService'
import type { SpeedZone } from '../../api/speedZoneService'
import { formProblem } from '../../utils/formCheck'
import Card from '../reusable/Card'
import ActionButton from '../reusable/ActionButton'
import Dialog from '../reusable/Dialog'
import SiteMap from '../reusable/SiteMap'

/** Speed limit of each fixed zone of the site: one card per zone, edited in a dialog, and shown on the map. */
export default function SpeedLimits() {
  const [zones, setZones] = useState<SpeedZone[] | null>(null)
  const [loadError, setLoadError] = useState('')
  const [editing, setEditing] = useState<SpeedZone | null>(null)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [pending, setPending] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    listSpeedZones(controller.signal).then(setZones).catch(() => {
      if (!controller.signal.aborted) setLoadError('Could not load the speed zones. Try again.')
    })
    return () => controller.abort()
  }, [])

  function open(zone: SpeedZone) {
    setDraft(String(zone.speedLimitKmh))
    setError('')
    setMessage('')
    setEditing(zone)
  }

  function close() {
    if (!pending) setEditing(null)
  }

  async function save(event: FormEvent<HTMLFormElement>, zone: SpeedZone) {
    event.preventDefault()
    if (pending) return
    const problem = formProblem(event.currentTarget)
    if (problem) { setError(problem); return }
    setPending(true)
    setError('')
    try {
      const saved = await saveSpeedLimit(zone.id, Number(draft))
      setZones(current => current?.map(item => item.id === saved.id ? saved : item) ?? null)
      setMessage(`Speed limit of ${saved.name} saved: ${saved.speedLimitKmh} km/h.`)
      setEditing(null)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the speed limit. Try again.')
    } finally {
      setPending(false)
    }
  }

  return <>
    <h2 className="rules-section">Speed limits per zone</h2>
    <p className="rules-hint">Riders going faster than the limit inside a zone are charged the speeding fee,
      at most once per zone in each trip. Limits go from {MIN_SPEED_LIMIT} to {MAX_SPEED_LIMIT} km/h.</p>
    {loadError && <p role="alert">{loadError}</p>}
    {!zones && !loadError && <p role="status">Loading speed zones…</p>}
    {message && !editing && <p role="status" className="rules-message">{message}</p>}
    {zones && <>
      <Card className="rules-zones-map">
        <SiteMap hubs={[]} selectedHubId={null} onSelect={() => undefined} zones={zones.map(zone => ({
          id: zone.id, name: zone.name, lat: zone.lat, lon: zone.lon, radiusMeters: zone.radiusMeters,
          label: `${zone.name} · ${zone.speedLimitKmh} km/h`,
        }))} />
      </Card>
      <ul className="rules-grid" aria-label="Speed limits per zone">
        {zones.map(zone => <li key={zone.id}>
          <Card className="rules-rule">
            <h3>{zone.name}</h3>
            <p className="rules-value">{zone.speedLimitKmh} km/h</p>
            <ActionButton aria-label={`Edit speed limit for ${zone.name}`} onClick={() => open(zone)}>Edit</ActionButton>
          </Card>
        </li>)}
      </ul>
    </>}

    <Dialog open={editing !== null} busy={pending} onClose={close}
      title={editing ? `Edit speed limit for ${editing.name}` : 'Edit speed limit'}>
      {editing && <form noValidate className="rules-dialog" onSubmit={event => save(event, editing)}>
        <label>
          <span>Speed limit (km/h)</span>
          <input data-autofocus name="speed limit" type="number" min={MIN_SPEED_LIMIT} max={MAX_SPEED_LIMIT} step="1"
            required value={draft} onChange={event => setDraft(event.target.value)} />
        </label>
        {error && <p role="alert">{error}</p>}
        <div className="dialog-actions">
          <ActionButton disabled={pending} onClick={close}>Cancel</ActionButton>
          <ActionButton type="submit" emphasis="primary" pending={pending}>{pending ? 'Saving…' : 'Save'}</ActionButton>
        </div>
      </form>}
    </Dialog>
  </>
}
