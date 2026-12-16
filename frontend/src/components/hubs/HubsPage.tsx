import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { authFetch } from '../../api/http'
import { getHubs, type Hub } from '../../api/hubService'
import { getScooterStates } from '../../api/scooterService'
import Card from '../reusable/Card'
import { formProblem } from '../../utils/formCheck'
import { SCOOTER_TYPES, type ScooterType } from '../../utils/scooterTypes'
import './HubsPage.css'

type Counts = Record<number, Record<ScooterType, number>>

function typeOf(raw: string): ScooterType | null {
  const name = raw.charAt(0).toUpperCase() + raw.slice(1).toLowerCase()
  return (SCOOTER_TYPES as string[]).includes(name) ? (name as ScooterType) : null
}

export default function HubsPage() {
  const [hubs, setHubs] = useState<Hub[]>([])
  const [editing, setEditing] = useState<Hub | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')
  const [counts, setCounts] = useState<Counts>({})
  const [formOpen, setFormOpen] = useState(false)

  function openForm(hub: Hub | null) {
    setEditing(hub)
    setFormOpen(true)
    setMessage('')
    setError('')
    requestAnimationFrame(() => {
      const smooth = !window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
      document.getElementById('hub-form-title')?.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto', block: 'center' })
      document.querySelector<HTMLInputElement>('.hub-form input[name="name"]')?.focus({ preventScroll: true })
    })
  }

  function closeForm() {
    setEditing(null)
    setFormOpen(false)
    setError('')
  }

  useEffect(() => {
    const controller = new AbortController()
    getHubs(controller.signal)
      .then(setHubs)
      .catch(error => { if (!controller.signal.aborted) setError(error.message) })
      .finally(() => { if (!controller.signal.aborted) setLoading(false) })
    getScooterStates(controller.signal)
      .then(scooters => {
        const next: Counts = {}
        for (const scooter of scooters) {
          const type = typeOf(scooter.type)
          if (scooter.hubId == null || !type) continue
          next[scooter.hubId] ??= { Standard: 0, Cargo: 0, Patrol: 0 }
          next[scooter.hubId][type] += 1
        }
        setCounts(next)
      })
      .catch(() => {})
    return () => controller.abort()
  }, [])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const problem = formProblem(form)
    if (problem) {
      setMessage('')
      setError(problem)
      return
    }
    const data = new FormData(form)
    setSaving(true)
    setError('')
    setMessage('')
    try {
      const response = await authFetch(editing ? `/api/hubs/${editing.id}` : '/api/hubs', {
        method: editing ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name: data.get('name'), department: data.get('department'),
          capacity: Number(data.get('capacity')), lat: Number(data.get('lat')), lon: Number(data.get('lon')) }),
      })
      const body = await response.json()
      if (!response.ok) throw new Error(body.detail || 'Could not save the hub.')
      setHubs(current => [...current.filter(hub => hub.id !== body.id), body].sort((a, b) => a.name.localeCompare(b.name)))
      setEditing(null)
      setFormOpen(false)
      form.reset()
      setMessage('Hub saved.')
    } catch (error) {
      setError(error instanceof Error ? error.message : 'Could not save the hub.')
    } finally {
      setSaving(false)
    }
  }

  return <section className="hubs" aria-labelledby="hubs-title">
    <header className="hubs-header">
      <div>
        <h1 id="hubs-title">Hubs</h1>
        <p className="hubs-lead">Where the scooters park and charge, and what is parked there now.</p>
      </div>
    </header>
    {loading && <p role="status">Loading hubs...</p>}
    {error && !formOpen && <p role="alert" className="error-message">{error}</p>}
    {message && <p role="status" className="hubs-message">{message}</p>}
    {!loading && hubs.length === 0 && !error && <p>No hubs yet.</p>}
    <ul className="hub-grid">{hubs.map(hub => {
      const parked = counts[hub.id] ?? { Standard: 0, Cargo: 0, Patrol: 0 }
      const total = parked.Standard + parked.Cargo + parked.Patrol
      const fill = hub.capacity > 0 ? Math.min(100, (total / hub.capacity) * 100) : 0
      return <Card as="li" key={hub.id} interactive selected={editing?.id === hub.id} className="hub-tile">
        <div className="hub-tile-head">
          <div>
            <strong className="hub-tile-name" title={hub.name}>{hub.name}</strong>
            <p className="hub-tile-meta">{hub.department} · <span className="hub-tile-capacity">Capacity: {hub.capacity}</span></p>
          </div>
          <button type="button" className="hub-edit" disabled={saving} aria-label={`Edit ${hub.name}`} onClick={() => openForm(hub)}>Edit</button>
        </div>
        <div className="hub-load" aria-label={`${total} of ${hub.capacity} spots used`}>
          <span className="hub-load-bar"><span style={{ width: `${fill}%` }} /></span>
          <span className="hub-load-text">{total}/{hub.capacity}</span>
        </div>
        <p className="hub-types">{SCOOTER_TYPES.map(type => <span key={type} className={parked[type] === 0 ? 'hub-type hub-type--none' : 'hub-type'}>
          <strong>{parked[type]}</strong> {type}
        </span>)}</p>
        <small className="hub-tile-where">Location: {hub.lat ?? 'Unknown'}, {hub.lon ?? 'Unknown'}</small>
      </Card>
    })}
      {!formOpen && <li className="hub-add-slot">
        <button type="button" className="hub-add" onClick={() => openForm(null)}>
          <span className="hub-add-plus" aria-hidden="true"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14" /></svg></span>
          <span>Add hub</span>
        </button>
      </li>}
    </ul>
    {formOpen && <Card as="section" className="hub-form-card">
      <form key={editing?.id ?? 'new'} onSubmit={save} noValidate className="hub-form" aria-labelledby="hub-form-title">
        <header className="hub-form-head">
          <div>
            <h2 id="hub-form-title">{editing ? `Edit ${editing.name}` : 'New hub'}</h2>
            <p>{editing ? 'Change the details and save.' : 'A place where scooters park and charge.'}</p>
          </div>
          <button type="button" className="hub-form-close" aria-label="Close" onClick={closeForm}><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" /></svg></button>
        </header>

        <fieldset>
          <legend>Details</legend>
          <div className="hub-form-row">
            <label>Name<input name="name" required maxLength={120} placeholder="e.g. North Gate" defaultValue={editing?.name ?? ''} /></label>
            <label>Department<input name="department" required maxLength={120} placeholder="e.g. Logistics" defaultValue={editing?.department ?? ''} /></label>
          </div>
        </fieldset>

        <fieldset>
          <legend>Space</legend>
          <label className="hub-form-capacity">Capacity
            <span className="hub-form-suffix"><input name="capacity" type="number" required min={1} step={1} defaultValue={editing?.capacity ?? 10} /><span>scooters</span></span>
          </label>
        </fieldset>

        <fieldset>
          <legend>Location</legend>
          <div className="hub-form-row">
            <label>Latitude<input name="lat" type="number" required min={-90} max={90} step="any" placeholder="40.6080" defaultValue={editing?.lat ?? ''} /></label>
            <label>Longitude<input name="lon" type="number" required min={-180} max={180} step="any" placeholder="-8.7170" defaultValue={editing?.lon ?? ''} /></label>
          </div>
        </fieldset>

        {error && <p role="alert" className="error-message">{error}</p>}

        <footer className="hub-form-actions">
          <button disabled={saving} type="button" onClick={closeForm}>Cancel</button>
          <button className="hub-save" disabled={saving || loading} type="submit">{saving ? 'Saving...' : 'Save hub'}</button>
        </footer>
      </form>
    </Card>}
  </section>
}
