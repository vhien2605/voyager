import { useEffect, useId, useState } from 'react'
import { Button } from '@/components/common/Button'
import { INTERESTS } from '@/constants/travel'
import { Choices } from '@/pages/Preferences/PreferencesForm'
import { userService } from '@/services/userService'

/** Thẻ mời người chưa khai sở thích chọn ngay trong bảng tin; lưu hoặc "Để sau" là thôi hẳn. */
export function InviteCard({ onSaved }: { onSaved: () => void }) {
  const [shown, setShown] = useState(false)
  const [chosen, setChosen] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const heading = useId()

  useEffect(() => {
    let active = true
    // Không lấy được hồ sơ thì không mời.
    userService.getMe().then(
      ({ preferences }) =>
        active &&
        setShown(
          preferences.personalized &&
            !preferences.inviteDismissed &&
            preferences.interests.length === 0,
        ),
      () => {},
    )
    return () => {
      active = false
    }
  }, [])

  const send = async (write: () => Promise<void>, done?: () => void) => {
    if (busy) return
    setBusy(true)
    setError(undefined)
    try {
      await write()
      setShown(false)
      done?.()
    } catch {
      setError('Chưa lưu được. Vui lòng thử lại.')
    }
    setBusy(false)
  }

  if (!shown) return null
  return (
    <section aria-labelledby={heading} className="rounded-3xl bg-pc p-5 shadow-card">
      <h2 id={heading} className="font-display text-lg font-bold">
        Bạn thích đi đâu, làm gì?
      </h2>
      <p className="mt-1 mb-3 text-sm text-ink-2">
        Chọn vài mục để bảng tin gợi ý bài hợp với bạn hơn.
      </p>
      {/* Nền trắng để các viên chọn đọc rõ trên thẻ màu. */}
      <div className="rounded-2xl bg-white p-3">
        <Choices
          legend="Mối quan tâm"
          name="invite"
          options={INTERESTS}
          chosen={chosen}
          onChange={setChosen}
        />
      </div>
      {error && (
        <p role="alert" className="mt-2 text-sm text-danger">
          {error}
        </p>
      )}
      <div className="mt-3 flex flex-wrap justify-end gap-2">
        <Button
          variant="ghost"
          aria-disabled={busy}
          onClick={() => void send(userService.dismissInvite)}
        >
          Để sau
        </Button>
        <Button
          aria-disabled={busy || chosen.length === 0}
          onClick={() =>
            chosen.length > 0 && void send(() => userService.putInterests(chosen), onSaved)
          }
        >
          Lưu
        </Button>
      </div>
    </section>
  )
}
