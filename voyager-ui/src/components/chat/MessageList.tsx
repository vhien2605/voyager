import {
  memo,
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type FocusEvent,
  type KeyboardEvent,
  type PointerEvent,
} from 'react'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import type { PendingMessage } from '@/contexts/chatStore'
import type { ChatMember, ChatMessage, ChatQuote } from '@/types/api'
import {
  messageTime,
  needsSeparator,
  personName,
  receiptMarks,
  RECALLED,
  RECALLED_MINE,
  today,
  type Pointers,
} from '@/utils/chat'
import { cn } from '@/utils/cn'

const seconds = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium', hour12: false })

function problem({ status, retryAt }: PendingMessage) {
  if (status === 'sent') return ''
  if (status === 'sending') return 'Đang gửi…'
  if (status === 'limited') {
    const from = retryAt ? `từ ${seconds.format(new Date(retryAt))}` : 'sau ít phút'
    return `Bạn gửi quá nhanh. Gửi lại được ${from}.`
  }
  return 'Chưa gửi được.'
}

/** Số ảnh "đã xem" nhiều nhất dưới một tin, còn lại ghi "+n". */
const FACES = 5

/** Ảnh nhỏ của những người đã xem tới tin ở trên; trình đọc màn hình chỉ đọc tên. */
function SeenBy({ people }: { people: ChatMember[] }) {
  return (
    <div className="mt-1 flex justify-end">
      <span className="sr-only">Đã xem: {people.map(personName).join(', ')}</span>
      <span aria-hidden className="flex items-center gap-0.5">
        {people.slice(0, FACES).map((it) => (
          <ChatAvatar key={it.userId} person={it} size={4} />
        ))}
        {people.length > FACES && (
          <span className="text-xs text-ink-2">+{people.length - FACES}</span>
        )}
      </span>
    </div>
  )
}

/** Giữ ngón tay chừng này thì hiện nút; xê quá chừng kia là đang cuộn hay chọn chữ. */
const HOLD = 500
const SLIP = 10

const ACTION =
  'grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-pc hover:text-primary focus-visible:shadow-focus focus-visible:outline-none'

function Actions({
  mine,
  canReply,
  onReply,
  onRecall,
}: {
  mine: boolean
  canReply: boolean
  onReply: () => void
  onRecall: () => void
}) {
  // Đang giữ tiêu điểm mà bị gỡ (tin vừa bị thu hồi) thì tiêu điểm về chính tin đó.
  const box = useCallback((node: HTMLDivElement | null) => {
    return () => {
      if (!node?.contains(document.activeElement)) return
      node.parentElement?.querySelector<HTMLElement>('[data-seq]')?.focus()
    }
  }, [])
  return (
    // Màn hẹp: nổi trên mép bong bóng; từ md: đứng cạnh, về phía giữa. Tuyệt đối để không đẩy dòng nào.
    <div
      ref={box}
      data-actions
      className={cn(
        'absolute top-0 z-10 flex -translate-y-3/4 gap-0.5 rounded-full bg-white p-0.5 shadow-card md:top-1/2 md:-translate-y-1/2',
        mine ? 'right-0 md:right-full md:mr-1' : 'left-0 md:left-full md:ml-1',
      )}
    >
      {canReply && (
        <button
          type="button"
          aria-label="Trả lời"
          title="Trả lời"
          onClick={onReply}
          className={ACTION}
        >
          <span aria-hidden className="material-symbols-outlined">
            reply
          </span>
        </button>
      )}
      {mine && (
        <button
          type="button"
          aria-label="Thu hồi"
          title="Thu hồi"
          onClick={onRecall}
          className={ACTION}
        >
          <span aria-hidden className="material-symbols-outlined">
            undo
          </span>
        </button>
      )}
    </div>
  )
}

/** Việc của một dòng tin; một đối tượng cố định cho mọi dòng. */
interface RowActions {
  resend: (message: PendingMessage) => void
  reply: (seq: number) => void
  recall: (seq: number) => void
  jump: (seq: number) => void
}

interface RowProps {
  mine: boolean
  recalled: boolean
  quote?: ChatQuote
  /** "<by> đã trả lời <whom>", trên trích dẫn. */
  by?: string
  whom?: string
  /** Giữ điểm dừng Tab của cả danh sách. */
  current: boolean
  /** Đang hiện nút. */
  active: boolean
  marked: boolean
  canReply: boolean
  text: string
  at: string
  /** Ngày hôm nay: sang ngày mới thì giờ của tin cũ có thêm ngày. */
  now: string
  seq?: number
  separated: boolean
  /** Tin cuối của một loạt tin liền nhau. */
  last: boolean
  waiting?: PendingMessage
  other?: ChatMember
  status?: string
  seen?: ChatMember[]
  on: RowActions
}

