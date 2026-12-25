import { Button } from '@/components/common/Button'

export function DialogButtons({
  busy,
  off,
  label,
  onClose,
  onConfirm,
  safe,
}: {
  busy: boolean
  off?: boolean
  label: string
  onClose: () => void
  /** Không có thì nút gửi biểu mẫu. */
  onConfirm?: () => void
  /** Huỷ nhận tiêu điểm đầu tiên. */
  safe?: boolean
}) {
  return (
    <div className="mt-4 flex justify-end gap-2">
      <Button
        data-safe={safe || undefined}
        variant="ghost"
        aria-disabled={busy}
        onClick={() => !busy && onClose()}
      >
        Huỷ
      </Button>
      <Button
        type={onConfirm ? 'button' : 'submit'}
        aria-disabled={busy || off}
        onClick={onConfirm}
      >
        {label}
      </Button>
    </div>
  )
}
