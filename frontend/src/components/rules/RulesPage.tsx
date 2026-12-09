import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { getRules, saveRules } from '../../api/rulesService'
import type { RuleValues, TripRules } from '../../api/rulesService'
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
  </section>
}
