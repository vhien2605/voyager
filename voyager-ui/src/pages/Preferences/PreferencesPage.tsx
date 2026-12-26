import { useEffect, useState } from 'react'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { PersonalizationSwitch } from '@/pages/Preferences/PersonalizationSwitch'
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
    <section className="mx-auto max-w-2xl rounded-3xl bg-white p-6 shadow-card">
      <h1 className="font-display text-3xl font-extrabold tracking-tight">Sở thích và ngân sách</h1>
      <PersonalizationSwitch initial={profile.preferences.personalized} />
      <PreferencesForm initial={profile.preferences} defaultCurrency={profile.currency} />
    </section>
  )
}
