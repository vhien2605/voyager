import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { PATHS } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { AvatarPicker } from '@/pages/Profile/AvatarPicker'
import { ProfileForm } from '@/pages/Profile/ProfileForm'
import { UsernameEditor } from '@/pages/Profile/UsernameEditor'
import { VisibilityPicker } from '@/pages/Profile/VisibilityPicker'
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
    <section className="mx-auto max-w-4xl rounded-3xl bg-white p-6 shadow-card">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <AvatarPicker profile={profile} onChange={setProfile}>
          <h1 className="font-display text-2xl font-extrabold tracking-tight wrap-anywhere">
            {profile.displayName}
          </h1>
          <UsernameEditor profile={profile} onChange={setProfile} />
          <p className="text-sm text-ink-2">{profile.email}</p>
        </AvatarPicker>
        <nav className="flex flex-wrap gap-2">
          <Link
            to={PATHS.preferences}
            className="rounded-full border border-line bg-white px-4 py-2 text-sm font-semibold shadow-soft hover:bg-pc"
          >
            Sở thích và ngân sách
          </Link>
          <Link
            to={PATHS.aiConsent}
            className="rounded-full border border-line bg-white px-4 py-2 text-sm font-semibold shadow-soft hover:bg-pc"
          >
            Quyền dữ liệu cho AI
          </Link>
          <Link
            to={PATHS.activity}
            className="rounded-full border border-line bg-white px-4 py-2 text-sm font-semibold shadow-soft hover:bg-pc"
          >
            Lịch sử
          </Link>
          <Button variant="outline" onClick={() => void authService.changePassword()}>
            Đổi mật khẩu
          </Button>
        </nav>
      </div>
      <ProfileForm profile={profile} onSaved={setProfile}>
        <VisibilityPicker profile={profile} onChange={setProfile} />
      </ProfileForm>
    </section>
  )
}
