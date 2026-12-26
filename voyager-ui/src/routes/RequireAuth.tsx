import { useEffect } from 'react'
import { Outlet, useLocation } from 'react-router'
import { useAuth } from '@/hooks/useAuth'
import { authService } from '@/services/authService'

export function RequireAuth() {
  const { user, loading } = useAuth()
  const { pathname, search, hash } = useLocation()

  useEffect(() => {
    if (!loading && !user) void authService.login(pathname + search + hash)
  }, [loading, user, pathname, search, hash])

  return user ? <Outlet /> : <p className="text-ink-2">Đang chuyển tới trang đăng nhập…</p>
}
