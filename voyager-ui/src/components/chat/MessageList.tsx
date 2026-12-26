import { memo, useCallback, useLayoutEffect, useRef, useState } from 'react'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { MessagePictures } from '@/components/chat/MessagePictures'
import { PostShareCard } from '@/components/chat/PostShareCard'
import type { PendingMessage, LocalPicture } from '@/contexts/chatStore'
import { useActiveRow, useRowState, type ActiveRow } from '@/hooks/useActiveRow'
import { usePostCards, type CardState } from '@/hooks/usePostCards'
import type { Attachment, ChatMember, ChatMessage, ChatPerson, ChatQuote } from '@/types/api'
import {
  messageTime,
  needsSeparator,
  personName,
  quoteWords,
  receiptMarks,
  systemSentence,
  type FindPerson,
  RECALLED,
  RECALLED_MINE,
  today,
  type Pointers,
} from '@/utils/chat'
import { cn } from '@/utils/cn'
import { isVideo } from '@/utils/video'

const seconds = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium', hour12: false })

const uploaded = (files: LocalPicture[]) => (isVideo(files[0].file) ? 'video' : 'ảnh')

function problem(waiting: PendingMessage) {
  const { status, retryAt, videoLimit, pictures, posting, progress } = waiting
  if (status === 'sent') return ''
  if (status === 'sending') {
    return pictures && !posting ? `Đang tải ${uploaded(pictures)} lên… ${progress}%` : 'Đang gửi…'
  }
  if (status === 'limited' && videoLimit) {
    const from = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
    return `Bạn đã gửi 20 video trong 24 giờ. Gửi tiếp được ${from}.`
  }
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

const ACTION =
  'grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-pc hover:text-primary focus-visible:shadow-focus focus-visible:outline-none'

function Actions({
  current,
  mine,
  canReply,
  onReply,
  onRecall,
}: {
  /** Tin này giữ điểm dừng Tab. Nút hiện ra chỉ vì chuột nằm trên tin thì Tab không vào. */
  current: boolean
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
          tabIndex={current ? 0 : -1}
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
          tabIndex={current ? 0 : -1}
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
  cancel: (message: PendingMessage) => void
  view: (seq: number, id: string, opener: HTMLElement) => void
  retryCards: () => void
  renewCard: (postId: string) => Promise<unknown>
}

interface RowProps {
  conversationId: string
  attachments?: Attachment[]
  /** Bài được chia sẻ trong tin, và câu trả lời về thẻ của nó. */
  postId?: string
  card?: CardState
  mine: boolean
  recalled: boolean
  quote?: ChatQuote
  /** "<by> đã trả lời <whom>", trên trích dẫn. */
  by?: string
  whom?: string
  /** Dòng tự đọc ở đây mình có đang hiện nút, có giữ điểm dừng Tab không. */
  rows: ActiveRow
  /** Tin đã lưu, không phải dòng hệ thống: hiện được nút. */
  pickable: boolean
  /** Tin mới nhất trong cửa sổ. */
  newest: boolean
  marked: boolean
  canReply: boolean
  text: string
  at: string
  /** Ngày hôm nay: sang ngày mới thì giờ của tin cũ có thêm ngày. */
  now: string
  seq?: number
  separated: boolean
  /** Tin đầu của một loạt tin liền nhau. */
  first: boolean
  /** Tin cuối của một loạt tin liền nhau. */
  last: boolean
  waiting?: PendingMessage
  other?: ChatPerson
  /** Tên người gửi, trên bong bóng đầu của một loạt trong nhóm. */
  sender?: string
  /** Câu của dòng hệ thống; có thì dòng chỉ là câu này, không bong bóng, không nút. */
  system?: string
  status?: string
  seen?: ChatMember[]
  on: RowActions
}

// `GET /{id}` trả đối tượng mới cho cùng một người: so theo cái được vẽ.
const samePerson = (a?: ChatPerson, b?: ChatPerson) =>
  a?.userId === b?.userId &&
  a?.displayName === b?.displayName &&
  a?.avatar.url128 === b?.avatar.url128 &&
  a?.avatar.url512 === b?.avatar.url512

/** Cái được vẽ của các file, gồm cả link. */
const drawn = (files?: Attachment[]) =>
  files?.map((it) => [it.id, it.status, it.error, it.small, it.large].join()).join(';') ?? ''

function sameRow(a: RowProps, b: RowProps) {
  return (Object.keys({ ...a, ...b }) as (keyof RowProps)[]).every((key) => {
    if (key === 'other') return samePerson(a.other, b.other)
    if (key === 'attachments') return drawn(a.attachments) === drawn(b.attachments)
    // Mỗi trang lấy lại là một đối tượng mới: so theo cái được vẽ.
    if (key === 'quote') {
      return (
        a.quote?.seq === b.quote?.seq &&
        a.quote?.text === b.quote?.text &&
        a.quote?.recalled === b.quote?.recalled &&
        a.quote?.attachment === b.quote?.attachment
      )
    }
    if (key !== 'seen') return Object.is(a[key], b[key])
    if (!a.seen || !b.seen) return a.seen === b.seen
    return a.seen.length === b.seen.length && a.seen.every((it, i) => samePerson(it, b.seen![i]))
  })
}

/** Một dòng tin; chỉ vẽ lại khi cái nó hiện thật sự đổi. */
const MessageRow = memo(function MessageRow({
  conversationId,
  attachments,
  postId,
  card,
  mine,
  recalled,
  quote,
  by,
  whom,
  rows,
  pickable,
  newest,
  marked,
  canReply,
  text,
  at,
  now,
  seq,
  separated,
  first,
  last,
  waiting,
  other,
  sender,
  system,
  status,
  seen,
  on,
}: RowProps) {
  const row = useRowState(rows, seq, newest)
  const active = pickable && row.active
  const current = row.current
  // Tin đang đi và tin vừa lưu dùng cùng một chỗ và cùng kiểu chữ: đổi chữ không xê dịch.
  const state = waiting && waiting.status !== 'sent' ? waiting.status : undefined
  const line = state ? problem(waiting!) : status
  const time = messageTime(at, now)
  const quoted = quote && quoteWords(quote)
  const sending = waiting?.pictures
  const count = recalled ? 0 : attachments?.length || sending?.length || 0
  const extra = count > 0 || !!postId
  // Tin chỉ có ảnh hay thẻ bài không có bong bóng rỗng: điểm đứng của tin phủ lên chúng.
  const bare = extra && !text
  const holdsVideo = attachments?.length
    ? attachments[0].kind === 'VIDEO'
    : !!sending && uploaded(sending) === 'video'
  const cancellable = !!sending && !!state && !(state === 'sending' && waiting.posting)
  if (system !== undefined) {
    return (
      <li data-row={seq} className="mb-1.5">
        {separated && (
          <p aria-hidden className="py-2 text-center text-xs text-ink-2">
            {time}
          </p>
        )}
        {/* Không có `tabIndex`: không nằm trong đường đi của phím mũi tên. */}
        <p
          data-system
          data-seq={seq}
          title={time}
          className="px-4 py-1 text-center text-xs wrap-anywhere text-ink-2"
        >
          {system}
        </p>
        {seen && <SeenBy people={seen} />}
      </li>
    )
  }
  return (
    <li data-row={seq} className={cn(last && 'mb-1.5')}>
      {separated && (
        <p aria-hidden className="py-2 text-center text-xs text-ink-2">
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
            'flex max-w-[80%] min-w-0 flex-col md:max-w-[65%]',
            mine ? 'items-end' : 'items-start',
          )}
        >
          <span className="sr-only">
            {mine ? 'Bạn' : personName(other)}, {time}:
          </span>
          {/* Trình đọc màn hình đã đọc tên ở dòng trên, mọi tin. */}
          {sender && (
            <p
              data-sender
              aria-hidden
              className="order-[-3] max-w-full truncate px-2 text-xs font-semibold text-ink-2"
            >
              <bdi>{sender}</bdi>
            </p>
          )}
          {/* Khung định vị cho nút nổi, và để bong bóng đè lên mép trích dẫn. Chỉ ở dòng cần nó:
              mỗi khung là một lớp vẽ, 2.000 khung làm từng phím gõ chậm hẳn. */}
          <div
            className={cn(
              'flex max-w-full',
              extra && 'flex-col gap-1',
              extra && (mine ? 'items-end' : 'items-start'),
              (active || quote || extra) && 'relative',
            )}
          >
            <p
              data-anchor
              data-seq={seq}
              data-marked={marked || undefined}
              tabIndex={seq === undefined ? undefined : current ? 0 : -1}
              dir="auto"
              title={time}
              className={cn(
                // Góc nhỏ ở phía người gửi nối các tin của một loạt.
                'rounded-[1.125rem] focus-visible:shadow-focus focus-visible:outline-none motion-safe:transition-shadow',
                !(first || quote) && (mine ? 'rounded-tr-sm' : 'rounded-tl-sm'),
                !last && (mine ? 'rounded-br-sm' : 'rounded-bl-sm'),
                bare
                  ? 'pointer-events-none absolute inset-0 z-[1]'
                  : cn(
                      'max-w-full min-w-0 px-3 py-2 wrap-anywhere whitespace-pre-wrap',
                      recalled
                        ? 'border border-dashed border-control bg-white text-ink-2 italic'
                        : cn(
                            mine ? 'bg-primary text-white' : 'bg-canvas text-ink',
                            // Đè lên mép trích dẫn: viền trắng tách hai khối.
                            quote && 'ring-2 ring-white',
                          ),
                    ),
                marked && 'ring-4 ring-primary/50',
              )}
            >
              {bare ? (
                <span className="sr-only">
                  {postId ? 'bài viết được chia sẻ' : `${count} ${holdsVideo ? 'video' : 'ảnh'}`}
                </span>
              ) : recalled ? (
                mine ? (
                  RECALLED_MINE
                ) : (
                  RECALLED
                )
              ) : (
                text
              )}
            </p>
            {active && !recalled && (canReply || mine) && (
              <Actions
                current={current}
                mine={mine}
                canReply={canReply}
                onReply={() => on.reply(seq!)}
                onRecall={() => on.recall(seq!)}
              />
            )}
            {count > 0 && (
              <MessagePictures
                conversationId={conversationId}
                seq={seq}
                attachments={attachments}
                sending={sending}
                tabIndex={current ? 0 : -1}
                onOpen={on.view}
              />
            )}
            {postId && (
              <PostShareCard
                card={card}
                tabIndex={current ? 0 : -1}
                onRetry={on.retryCards}
                renew={() => on.renewCard(postId)}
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
                tabIndex={current ? 0 : -1}
                onClick={() => on.jump(quote.seq)}
                className={cn(
                  'order-[-1] -mb-3 max-w-full cursor-pointer rounded-[1.125rem] bg-canvas/70 px-3 pt-2 pb-5 text-left text-sm text-ink-2 focus-visible:shadow-focus focus-visible:outline-none',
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
              {state === 'sending' && sending && !waiting!.posting && (
                <span
                  role="progressbar"
                  aria-label={`Tải ${uploaded(sending)} lên`}
                  aria-valuemin={0}
                  aria-valuemax={100}
                  aria-valuenow={waiting!.progress}
                  className="h-1.5 w-20 overflow-hidden rounded-full bg-line"
                >
                  <span
                    className="block h-full bg-primary"
                    style={{ width: `${waiting!.progress}%` }}
                  />
                </span>
              )}
              {state && state !== 'sending' && (
                <button
                  type="button"
                  onClick={() => on.resend(waiting!)}
                  className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
                >
                  Gửi lại
                </button>
              )}
              {cancellable && (
                <button
                  type="button"
                  onClick={() => on.cancel(waiting!)}
                  className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
                >
                  Huỷ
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
  conversationId,
  myId,
  other,
  group,
  find,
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
  onCancel,
  onView,
}: {
  conversationId: string
  myId: string
  /** Người kia của cuộc riêng. */
  other?: ChatMember
  /** Tên nhóm; không có là cuộc riêng. */
  group?: string
  /** Người theo mã, kể cả người đã rời nhóm. */
  find: FindPerson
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
  onCancel: (message: PendingMessage) => void
  onView: (seq: number, id: string, opener: HTMLElement) => void
}) {
  // Một đối tượng cố định cho mọi dòng, luôn gọi hàm mới nhất.
  const { cards, retry, renew } = usePostCards(
    messages.flatMap((it) => (it.sharedPostId ? [it.sharedPostId] : [])),
  )
  const latest = useRef({ onResend, onReply, onRecall, onJump, onCancel, onView, retry, renew })
  useLayoutEffect(() => {
    latest.current = { onResend, onReply, onRecall, onJump, onCancel, onView, retry, renew }
  })
  const activeRow = useActiveRow()
  const [on] = useState<RowActions>(() => ({
    resend: (message) => latest.current.onResend(message),
    // Thả sau: lúc nút bị gỡ thì tiêu điểm đã ở ô soạn.
    reply: (seq) => {
      latest.current.onReply(seq)
      activeRow.letGo()
    },
    recall: (seq) => latest.current.onRecall(seq),
    jump: (seq) => latest.current.onJump(seq),
    cancel: (message) => latest.current.onCancel(message),
    view: (seq, id, opener) => latest.current.onView(seq, id, opener),
    retryCards: () => latest.current.retry(),
    renewCard: (postId) => latest.current.renew(postId),
  }))
  useLayoutEffect(() => activeRow.keep(messages), [activeRow, messages])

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
  const newest = messages.findLast((it) => it.kind !== 'SYSTEM')?.seq
  /** Ai trả lời ai, nhìn từ phía người đang đọc. */
  const who = (sender: string, quote: ChatQuote | null | undefined) =>
    quote && {
      quote,
      by: sender === myId ? 'Bạn' : personName(find(sender)),
      whom:
        quote.senderId === sender
          ? 'chính mình'
          : quote.senderId === myId
            ? 'bạn'
            : personName(find(quote.senderId)),
    }
  const items = [
    ...messages.map((it) => ({
      key: it.clientMessageId ?? String(it.seq),
      seq: it.seq as number | undefined,
      senderId: it.senderId,
      mine: it.senderId === myId,
      text: it.text,
      at: it.sentAt,
      recalled: it.recalled,
      attachments: it.attachments as Attachment[] | undefined,
      postId: it.sharedPostId ?? undefined,
      canReply: canReply && it.kind !== 'SYSTEM',
      system:
        it.kind !== 'SYSTEM'
          ? undefined
          : it.system
            ? systemSentence(it.senderId, it.system, myId, find)
            : '',
      reply: who(it.senderId, it.replyTo),
      waiting: undefined as PendingMessage | undefined,
    })),
    ...waitingRows.map((it) => ({
      key: it.clientMessageId,
      seq: undefined,
      senderId: myId,
      mine: true,
      text: it.text,
      at: it.createdAt,
      recalled: false,
      attachments: undefined,
      postId: undefined,
      canReply: false,
      system: undefined,
      reply: who(myId, it.replyTo),
      waiting: it,
    })),
  ]

  return (
    <ol
      aria-label={group ? `Tin nhắn trong nhóm ${group}` : `Tin nhắn với ${personName(other)}`}
      className="flex flex-col gap-0.5"
      {...activeRow.handlers}
    >
      {items.map(({ key, reply, senderId, ...row }, i) => {
        const next = items[i + 1]
        const previous = items[i - 1]
        const separated = needsSeparator(previous?.at, row.at)
        // Trong nhóm, loạt tin liền nhau là của một người và bị dòng hệ thống cắt ngang.
        const first = !previous || previous.senderId !== senderId || !!previous.system || separated
        const author = row.mine ? undefined : group ? find(senderId) : other
        const stored = row.seq ?? row.waiting?.seq
        const here = row.seq !== undefined
        return (
          <MessageRow
            key={key}
            conversationId={conversationId}
            {...row}
            {...reply}
            card={row.postId ? cards[row.postId] : undefined}
            now={now}
            separated={separated}
            first={first}
            last={
              !next ||
              next.senderId !== senderId ||
              !!next.system ||
              needsSeparator(row.at, next.at)
            }
            other={author}
            sender={group && !row.mine && first ? personName(author) : undefined}
            rows={activeRow}
            pickable={here}
            newest={here && row.seq === newest}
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
