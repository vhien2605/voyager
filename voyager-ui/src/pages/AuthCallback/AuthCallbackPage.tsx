import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '@/components/common/Button'
import { EmptyState } from '@/components/social/EmptyState'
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

  if (!failed) return <p className="text-ink-2">Đang đăng nhập…</p>
  return (
    <EmptyState icon="lock_person" title="Chưa đăng nhập được">
      <p role="alert">
        Đăng nhập không thành công. Lượt đăng nhập có thể đã hết hạn hoặc đã được dùng, hoặc tài
        khoản đang bị khoá. Hãy đăng nhập lại; nếu vẫn không được, liên hệ quản trị viên.
      </p>
      <Button className="mt-4" onClick={() => void authService.login()}>
        Đăng nhập
      </Button>
    </EmptyState>
  )
}
