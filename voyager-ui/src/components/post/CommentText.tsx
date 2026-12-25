import { useState } from 'react'

const LINES = 6
const CHARS = 400

/** Chữ thuần của bình luận: xuống dòng giữ nguyên, dài thì gập. Story 8 thêm nhắc tên ở đây. */
export function CommentText({ text }: { text: string }) {
  const [open, setOpen] = useState(false)
  const short = [...text.split('\n').slice(0, LINES).join('\n')].slice(0, CHARS).join('')
  const folded = !open && short.length < text.length
  return (
    <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
      <span data-comment-text>{folded ? short : text}</span>
      {folded && (
        <>
          …{' '}
          <button
            type="button"
            onClick={() => setOpen(true)}
            className="cursor-pointer rounded-full font-semibold text-ink-2 hover:underline focus-visible:shadow-focus focus-visible:outline-none"
          >
            Xem thêm
          </button>
        </>
      )}
    </p>
  )
}
