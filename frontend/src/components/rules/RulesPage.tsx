import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { getRules, listCategoryRules, ROLE_NAMES, saveHours, saveMaxMinutes, saveRules, saveTypes } from '../../api/rulesService'
import type { CategoryRules, RuleValues, TripRules } from '../../api/rulesService'
import { formProblem } from '../../utils/formCheck'
import { SCOOTER_TYPES, typeLabel } from '../../utils/scooterTypes'
import Card from '../reusable/Card'
import ActionButton from '../reusable/ActionButton'
import Dialog from '../reusable/Dialog'
import SpeedLimits from './SpeedLimits'
import './RulesPage.css'

type GlobalField = { key: keyof RuleValues; label: string; unit: string; max: number; step: number }

const fields: GlobalField[] = [
  { key: 'minimumBattery', label: 'Minimum battery', unit: '%', max: 100, step: 1 },
  { key: 'graceMinutes', label: 'Grace period', unit: 'minutes', max: 2147483647, step: 1 },
  { key: 'overtimeRate', label: 'Overtime fee per minute', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'noHubFee', label: 'No-hub fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'damageFee', label: 'Damage fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'speedingFee', label: 'Speeding fee', unit: 'EUR', max: 9999999999.99, step: 0.01 },
  { key: 'depositAmount', label: 'Deposit', unit: 'EUR', max: 9999999999.99, step: 0.01 },
]

type RoleRule = 'max' | 'hours' | 'types'

const roleRules: { rule: RoleRule; title: string; hint: string }[] = [
  { rule: 'max', title: 'Max trip time', hint: 'Longer trips are charged overtime after the grace period.' },
  { rule: 'hours', title: 'Allowed hours', hint: 'Outside these hours riders cannot book or start a trip.' },
  { rule: 'types', title: 'Scooter types', hint: 'Riders only see and book these types.' },
]

type Editing = { kind: 'global'; field: GlobalField } | { kind: 'role'; rule: RoleRule; title: string }

const euros = new Intl.NumberFormat('en-GB', { style: 'currency', currency: 'EUR' })

function shown(field: GlobalField, value: number) {
  if (field.unit === 'EUR') return euros.format(value)
  return field.unit === '%' ? `${value}%` : `${value} ${field.unit}`
}

/** Times come as HH:mm or HH:mm:ss; time inputs use HH:mm. */
function hhmm(time: string) {
  return time.slice(0, 5)
}

function hoursText(role: CategoryRules) {
  const from = hhmm(role.allowedFrom)
  const until = hhmm(role.allowedUntil)
  return from === until ? 'All day' : `${from} to ${until}`
}

function roleValue(role: CategoryRules, rule: RoleRule) {
  if (rule === 'max') return `${role.maxMinutes} minutes`
  if (rule === 'hours') return hoursText(role)
  return role.allowedTypes.map(typeLabel).join(', ')
}

/** The rule broken by a role input, or null when the value can be saved. */
function roleFieldProblem(input: HTMLInputElement): string | null {
  const { validity } = input
  if (input.name === 'from' && !validity.valid) return 'Fill in the start hour.'
  if (input.name === 'until' && !validity.valid) return 'Fill in the end hour.'
  if (validity.valueMissing || validity.badInput) return 'Fill in the max trip time.'
  if (validity.rangeUnderflow) return 'Max trip time must be at least 1 minute.'
  if (validity.stepMismatch) return 'Max trip time must be a whole number of minutes.'
  return null
}

