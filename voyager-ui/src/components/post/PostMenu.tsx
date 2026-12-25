import { useEffect, useRef, useState } from 'react'

const ITEM =
  'flex w-full cursor-pointer items-center gap-3 rounded-2xl p-3 text-left text-sm font-semibold hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none'

/** Menu ba chấm của bài mình. */
export function PostMenu({ onEdit, onDelete }: { onEdit: () => void; onDelete: () => void }) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])

  /** Tiêu điểm về nút ba chấm trước, để hộp thoại mở sau đó trả nó về đúng chỗ. */
  const close = () => {
    setOpen(false)
    root.current?.querySelector('button')?.focus()
  }
  const items = [
    { icon: 'edit', label: 'Sửa bài viết', run: onEdit },
    { icon: 'delete', label: 'Xoá bài viết', run: onDelete },
  ]

  return (
    <div
      ref={root}
      className="relative shrink-0"
      onKeyDown={({ key }) => key === 'Escape' && close()}
    >
      <button
        type="button"
        aria-label="Tuỳ chọn bài viết"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="grid size-10 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined">
          more_horiz
        </span>
      </button>
      {open && (
        <div className="absolute top-full right-0 z-30 mt-1 w-56 rounded-3xl border border-line bg-white p-2 shadow-card">
          {items.map(({ icon, label, run }) => (
            <button
              key={label}
              type="button"
              onClick={() => {
                close()
                run()
              }}
              className={ITEM}
            >
              <span aria-hidden className="material-symbols-outlined">
                {icon}
              </span>
              {label}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
