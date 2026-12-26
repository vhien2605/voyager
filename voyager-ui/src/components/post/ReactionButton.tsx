import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type PointerEvent,
} from 'react'
import { ShortNotice } from '@/components/common/ShortNotice'
import { REACTIONS, reactionOf } from '@/constants/reactions'
import { useReaction, type ReactionProps } from '@/hooks/useReaction'
import type { ReactionKind } from '@/types/post'
import { cn } from '@/utils/cn'

/** Đưa chuột vào chừng này, hay giữ ngón tay chừng này, thì hàng cảm xúc mở. */
const REST = 500
const LEAVE = 300
/** Ngón tay đi quá chừng này (px) là đang cuộn, không phải giữ. */
const SLIP = 10
const EDGE = 8

const FOCUS = 'cursor-pointer focus-visible:shadow-focus focus-visible:outline-none'

/** Nút cảm xúc: bấm là Thích hoặc bỏ; rê chuột, giữ, phím mũi tên lên thì chọn một trong sáu.
 *  Ở bình luận chỉ có chữ. */
export function ReactionButton(props: ReactionProps) {
  const small = props.target.type === 'comment'
  const { mine } = props.reactions
  const chosen = mine ? reactionOf(mine) : undefined
  const { react, error, dismiss } = useReaction(props)
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const main = useRef<HTMLButtonElement>(null)
  const floating = useRef<HTMLDivElement>(null)
  const timer = useRef<number>(undefined)
  /** Vừa mở bằng cách giữ: lần thả tay không tính là bấm. */
  const held = useRef(false)
  const touch = useRef<{ x: number; y: number }>(undefined)
  /** Mở bằng phím hay nút riêng: tiêu điểm vào hàng. */
  const enter = useRef(false)

  const stop = () => clearTimeout(timer.current)
  const later = (ms: number, work: () => void) => {
    stop()
    timer.current = window.setTimeout(work, ms)
  }
  useEffect(() => () => clearTimeout(timer.current), [])

  const close = () => {
    stop()
    setOpen(false)
  }
  const choices = () => [...(floating.current?.querySelectorAll('button') ?? [])]
  const focusRow = () =>
    (choices().find((it) => it.getAttribute('aria-pressed') === 'true') ?? choices()[0])?.focus()
  const openInto = () => {
    stop()
    dismiss()
    if (open) return focusRow()
    enter.current = true
    setOpen(true)
  }

  // Sát mép phải thì đẩy sang trái cho đủ chỗ, không quá mép trái.
  useLayoutEffect(() => {
    const box = floating.current
    if (!box) return
    box.style.left = '0px'
    const { left, right } = box.getBoundingClientRect()
    const over = right - (document.documentElement.clientWidth - EDGE)
    if (over > 0) box.style.left = `${-Math.min(over, left - EDGE)}px`
  }, [open, error])

  useLayoutEffect(() => {
    if (open && enter.current) focusRow()
    enter.current = false
  }, [open])

  useEffect(() => {
    if (!open) return
    const outside = (event: globalThis.PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])

  const backToMain = () => {
    close()
    main.current?.focus()
  }

  const pick = (kind: ReactionKind) => {
    react(mine === kind ? null : kind)
    if (root.current?.contains(document.activeElement)) main.current?.focus()
    close()
  }

  const onKeyDown = (event: KeyboardEvent) => {
    held.current = false
    if (event.key === 'ArrowUp') {
      event.preventDefault()
      openInto()
    } else if (event.key === 'Escape' && open) {
      // Không để Esc đóng luôn hộp thoại đang chứa nút.
      event.preventDefault()
      event.stopPropagation()
      backToMain()
    } else if (open && (event.key === 'ArrowLeft' || event.key === 'ArrowRight')) {
      const all = choices()
      const at = all.indexOf(document.activeElement as HTMLButtonElement)
      if (at < 0) return
      event.preventDefault()
      all[(at + (event.key === 'ArrowRight' ? 1 : all.length - 1)) % all.length].focus()
    }
  }

  const onPointerDown = (event: PointerEvent) => {
    held.current = false
    if (event.pointerType === 'mouse') return
    touch.current = { x: event.clientX, y: event.clientY }
    later(REST, () => {
      held.current = true
      setOpen(true)
    })
  }
  const onPointerMove = (event: PointerEvent) => {
    const from = touch.current
    if (from && Math.hypot(event.clientX - from.x, event.clientY - from.y) > SLIP) stop()
  }
  const release = (event: PointerEvent) => {
    if (event.pointerType === 'mouse') return
    touch.current = undefined
    stop()
  }

  return (
    <div
      ref={root}
      className={cn('relative', small ? 'inline-flex' : 'flex')}
      onKeyDown={onKeyDown}
      onPointerEnter={(event) => event.pointerType === 'mouse' && later(REST, () => setOpen(true))}
      onPointerLeave={(event) => event.pointerType === 'mouse' && later(LEAVE, close)}
      onBlur={(event) => {
        // Safari bấm chuột không giữ tiêu điểm (`relatedTarget` trống): chuột đã lo phần đó.
        const next = event.relatedTarget
        if (next && !event.currentTarget.contains(next)) close()
      }}
    >
      <button
        ref={main}
        type="button"
        aria-pressed={!!mine}
        aria-keyshortcuts="ArrowUp"
        onClick={() => {
          if (held.current) {
            held.current = false
            return
          }
          close()
          react(mine ? null : 'LIKE')
        }}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={release}
        onPointerCancel={release}
        onContextMenu={(event) => event.preventDefault()}
        className={cn(
          'touch-manipulation font-display whitespace-nowrap select-none [-webkit-touch-callout:none]',
          FOCUS,
          small
            ? 'rounded-full px-2 py-1 text-xs font-bold hover:bg-canvas'
            : 'flex h-10 grow items-center justify-center gap-2 rounded-full px-2 text-sm font-semibold hover:bg-canvas',
          chosen?.colour ?? 'text-ink-2',
        )}
      >
        {!small && (
          <span aria-hidden className="flex w-6 justify-center text-xl leading-none">
            {chosen ? chosen.emoji : <span className="material-symbols-outlined">thumb_up</span>}
          </span>
        )}
        {chosen?.name ?? 'Thích'}
      </button>
      {/* Cho trình đọc màn hình và bàn phím: chỉ hiện ra khi nhận tiêu điểm. */}
      <span className="absolute top-full left-0 z-20">
        <button
          type="button"
          aria-label="Chọn cảm xúc khác"
          aria-expanded={open}
          onClick={openInto}
          className={cn(
            'sr-only rounded-full bg-white text-xs font-semibold whitespace-nowrap text-primary shadow-card focus:not-sr-only focus:px-3 focus:py-1',
            FOCUS,
          )}
        >
          Chọn cảm xúc
        </button>
      </span>
      {(open || error) && (
        // Khoảng đệm dưới thuộc khung, để chuột đi từ nút lên hàng không rơi ra ngoài.
        <div ref={floating} className="absolute bottom-full left-0 z-30 w-max pb-2">
          {open ? (
            <div
              role="group"
              aria-label="Chọn cảm xúc"
              onContextMenu={(event) => event.preventDefault()}
              className="flex gap-0.5 rounded-full border border-line bg-white p-1 shadow-card select-none [-webkit-touch-callout:none]"
            >
              {REACTIONS.map((it) => (
                <button
                  key={it.kind}
                  type="button"
                  aria-label={it.name}
                  title={it.name}
                  aria-pressed={mine === it.kind}
                  onClick={() => pick(it.kind)}
                  className={cn(
                    'grid size-10 place-items-center rounded-full text-2xl leading-none motion-safe:transition-transform hover:scale-125 focus-visible:scale-125',
                    FOCUS,
                    mine === it.kind && 'bg-pc',
                  )}
                >
                  <span aria-hidden>{it.emoji}</span>
                </button>
              ))}
            </div>
          ) : (
            <div className="w-[min(18rem,calc(100vw-1rem))] text-sm text-danger">
              <ShortNotice contentKey={error!} closeLabel="Đóng thông báo" onDone={dismiss}>
                <p className="grow self-center px-2">{error}</p>
              </ShortNotice>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
