import { ChatAvatar } from '@/components/chat/ChatAvatar'
import type { PendingMessage } from '@/contexts/chatStore'
import type { ChatMember, ChatMessage } from '@/types/api'
import { messageTime, needsSeparator, personName } from '@/utils/chat'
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

export function MessageList({
  myId,
  other,
  messages,
  pending,
  onResend,
}: {
  myId: string
  other?: ChatMember
  messages: ChatMessage[]
  pending: PendingMessage[]
  /** Cả khi ô soạn đang khoá: tin có thể đã tới máy chủ, máy chủ quyết. */
  onResend: (message: PendingMessage) => void
}) {
  const rows = [
    ...messages.map((it) => ({
      key: it.clientMessageId ?? String(it.seq),
      seq: it.seq as number | undefined,
      mine: it.senderId === myId,
      text: it.text,
      at: it.sentAt,
      waiting: undefined as PendingMessage | undefined,
    })),
    // Máy chủ đã có tin cùng mã thì bản đang chờ không hiện nữa.
    ...pending
      .filter((it) => !messages.some((m) => m.clientMessageId === it.clientMessageId))
      .map((it) => ({
        key: it.clientMessageId,
        seq: undefined,
        mine: true,
        text: it.text,
        at: it.createdAt,
        waiting: it,
      })),
  ]
  const name = personName(other)

  return (
    <ol aria-label={`Tin nhắn với ${name}`} className="flex flex-col gap-0.5">
      {rows.map((row, i) => {
        const next = rows[i + 1]
        const separated = needsSeparator(rows[i - 1]?.at, row.at)
        const last = !next || next.mine !== row.mine || needsSeparator(row.at, next.at)
        return (
          <li key={row.key} className={cn(last && 'mb-2')}>
            {separated && (
              <p aria-hidden className="py-2 text-center text-xs font-semibold text-ink-2">
                {messageTime(row.at)}
              </p>
            )}
            <div className={cn('flex items-end gap-2', row.mine && 'justify-end')}>
              {!row.mine && (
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
                  row.mine ? 'items-end' : 'items-start',
                )}
              >
                <span className="sr-only">
                  {row.mine ? 'Bạn' : name}, {messageTime(row.at)}:
                </span>
                <p
                  data-anchor
                  data-seq={row.seq}
                  dir="auto"
                  title={messageTime(row.at)}
                  className={cn(
                    'max-w-full rounded-3xl px-4 py-2 wrap-anywhere whitespace-pre-wrap shadow-soft',
                    row.mine ? 'bg-primary text-white' : 'bg-canvas text-ink',
                  )}
                >
                  {row.text}
                </p>
                {row.waiting && row.waiting.status !== 'sent' && (
                  <div
                    className={cn(
                      'mt-1 flex flex-wrap items-center justify-end gap-x-2 text-xs',
                      row.waiting.status === 'sending' ? 'text-ink-2' : 'text-danger',
                    )}
                  >
                    <span>{problem(row.waiting)}</span>
                    {row.waiting.status !== 'sending' && (
                      <button
                        type="button"
                        onClick={() => onResend(row.waiting!)}
                        className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
                      >
                        Gửi lại
                      </button>
                    )}
                  </div>
                )}
              </div>
            </div>
          </li>
        )
      })}
    </ol>
  )
}
