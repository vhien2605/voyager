import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import type { ApiError } from '@/types/api'

/** Hỏi lại trước khi thu hồi một tin. */
export function RecallDialog({
  onRecall,
  onLost,
  onClose,
}: {
  onRecall: () => Promise<void>
  /** Máy chủ không cho thu hồi tin này nữa: lấy lại xem nó ra sao. */
  onLost: () => void
  onClose: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  // Nút dùng aria-disabled: `disabled` làm tiêu điểm rơi ra ngoài trong lúc chờ.
  const confirm = async () => {
    if (busy) return
    setBusy(true)
    setFailed(false)
    try {
      await onRecall()
      onClose()
    } catch (error) {
      const { status } = error as ApiError
      if (status === 404 || status === 403) {
        onLost()
        return onClose()
      }
      setFailed(true)
      setBusy(false)
    }
  }

  return (
    <Dialog title="Thu hồi tin nhắn?" busy={busy} onClose={onClose}>
      <p className="mt-2 text-sm text-ink-2">
        Không ai còn thấy nội dung tin này nữa, và không thể hoàn tác.
      </p>
      {failed && (
        <p role="alert" className="mt-2 text-sm text-danger">
          Chưa thu hồi được. Vui lòng thử lại.
        </p>
      )}
      <div className="mt-4 flex justify-end gap-2">
        <Button data-safe variant="ghost" aria-disabled={busy} onClick={() => !busy && onClose()}>
          Huỷ
        </Button>
        <Button aria-disabled={busy} onClick={() => void confirm()}>
          Thu hồi
        </Button>
      </div>
    </Dialog>
  )
}
