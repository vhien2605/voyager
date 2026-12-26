import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { publicProfilePath } from '@/constants/paths'
import { REACTIONS, reactionOf } from '@/constants/reactions'
import type { ReactionProps } from '@/hooks/useReaction'
import { reactionService, type ReactionPeoplePage } from '@/services/reactionService'
import type { ApiError } from '@/types/api'
import type { ReactionKind } from '@/types/post'
import { personName } from '@/utils/chat'
import { cn } from '@/utils/cn'

/** Hộp "ai đã bày tỏ": lọc theo loại, mới nhất trước, cuộn tới đáy thì tải thêm. */
export function ReactionPeople({
  target,
  reactions,
  onGone,
  onClose,
}: ReactionProps & { onClose: () => void }) {
  /** Trang đang hỏi; mỗi lần là một đối tượng mới, nên hỏi lại cùng trang cũng được. */
  const [asked, setAsked] = useState<{ kind?: ReactionKind; cursor?: string }>({})
  const [items, setItems] = useState<ReactionPeoplePage['items']>([])
  const [next, setNext] = useState<string | null>(null)
  const [totals, setTotals] = useState(reactions)
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading')
  const end = useRef<HTMLDivElement>(null)
  const gone = useRef({ onGone, onClose })
  const { type, id } = target

  useEffect(() => {
    let late = false
    reactionService.people({ type, id }, asked.kind, asked.cursor).then(
      (page) => {
        if (late) return
        setItems((before) => {
          if (!asked.cursor) return page.items
          // Có người mới bày tỏ thì trang sau có thể lặp người của trang trước.
          const seen = new Set(before.map((it) => it.person.userId))
          return [...before, ...page.items.filter((it) => !seen.has(it.person.userId))]
        })
        setNext(page.nextCursor)
        setTotals((current) => ({ ...current, total: page.total, counts: page.counts }))
        setState('ready')
      },
      (failure: ApiError) => {
        if (late) return
        if (failure.status !== 404) return setState('failed')
        gone.current.onClose()
        gone.current.onGone()
      },
    )
    return () => {
      late = true
    }
  }, [type, id, asked])

  const ask = (kind?: ReactionKind, cursor?: string) => {
    setState('loading')
    setAsked({ kind, cursor })
  }

  useEffect(() => {
    if (state !== 'ready' || !next) return
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((it) => it.isIntersecting)) ask(asked.kind, next)
    })
    observer.observe(end.current!)
    return () => observer.disconnect()
  }, [state, next, asked.kind])

  const choose = (kind?: ReactionKind) => {
    if (kind === asked.kind) return
    setItems([])
    setNext(null)
    ask(kind)
  }

  const tabs = [
    { kind: undefined, name: 'Tất cả', symbol: 'Tất cả', count: totals.total },
    ...REACTIONS.filter((it) => totals.counts[it.kind] > 0).map((it) => ({
      kind: it.kind,
      name: it.name,
      symbol: it.emoji,
      count: totals.counts[it.kind],
    })),
  ]

  return (
    <Dialog title="Cảm xúc" onClose={onClose}>
      <div role="group" aria-label="Lọc theo cảm xúc" className="mt-3 flex flex-wrap gap-1">
        {tabs.map((tab) => (
          <button
            key={tab.name}
            type="button"
            aria-label={`${tab.name}: ${tab.count.toLocaleString('vi-VN')}`}
            title={tab.name}
            aria-pressed={tab.kind === asked.kind}
            onClick={() => choose(tab.kind)}
            className={cn(
              'cursor-pointer rounded-full px-3 py-1.5 font-display text-sm font-semibold focus-visible:shadow-focus focus-visible:outline-none',
              tab.kind === asked.kind ? 'bg-pc text-primary' : 'text-ink-2 hover:bg-canvas',
            )}
          >
            {tab.symbol} {tab.count.toLocaleString('vi-VN')}
          </button>
        ))}
      </div>
      {/* Cao cố định để hộp không nhảy khi đổi loại. */}
      <div className="mt-2 h-[min(20rem,50vh)] overflow-y-auto">
        <ul className="flex flex-col">
          {items.map(({ person, kind }) => (
            <li key={person.userId} className="flex items-center gap-3 p-2">
              <span className="relative shrink-0">
                <PersonAvatar
                  person={{ displayName: personName(person), avatar: person.avatar }}
                  size={10}
                />
                <span
                  role="img"
                  aria-label={reactionOf(kind).name}
                  className="absolute -right-1 -bottom-1 grid size-5 place-items-center rounded-full bg-white text-xs leading-none shadow-soft"
                >
                  {reactionOf(kind).emoji}
                </span>
              </span>
              {person.username && person.displayName ? (
                <Link
                  to={publicProfilePath(person.username)}
                  onClick={onClose}
                  className="min-w-0 truncate rounded font-semibold hover:underline focus-visible:shadow-focus focus-visible:outline-none"
                >
                  {person.displayName}
                </Link>
              ) : (
                <span className="min-w-0 truncate font-semibold">{personName(person)}</span>
              )}
            </li>
          ))}
        </ul>
        {state === 'loading' && (
          <p role="status" className="p-3 text-center text-sm text-ink-2">
            Đang tải…
          </p>
        )}
        {state === 'ready' && !next && items.length === 0 && (
          <p className="p-6 text-center text-sm text-ink-2">Chưa có ai để hiện ở đây.</p>
        )}
        {state === 'failed' && (
          <div role="alert" className="flex flex-col items-center gap-2 p-3">
            <p className="text-sm text-danger">Chưa tải được danh sách.</p>
            <Button variant="soft" onClick={() => ask(asked.kind, asked.cursor)}>
              Thử lại
            </Button>
          </div>
        )}
        <div ref={end} className="h-px" />
      </div>
      <div className="mt-3 flex justify-end">
        <Button data-safe variant="soft" onClick={onClose}>
          Đóng
        </Button>
      </div>
    </Dialog>
  )
}
