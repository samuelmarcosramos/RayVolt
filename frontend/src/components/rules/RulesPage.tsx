import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { getRules, listCategoryRules, ROLE_NAMES, saveMaxMinutes, saveRules } from '../../api/rulesService'
import type { CategoryRules, RuleValues, TripRules } from '../../api/rulesService'
import { formProblem } from '../../utils/formCheck'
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

/** The rule broken by a max trip time input, or null when the value can be saved. */
function maxTimeProblem(input: HTMLInputElement): string | null {
  const { validity } = input
  if (validity.valueMissing || validity.badInput) return 'Fill in the max trip time.'
  if (validity.rangeUnderflow) return 'Max trip time must be at least 1 minute.'
  if (validity.stepMismatch) return 'Max trip time must be a whole number of minutes.'
  return null
}

/** Max trip time of each rider role. Each role is saved on its own, for trips started after the change. */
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

  async function save(event: FormEvent<HTMLFormElement>, role: CategoryRules) {
    event.preventDefault()
    const label = ROLE_NAMES[role.category]
    if (formProblem(event.currentTarget)) {
      setMessage('')
      setError(maxTimeProblem(event.currentTarget.elements.namedItem('maxMinutes') as HTMLInputElement)
        ?? 'Enter a valid max trip time.')
      return
    }
    setPending(role.category)
    setError('')
    setMessage('')
    try {
      const saved = await saveMaxMinutes(role.category, Number(draft[role.category] ?? role.maxMinutes))
      setRoles(current => current?.map(item => item.category === saved.category ? saved : item) ?? null)
      setDraft(current => {
        const next = { ...current }
        delete next[role.category]
        return next
      })
      setMessage(`Max trip time for ${label} saved. New trips will use it.`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not save the max trip time. Try again.')
    } finally {
      setPending('')
    }
  }

  return <Card className="rules-card">
    <h2>Max trip time per role</h2>
    <p className="rules-hint">Trips longer than the max time plus the grace period are charged overtime.
      Trips already running keep their max time.</p>
    {error && <p role="alert">{error}</p>}
    {!roles && !error && <p role="status">Loading rules per role…</p>}
    {roles && <ul className="rules-roles" aria-label="Rules per role">{roles.map(role => {
      const label = ROLE_NAMES[role.category]
      const value = draft[role.category] ?? String(role.maxMinutes)
      return <li key={role.category}>
        <form noValidate onSubmit={event => save(event, role)}>
          <label>
            <span>{label}</span>
            <span className="rules-unit">
              <input name="maxMinutes" type="number" min="1" step="1" required
                aria-label={`Max trip time for ${label} (minutes)`}
                value={value} disabled={pending !== ''}
                onChange={event => setDraft(current => ({ ...current, [role.category]: event.target.value }))} />
              minutes
            </span>
          </label>
          <ActionButton type="submit" pending={pending === role.category}
            disabled={value === String(role.maxMinutes)} aria-label={`Save max trip time for ${label}`}>
            Save
          </ActionButton>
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
