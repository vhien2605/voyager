import { useState } from 'react'
import { ReactionPeople } from '@/components/post/ReactionPeople'
import { REACTIONS } from '@/constants/reactions'
import type { ReactionProps } from '@/hooks/useReaction'

/** Ba biểu tượng nhiều nhất và tổng số; bấm thì xem ai đã bày tỏ. Chưa có ai thì không hiện gì. */
export function ReactionSummary(props: ReactionProps) {
  const { total, counts } = props.reactions
  const [open, setOpen] = useState(false)
  if (total === 0) return null
  const top = REACTIONS.filter((it) => counts[it.kind] > 0)
    .sort((a, b) => counts[b.kind] - counts[a.kind])
    .slice(0, 3)
  const number = total.toLocaleString('vi-VN')

  return (
    <>
      <button
        type="button"
        aria-label={`${number} cảm xúc: ${top.map((it) => it.name).join(', ')}. Xem ai đã bày tỏ`}
        onClick={() => setOpen(true)}
        className="inline-flex cursor-pointer items-center gap-1.5 rounded-full px-1 py-0.5 text-sm text-ink-2 hover:underline focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="flex">
          {top.map((it) => (
            <span
              key={it.kind}
              className="-ml-1 grid size-5 place-items-center rounded-full bg-white text-sm leading-none shadow-soft first:ml-0"
            >
              {it.emoji}
            </span>
          ))}
        </span>
        <span>{number}</span>
      </button>
      {open && <ReactionPeople {...props} onClose={() => setOpen(false)} />}
    </>
  )
}
