import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { socialService } from '@/services/socialService'

/** Nút ba chấm trên hồ sơ; chặn cần xác nhận vì xoá luôn bạn bè và theo dõi. */
export function BlockMenu({
  userId,
  displayName,
  onBlocked,
}: {
  userId: string
  displayName: string
  onBlocked: () => void
}) {
  const [step, setStep] = useState<'closed' | 'menu' | 'confirm'>('closed')
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  const close = () => {
    setStep('closed')
    setFailed(false)
  }

  const block = async () => {
    setBusy(true)
    setFailed(false)
    try {
      await socialService.block(userId)
      onBlocked()
    } catch {
      setFailed(true)
      setBusy(false)
    }
  }

  return (
    <div className="relative" onKeyDown={({ key }) => key === 'Escape' && close()}>
      <Button
        variant="soft"
        aria-label="Tuỳ chọn khác"
        aria-expanded={step !== 'closed'}
        onClick={() => (step === 'closed' ? setStep('menu') : close())}
      >
        <span aria-hidden className="material-symbols-outlined">
          more_horiz
        </span>
      </Button>
      {step !== 'closed' && (
        // Màn hẹp: bảng nằm ở đáy cửa sổ để không tràn mép.
        <div className="z-30 rounded-3xl border border-line bg-white p-3 text-left shadow-card max-md:fixed max-md:inset-x-4 max-md:bottom-4 md:absolute md:top-full md:right-0 md:mt-2 md:w-80">
          {step === 'menu' ? (
            <button
              type="button"
              autoFocus
              onClick={() => setStep('confirm')}
              className="flex w-full items-center gap-3 rounded-2xl p-3 text-left font-semibold hover:bg-canvas"
            >
              <span aria-hidden className="material-symbols-outlined">
                block
              </span>
              Chặn
            </button>
          ) : (
            <div role="group" aria-label={`Chặn ${displayName}`} className="p-2">
              <p className="font-display text-lg font-bold break-words">Chặn {displayName}?</p>
              <p className="mt-1 text-sm text-ink-2">
                Hai bên sẽ không tìm thấy và không xem được hồ sơ của nhau, đồng thời thôi là bạn và
                thôi theo dõi. Người kia không được báo. Bạn bỏ chặn được bất cứ lúc nào.
              </p>
              {failed && (
                <p role="alert" className="mt-2 text-sm text-danger">
                  Chưa chặn được. Vui lòng thử lại.
                </p>
              )}
              <div className="mt-4 flex justify-end gap-2">
                <Button variant="ghost" autoFocus disabled={busy} onClick={close}>
                  Để sau
                </Button>
                <Button disabled={busy} onClick={() => void block()}>
                  Chặn
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
