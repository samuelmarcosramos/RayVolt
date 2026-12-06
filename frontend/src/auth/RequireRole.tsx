import type { ReactNode } from 'react'
import type { Role } from '../api/authService'
import { useAuth } from './useAuth'

export default function RequireRole({ roles, children }: { roles: Role[]; children: ReactNode }) {
  const { user } = useAuth()
  if (!user || !roles.includes(user.role)) {
    return <p role="alert">Your role does not have access to this page.</p>
  }
  return children
}
