import { useState } from 'react'
import { RichText } from '@/components/post/RichText'
import type { Mention } from '@/types/post'
import { headOf, splitText } from '@/utils/richText'

const LINES = 6
const CHARS = 400

/** Chữ của bình luận: xuống dòng giữ nguyên, dài thì gập; `#` là chữ thường. */
export function CommentText({ text, mentions }: { text: string; mentions: Mention[] }) {
  const [open, setOpen] = useState(false)
  const short = [...text.split('\n').slice(0, LINES).join('\n')].slice(0, CHARS).join('')
  const folded = !open && short.length < text.length
  const parts = splitText(text, mentions, false)
  return (
    <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
      <span data-comment-text>
        <RichText parts={folded ? headOf(parts, short.length) : parts} />
      </span>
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
