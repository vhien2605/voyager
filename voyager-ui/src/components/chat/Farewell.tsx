import { useEffect, useRef } from 'react'

/** Câu báo vừa ra khỏi một nhóm. Nhận tiêu điểm: thứ đang đứng trước đó đã mất cùng khung chat. */
export function Farewell({ text }: { text: string }) {
  const box = useRef<HTMLParagraphElement>(null)
  useEffect(() => box.current?.focus(), [])
  return (
    <p
      ref={box}
      role="status"
      tabIndex={-1}
      className="m-2 rounded-2xl bg-pc p-3 text-sm wrap-anywhere focus-visible:shadow-focus focus-visible:outline-none"
    >
      {text}
    </p>
  )
}
