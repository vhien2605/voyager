import { useEffect, useId, useState } from 'react'
import { presenceService } from '@/services/presenceService'
import { cn } from '@/utils/cn'

/** Công tắc cho bạn bè thấy mình đang online, ở menu trái trang Bạn bè. */
export function PresenceToggle() {
  const [visible, setVisible] = useState<boolean>()
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string>()
  const hint = useId()

  useEffect(() => {
    let active = true
    presenceService.getVisible().then(
      (found) => active && setVisible(found),
      () => active && setError('Không tải được trạng thái online.'),
    )
    return () => {
      active = false
    }
  }, [])

  // Không khoá nút khi đang lưu, để bàn phím không mất tiêu điểm.
  const toggle = async () => {
    if (saving || visible === undefined) return
    setSaving(true)
    setError(undefined)
    setVisible(!visible)
    try {
      setVisible(await presenceService.setVisible(!visible))
    } catch {
      setVisible(visible)
      setError('Chưa đổi được, vui lòng thử lại.')
    }
    setSaving(false)
  }

  return (
    <div className="mt-3 border-t border-line px-2 pt-3">
      <button
        type="button"
        role="switch"
        aria-checked={visible ?? false}
        aria-describedby={hint}
        disabled={visible === undefined}
        onClick={() => void toggle()}
        className="flex w-full items-center justify-between gap-3 text-left text-sm font-semibold disabled:opacity-60"
      >
        Hiện khi tôi đang online
        <span
          aria-hidden
          className={cn(
            'flex h-6 w-11 shrink-0 rounded-full p-0.5',
            visible ? 'justify-end bg-primary' : 'justify-start bg-ink-2/40',
          )}
        >
          <span className="size-5 rounded-full bg-white shadow-soft" />
        </span>
      </button>
      <p id={hint} className="mt-1 text-xs text-ink-2">
        Tắt đi thì bạn cũng không thấy bạn bè đang online.
      </p>
      {error && (
        <p role="alert" className="mt-1 text-xs text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
