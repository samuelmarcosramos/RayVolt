import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { getRules, listCategoryRules, ROLE_NAMES, saveHours, saveMaxMinutes, saveRules, saveTypes } from '../../api/rulesService'
import type { CategoryRules, RuleValues, TripRules } from '../../api/rulesService'
import { formProblem } from '../../utils/formCheck'
import { SCOOTER_TYPES } from '../../utils/scooterTypes'
import Card from '../reusable/Card'
import ActionButton from '../reusable/ActionButton'
import './RulesPage.css'

const fields: { key: keyof RuleValues; label: string; unit: string; max: number; step: number }[] = [
  { key: 'minimumBattery', label: 'Minimum battery', unit: '%', max: 100, step: 1 },
  { key: 'graceMinutes', label: 'Grace period', unit: 'minutes', max: 2147483647, step: 1 },
  { key: 'overtimeRate', label: 'Overtime fee per minute', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'noHubFee', label: 'No-hub fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'damageFee', label: 'Damage fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'speedingFee', label: 'Speeding fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'depositAmount', label: 'Deposit', unit: 'EUR', max: 9999999999.99, step: 0.01 },
]

type RoleField = 'max' | 'from' | 'until' | 'types'

/** Times come as HH:mm or HH:mm:ss; time inputs use HH:mm. */
function hhmm(time: string) {
  return time.slice(0, 5)
}

function storedValue(role: CategoryRules, field: RoleField) {
  if (field === 'max') return String(role.maxMinutes)
  if (field === 'types') return SCOOTER_TYPES.map(type => type.toLowerCase()).filter(type => role.allowedTypes.includes(type)).join()
  return hhmm(field === 'from' ? role.allowedFrom : role.allowedUntil)
}

/** The rule broken by a role input, or null when the value can be saved. */
function roleFieldProblem(input: HTMLInputElement): string | null {
  const { validity } = input
  const field = input.name as RoleField
  if (field === 'from' && !validity.valid) return 'Fill in the start hour.'
  if (field === 'until' && !validity.valid) return 'Fill in the end hour.'
  if (validity.valueMissing || validity.badInput) return 'Fill in the max trip time.'
  if (validity.rangeUnderflow) return 'Max trip time must be at least 1 minute.'
  if (validity.stepMismatch) return 'Max trip time must be a whole number of minutes.'
  return null
}

/** Max trip time, allowed hours and scooter types of each rider role. Each one is saved on its own. */
function RoleRules() {
  const [roles, setRoles] = useState<CategoryRules[] | null>(null)
  const [draft, setDraft] = useState<Partial<Record<string, string>>>({})
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [pending, setPending] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    listCategoryRules(controller.signal).then(setRoles).catch(() => {
      if (!controller.signal.aborted) setError('Could not load the rules per role. Try again.')
    })
    return () => controller.abort()
  }, [])

  const value = (role: CategoryRules, field: RoleField) => draft[`${role.category}:${field}`] ?? storedValue(role, field)
  const changed = (role: CategoryRules, ...fields: RoleField[]) =>
    fields.some(field => value(role, field) !== storedValue(role, field))

  async function save(event: FormEvent<HTMLFormElement>, role: CategoryRules, fields: RoleField[],
      action: () => Promise<CategoryRules>, done: string) {
    event.preventDefault()
    const form = event.currentTarget
    if (formProblem(form)) {
      const invalid = fields.map(field => form.elements.namedItem(field) as HTMLInputElement)
        .find(field => !field.validity.valid)
      setMessage('')
      setError((invalid && roleFieldProblem(invalid)) ?? 'Enter a valid value.')
      return
    }
    const key = `${role.category}:${fields.join()}`
    setPending(key)
    setError('')
    setMessage('')
    try {
      const saved = await action()
      setRoles(current => current?.map(item => item.category === saved.category ? saved : item) ?? null)
      setDraft(current => {
        const next = { ...current }
        for (const field of fields) delete next[`${role.category}:${field}`]
        return next
      })
      setMessage(done)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the rule. Try again.')
    } finally {
      setPending('')
    }
  }

  function toggleType(role: CategoryRules, type: string, on: boolean) {
    const current = value(role, 'types').split(',').filter(Boolean)
    const next = SCOOTER_TYPES.map(known => known.toLowerCase())
      .filter(known => known === type ? on : current.includes(known))
    setDraft(drafts => ({ ...drafts, [`${role.category}:types`]: next.join() }))
  }

  function saveRoleTypes(event: FormEvent<HTMLFormElement>, role: CategoryRules, label: string) {
    const types = value(role, 'types').split(',').filter(Boolean)
    if (types.length === 0) {
      event.preventDefault()
      setMessage('')
      setError(`Choose at least one scooter type for ${label}.`)
      return
    }
    save(event, role, ['types'], () => saveTypes(role.category, types),
      `Scooter types for ${label} saved. Bookings and new trips will use them.`)
  }

  function input(role: CategoryRules, field: RoleField, label: string) {
    return <input name={field} type={field === 'max' ? 'number' : 'time'} min={field === 'max' ? '1' : undefined}
      step={field === 'max' ? '1' : undefined} required aria-label={label} value={value(role, field)}
      disabled={pending !== ''}
      onChange={event => setDraft(current => ({ ...current, [`${role.category}:${field}`]: event.target.value }))} />
  }

  return <Card className="rules-card">
    <h2>Rules per role</h2>
    <p className="rules-hint">Trips longer than the max time plus the grace period are charged overtime.
      Outside the allowed hours, or on a scooter type their role cannot use, riders cannot book or start a trip;
      trips already running are not stopped.
      The same start and end hour means all day. Changes apply to new trips only.</p>
    {error && <p role="alert">{error}</p>}
    {!roles && !error && <p role="status">Loading rules per role…</p>}
    {roles && <ul className="rules-roles" aria-label="Rules per role">{roles.map(role => {
      const label = ROLE_NAMES[role.category]
      return <li key={role.category}>
        <h3>{label}</h3>
        <form noValidate onSubmit={event => save(event, role, ['max'],
          () => saveMaxMinutes(role.category, Number(value(role, 'max'))),
          `Max trip time for ${label} saved. New trips will use it.`)}>
          <label>
            <span>Max trip time</span>
            <span className="rules-unit">{input(role, 'max', `Max trip time for ${label} (minutes)`)} minutes</span>
          </label>
          <ActionButton type="submit" pending={pending === `${role.category}:max`} disabled={!changed(role, 'max')}
            aria-label={`Save max trip time for ${label}`}>Save</ActionButton>
        </form>
        <form noValidate onSubmit={event => save(event, role, ['from', 'until'],
          () => saveHours(role.category, value(role, 'from'), value(role, 'until')),
          `Allowed hours for ${label} saved.`)}>
          <label><span>Allowed from</span>{input(role, 'from', `Start hour for ${label}`)}</label>
          <label><span>Until</span>{input(role, 'until', `End hour for ${label}`)}</label>
          <ActionButton type="submit" pending={pending === `${role.category}:from,until`}
            disabled={!changed(role, 'from', 'until')} aria-label={`Save allowed hours for ${label}`}>Save</ActionButton>
        </form>
        <p className="rules-zone">Hours in {role.timeZone}.</p>
        <form noValidate onSubmit={event => saveRoleTypes(event, role, label)}>
          <fieldset className="rules-types" disabled={pending !== ''}>
            <legend>Scooter types</legend>
            {SCOOTER_TYPES.map(type => <label key={type} className="rules-type">
              <input type="checkbox" aria-label={`${type} scooters for ${label}`}
                checked={value(role, 'types').split(',').includes(type.toLowerCase())}
                onChange={event => toggleType(role, type.toLowerCase(), event.target.checked)} />
              {type}
            </label>)}
          </fieldset>
          <ActionButton type="submit" pending={pending === `${role.category}:types`} disabled={!changed(role, 'types')}
            aria-label={`Save scooter types for ${label}`}>Save</ActionButton>
        </form>
      </li>
    })}</ul>}
    {message && <p role="status">{message}</p>}
  </Card>
}

