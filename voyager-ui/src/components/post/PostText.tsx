import { useState } from 'react'

const MAX_CHARS = 400
const MAX_LINES = 8

/** Chữ của bài, giữ xuống dòng; dài thì cắt tới khi bấm Xem thêm. */
export function PostText({ text }: { text: string }) {
  const [all, setAll] = useState(false)
  // Cắt theo điểm mã để không xẻ đôi một biểu tượng cảm xúc.
  const short = [...text.split('\n').slice(0, MAX_LINES).join('\n')].slice(0, MAX_CHARS).join('')
  const cut = !all && short.length < text.length

  if (!text) return null
  return (
    <div className="mt-3">
      <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
        {cut ? `${short}…` : text}
      </p>
      {cut && (
        <button
          type="button"
          onClick={() => setAll(true)}
          className="cursor-pointer rounded-full font-semibold text-primary hover:underline focus-visible:shadow-focus focus-visible:outline-none"
        >
          Xem thêm
        </button>
      )}
    </div>
  )
}
