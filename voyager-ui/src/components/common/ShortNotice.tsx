import { useEffect, useState, type ReactNode } from 'react'

const LIFETIME = 5_000

/** Khung của một thông báo ngắn: tự tắt sau vài giây, trừ khi đang trỏ chuột hay bàn phím vào. */
export function ShortNotice({
  contentKey,
  closeLabel,
  onDone,
  children,
}: {
  /** Đổi là nội dung mới: đếm lại từ đầu. Khung giữ nguyên để tiêu điểm không mất. */
  contentKey: string | number
  closeLabel: string
  onDone: () => void
  children: ReactNode
}) {
  const [hovered, setHovered] = useState(false)
  const [focused, setFocused] = useState(false)
  const held = hovered || focused

  useEffect(() => {
    if (held) return
    const timer = setTimeout(onDone, LIFETIME)
    return () => clearTimeout(timer)
  }, [held, onDone, contentKey])

  return (
    <div
      role="status"
      onPointerEnter={() => setHovered(true)}
      onPointerLeave={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={(event) =>
        setFocused(event.currentTarget.contains(event.relatedTarget as Node | null))
      }
      className="pointer-events-auto flex items-start gap-1 rounded-3xl border border-line bg-white p-2 shadow-card"
    >
      {children}
      <button
        type="button"
        aria-label={closeLabel}
        onClick={onDone}
        className="grid size-8 shrink-0 place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus"
      >
        <span aria-hidden className="material-symbols-outlined">
          close
        </span>
      </button>
    </div>
  )
}