export default function RulesPage() {
  const [rules, setRules] = useState<TripRules | null>(null)
  const [roles, setRoles] = useState<CategoryRules[] | null>(null)
  const [loadError, setLoadError] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [draft, setDraft] = useState<Record<string, string>>({})
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [message, setMessage] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([getRules(controller.signal), listCategoryRules(controller.signal)]).then(([global, perRole]) => {
      setRules(global)
      setRoles(perRole)
      setLoadError('')
    }).catch(() => {
      if (!controller.signal.aborted) setLoadError('Could not load the rules. Try again.')
    })
    return () => controller.abort()
  }, [attempt])

  function open(next: Editing) {
    if (!rules || !roles) return
    const values: Record<string, string> = {}
    if (next.kind === 'global') values[next.field.key] = String(rules.values[next.field.key])
    else for (const role of roles) {
      if (next.rule === 'max') values[`${role.category}:max`] = String(role.maxMinutes)
      if (next.rule === 'hours') {
        values[`${role.category}:from`] = hhmm(role.allowedFrom)
        values[`${role.category}:until`] = hhmm(role.allowedUntil)
      }
      if (next.rule === 'types') values[`${role.category}:types`] = role.allowedTypes.join()
    }
    setDraft(values)
    setError('')
    setMessage('')
    setEditing(next)
  }

  function close() {
    if (!pending) setEditing(null)
  }

  async function run(action: () => Promise<string>) {
    setPending(true)
    setError('')
    try {
      setMessage(await action())
      setEditing(null)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the rule. Try again.')
    } finally {
      setPending(false)
    }
  }

  function saveGlobal(event: FormEvent<HTMLFormElement>, field: GlobalField) {
    event.preventDefault()
    if (!rules || pending) return
    const problem = formProblem(event.currentTarget)
    if (problem) { setError(problem); return }
    run(async () => {
      setRules(await saveRules({ ...rules.values, [field.key]: Number(draft[field.key]) }))
      return `${field.label} saved. New trips will use it.`
    })
  }

  function changedRoles(rule: RoleRule) {
    return (roles ?? []).filter(role => {
      if (rule === 'max') return draft[`${role.category}:max`] !== String(role.maxMinutes)
      if (rule === 'hours') return draft[`${role.category}:from`] !== hhmm(role.allowedFrom)
        || draft[`${role.category}:until`] !== hhmm(role.allowedUntil)
      return draft[`${role.category}:types`] !== role.allowedTypes.join()
    })
  }

  function saveRole(event: FormEvent<HTMLFormElement>, rule: RoleRule, title: string) {
    event.preventDefault()
    if (!roles || pending) return
    const form = event.currentTarget
    if (formProblem(form)) {
      const invalid = Array.from(form.elements).find((element): element is HTMLInputElement =>
        element instanceof HTMLInputElement && !element.validity.valid)
      setError((invalid && roleFieldProblem(invalid)) ?? 'Enter a valid value.')
      return
    }
    const empty = roles.find(role => rule === 'types' && draft[`${role.category}:types`] === '')
    if (empty) { setError(`Choose at least one scooter type for ${ROLE_NAMES[empty.category]}.`); return }
    run(async () => {
      for (const role of changedRoles(rule)) {
        const key = role.category
        const saved = rule === 'max' ? await saveMaxMinutes(key, Number(draft[`${key}:max`]))
          : rule === 'hours' ? await saveHours(key, draft[`${key}:from`], draft[`${key}:until`])
            : await saveTypes(key, draft[`${key}:types`].split(','))
        setRoles(current => current?.map(item => item.category === saved.category ? saved : item) ?? null)
      }
      return `${title} saved. It applies to bookings and new trips.`
    })
  }

  function toggleType(category: string, type: string, on: boolean) {
    const current = (draft[`${category}:types`] ?? '').split(',').filter(Boolean)
    const next = SCOOTER_TYPES.map(known => known.toLowerCase())
      .filter(known => known === type ? on : current.includes(known))
    setDraft(values => ({ ...values, [`${category}:types`]: next.join() }))
  }

  const set = (key: string) => (event: { target: { value: string } }) =>
    setDraft(values => ({ ...values, [key]: event.target.value }))

  function roleInputs(rule: RoleRule, role: CategoryRules) {
    const label = ROLE_NAMES[role.category]
    const key = role.category
    if (rule === 'max') return <span className="rules-unit">
      <input name="max" type="number" min="1" step="1" required aria-label={`Max trip time for ${label} (minutes)`}
        value={draft[`${key}:max`] ?? ''} onChange={set(`${key}:max`)} /> minutes
    </span>
    if (rule === 'hours') return <span className="rules-unit">
      <input name="from" type="time" required aria-label={`Start hour for ${label}`}
        value={draft[`${key}:from`] ?? ''} onChange={set(`${key}:from`)} /> to
      <input name="until" type="time" required aria-label={`End hour for ${label}`}
        value={draft[`${key}:until`] ?? ''} onChange={set(`${key}:until`)} />
    </span>
    const chosen = (draft[`${key}:types`] ?? '').split(',')
    return <span className="rules-types">
      {SCOOTER_TYPES.map(type => <label key={type} className="rules-type">
        <input type="checkbox" aria-label={`${type} scooters for ${label}`} checked={chosen.includes(type.toLowerCase())}
          onChange={event => toggleType(key, type.toLowerCase(), event.target.checked)} />
        {type}
      </label>)}
    </span>
  }

  const actions = <div className="dialog-actions">
    <ActionButton disabled={pending} onClick={close}>Cancel</ActionButton>
    <ActionButton type="submit" emphasis="primary" pending={pending}>{pending ? 'Saving…' : 'Save'}</ActionButton>
  </div>

  return <section className="rules-page" aria-labelledby="rules-heading">
    <header>
      <p className="rules-eyebrow">Client backoffice</p>
      <h1 id="rules-heading">Rules</h1>
      <p>The trip rules for Valdren Works. Changes apply to new trips only; trips already running are not stopped.</p>
    </header>
    {loadError && <p role="alert">{loadError}</p>}
    {!loadError && (!rules || !roles) && <p role="status">Loading rules…</p>}
    {loadError && <ActionButton onClick={() => { setLoadError(''); setAttempt(value => value + 1) }}>Try again</ActionButton>}
    {message && !editing && <p role="status" className="rules-message">{message}</p>}

    {rules && roles && <>
      <h2 className="rules-section">For everyone</h2>
      <ul className="rules-grid" aria-label="Rules for everyone">
        {fields.map(field => <li key={field.key}>
          <Card className="rules-rule">
            <h3>{field.label}</h3>
            <p className="rules-value">{shown(field, rules.values[field.key])}</p>
            <ActionButton aria-label={`Edit ${field.label.toLowerCase()}`} onClick={() => open({ kind: 'global', field })}>
              Edit
            </ActionButton>
          </Card>
        </li>)}
      </ul>
      <p className="rules-audit">Last changed by {rules.changedByName} at <time dateTime={rules.changedAt}>
        {new Date(rules.changedAt).toLocaleString('en-GB')}</time>.</p>

      <h2 className="rules-section">Per role</h2>
      <ul className="rules-grid rules-grid--roles" aria-label="Rules per role">
        {roleRules.map(({ rule, title, hint }) => <li key={rule}>
          <Card className="rules-rule">
            <h3>{title}</h3>
            <p className="rules-hint">{hint}</p>
            <dl className="rules-per-role">
              {roles.map(role => <div key={role.category}>
                <dt>{ROLE_NAMES[role.category]}</dt>
                <dd>{roleValue(role, rule)}</dd>
              </div>)}
            </dl>
            <ActionButton aria-label={`Edit ${title.toLowerCase()}`} onClick={() => open({ kind: 'role', rule, title })}>
              Edit
            </ActionButton>
          </Card>
        </li>)}
      </ul>
    </>}

    <SpeedLimits />

    <Dialog open={editing !== null} busy={pending} onClose={close}
      title={editing ? `Edit ${editing.kind === 'global' ? editing.field.label.toLowerCase() : editing.title.toLowerCase()}` : 'Edit rule'}>
      {editing?.kind === 'global' && <form noValidate className="rules-dialog" onSubmit={event => saveGlobal(event, editing.field)}>
        <label>
          <span>{editing.field.label} ({editing.field.unit})</span>
          <input data-autofocus name={editing.field.label} type="number" min="0" max={editing.field.max}
            step={editing.field.step} required value={draft[editing.field.key] ?? ''} onChange={set(editing.field.key)} />
        </label>
        {error && <p role="alert">{error}</p>}
        {actions}
      </form>}
      {editing?.kind === 'role' && roles && <form noValidate className="rules-dialog"
        onSubmit={event => saveRole(event, editing.rule, editing.title)}>
        {editing.rule === 'hours' && <p>The same start and end hour means all day. Hours in {roles[0]?.timeZone}.</p>}
        <div className="rules-dialog-roles">
          {roles.map(role => <div key={role.category} className="rules-dialog-role">
            <span>{ROLE_NAMES[role.category]}</span>
            {roleInputs(editing.rule, role)}
          </div>)}
        </div>
        {error && <p role="alert">{error}</p>}
        {actions}
      </form>}
    </Dialog>
  </section>
}
