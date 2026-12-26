import { useId, useRef, useState } from 'react'
import { VISIBILITIES } from '@/constants/post'
import type { PostVisibility } from '@/types/post'

/** Nút chọn người xem; mở ra ba mức, mỗi mức một dòng giải thích. Đặt trong hàng `flex-wrap`. */
export function VisibilityMenu({
  value,
  onChange,
}: {
  /** Trống khi chưa biết mức để sẵn. */
  value?: PostVisibility
  onChange: (value: PostVisibility) => void
}) {
  const [open, setOpen] = useState(false)
  const toggle = useRef<HTMLButtonElement>(null)
  const name = useId()
  const current = value && VISIBILITIES[value]
  const icon = current?.icon ?? 'group'

  return (
    <>
      <button
        ref={toggle}
        type="button"
        aria-label={`Người xem: ${current?.label ?? 'chưa chọn'}`}
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="inline-flex h-10 cursor-pointer items-center gap-2 rounded-full bg-canvas px-4 font-display text-sm font-semibold hover:bg-line focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined !text-xl">
          {icon}
        </span>
        {current?.label ?? 'Chọn người xem'}
      </button>
      {open && (
        <fieldset className="order-first basis-full rounded-2xl border border-line p-1">
          <legend className="sr-only">Ai xem được bài này</legend>
          {(Object.keys(VISIBILITIES) as PostVisibility[]).map((level) => {
            const { icon, label, hint } = VISIBILITIES[level]
            return (
              <label
                key={level}
                className="flex cursor-pointer items-center gap-3 rounded-2xl p-2 has-checked:bg-pc"
              >
                <span aria-hidden className="material-symbols-outlined">
                  {icon}
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block text-sm font-semibold">{label}</span>
                  <span className="block text-xs text-ink-2">{hint}</span>
                </span>
                <input
                  type="radio"
                  name={name}
                  checked={value === level}
                  onChange={() => {
                    onChange(level)
                    setOpen(false)
                    toggle.current?.focus()
                  }}
                />
              </label>
            )
          })}
        </fieldset>
      )}
    </>
  )
}
