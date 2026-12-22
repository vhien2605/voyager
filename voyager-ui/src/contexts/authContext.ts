import { createContext } from 'react'
import type { User } from 'oidc-client-ts'

export interface AuthState {
  user: User | null
  loading: boolean
  refresh: () => Promise<void>
}

export const AuthContext = createContext<AuthState>({
  user: null,
  loading: true,
  refresh: async () => {},
})
