import { useCallback, useEffect, useRef, useState } from 'react'
import { PictureViewer } from '@/components/chat/PictureViewer'
import { Fold } from '@/components/chat/Fold'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { DurationBadge, PlaySign } from '@/components/chat/VideoPlayer'
import { Button } from '@/components/common/Button'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import { messageService } from '@/services/messageService'
import type { ChatMember, ChatMessage, SentAttachment } from '@/types/api'
import { personName } from '@/utils/chat'
import { durationWords } from '@/utils/video'

/** Tên của nút mở một ô, theo chỗ của nó trong cả cột. */
function tileName({ kind, durationMs }: SentAttachment['attachment'], i: number, all: number) {
  const video = kind === 'VIDEO'
  const name = `Xem ${video ? 'video' : 'ảnh'}${all === 1 ? '' : ` ${i + 1} trên ${all}`}`
  return video ? `${name}, ${durationWords(durationMs ?? 0)}` : name
}

/** Áp một tin vừa lấy được vào các ảnh đã tải: tin thu hồi thì bỏ, ảnh vừa xong thì thêm đúng chỗ.
 *  `more`: còn trang sau, nên tin cũ hơn đoạn đã tải không được chen vào. */
function follow(items: SentAttachment[], more: boolean, message: ChatMessage) {
  const { seq, recalled, attachments } = message
  const others = items.filter((it) => it.seq !== seq)
  if (recalled) return others.length === items.length ? items : others
  // Trong một tin: ảnh sau đứng trước, như máy chủ trả.
  const ready = attachments.filter((it) => it.status === 'READY').toReversed()
  if (!ready.length || (more && seq < (items.at(-1)?.seq ?? Infinity))) return items
  const place = others.findIndex((it) => it.seq < seq)
  const next = others.toSpliced(
    place < 0 ? others.length : place,
    0,
    ...ready.map((attachment) => ({ seq, attachment })),
  )
  const same =
    next.length === items.length &&
    next.every(
      (it, i) =>
        it.attachment.id === items[i].attachment.id &&
        it.attachment.small === items[i].attachment.small,
    )
  return same ? items : next
}

interface Loaded {
  items: SentAttachment[]
  /** `undefined`: chưa tải trang nào. */
  next: string | null | undefined
  pages: number
}

const NONE: Loaded = { items: [], next: undefined, pages: 0 }

