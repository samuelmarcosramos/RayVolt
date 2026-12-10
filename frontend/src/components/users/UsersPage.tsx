import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import type { Role } from '../../api/authService'
import {
  changeRole, createAccount, listAccounts, needsEndDate, RIDER_CATEGORY_LABELS, ROLE_LABELS,
} from '../../api/userService'
import type { Account, RiderCategory } from '../../api/userService'
import { todayIso } from '../../utils/dates'
import './UsersPage.css'

const ROLES = Object.keys(ROLE_LABELS) as Role[]
const RIDER_CATEGORIES = Object.keys(RIDER_CATEGORY_LABELS) as RiderCategory[]

function byName(a: Account, b: Account) {
  return a.name.localeCompare(b.name) || a.id - b.id
}

export default function UsersPage() {
  const [accounts, setAccounts] = useState<Account[]>([])
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [newRole, setNewRole] = useState<Role>('USER')
  const [newCategory, setNewCategory] = useState<RiderCategory>('WORKER')
  const endDateRequired = newRole === 'USER' && needsEndDate(newCategory)

  useEffect(() => {
    const controller = new AbortController()
    listAccounts(controller.signal)
      .then(list => setAccounts([...list].sort(byName)))
      .catch(failure => { if (!controller.signal.aborted) setError(failure.message) })
      .finally(() => { if (!controller.signal.aborted) setLoading(false) })
    return () => controller.abort()
  }, [])

  async function run(action: () => Promise<Account>, done: string): Promise<boolean> {
    setSaving(true)
    setError('')
    setMessage('')
    try {
      const saved = await action()
      setAccounts(current => [...current.filter(account => account.id !== saved.id), saved].sort(byName))
      setMessage(done)
      return true
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Could not save the account.')
      return false
    } finally {
      setSaving(false)
    }
  }

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const endDate = String(data.get('endDate') ?? '')
    const created = await run(() => createAccount({
      name: String(data.get('name')),
      email: String(data.get('email')),
      password: String(data.get('password')),
      role: newRole,
      endDate: endDate || null,
      riderCategory: newRole === 'USER' ? newCategory : null,
    }), 'Account created.')
    if (created) {
      form.reset()
      setNewRole('USER')
      setNewCategory('WORKER')
    }
  }

  return <section className="users" aria-labelledby="users-title">
    <h1 id="users-title">Accounts</h1>
    {loading && <p role="status">Loading accounts...</p>}
    {error && <p role="alert" className="users-error">{error}</p>}
    {message && <p role="status">{message}</p>}

    <h2>Create an account</h2>
    <form className="users-form" onSubmit={create}>
      <label>Name<input name="name" required maxLength={120} /></label>
      <label>Email<input name="email" type="email" required maxLength={254} autoComplete="off" /></label>
      <label>Initial password<input name="password" type="password" required minLength={8} maxLength={72}
        autoComplete="new-password" /></label>
      <label>Role<select name="role" aria-label="Role" required value={newRole}
        onChange={event => setNewRole(event.target.value as Role)}>
        {ROLES.map(role => <option key={role} value={role}>{ROLE_LABELS[role]}</option>)}
      </select></label>
      {newRole === 'USER' && <label>Rider category<select name="riderCategory" aria-label="Rider category" required
        value={newCategory} onChange={event => setNewCategory(event.target.value as RiderCategory)}>
        {RIDER_CATEGORIES.map(category => <option key={category} value={category}>
          {RIDER_CATEGORY_LABELS[category]}{needsEndDate(category) ? ' (needs an end date)' : ''}</option>)}
      </select></label>}
      <label>{endDateRequired ? 'End date' : 'End date (optional)'}
        <input name="endDate" type="date" aria-label="End date" required={endDateRequired} min={todayIso()} />
      </label>
      {endDateRequired && <p className="users-note">Contractors and visitors pay a deposit. Their access stops
        after the end date.</p>}
      <div><button type="submit" disabled={saving}>{saving ? 'Saving...' : 'Create account'}</button></div>
    </form>

    <h2>All accounts</h2>
    {!loading && accounts.length === 0 && !error && <p>No accounts yet.</p>}
    <ul className="users-list" aria-label="Accounts">{accounts.map(account => <li key={account.id}>
      <div>
        <strong>{account.name}</strong>
        <p>{account.email}</p>
        {account.riderCategory && <small>{RIDER_CATEGORY_LABELS[account.riderCategory]}</small>}
        {account.endDate && <small>Ends {account.endDate}</small>}
        {account.paysDeposit && <small className="users-deposit">Pays deposit</small>}
      </div>
      <label>Role
        <select aria-label={`Role for ${account.email}`} value={account.role} disabled={saving}
          onChange={event => run(() => changeRole(account.id, event.target.value as Role),
            `Role of ${account.name} changed. It applies at their next login.`)}>
          {ROLES.map(role => <option key={role} value={role}>{ROLE_LABELS[role]}</option>)}
        </select>
      </label>
    </li>)}</ul>
  </section>
}
