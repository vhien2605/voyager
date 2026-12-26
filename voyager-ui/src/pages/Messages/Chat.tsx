import {
  useCallback,
  useContext,
  useEffect,
  useEffectEvent,
  useLayoutEffect,
  useRef,
  useState,
} from 'react'
import { useLocation, useNavigate } from 'react-router'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { DropZone } from '@/components/chat/DropZone'
import { InfoPanel } from '@/components/chat/InfoPanel'
import { MessageList } from '@/components/chat/MessageList'
import { PictureViewer } from '@/components/chat/PictureViewer'
import { RecallDialog } from '@/components/chat/RecallDialog'
import { ReplyArea } from '@/components/chat/ReplyArea'
import { ScrollArea } from '@/components/chat/ScrollArea'
import { Button } from '@/components/common/Button'
import { PATHS } from '@/constants/paths'
import { PresenceContext } from '@/contexts/presenceContext'
import { useAuth } from '@/hooks/useAuth'
import type { PendingMessage } from '@/contexts/chatStore'
import { useChat } from '@/hooks/useChat'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import type { SearchScope } from '@/hooks/useMessageSearch'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { Notice } from '@/pages/Messages/Notice'
import { isolate, personName, quoteOf, quoteWords } from '@/utils/chat'
import { cn } from '@/utils/cn'

const ICON_BUTTON =
  'grid size-10 shrink-0 cursor-pointer place-items-center rounded-full text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none'

