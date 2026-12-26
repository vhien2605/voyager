import { useState } from 'react'
import { Button } from '@/components/common/Button'

/** Thay cho ô viết khi phần bình luận đang tắt; người đăng có nút bật lại. */
export function CommentingNotice({ onReopen }: { onReopen?: () => Promise<void> }) {
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  const reopen = async () => {
    if (busy) return
    setBusy(true)
    setFailed(false)
    try {
      await onReopen!()
    } catch {
      setFailed(true)
    }
    setBusy(false)
  }

  return (
    <div className="text-center text-sm text-ink-2">
      <p className="flex flex-wrap items-center justify-center gap-2">
        <span role="status">Người đăng đã tắt bình luận</span>
        {onReopen && (
          <Button variant="soft" aria-disabled={busy} onClick={() => void reopen()}>
            Bật lại
          </Button>
        )}
      </p>
      {failed && (
        <p role="alert" className="mt-1 text-danger">
          Chưa bật lại được. Vui lòng thử lại.
        </p>
      )}
    </div>
  )
}