// `GET /{id}` trả đối tượng mới cho cùng một người: so theo cái được vẽ.
const samePerson = (a?: ChatMember, b?: ChatMember) =>
  a?.userId === b?.userId &&
  a?.displayName === b?.displayName &&
  a?.avatar.url128 === b?.avatar.url128 &&
  a?.avatar.url512 === b?.avatar.url512

function sameRow(a: RowProps, b: RowProps) {
  return (Object.keys({ ...a, ...b }) as (keyof RowProps)[]).every((key) => {
    if (key === 'other') return samePerson(a.other, b.other)
    // Mỗi trang lấy lại là một đối tượng mới: so theo cái được vẽ.
    if (key === 'quote') {
      return (
        a.quote?.seq === b.quote?.seq &&
        a.quote?.text === b.quote?.text &&
        a.quote?.recalled === b.quote?.recalled
      )
    }
    if (key !== 'seen') return Object.is(a[key], b[key])
    if (!a.seen || !b.seen) return a.seen === b.seen
    return a.seen.length === b.seen.length && a.seen.every((it, i) => samePerson(it, b.seen![i]))
  })
}

/** Một dòng tin; chỉ vẽ lại khi cái nó hiện thật sự đổi. */
const MessageRow = memo(function MessageRow({
  mine,
  recalled,
  quote,
  by,
  whom,
  current,
  active,
  marked,
  canReply,
  text,
  at,
  now,
  seq,
  separated,
  last,
  waiting,
  other,
  status,
  seen,
  on,
}: RowProps) {
  // Tin đang đi và tin vừa lưu dùng cùng một chỗ và cùng kiểu chữ: đổi chữ không xê dịch.
  const state = waiting && waiting.status !== 'sent' ? waiting.status : undefined
  const line = state ? problem(waiting!) : status
  const time = messageTime(at, now)
  const quoted = quote && (quote.recalled ? RECALLED : quote.text)
  return (
    <li data-row={seq} className={cn(last && 'mb-2')}>
      {separated && (
        <p aria-hidden className="py-2 text-center text-xs font-semibold text-ink-2">
          {time}
        </p>
      )}
      <div className={cn('flex items-end gap-2', mine && 'justify-end')}>
        {!mine && (
          <span className="w-8 shrink-0">
            {last && (
              <span data-avatar className="block">
                <ChatAvatar person={other} size={8} />
              </span>
            )}
          </span>
        )}
        <div
          className={cn(
            'flex max-w-[80%] min-w-0 flex-col md:max-w-[70%]',
            mine ? 'items-end' : 'items-start',
          )}
        >
          <span className="sr-only">
            {mine ? 'Bạn' : personName(other)}, {time}:
          </span>
          {/* Khung định vị cho nút nổi, và để bong bóng đè lên mép trích dẫn. Chỉ ở dòng cần nó:
              mỗi khung là một lớp vẽ, 2.000 khung làm từng phím gõ chậm hẳn. */}
          <div className={cn('flex max-w-full', (active || quote) && 'relative')}>
            <p
              data-anchor
              data-seq={seq}
              data-marked={marked || undefined}
              tabIndex={seq === undefined ? undefined : current ? 0 : -1}
              dir="auto"
              title={time}
              className={cn(
                'max-w-full min-w-0 rounded-3xl px-4 py-2 wrap-anywhere whitespace-pre-wrap focus-visible:shadow-focus focus-visible:outline-none motion-safe:transition-shadow',
                recalled
                  ? 'border border-dashed border-control bg-white text-ink-2 italic'
                  : cn('shadow-soft', mine ? 'bg-primary text-white' : 'bg-canvas text-ink'),
                marked && 'ring-4 ring-primary/50',
              )}
            >
              {recalled ? (mine ? RECALLED_MINE : RECALLED) : text}
            </p>
            {active && !recalled && (canReply || mine) && (
              <Actions
                mine={mine}
                canReply={canReply}
                onReply={() => on.reply(seq!)}
                onRecall={() => on.recall(seq!)}
              />
            )}
          </div>
          {/* Đứng sau bong bóng trong DOM để Tab đi từ tin tới nút rồi mới tới trích dẫn. */}
          {quote && (
            <>
              <p data-caption className="order-[-2] px-2 text-xs wrap-anywhere text-ink-2">
                <bdi>{by}</bdi> đã trả lời <bdi>{whom}</bdi>
              </p>
              <button
                type="button"
                aria-label={`Tới tin gốc: ${quoted}`}
                tabIndex={seq === undefined || current ? 0 : -1}
                onClick={() => on.jump(quote.seq)}
                className={cn(
                  'order-[-1] -mb-2 max-w-full cursor-pointer rounded-3xl bg-canvas px-4 pt-2 pb-3 text-left text-sm text-ink-2 opacity-80 focus-visible:shadow-focus focus-visible:outline-none',
                  quote.recalled && 'italic',
                )}
              >
                <span dir="auto" className="line-clamp-2 wrap-anywhere">
                  {quoted}
                </span>
              </button>
            </>
          )}
          {line && (
            <div
              className={cn(
                'mt-1 flex flex-wrap items-center justify-end gap-x-2 text-xs',
                state && state !== 'sending' ? 'text-danger' : 'text-ink-2',
              )}
            >
              <span>{line}</span>
              {state && state !== 'sending' && (
                <button
                  type="button"
                  onClick={() => on.resend(waiting!)}
                  className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
                >
                  Gửi lại
                </button>
              )}
            </div>
          )}
        </div>
      </div>
      {seen && <SeenBy people={seen} />}
    </li>
  )
}, sameRow)

