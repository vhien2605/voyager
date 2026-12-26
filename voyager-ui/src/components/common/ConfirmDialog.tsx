import { useState, type ReactNode } from 'react'
import { Dialog } from '@/components/common/Dialog'
import { DialogButtons } from '@/components/common/DialogButtons'
import { DialogProblem } from '@/components/common/DialogProblem'
import type { ApiError } from '@/types/api'

/** Hỏi lại trước một việc khó quay lại. 404 là việc muốn làm đã xong. */
export function ConfirmDialog({
  title,
  action,
  run,
  onClose,
  onDone,
  failed = 'Chưa làm được. Vui lòng thử lại.',
  forbidden = failed,
  children,
}: {
  title: string
  action: string
  run: () => Promise<void>
  onClose: () => void
  onDone: () => void
  failed?: string
  /** Nói khi máy chủ trả 403. */
  forbidden?: string
  children: ReactNode
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()

  const confirm = async () => {
    if (busy) return
    setBusy(true)
    setError(undefined)
    try {
      await run()
    } catch (failure) {
      const { status } = failure as ApiError
      if (status !== 404) {
        setError(status === 403 ? forbidden : failed)
        return setBusy(false)
      }
    }
    onDone()
  }

  return (
    <Dialog title={title} busy={busy} onClose={onClose}>
      <p className="mt-2 text-sm text-ink-2">{children}</p>
      <DialogProblem>{error}</DialogProblem>
      <DialogButtons
        safe
        busy={busy}
        label={action}
        onClose={onClose}
        onConfirm={() => void confirm()}
      />
    </Dialog>
  )
}
