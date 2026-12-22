import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { PATHS } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { ProfileForm } from '@/pages/Profile/ProfileForm'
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
      <p className="text-sm text-ink-2">{profile.email}</p>
      <nav className="mt-3 flex gap-4 text-sm font-semibold text-primary">
        <Link to={PATHS.preferences}>Sở thích và ngân sách</Link>
      </nav>
      <ProfileForm profile={profile} onSaved={setProfile} />
      <Button variant="ghost" className="mt-4" onClick={() => void authService.changePassword()}>
        Đổi mật khẩu
      </Button>
    </section>
  )
}
