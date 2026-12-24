import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { PATHS } from '@/constants/paths'
import { cn } from '@/utils/cn'
import { searchable } from '@/utils/searchable'

const DELAY_MS = 300

/** Gõ ở đâu cũng mở trang kết quả; từ khoá nằm trên URL nên Back dùng được. */
export function SearchBox({ className, autoFocus }: { className: string; autoFocus?: boolean }) {
  const { pathname, search, key } = useLocation()
  const navigate = useNavigate()
  const onResults = pathname === PATHS.people
  const asked = onResults ? (new URLSearchParams(search).get('q') ?? '') : ''
  const [text, setText] = useState(asked)
  const [seen, setSeen] = useState(asked)
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined)
  // Đã sang địa chỉ khác thì bỏ lượt tìm đang hẹn, không kéo người dùng về trang kết quả.
  useEffect(() => () => clearTimeout(timer.current), [key])

  // URL đổi do Back hay rời trang thì ô chữ đổi theo; do chính ô này gõ thì đã khớp.
  if (seen !== asked) {
    setSeen(asked)
    if (searchable(text) ? text.trim() !== asked : asked) setText(asked)
  }

  /** `again`: bấm Enter, hỏi lại cả khi từ khoá không đổi. */
  const go = (value: string, again = false) => {
    clearTimeout(timer.current)
    const q = searchable(value) ? value.trim() : ''
    if ((q === asked && !(again && q)) || (!q && !onResults)) return
    void navigate(q ? `${PATHS.people}?q=${encodeURIComponent(q)}` : PATHS.people, {
      replace: onResults,
    })
  }

  return (
    <form
      role="search"
      onSubmit={(event) => {
        event.preventDefault()
        go(text, true)
      }}
      className={cn(
        'h-10 items-center gap-2 rounded-full px-3 focus-within:shadow-focus',
        className,
      )}
    >
      <span aria-hidden className="material-symbols-outlined text-ink-2">
        search
      </span>
      <input
        type="search"
        aria-label="Tìm tên hoặc @username"
        placeholder="Tìm tên hoặc @username"
        autoFocus={autoFocus}
        value={text}
        onChange={({ target }) => {
          setText(target.value)
          clearTimeout(timer.current)
          timer.current = setTimeout(() => go(target.value), DELAY_MS)
        }}
        className="min-w-0 flex-1 bg-transparent text-sm outline-none"
      />
    </form>
  )
}
