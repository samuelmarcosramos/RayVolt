import { useState } from 'react'
import type { FormEvent } from 'react'
import { Navigate, useNavigate } from 'react-router-dom'
import { roleHome } from '../../auth/access'
import { useAuth } from '../../auth/useAuth'
import { formProblem } from '../../utils/formCheck'
import './LoginPage.css'

export default function LoginPage() {
  const { user, login } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  if (user) return <Navigate to={roleHome(user.role)} replace />

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const problem = formProblem(event.currentTarget)
    if (problem) {
      setError(problem)
      return
    }
    const data = new FormData(event.currentTarget)
    setSubmitting(true)
    setError('')
    try {
      const loggedIn = await login(String(data.get('email')), String(data.get('password')))
      navigate(roleHome(loggedIn.role), { replace: true })
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Could not log in. Try again.')
      setSubmitting(false)
    }
  }

  return <section className="login" aria-labelledby="login-title">
    <h1 id="login-title">Log in</h1>
    <p className="login-intro">Use the email and password your Valdren Works admin gave you.</p>
    <form className="login-form" onSubmit={submit} noValidate>
      <label>Email<input name="email" type="email" autoComplete="username" required /></label>
      <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
      {error && <p role="alert" className="login-error">{error}</p>}
      <button type="submit" disabled={submitting}>{submitting ? 'Logging in...' : 'Log in'}</button>
    </form>
  </section>
}
