import { useEffect, useState } from 'react'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { PreferencesForm } from '@/pages/Preferences/PreferencesForm'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'

export function PreferencesPage() {
  useDocumentTitle('Sở thích')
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
        Không tải được sở thích. Vui lòng thử lại.
      </p>
    )
  }
  if (!profile) return <p className="text-ink-2">Đang tải sở thích…</p>

  return (
    <section className="max-w-xl rounded-2xl border border-line bg-white p-6">
      <h1 className="font-display text-2xl font-bold">Sở thích và ngân sách</h1>
      <PreferencesForm initial={profile.preferences} defaultCurrency={profile.currency} />
    </section>
  )
}