export default function RulesPage() {
  const [rules, setRules] = useState<TripRules | null>(null)
  const [draft, setDraft] = useState<Partial<Record<keyof RuleValues, string>>>({})
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  const [pending, setPending] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    getRules(controller.signal).then(result => {
      setRules(result)
      setError('')
    }).catch(() => {
      if (!controller.signal.aborted) setError('Could not load the rules. Try again.')
    })
    return () => controller.abort()
  }, [attempt])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!rules || pending) return
    const problem = formProblem(event.currentTarget)
    if (problem) { setError(problem); setSaved(false); return }
    const values = { ...rules.values }
    for (const { key } of fields) values[key] = Number(draft[key] ?? rules.values[key])
    setPending(true)
    setError('')
    setSaved(false)
    try {
      const result = await saveRules(values)
      setRules(result)
      setDraft({})
      setSaved(true)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the rules. Try again.')
    } finally {
      setPending(false)
    }
  }

  return <section className="rules-page" aria-labelledby="rules-heading">
    <header>
      <p className="rules-eyebrow">Client backoffice</p>
      <h1 id="rules-heading">Rules</h1>
      <p>Set the trip rules for Valdren Works. Changes apply to new trips only.</p>
    </header>
    {error && <p role="alert">{error}</p>}
    {!rules && !error && <p role="status">Loading rules…</p>}
    {!rules && error && <ActionButton onClick={() => { setError(''); setAttempt(value => value + 1) }}>Try again</ActionButton>}
    {rules && <Card className="rules-card">
      <form noValidate onSubmit={submit}>
        <fieldset disabled={pending}>
          <legend>Trip settings</legend>
          <div className="rules-fields">
            {fields.map(({ key, label, unit, max, step }) => <label key={key}>
              <span>{label} ({unit})</span>
              <input name={label} type="number" min="0" max={max} step={step} required
                value={draft[key] ?? rules.values[key]} onChange={event => {
                  setDraft(value => ({ ...value, [key]: event.target.value }))
                  setSaved(false)
                }} />
            </label>)}
          </div>
        </fieldset>
        <div className="rules-actions">
          <ActionButton type="submit" emphasis="primary" pending={pending} disabled={Object.keys(draft).length === 0}>
            {pending ? 'Saving…' : 'Save rules'}
          </ActionButton>
          <ActionButton disabled={pending || Object.keys(draft).length === 0} onClick={() => { setDraft({}); setSaved(false); setError('') }}>Discard changes</ActionButton>
        </div>
      </form>
      {saved && <p role="status">Rules saved. New trips will use these values.</p>}
      <p className="rules-audit">Last changed by {rules.changedBy} at <time dateTime={rules.changedAt}>{new Date(rules.changedAt).toLocaleString('en-GB')}</time>.</p>
    </Card>}
    <RoleRules />
  </section>
}