/** Cột "Ảnh đã gửi": mới nhất trước, tải khi được nhìn thấy, tải thêm khi gần cuối. */
export function SentPictures({
  conversationId,
  myId,
  members,
  onJump,
}: {
  conversationId: string
  myId: string
  members: ChatMember[]
  onJump: (seq: number) => void
}) {
  const store = useChatStore()
  const [loaded, setLoaded] = useState(NONE)
  const [failed, setFailed] = useState(false)
  const [busy, setBusy] = useState(false)
  const current = useRef(NONE)
  const asking = useRef(false)
  /** Lần tải lại làm bỏ câu trả lời của trang đang bay. */
  const epoch = useRef(0)
  /** Tin lấy được từ lúc mở: trang hỏi trước đó về muộn phải được áp lại. */
  const updates = useRef(new Map<number, ChatMessage>())
  const end = useRef<HTMLDivElement>(null)

  const keep = useCallback((next: Loaded) => {
    current.current = next
    setLoaded(next)
  }, [])

  /** Nối một trang rồi áp lại những tin đã biết. */
  const merge = (old: Loaded, found: { items: SentAttachment[]; nextCursor: string | null }) => {
    const had = new Set(old.items.map((it) => it.attachment.id))
    let items = [...old.items, ...found.items.filter((it) => !had.has(it.attachment.id))]
    for (const message of updates.current.values()) {
      items = follow(items, !!found.nextCursor, message)
    }
    return { items, next: found.nextCursor, pages: old.pages + 1 }
  }

  const load = async () => {
    const { next } = current.current
    if (asking.current || next === null) return
    asking.current = true
    const mine = epoch.current
    setBusy(true)
    setFailed(false)
    try {
      const found = await messageService.getAttachments(conversationId, next)
      if (mine === epoch.current) keep(merge(current.current, found))
    } catch {
      if (mine === epoch.current) setFailed(true)
    }
    if (mine === epoch.current) {
      asking.current = false
      setBusy(false)
    }
  }

  /** Sau khi nối lại: hỏi lại đủ số trang đang có, lần lượt, rồi thay một lượt. */
  const reload = async () => {
    const { pages } = current.current
    if (!pages) return
    const mine = ++epoch.current
    asking.current = true
    // Trang đang bay bị bỏ nên không tự dọn dấu "Đang tải" của nó.
    setBusy(false)
    updates.current.clear()
    let fresh = NONE
    try {
      while (fresh.pages < pages && fresh.next !== null) {
        const found = await messageService.getAttachments(conversationId, fresh.next)
        if (mine !== epoch.current) return
        fresh = merge(fresh, found)
      }
      keep(fresh)
    } catch {
      // Giữ những gì đang hiện.
    }
    if (mine === epoch.current) asking.current = false
  }

  const latest = useRef({ load, reload })
  useEffect(() => {
    latest.current = { load, reload }
  })

  useEffect(
    () =>
      store.watch(conversationId, {
        messages: (messages) => {
          const old = current.current
          let { items } = old
          for (const message of messages) {
            if (!message.recalled && !message.attachments.length) continue
            updates.current.set(message.seq, message)
            items = follow(items, old.next !== null, message)
          }
          if (items !== old.items) keep({ ...old, items })
        },
        reload: () => void latest.current.reload(),
      }),
    [store, conversationId, keep],
  )

  // Mốc ở cuối cột: nhìn thấy nó thì tải trang đầu, hay trang sau.
  useEffect(() => {
    if (busy || failed || loaded.next === null) return
    const observer = new IntersectionObserver(
      (entries) => entries.some((it) => it.isIntersecting) && void latest.current.load(),
      { rootMargin: '200px' },
    )
    observer.observe(end.current!)
    return () => observer.disconnect()
  }, [busy, failed, loaded])

  // Tin vừa thu hồi từ tab này không đi qua đường lấy tin.
  useChatSelector((it) => it.recalledCount(conversationId))
  const items = loaded.items.filter((it) => !store.isRecalled(conversationId, it.seq))

  const [view, setView] = useState<{ id: string; opener: HTMLElement }>()
  const viewed = view && items.find((it) => it.attachment.id === view.id)
  if (view && !viewed) setView(undefined)
  const seq = viewed?.seq

  // Cột chỉ có ảnh: người gửi và giờ lấy từ tin, kèm luôn link mới.
  const [from, setFrom] = useState<ChatMessage>()
  useEffect(() => {
    if (seq === undefined) return
    void store.freshen(conversationId, seq).then((found) => found && setFrom(found))
  }, [store, conversationId, seq])
  const sender = from && from.seq === seq ? from : undefined

  return (
    <section aria-label="Ảnh và video đã gửi" className="mt-2">
      <Fold title="Ảnh và video đã gửi">
        <ul className="mt-2 grid grid-cols-3 gap-1">
          {items.map(({ seq, attachment }, i) => (
            <li
              key={attachment.id}
              className="relative aspect-square overflow-hidden rounded-2xl bg-canvas"
            >
              <RemoteImage
                url={attachment.small!}
                renew={() => store.freshen(conversationId, seq)}
                alt=""
                loading="lazy"
                width={attachment.width ?? undefined}
                height={attachment.height ?? undefined}
                className="size-full object-cover"
              />
              {attachment.kind === 'VIDEO' && (
                <>
                  <PlaySign className="pointer-events-none absolute inset-0 m-auto size-10" />
                  <DurationBadge ms={attachment.durationMs ?? 0} />
                </>
              )}
              <button
                type="button"
                aria-label={tileName(attachment, i, items.length)}
                onClick={(event) => setView({ id: attachment.id, opener: event.currentTarget })}
                className="absolute inset-0 cursor-pointer rounded-2xl focus-visible:shadow-[inset_0_0_0_3px_var(--color-primary),inset_0_0_0_5px_white] focus-visible:outline-none"
              />
            </li>
          ))}
        </ul>
        {!items.length && loaded.next === null && (
          <p className="mt-2 text-sm text-ink-2">
            Chưa có ảnh hay video nào trong cuộc trò chuyện này.
          </p>
        )}
        {busy && <p className="mt-2 text-sm text-ink-2">Đang tải…</p>}
        {failed && (
          <div className="mt-2 text-sm text-danger">
            <p>Chưa tải được ảnh và video đã gửi.</p>
            <Button variant="outline" onClick={() => void load()} className="mt-1">
              Thử lại
            </Button>
          </div>
        )}
        <div ref={end} />
      </Fold>
      {view && viewed && (
        <PictureViewer
          items={items.map((it) => it.attachment)}
          id={view.id}
          sender={
            sender &&
            (sender.senderId === myId
              ? 'Bạn'
              : personName(
                  members.find((it) => it.userId === sender.senderId) ??
                    store.person(sender.senderId),
                ))
          }
          sentAt={sender?.sentAt}
          renew={() => store.freshen(conversationId, viewed.seq)}
          onShow={(id) => setView({ ...view, id })}
          onClose={() => setView(undefined)}
          onJump={() => {
            setView(undefined)
            onJump(viewed.seq)
          }}
          opener={view.opener}
          fallback={() => document.getElementById('chat-info')}
        />
      )}
    </section>
  )
}
