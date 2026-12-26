import { useState } from 'react'
import { RichText } from '@/components/post/RichText'
import type { Mention } from '@/types/post'
import { headOf, splitText } from '@/utils/richText'

const MAX_CHARS = 400
const MAX_LINES = 8

/** Chữ của bài, giữ xuống dòng; dài thì cắt tới khi bấm Xem thêm. */
export function PostText({ text, mentions = [] }: { text: string; mentions?: Mention[] }) {
  const [all, setAll] = useState(false)
  // Cắt theo điểm mã để không xẻ đôi một biểu tượng cảm xúc.
  const short = [...text.split('\n').slice(0, MAX_LINES).join('\n')].slice(0, MAX_CHARS).join('')
  const cut = !all && short.length < text.length

  if (!text) return null
  // Tách cả bài rồi mới cắt, để thẻ bị cắt ngang không dẫn sang thẻ khác.
  const parts = splitText(text, mentions)
  return (
    <div className="mt-3">
      <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
        <RichText parts={cut ? headOf(parts, short.length) : parts} />
        {cut && '…'}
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
