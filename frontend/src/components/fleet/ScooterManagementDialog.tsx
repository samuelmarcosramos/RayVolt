import { useEffect, useState, type FormEvent } from 'react'
import type { Hub } from '../../api/hubService'
import { changeScooterStatus, getScooterHistory, retireScooter, saveScooter,
  type ScooterChange, type ScooterRecord } from '../../api/scooterService'
import { STATUS_LABELS, type ScooterLive } from '../../utils/fleet'
import ActionButton from '../reusable/ActionButton'
import Dialog from '../reusable/Dialog'
import Select from '../reusable/Select'

export type ScooterAction = { kind: 'add' } | {
  kind: 'edit' | 'retire' | 'history' | 'maintenance' | 'available'
  scooter: ScooterLive
}

type Props = {
  action: ScooterAction
  hubs: Hub[]
  onClose: () => void
  onSaved: (scooter: ScooterRecord) => void
}

const TITLES = { add: 'Add scooter', edit: 'Edit scooter', retire: 'Retire scooter', history: 'State history',
  maintenance: 'Send to maintenance', available: 'Return to available' }
const CAUSES = { USER: 'User', OPERATOR: 'Operator', TICKET: 'Ticket', TELEMETRY: 'Telemetry', SYSTEM: 'System' }

export default function ScooterManagementDialog({ action, hubs, onClose, onSaved }: Props) {
  const scooter = action.kind === 'add' ? null : action.scooter
  const [type, setType] = useState(scooter?.type ?? 'Standard')
  const [hub, setHub] = useState(String(scooter?.hubId ?? ''))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [history, setHistory] = useState<ScooterChange[] | null>(null)
  const [attempt, setAttempt] = useState(0)
  const editing = action.kind === 'add' || action.kind === 'edit'
  const title = TITLES[action.kind] + (scooter ? ` #${scooter.scooterId}` : '')

  useEffect(() => {
    if (action.kind !== 'history') return
    const controller = new AbortController()
    getScooterHistory(action.scooter.scooterId, controller.signal).then(setHistory).catch((failure: unknown) => {
      if (!controller.signal.aborted) setError(failure instanceof Error ? failure.message : 'Could not load the history.')
    })
    return () => controller.abort()
  }, [action, attempt])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setError('')
    if (editing && !hub) { setError('Choose the hub.'); return }
    setBusy(true)
    try {
      let saved: ScooterRecord
      if (editing) saved = await saveScooter(scooter?.scooterId ?? null, type, Number(hub))
      else if (scooter && action.kind === 'retire') {
        await retireScooter(scooter.scooterId)
        saved = { id: scooter.scooterId, type: scooter.type, hubId: scooter.hubId, status: 'RETIRED' }
      } else if (scooter && (action.kind === 'maintenance' || action.kind === 'available')) {
        saved = await changeScooterStatus(scooter.scooterId, action.kind === 'maintenance' ? 'MAINTENANCE' : 'AVAILABLE')
      } else return
      onSaved(saved)
      onClose()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Could not save the scooter.')
    } finally { setBusy(false) }
  }

  return <Dialog open title={title} busy={busy} onClose={onClose}>
    {action.kind === 'history' ? <>
      {!history && !error && <p role="status">Loading history…</p>}
      {history && <ol className="scooter-history">{history.map(change => <li key={change.id}>
        <time dateTime={change.changedAt}>{new Date(change.changedAt).toLocaleString('en-GB')}</time>
        <span>{change.fromStatus ? STATUS_LABELS[change.fromStatus] : 'Created'} → {STATUS_LABELS[change.toStatus]}</span>
        <span>Cause: {CAUSES[change.cause]}</span>
      </li>)}</ol>}
      {history?.length === 0 && <p>No state changes recorded.</p>}
      {error && <><p className="error-message" role="alert">{error}</p>
        <ActionButton onClick={() => { setError(''); setAttempt(value => value + 1) }}>Try again</ActionButton></>}
      <div className="dialog-actions"><ActionButton data-autofocus onClick={onClose}>Close</ActionButton></div>
    </> : <form className="scooter-management-form" onSubmit={submit} noValidate>
      {editing ? <>
        <label>Type<Select label="Scooter type" value={type} onChange={value => { setType(value); setError('') }} disabled={busy}
          options={['Standard', 'Cargo', 'Patrol'].map(value => ({ value, label: value }))} /></label>
        <label>Hub<Select label="Scooter hub" value={hub} onChange={value => { setHub(value); setError('') }} disabled={busy} placeholder="Choose a hub"
          options={hubs.map(item => ({ value: String(item.id), label: item.name }))} /></label>
      </> : <p>{action.kind === 'retire'
        ? 'Retiring is permanent. Riders can no longer book this scooter. Its trip and state history are kept.'
        : action.kind === 'maintenance' ? 'Send this scooter to maintenance? It will no longer be available to riders.'
          : 'Return this scooter to available? The server checks whether the change is allowed.'}</p>}
      {error && <p className="error-message" role="alert">{error}</p>}
      <div className="dialog-actions">
        <ActionButton disabled={busy} onClick={onClose}>Cancel</ActionButton>
        <ActionButton type="submit" emphasis="primary" pending={busy} disabled={editing && hubs.length === 0}>
          {busy ? 'Saving…' : editing ? 'Save scooter' : TITLES[action.kind]}
        </ActionButton>
      </div>
    </form>}
  </Dialog>
}
