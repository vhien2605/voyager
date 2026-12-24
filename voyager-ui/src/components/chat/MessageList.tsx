import { memo, useCallback, useLayoutEffect, useRef } from 'react'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import type { PendingMessage } from '@/contexts/chatStore'
import type { ChatMember, ChatMessage } from '@/types/api'
import {
  messageTime,
  needsSeparator,
  personName,
  receiptMarks,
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

interface RowProps {
  mine: boolean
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
  onResend: (message: PendingMessage) => void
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
    if (key !== 'seen') return Object.is(a[key], b[key])
    if (!a.seen || !b.seen) return a.seen === b.seen
    return a.seen.length === b.seen.length && a.seen.every((it, i) => samePerson(it, b.seen![i]))
  })
}

/** Một dòng tin; chỉ vẽ lại khi cái nó hiện thật sự đổi. */
const MessageRow = memo(function MessageRow({
  mine,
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
  onResend,
}: RowProps) {
  // Tin đang đi và tin vừa lưu dùng cùng một chỗ và cùng kiểu chữ: đổi chữ không xê dịch.
  const state = waiting && waiting.status !== 'sent' ? waiting.status : undefined
  const line = state ? problem(waiting!) : status
  const time = messageTime(at, now)
  return (
    <li className={cn(last && 'mb-2')}>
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
          <p
            data-anchor
            data-seq={seq}
            dir="auto"
            title={time}
            className={cn(
              'max-w-full rounded-3xl px-4 py-2 wrap-anywhere whitespace-pre-wrap shadow-soft',
              mine ? 'bg-primary text-white' : 'bg-canvas text-ink',
            )}
          >
            {text}
          </p>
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
                  onClick={() => onResend(waiting!)}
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

export function MessageList({
  myId,
  other,
  members,
  pointers,
  lastSeq,
  messages,
  pending,
  onResend,
}: {
  myId: string
  other?: ChatMember
  members: ChatMember[]
  pointers: Pointers
  lastSeq: number
  messages: ChatMessage[]
  pending: PendingMessage[]
  /** Cả khi ô soạn đang khoá: tin có thể đã tới máy chủ, máy chủ quyết. */
  onResend: (message: PendingMessage) => void
}) {
  // Một hàm cố định cho mọi dòng, luôn gọi `onResend` mới nhất.
  const latest = useRef(onResend)
  useLayoutEffect(() => {
    latest.current = onResend
  })
  const resend = useCallback((message: PendingMessage) => latest.current(message), [])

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
  const rows = [
    ...messages.map((it) => ({
      key: it.clientMessageId ?? String(it.seq),
      seq: it.seq as number | undefined,
      mine: it.senderId === myId,
      text: it.text,
      at: it.sentAt,
      waiting: undefined as PendingMessage | undefined,
    })),
    ...waitingRows.map((it) => ({
      key: it.clientMessageId,
      seq: undefined,
      mine: true,
      text: it.text,
      at: it.createdAt,
      waiting: it,
    })),
  ]

  return (
    <ol aria-label={`Tin nhắn với ${personName(other)}`} className="flex flex-col gap-0.5">
      {rows.map(({ key, ...row }, i) => {
        const next = rows[i + 1]
        const stored = row.seq ?? row.waiting?.seq
        return (
          <MessageRow
            key={key}
            {...row}
            now={now}
            separated={needsSeparator(rows[i - 1]?.at, row.at)}
            last={!next || next.mine !== row.mine || needsSeparator(row.at, next.at)}
            other={row.mine ? undefined : other}
            status={stored && marks.status?.seq === stored ? marks.status.text : undefined}
            seen={stored ? marks.seen.get(stored)?.map((id) => people.get(id)!) : undefined}
            onResend={resend}
          />
        )
      })}
    </ol>
  )
}
