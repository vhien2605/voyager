import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { useAuth } from '@/hooks/useAuth'
import { authService } from '@/services/authService'

export function AuthCallbackPage() {
  const { refresh } = useAuth()
  const navigate = useNavigate()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    authService
      .completeLogin()
      .then(async (returnTo) => {
        await refresh()
        await navigate(returnTo, { replace: true })
      })
      .catch(() => setFailed(true))
  }, [refresh, navigate])

  return failed ? (
    <p role="alert" className="text-danger">
      Đăng nhập không thành công. Vui lòng thử lại.
    </p>
  ) : (
    <p className="text-ink-2">Đang đăng nhập…</p>
  )
}
