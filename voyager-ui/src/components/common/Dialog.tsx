import { useId, useLayoutEffect, useRef, type ReactNode } from 'react'
import { cn } from '@/utils/cn'

/** Hộp thoại chặn phần còn lại của trang. Có mặt là mở. Phần tử mang `data-safe` nhận tiêu điểm
 *  đầu tiên; đóng thì tiêu điểm về chỗ đã mở, nơi dùng muốn khác thì đặt sau đó. */
export function Dialog({
  title,
  onClose,
  busy,
  className,
  children,
}: {
  title: string
  onClose: () => void
  /** Đang chờ: Esc không đóng. */
  busy?: boolean
  className?: string
  children: ReactNode
}) {
  const box = useRef<HTMLDialogElement>(null)
  const heading = useId()

  useLayoutEffect(() => {
    const dialog = box.current!
    const opener = document.activeElement as HTMLElement | null
    dialog.showModal()
    dialog.querySelector<HTMLElement>('[data-safe]')?.focus()
    return () => {
      dialog.close()
      if (opener?.isConnected) opener.focus()
    }
  }, [])

  return (
    <dialog
      ref={box}
      aria-labelledby={heading}
      onCancel={(event) => {
        event.preventDefault()
        if (!busy) onClose()
      }}
      // Trình duyệt tự đóng (Esc lần hai). Sự kiện của lần đóng rồi mở lại thì bỏ qua.
      onClose={(event) => !event.currentTarget.open && onClose()}
      className={cn(
        'm-auto w-[min(26rem,calc(100%-2rem))] rounded-3xl bg-white p-5 text-ink shadow-card backdrop:bg-ink/40',
        className,
      )}
    >
      <h2 id={heading} className="font-display text-lg font-bold">
        {title}
      </h2>
      {children}
    </dialog>
  )
}
