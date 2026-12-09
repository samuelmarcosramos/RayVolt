import { createContext } from 'react'
import type { CurrentUser } from '../api/authService'

export type AuthState = {
  user: CurrentUser | null
  token: string | null
  checking: boolean
  login: (email: string, password: string) => Promise<CurrentUser>
  logout: () => void
}

export const AuthContext = createContext<AuthState | null>(null)