type Within = false | 'row' | 'actions'

const rowOf = (target: EventTarget) => (target as Element).closest<HTMLElement>('li[data-row]')

/** Tin nào đang hiện nút (chuột, tiêu điểm, giữ ngón tay) và tin nào giữ điểm dừng Tab. Nghe ở
 *  thẻ danh sách nên đổi tin chỉ vẽ lại hai dòng liên quan. */
function useActiveRow() {
  const [pointed, setPointed] = useState<number>()
  const [held, setHeld] = useState<number>()
  const [focused, setFocused] = useState<number>()
  const [within, setWithin] = useState<Within>(false)
  /** Chuột hay tiêu điểm đổi sau cùng thì thắng. */
  const [lead, setLead] = useState<'pointer' | 'focus'>('focus')
  const finger = useRef<{ x: number; y: number; timer: ReturnType<typeof setTimeout> }>(undefined)
  /** Vừa chạm bằng ngón tay: tiêu điểm do cú chạm không tính là "đang đứng ở tin". */
  const touched = useRef(false)

  const release = () => {
    clearTimeout(finger.current?.timer)
    finger.current = undefined
  }
  useEffect(() => release, [])

  useEffect(() => {
    if (held === undefined) return
    const outside = (event: Event) => {
      if (rowOf(event.target!)?.dataset.row !== String(held)) setHeld(undefined)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [held])

  const active =
    within === 'actions'
      ? focused
      : (held ??
        (lead === 'pointer'
          ? (pointed ?? (within ? focused : undefined))
          : within
            ? focused
            : pointed))

  const seqOf = (target: EventTarget) => {
    const row = rowOf(target)
    return row ? Number(row.dataset.row) : undefined
  }

  return {
    active,
    focused,
    handlers: {
      onPointerOver: (event: PointerEvent) => {
        if (event.pointerType === 'touch') return
        setPointed(seqOf(event.target))
        setHeld(undefined)
        setLead('pointer')
      },
      onPointerLeave: (event: PointerEvent) => {
        if (event.pointerType !== 'touch') setPointed(undefined)
      },
      onPointerDown: (event: PointerEvent) => {
        touched.current = event.pointerType === 'touch'
        release()
        const seq = seqOf(event.target)
        if (!touched.current || seq === undefined) return
        const timer = setTimeout(() => setHeld(seq), HOLD)
        finger.current = { x: event.clientX, y: event.clientY, timer }
      },
      onPointerMove: (event: PointerEvent) => {
        const from = finger.current
        if (from && Math.hypot(event.clientX - from.x, event.clientY - from.y) > SLIP) release()
      },
      onPointerUp: release,
      onPointerCancel: release,
      onKeyDownCapture: () => void (touched.current = false),
      onFocus: (event: FocusEvent) => {
        const seq = seqOf(event.target)
        if (seq !== undefined) setFocused(seq)
        if (touched.current) return
        const actions = (event.target as Element).closest('[data-actions]')
        setWithin(actions ? 'actions' : 'row')
        setLead('focus')
        if (!actions) setHeld(undefined)
      },
      onBlur: (event: FocusEvent) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setWithin(false)
      },
      onKeyDown: (event: KeyboardEvent<HTMLElement>) => {
        const { key, shiftKey, ctrlKey, altKey, metaKey } = event
        if (!['ArrowUp', 'ArrowDown', 'Home', 'End'].includes(key)) return
        const seq = seqOf(event.target)
        if (seq === undefined || shiftKey || ctrlKey || altKey || metaKey) return
        event.preventDefault()
        const all = [...event.currentTarget.querySelectorAll<HTMLElement>('[data-seq]')]
        const here = all.findIndex((it) => it.dataset.seq === String(seq))
        const to = { ArrowUp: here - 1, ArrowDown: here + 1, Home: 0, End: all.length - 1 }
        all[to[key as keyof typeof to]]?.focus()
      },
    },
  }
}

export function MessageList({
  myId,
  other,
  members,
  pointers,
  lastSeq,
  messages,
  pending,
  canReply,
  marked,
  onResend,
  onReply,
  onRecall,
  onJump,
}: {
  myId: string
  other?: ChatMember
  members: ChatMember[]
  pointers: Pointers
  lastSeq: number
  messages: ChatMessage[]
  pending: PendingMessage[]
  /** `false` khi ô soạn đang khoá. */
  canReply: boolean
  /** Tin gốc vừa được đưa tới. */
  marked?: number
  /** Cả khi ô soạn đang khoá: tin có thể đã tới máy chủ, máy chủ quyết. */
  onResend: (message: PendingMessage) => void
  onReply: (seq: number) => void
  onRecall: (seq: number) => void
  onJump: (seq: number) => void
}) {
  // Một đối tượng cố định cho mọi dòng, luôn gọi hàm mới nhất.
  const latest = useRef({ onResend, onReply, onRecall, onJump })
  useLayoutEffect(() => {
    latest.current = { onResend, onReply, onRecall, onJump }
  })
  const [on] = useState<RowActions>(() => ({
    resend: (message) => latest.current.onResend(message),
    reply: (seq) => latest.current.onReply(seq),
    recall: (seq) => latest.current.onRecall(seq),
    jump: (seq) => latest.current.onJump(seq),
  }))
  const { active, focused, handlers } = useActiveRow()

  // Máy chủ đã có tin cùng mã thì bản đang chờ không hiện nữa.
  const waitingRows = pending.filter(
    (it) => !messages.some((m) => m.clientMessageId === it.clientMessageId),
  )
  const marks = receiptMarks({
    myId,
    memberIds: members.map((it) => it.userId),
    pointers,
    messages,
    sent: waitingRows.flatMap((it) => (it.seq ? [it.seq] : [])),
    lastSeq,
  })
  const people = new Map(members.map((it) => [it.userId, it]))
  const now = today()
  const stop = messages.some((it) => it.seq === focused) ? focused : messages.at(-1)?.seq
  /** Ai trả lời ai, nhìn từ phía người đang đọc. */
  const who = (sender: string, quote: ChatQuote | null | undefined) =>
    quote && {
      quote,
      by: sender === myId ? 'Bạn' : personName(people.get(sender)),
      whom:
        quote.senderId === sender
          ? 'chính mình'
          : quote.senderId === myId
            ? 'bạn'
            : personName(people.get(quote.senderId)),
    }
  const rows = [
    ...messages.map((it) => ({
      key: it.clientMessageId ?? String(it.seq),
      seq: it.seq as number | undefined,
      mine: it.senderId === myId,
      text: it.text,
      at: it.sentAt,
      recalled: it.recalled,
      canReply: canReply && it.kind !== 'SYSTEM',
      // Dòng hệ thống không thu hồi được.
      system: it.kind === 'SYSTEM',
      reply: who(it.senderId, it.replyTo),
      waiting: undefined as PendingMessage | undefined,
    })),
    ...waitingRows.map((it) => ({
      key: it.clientMessageId,
      seq: undefined,
      mine: true,
      text: it.text,
      at: it.createdAt,
      recalled: false,
      canReply: false,
      system: false,
      reply: who(myId, it.replyTo),
      waiting: it,
    })),
  ]

  return (
    <ol
      aria-label={`Tin nhắn với ${personName(other)}`}
      className="flex flex-col gap-0.5"
      {...handlers}
    >
      {rows.map(({ key, reply, system, ...row }, i) => {
        const next = rows[i + 1]
        const stored = row.seq ?? row.waiting?.seq
        const here = row.seq !== undefined
        return (
          <MessageRow
            key={key}
            {...row}
            {...reply}
            now={now}
            separated={needsSeparator(rows[i - 1]?.at, row.at)}
            last={!next || next.mine !== row.mine || needsSeparator(row.at, next.at)}
            other={row.mine ? undefined : other}
            current={here && row.seq === stop}
            active={here && !system && row.seq === active}
            marked={here && row.seq === marked}
            status={stored && marks.status?.seq === stored ? marks.status.text : undefined}
            seen={stored ? marks.seen.get(stored)?.map((id) => people.get(id)!) : undefined}
            on={on}
          />
        )
      })}
    </ol>
  )
}
