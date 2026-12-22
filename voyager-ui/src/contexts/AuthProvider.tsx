import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import type { User } from 'oidc-client-ts'
import { AuthContext } from '@/contexts/authContext'
import { authService } from '@/services/authService'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)

  const refresh = useCallback(async () => {
    setUser(await authService.currentUser())
    setLoading(false)
  }, [])

  useEffect(() => {
    authService.currentUser().then((current) => {
      setUser(current)
      setLoading(false)
    })
  }, [])

  useEffect(() => authService.onExpired(() => setUser(null)), [])

  const state = useMemo(() => ({ user, loading, refresh }), [user, loading, refresh])
  return <AuthContext.Provider value={state}>{children}</AuthContext.Provider>
}
