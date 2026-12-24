import { useCallback, useEffect, useRef, useState, type RefObject } from 'react'
import type { ScrollArea } from '@/components/chat/ScrollArea'
import type { PendingMessage } from '@/contexts/chatStore'
import { useChatStore } from '@/hooks/useChatStore'
import { messageService } from '@/services/messageService'
import type { ApiError, ChatMessage, ChatReceipt, Conversation, MessagePage } from '@/types/api'
import { mergeMessages, mergePointers, personName, type Pointers } from '@/utils/chat'

/** Thiếu tới chừng này tin thì lấy tiếp; xa hơn thì bỏ cửa sổ cũ, lấy trang mới nhất. */
const NEAR = 150

const gone = ({ status }: ApiError) => status === 404 || status === 400

/** Cửa sổ tin liền nhau [first..last] của một cuộc trò chuyện và `lastSeq` mới nhất đã biết.
 *  Đổi cuộc thì component dùng hook phải đổi `key`. */
export function useChat(id: string, area: RefObject<ScrollArea | null>) {
  const store = useChatStore()
  // Không dùng useSyncExternalStore: nó vẽ tách khỏi setState của cửa sổ tin, thành hai lần vẽ
  // cả danh sách và tin vừa gửi có thể chớp mất giữa hai lần.
  const [pending, setPending] = useState(() => store.pending(id))
  const [conversation, setConversation] = useState<Conversation>()
  const [messages, setMessages] = useState<ChatMessage[]>()
  const [lastSeq, setLastSeq] = useState(0)
  /** Đã nhận, đã xem của những người khác: từ `GET /{id}` và từ tín hiệu, gộp theo số lớn nhất. */
  const [pointers, setPointers] = useState<Pointers>({})
  /** Có tin mới tới trong lúc người đọc không ở đáy. */
  const [unseen, setUnseen] = useState(false)
  const [missing, setMissing] = useState(false)
  // Hai lỗi tách nhau: hỏi cuộc được không có nghĩa là tin đã tải được.
  const [askFailed, setAskFailed] = useState(false)
  const [loadFailed, setLoadFailed] = useState(false)
  const [older, setOlder] = useState<'idle' | 'loading' | 'failed'>('idle')
  /** Tăng thì khung tin nhảy xuống đáy. */
  const [sent, setSent] = useState(0)
  const [announcement, setAnnouncement] = useState('')

  const items = useRef<ChatMessage[]>(undefined)
  const newest = useRef(0)
  const alive = useRef(true)
  /** Ticket của lần thay cửa sổ gần nhất: câu trả lời hỏi trước đó bị bỏ. */
  const replacedAt = useRef(0)
  const chain = useRef<Promise<unknown>>(Promise.resolve())
  const forwarding = useRef(0)
  const reloading = useRef(0)
  /** Lần tải lại gần nhất hỏng: những gì đang hiện có thể đã cũ. */
  const stale = useRef(false)
  const loadingOlder = useRef(false)
  /** Số lần máy chủ từ chối gửi: câu trả lời hỏi trước đó không được mở lại ô soạn. */
  const refusals = useRef(0)
  const asks = useRef(0)
  /** Đang đi tới cuối theo ý người đọc: được thay cửa sổ. */
  const toEnd = useRef(0)
  /** `seq` mới nhất đã tính cho trình đọc màn hình; chưa có là chưa tải lần đầu. */
  const heard = useRef<number>(undefined)
  const members = useRef<Conversation['members']>([])

  const lastLoaded = () => items.current?.at(-1)?.seq ?? 0
  const atBottom = useCallback(() => area.current?.isAtBottom() ?? true, [area])

  const raise = useCallback(
    (seq: number) => {
      if (seq <= newest.current) return
      newest.current = seq
      setLastSeq(seq)
      if (items.current && !atBottom()) setUnseen(true)
    },
    [atBottom],
  )

  const show = useCallback(
    (next: ChatMessage[]) => {
      items.current = next
      setMessages(next)
      if (store.settle(id, next)) setAnnouncement('Đã gửi.')
    },
    [id, store],
  )

  /** Nối một đoạn vào cửa sổ, chỉ khi không để hở. */
  const extend = useCallback(
    (incoming: ChatMessage[]) => {
      const old = items.current
      if (!old || !incoming.length) return
      if (old.length) {
        if (incoming[0].seq > old.at(-1)!.seq + 1) return
        if (incoming.at(-1)!.seq < old[0].seq - 1) return
      }
      show(mergeMessages(old, incoming))
    },
    [show],
  )

  const fail = useCallback(
    (error: ApiError, mark: (failed: boolean) => void) => {
      if (!alive.current) return
      if (!gone(error)) return mark(true)
      setMissing(true)
      store.remove(id)
    },
    [id, store],
  )

  const note = useCallback(
    (entries: ChatReceipt[]) => {
      const theirs = entries.filter((it) => it.userId !== store.me)
      setPointers((old) => mergePointers(old, theirs))
    },
    [store],
  )

  const ask = useCallback(() => {
    const mine = ++asks.current
    const refused = refusals.current
    const at = store.ticket()
    messageService.getConversation(id).then(
      (found) => {
        if (mine !== asks.current || !alive.current) return
        store.conversation(found, at)
        members.current = found.members
        note(found.members)
        setConversation(refused === refusals.current ? found : { ...found, canSend: false })
        setAskFailed(false)
      },
      (error: ApiError) => mine === asks.current && fail(error, setAskFailed),
    )
  }, [id, store, fail, note])

  /** Trang để thay cửa sổ: mới nhất, hoặc quanh tin đang đọc. `keep`: nếu lúc trang về người đọc
   *  đang ở trên mà trang không có tin đang đọc thì hỏi lại quanh tin đó. */
  const fetchPage = useCallback(
    async (around?: number, keep = false) => {
      for (let tries = 1; ; tries++) {
        const at = store.ticket()
        const found = await messageService
          .getMessages(id, around ? { around } : undefined)
          .catch((error: ApiError) => {
            if (at > replacedAt.current) fail(error, setLoadFailed)
          })
        if (!found || !alive.current || at < replacedAt.current) return
        const reading = keep && tries < 3 && !atBottom() ? area.current?.reading() : undefined
        if (!reading || found.items.some((it) => it.seq === reading)) return { found, at }
        around = reading
      }
    },
    [id, store, area, atBottom, fail],
  )

  /** Thay cả cửa sổ bằng một trang. */
  const replace = useCallback(
    (around?: number, keep?: boolean) =>
      fetchPage(around, keep).then((page) => {
        if (!page) return false
        const { found, at } = page
        replacedAt.current = at
        store.dropSent(id)
        raise(found.lastSeq)
        show(found.items)
        heard.current ??= found.lastSeq
        store.page(id, found, at)
        setLoadFailed(false)
        return true
      }),
    [id, store, fetchPage, raise, show],
  )

  /** Một lượt lấy tiếp sau cửa sổ, tới khi đủ. */
  const run = useCallback(async () => {
    for (;;) {
      if (!alive.current) return
      const last = lastLoaded()
      if (!last) return void (await replace())
      const at = store.ticket()
      let found: MessagePage
      try {
        found = await messageService.getMessages(id, { after: last })
      } catch (error) {
        return void fail(error as ApiError, setLoadFailed)
      }
      if (!alive.current || at < replacedAt.current) return found
      if (found.lastSeq - last > NEAR) {
        // Không do người đọc xin tới cuối thì giữ chỗ nếu họ kéo lên trong lúc chờ.
        if (toEnd.current || atBottom()) await replace(undefined, !toEnd.current)
        else {
          raise(found.lastSeq)
          setLoadFailed(false)
        }
        return found
      }
      raise(found.lastSeq)
      extend(found.items)
      store.page(id, found, at)
      const stuck = lastLoaded() === last && last < newest.current
      if (stuck || lastLoaded() >= newest.current || !found.items.length) {
        setLoadFailed(stuck)
        return found
      }
    }
  }, [id, store, atBottom, replace, fail, raise, extend])

  const forward = useCallback(() => {
    forwarding.current++
    const next = chain.current.then(run).finally(() => forwarding.current--)
    chain.current = next
    return next
  }, [run])

  /** Lấy phần còn thiếu tới tin mới nhất. */
  const catchUp = useCallback(async () => {
    toEnd.current++
    try {
      await (newest.current - lastLoaded() <= NEAR ? forward() : replace())
    } finally {
      toEnd.current--
    }
  }, [forward, replace])

  const atEnd = useCallback(
    () => !!items.current && lastLoaded() >= newest.current && atBottom(),
    [atBottom],
  )

  /** Cửa sổ vừa thay mà người đọc ở cuối: lấy nốt tin tới trong lúc chờ. */
  const follow = useCallback(() => {
    if (atBottom() && lastLoaded() < newest.current) void forward()
  }, [atBottom, forward])

  const reload = useCallback(async () => {
    const around = atEnd() ? undefined : area.current?.reading()
    reloading.current++
    ask()
    const done = await replace(around, true)
    reloading.current--
    stale.current = !done
    if (done) follow()
    area.current?.report()
  }, [area, atEnd, ask, replace, follow])

  useEffect(() => {
    alive.current = true
    const sync = () => setPending(store.pending(id))
    const unsubscribe = store.subscribe(sync)
    sync()
    const detach = store.attach({
      id,
      atEnd,
      latest: (seq) => {
        const following = atEnd() && !forwarding.current && !reloading.current
        raise(seq)
        if (following && lastLoaded() < seq) void forward()
      },
      forward,
      visible: () => area.current?.visible() ?? true,
      hear: (message) => {
        if (heard.current === undefined || message.seq <= heard.current) return
        heard.current = message.seq
        if (document.visibilityState !== 'visible' || area.current?.visible() === false) return
        const sender = members.current.find((it) => it.userId === message.senderId)
        const text = [...message.text].slice(0, 200).join('')
        const line = `Tin mới từ ${personName(sender)}: ${text}`
        // Chữ không đổi thì trình đọc màn hình không đọc lại.
        setAnnouncement((old) => (old === line ? `${line}\u00a0` : line))
      },
      reload: () => void reload(),
      ask,
      stored: (message) => {
        setAnnouncement('Đã gửi.')
        raise(message.seq)
        if (!items.current) return
        if (message.seq <= lastLoaded() + 1) return extend([message])
        // Người kia viết xen vào, hoặc đang đọc tin cũ: lấy nốt rồi về đáy.
        void catchUp().then(() => setSent((it) => it + 1))
      },
      changed: (message) => {
        const old = items.current
        if (old?.some((it) => it.seq === message.seq)) show(mergeMessages(old, [message]))
      },
      refused: (error) => {
        if (error.status === 404) return setMissing(true)
        if (error.status === 429) {
          return setAnnouncement('Bạn gửi quá nhanh, một tin chưa được gửi.')
        }
        setAnnouncement('Một tin chưa gửi được.')
        if (error.code !== 'NOT_MESSAGEABLE') return
        refusals.current++
        setConversation((it) => it && { ...it, canSend: false })
        // Chỉ lấy lời nhắc bỏ chặn; ô soạn mở lại khi mở lại trang hoặc quay lại tab.
        messageService.getConversation(id).then(
          ({ blockedByMe }) => setConversation((it) => it && { ...it, blockedByMe }),
          () => {},
        )
      },
      gone: () => setMissing(true),
      receipts: note,
    })
    ask()
    void replace().then((done) => done && follow())
    const back = () => {
      if (document.visibilityState !== 'visible') return
      ask()
      area.current?.report()
    }
    document.addEventListener('visibilitychange', back)
    return () => {
      alive.current = false
      unsubscribe()
      detach()
      document.removeEventListener('visibilitychange', back)
    }
  }, [
    id,
    store,
    area,
    atEnd,
    raise,
    forward,
    reload,
    ask,
    note,
    extend,
    catchUp,
    show,
    replace,
    follow,
  ])

  // Vừa mất quyền gửi thì báo cho trình đọc màn hình: tiêu điểm có thể đang ở nơi khác.
  const couldSend = useRef(false)
  useEffect(() => {
    const can = conversation?.canSend === true
    if (couldSend.current && !can) {
      setAnnouncement('Ô soạn vừa khoá, bạn không gửi được tin nhắn nữa.')
    }
    couldSend.current = can
  }, [conversation?.canSend])

  const loadOlder = async () => {
    const first = items.current?.[0]?.seq
    if (loadingOlder.current || !first || first <= 1) return
    loadingOlder.current = true
    setOlder('loading')
    const at = store.ticket()
    try {
      const found = await messageService.getMessages(id, { before: first })
      if (alive.current && at > replacedAt.current) {
        raise(found.lastSeq)
        extend(found.items)
      }
      setOlder('idle')
    } catch {
      setOlder('failed')
    }
    loadingOlder.current = false
  }

  const post = useCallback((dispatch: () => void) => {
    setSent((it) => it + 1)
    setAnnouncement('Đang gửi tin.')
    dispatch()
  }, [])
  // Giữ nguyên qua các lần vẽ: tín hiệu đã xem không được vẽ lại ô soạn.
  const send = useCallback((text: string) => post(() => store.send(id, text)), [post, store, id])

  const behind = !!messages?.length && messages.at(-1)!.seq < lastSeq

  return {
    conversation,
    messages,
    pending,
    lastSeq,
    pointers,
    missing,
    failed: askFailed || loadFailed,
    older,
    sent,
    announcement,
    hasNew: behind || unseen,
    loadOlder,
    send,
    resend: (message: PendingMessage) => post(() => store.resend(id, message)),
    retry: () => {
      if (stale.current) return void reload()
      ask()
      if (items.current) void forward()
      else void replace()
    },
    /** Nút tới tin mới. */
    goNewest: async () => {
      setUnseen(false)
      await catchUp()
      setSent((it) => it + 1)
    },
    /** Người đọc vừa cuộn về tới đáy. */
    bottomed: () => {
      setUnseen(false)
      if (items.current && lastLoaded() < newest.current && !forwarding.current) void catchUp()
    },
    seen: (seq: number) => store.see(id, seq),
  }
}
