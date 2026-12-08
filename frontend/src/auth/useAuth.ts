import { useContext } from 'react'
import { AuthContext } from './authContextValue'
import type { AuthState } from './authContextValue'

export function useAuth(): AuthState {
  const auth = useContext(AuthContext)
  if (!auth) throw new Error('useAuth must be used inside AuthProvider')
  return auth
}