/** Một cuộc trò chuyện; đổi cuộc thì nơi dùng phải đổi `key`. */
export function Chat({ id, onSearch }: { id: string; onSearch: (scope: SearchScope) => void }) {
  const myId = useAuth().user?.profile.sub ?? ''
  const area = useRef<ScrollArea>(null)
  const chat = useChat(id, area)
  const { conversation, messages, pending, older } = chat
  const group = conversation?.kind === 'GROUP'
  const others = conversation?.members.filter((it) => it.userId !== myId)
  const other = group ? undefined : others?.[0]
  const name = !conversation
    ? 'Tin nhắn'
    : group
      ? (conversation.name ?? 'Nhóm')
      : personName(other)
  useDocumentTitle(name)
  const present = useContext(PresenceContext)
  const online = !!other && present.has(other.userId)
  const [info, setInfo] = useState(false)
  const input = useRef<HTMLTextAreaElement>(null)
  const panel = useRef<HTMLElement>(null)
  const infoButton = useRef<HTMLButtonElement>(null)
  const navigate = useNavigate()
  const store = useChatStore()
  const { arrived, replyTo, reply } = chat
  /** Người theo mã: thành viên, hoặc người đã rời mà một câu trả lời từng nhắc tới. */
  const find = (userId: string) =>
    conversation?.members.find((it) => it.userId === userId) ?? store.person(userId)

  // Bị đưa ra, hoặc đã rời ở tab khác, lúc đang mở nhóm: về danh sách kèm một câu. Link tới một
  // nhóm mình không ở trong thì chưa từng tải được gì, giữ trang báo như cũ.
  const leaving = useRef(false)
  const toList = useCallback(
    (words: string) => {
      store.remove(id)
      const gone = `${words} “${isolate(name)}”.`
      void navigate(PATHS.messages, { replace: true, state: { gone } })
    },
    [store, id, name, navigate],
  )
  const expelled = chat.missing && group
  useEffect(() => {
    if (expelled) toList(leaving.current ? 'Bạn đã rời nhóm' : 'Bạn không còn ở trong nhóm')
  }, [expelled, toList])

  const filesRef = useRef<((files: File[]) => void) | null>(null)
  const addFiles = useCallback((files: File[]) => filesRef.current?.(files), [])

  // Rời cột ảnh để tới tin: tiêu điểm vào khung trước, tin tới thì nhận lấy. Đứng trước effect của
  // `arrived` để không giành lại tiêu điểm của tin.
  const [left, setLeft] = useState(0)
  useLayoutEffect(() => {
    if (left) panel.current?.focus()
  }, [left])

  const { state, key } = useLocation()
  /** Tin được chọn trong kết quả tìm; đi cùng địa chỉ nên tải lại hay lùi lại vẫn đúng. */
  const hit = typeof state?.jump === 'number' ? (state.jump as number) : undefined
  // Bảng thông tin đang che thì đóng, để thấy tin được chọn.
  const [closedFor, setClosedFor] = useState<string>()
  if (hit !== undefined && closedFor !== key) {
    setClosedFor(key)
    setInfo(false)
  }
  const jumpTo = useEffectEvent((seq: number) => chat.jump(seq))
  // Theo `key`: chọn lại đúng kết quả đó vẫn tới.
  useEffect(() => {
    // Tin tới ở lần vẽ sau, nên nó nhận tiêu điểm sau nút mở bảng.
    if (hit !== undefined) jumpTo(hit)
  }, [key, hit])
  // Tin có thể về trước cuộc trò chuyện; lúc đó chưa có dòng nào để đưa vào khung.
  const ready = !!conversation && !!messages

  // Tin gốc vừa tới: đưa vào giữa khung, đứng tiêu điểm ở đó và đánh dấu một lúc.
  const [marked, setMarked] = useState<number>()
  useLayoutEffect(() => {
    if (!arrived) return
    const row = panel.current?.querySelector<HTMLElement>(`[data-seq="${arrived.seq}"]`)
    if (!row) return
    area.current?.reveal(row)
    row.focus({ preventScroll: true })
    setMarked(arrived.seq)
    const timer = setTimeout(() => setMarked(undefined), 2_000)
    return () => clearTimeout(timer)
  }, [arrived, ready])

  const [recalling, setRecalling] = useState<number>()
  // Tin đang hỏi vừa bị thu hồi (từ đây hay tab khác) thì hộp thoại đóng.
  const recalled = useChatSelector((it) => recalling !== undefined && it.isRecalled(id, recalling))
  const asking = recalled ? undefined : recalling
  const asked = useRef<number>(undefined)
  // Trả tiêu điểm sau khi hộp thoại đóng hẳn: lúc còn mở, phần ngoài nó không focus được.
  useLayoutEffect(() => {
    const before = asked.current
    asked.current = asking
    if (before === undefined || asking !== undefined) return
    const row = panel.current?.querySelector<HTMLElement>(`[data-seq="${before}"]`)
    if (row) row.focus()
    else (input.current ?? panel.current)?.focus()
  }, [asking])
  const closeRecall = useCallback(() => setRecalling(undefined), [])

  const cancelReply = useCallback(() => {
    reply(undefined)
    input.current?.focus()
  }, [reply])

  const closeInfo = useCallback(() => setInfo(false), [])
  // Trả tiêu điểm sau khi vẽ lại: lúc bảng còn mở, nút đang ẩn nên trình duyệt không focus được.
  const wasOpen = useRef(false)
  useEffect(() => {
    if (wasOpen.current && !info) {
      infoButton.current?.focus()
      // Khung tin vừa hết bị che.
      area.current?.report()
    }
    wasOpen.current = info
  }, [info])

  const [viewing, setViewing] = useState<{ seq: number; id: string; opener: HTMLElement }>()
  const viewed = viewing && messages?.find((it) => it.seq === viewing.seq)
  const viewable = viewed?.attachments.filter((it) => it.status === 'READY') ?? []
  // Tin vừa thu hồi (hay đã rời cửa sổ) thì đóng, không tự mở lại về sau.
  if (viewing && !viewable.some((it) => it.id === viewing.id)) setViewing(undefined)

  const jumpFromInfo = (seq: number) => {
    // Tiêu điểm sẽ tới tin, không về nút mở bảng.
    wasOpen.current = false
    setInfo(false)
    setLeft((it) => it + 1)
    chat.jump(seq)
  }

  /** Nút vừa bấm sắp biến mất: đưa tiêu điểm về ô soạn, không còn thì về khung. */
  const hold = () => (input.current ?? panel.current)?.focus()
  const resend = (message: PendingMessage) => {
    chat.resend(message)
    hold()
  }

  // Vào từ danh sách thì lùi lại đúng chỗ đó; không thì thay trang này bằng danh sách, để nút Quay
  // lại của điện thoại không nhảy qua lại, và link chat sau đăng nhập không lùi về Keycloak.
  const fromList = state?.fromList === true
  const back = () => void (fromList ? navigate(-1) : navigate(PATHS.messages, { replace: true }))

  if (chat.missing) {
    if (group) return null
    return (
      <Notice
        title="Không có cuộc trò chuyện này"
        text={
          hit === undefined
            ? 'Đường dẫn sai, hoặc bạn không ở trong cuộc trò chuyện.'
            : 'Bạn không còn xem được cuộc trò chuyện này.'
        }
      />
    )
  }

  const loaded = conversation && messages
  const replyName =
    replyTo && (replyTo.senderId === myId ? 'chính mình' : personName(find(replyTo.senderId)))

  return (
    <div className="grid min-h-0 flex-1 grid-cols-[minmax(0,1fr)] grid-rows-[minmax(0,1fr)] gap-3 min-[85rem]:grid-cols-[minmax(0,1fr)_20rem]">
      <section
        ref={panel}
        tabIndex={-1}
        aria-label="Trò chuyện"
        className={cn(
          'col-start-1 row-start-1 flex min-h-0 flex-col overflow-hidden bg-white shadow-card focus:outline-none md:rounded-3xl',
          info && 'max-[85rem]:invisible',
        )}
      >
        <DropZone onFiles={conversation?.canSend ? addFiles : undefined}>
          <header className="relative z-10 flex items-center gap-2 p-2 shadow-[0_1px_3px_rgb(0_72_112/0.1)]">
            <button
              type="button"
              aria-label="Quay lại"
              onClick={back}
              className={cn(ICON_BUTTON, 'md:hidden')}
            >
              <span aria-hidden className="material-symbols-outlined">
                arrow_back
              </span>
            </button>
            {conversation &&
              (group ? <GroupAvatar people={others} /> : <ChatAvatar person={other} size={10} />)}
            <div className="min-w-0 flex-1">
              <h1 className="truncate font-display font-bold">
                <bdi>{name}</bdi>
              </h1>
              {group && (
                <p className="truncate text-xs text-ink-2">
                  {conversation.members.length} thành viên
                </p>
              )}
              {online && <p className="truncate text-xs text-ink-2">Đang online</p>}
            </div>
            {conversation && (
              <button
                type="button"
                aria-label="Tìm tin nhắn trong cuộc này"
                title="Tìm trong cuộc trò chuyện"
                onClick={() => {
                  wasOpen.current = false
                  setInfo(false)
                  onSearch({ id, name })
                }}
                className={ICON_BUTTON}
              >
                <span aria-hidden className="material-symbols-outlined">
                  search
                </span>
              </button>
            )}
            {conversation && (
              <button
                ref={infoButton}
                type="button"
                aria-label="Thông tin cuộc trò chuyện"
                aria-expanded={info}
                aria-controls="chat-info"
                onClick={() => setInfo(true)}
                className={cn(ICON_BUTTON, 'min-[85rem]:hidden')}
              >
                <span aria-hidden className="material-symbols-outlined">
                  info
                </span>
              </button>
            )}
          </header>

          <p role="status" className="sr-only">
            {chat.announcement}
          </p>
          {chat.failed && (
            <div
              role="alert"
              className="flex flex-wrap items-center justify-center gap-2 bg-danger-c p-2 text-sm text-danger"
            >
              <span>Chưa tải được. Kiểm tra mạng rồi thử lại.</span>
              <Button
                variant="outline"
                onClick={() => {
                  chat.retry()
                  hold()
                }}
              >
                Thử lại
              </Button>
            </div>
          )}

          {!loaded && (
            <div className="grid min-h-0 flex-1 place-items-center p-4 text-ink-2">
              {!chat.failed && <p>Đang tải…</p>}
            </div>
          )}
          {loaded && (
            <div className="relative flex min-h-0 flex-1 flex-col">
              {chat.hasNew && (
                <Button
                  onClick={() => {
                    void chat.goNewest()
                    hold()
                  }}
                  className="absolute bottom-2 left-1/2 z-10 -translate-x-1/2 whitespace-nowrap"
                >
                  {chat.unseen ? 'Tin nhắn mới' : 'Tới tin mới nhất'}
                </Button>
              )}
              <ScrollArea
                ref={area}
                sent={chat.sent}
                stick={chat.tail}
                onNearBottom={chat.nearBottom}
                onNearTop={() => older !== 'failed' && void chat.loadOlder()}
                onBottom={chat.bottomed}
                onSeen={chat.seen}
              >
                {messages.length > 0 && messages[0].seq > 1 && (
                  <Button
                    variant="soft"
                    aria-disabled={older === 'loading'}
                    onClick={() => void chat.loadOlder()}
                    className="mx-auto mb-3 shrink-0"
                  >
                    {older === 'loading' && 'Đang tải…'}
                    {older === 'failed' && 'Thử tải lại tin cũ'}
                    {older === 'idle' && 'Tải tin cũ hơn'}
                  </Button>
                )}
                {messages[0]?.seq === 1 && (
                  <p className="mb-3 text-center text-sm wrap-anywhere text-ink-2">
                    {group ? 'Đầu cuộc trò chuyện của nhóm' : 'Đầu cuộc trò chuyện với'}{' '}
                    <bdi>{name}</bdi>
                  </p>
                )}
                {messages.length + pending.length === 0 && (
                  <div className="m-auto flex max-w-full flex-col items-center gap-2 text-center">
                    {group ? (
                      <GroupAvatar people={others} />
                    ) : (
                      <ChatAvatar person={other} size={16} />
                    )}
                    <p className="max-w-full font-display text-lg font-bold wrap-anywhere">
                      <bdi>{name}</bdi>
                    </p>
                    <p className="text-ink-2">Hãy gửi lời chào đầu tiên.</p>
                  </div>
                )}
                <MessageList
                  conversationId={id}
                  myId={myId}
                  other={other}
                  group={group ? name : undefined}
                  find={find}
                  members={conversation.members}
                  pointers={chat.pointers}
                  lastSeq={chat.lastSeq}
                  messages={messages}
                  pending={pending}
                  onResend={resend}
                  canReply={conversation.canSend}
                  marked={marked}
                  onReply={(seq) => {
                    reply(messages.find((it) => it.seq === seq))
                    input.current?.focus()
                  }}
                  onRecall={setRecalling}
                  onJump={chat.jump}
                  onCancel={(message) => {
                    chat.cancel(message)
                    hold()
                  }}
                  onView={(seq, id, opener) => setViewing({ seq, id, opener })}
                />
              </ScrollArea>
            </div>
          )}

          {loaded && (
            <ReplyArea
              canSend={conversation.canSend}
              blockedByMe={conversation.blockedByMe}
              onSend={chat.send}
              inputRef={input}
              replyName={replyName}
              replyText={replyTo && quoteWords(quoteOf(replyTo))}
              onCancelReply={cancelReply}
              filesRef={filesRef}
            />
          )}
        </DropZone>
      </section>
      {viewing && viewed && (
        <PictureViewer
          items={viewable}
          id={viewing.id}
          sender={viewed.senderId === myId ? 'Bạn' : personName(find(viewed.senderId))}
          sentAt={viewed.sentAt}
          renew={() => store.freshen(id, viewing.seq)}
          onShow={(next) => setViewing({ ...viewing, id: next })}
          onClose={() => setViewing(undefined)}
          opener={viewing.opener}
          fallback={() => panel.current?.querySelector<HTMLElement>(`[data-seq="${viewing.seq}"]`)}
        />
      )}
      {asking !== undefined && (
        <RecallDialog
          onRecall={() => store.recall(id, asking)}
          onLost={() => store.refetch(id, asking)}
          onClose={closeRecall}
        />
      )}
      {conversation && (
        <InfoPanel
          conversation={conversation}
          myId={myId}
          open={info}
          onClose={closeInfo}
          onJump={jumpFromInfo}
          onSearch={() => {
            wasOpen.current = false
            setInfo(false)
            onSearch({ id, name })
          }}
          onChanged={chat.changed}
          onLeaving={(value) => (leaving.current = value)}
          onLeft={() => toList('Bạn đã rời nhóm')}
        />
      )}
    </div>
  )
}
