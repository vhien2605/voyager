import { useEffect, useState } from 'react'
import { Button } from '@/components/common/Button'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { authService } from '@/services/authService'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'

export function ProfilePage() {
  useDocumentTitle('Hồ sơ')
  const [profile, setProfile] = useState<UserProfile>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    userService
      .getMe()
      .then(setProfile)
      .catch(() => setFailed(true))
  }, [])

  if (failed) {
    return (
      <p role="alert" className="text-danger">
        Không tải được hồ sơ. Vui lòng thử lại.
      </p>
    )
  }
  if (!profile) return <p className="text-ink-2">Đang tải hồ sơ…</p>

  return (
    <section className="max-w-xl rounded-2xl border border-line bg-white p-6">
      <h1 className="font-display text-2xl font-bold">{profile.displayName}</h1>
      <dl className="mt-4 grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
        <dt className="text-ink-2">Email</dt>
        <dd>{profile.email}</dd>
        <dt className="text-ink-2">Ngôn ngữ</dt>
        <dd>{profile.language === 'vi' ? 'Tiếng Việt' : profile.language}</dd>
        <dt className="text-ink-2">Đơn vị tiền tệ</dt>
        <dd>{profile.currency}</dd>
      </dl>
      <Button variant="ghost" className="mt-4" onClick={() => void authService.changePassword()}>
        Đổi mật khẩu
      </Button>
    </section>
  )
}
