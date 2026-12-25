import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'

/** Hỏi lại trước khi xoá, kèm số câu trả lời sẽ mất theo. */
export function DeleteCommentDialog({
  replies,
  onDelete,
  onClose,
}: {
  replies: number
  onDelete: () => Promise<void>
  onClose: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  const confirm = async () => {
    if (busy) return
    setBusy(true)
    setFailed(false)
    try {
      await onDelete()
    } catch {
      setFailed(true)
      setBusy(false)
    }
  }

  return (
    <Dialog
      title={replies ? `Xoá bình luận này và ${replies} câu trả lời?` : 'Xoá bình luận này?'}
      busy={busy}
      onClose={onClose}
    >
      <p className="mt-2 text-sm text-ink-2">Không thể hoàn tác.</p>
      {failed && (
        <p role="alert" className="mt-2 text-sm text-danger">
          Chưa xoá được. Vui lòng thử lại.
        </p>
      )}
      <div className="mt-4 flex justify-end gap-2">
        <Button data-safe variant="ghost" aria-disabled={busy} onClick={() => !busy && onClose()}>
          Huỷ
        </Button>
        <Button aria-disabled={busy} onClick={() => void confirm()}>
          Xoá
        </Button>
      </div>
    </Dialog>
  )
}
