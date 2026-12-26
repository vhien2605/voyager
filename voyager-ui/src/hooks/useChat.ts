import { useCallback, useEffect, useRef, useState, type RefObject } from 'react'
import type { ScrollArea } from '@/components/chat/ScrollArea'
import type { LocalPicture, PendingMessage } from '@/contexts/chatStore'
import { useChatStore } from '@/hooks/useChatStore'
import { messageService } from '@/services/messageService'
import type { ApiError, ChatMessage, ChatReceipt, Conversation, MessagePage } from '@/types/api'
import {
  head,
  sentPictures,
  SHARED_POST,
  mergeMessages,
  mergePointers,
  personName,
  quoteOf,
  systemSentence,
  type Pointers,
} from '@/utils/chat'

/** Thiếu tới chừng này tin thì lấy tiếp; xa hơn thì bỏ cửa sổ cũ, lấy trang mới nhất. */
const NEAR = 150

const gone = ({ status }: ApiError) => status === 404 || status === 400

/** Cửa sổ tin liền nhau [first..last] của một cuộc trò chuyện và `lastSeq` mới nhất đã biết.
 *  Cửa sổ "tới cuối" thì đi theo tin mới; đã đặt ở giữa (tới tin gốc, đang đọc tin cũ) thì chỉ nối
 *  thêm từng trang khi người đọc kéo tới gần mép dưới. Đổi cuộc thì component dùng hook đổi `key`. */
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
  /** Cửa sổ tới tin mới nhất và đi theo tin mới. */
  const [tail, setTailState] = useState(true)
  /** Tin vừa được đưa tới theo trích dẫn; `n` tăng để bấm lại vẫn tới. */
  const [arrived, setArrived] = useState<{ seq: number; n: number }>()
  /** Tin đang được trả lời. */
  const [replyTo, setReplyTo] = useState<ChatMessage>()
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
  /** Cửa sổ có thể đã cũ, phải thay chứ không chỉ nối. Chỉ một lần thay được nhận mới gỡ cờ, nên
   *  ai làm bỏ một lần tải lại đang chạy thì phải thay cửa sổ thay nó. */
  const stale = useRef(true)
  /** Lựa chọn sau cùng của người đọc là một tin gốc: không tự kéo họ về đáy. */
  const away = useRef(false)
  const loadingOlder = useRef(false)
  /** Số lần máy chủ từ chối gửi: câu trả lời hỏi trước đó không được mở lại ô soạn. */
  const refusals = useRef(0)
  const asks = useRef(0)
  /** Đang đi tới cuối theo ý người đọc: được thay cửa sổ. */
  const toEnd = useRef(0)
  /** `seq` mới nhất đã tính cho trình đọc màn hình; chưa có là chưa tải lần đầu. */
  const heard = useRef<number>(undefined)
  /** Câu đọc to gần nhất của tin người khác, để gỡ khi tin đó bị thu hồi. */
  const spoken = useRef<{ seq: number; line: string }>(undefined)
  const replying = useRef<ChatMessage>(undefined)
  const following = useRef(true)
  /** Tăng khi người đọc chọn chỗ khác: trang thay cửa sổ hỏi trước đó bị bỏ. */
  const turn = useRef(0)
  /** Tin gốc đang trên đường tới, và tin gốc vừa tải hỏng để thử lại. */
  const goal = useRef<number>(undefined)
  const missed = useRef<number>(undefined)
  const loadingNewer = useRef(false)
  const members = useRef<Conversation['members']>([])

  /** Đang đi tới cuối, và từ đó người đọc chưa chọn một tin gốc. */
  const wantsEnd = useCallback(() => toEnd.current > 0 && !away.current, [])

  const lastLoaded = () => items.current?.at(-1)?.seq ?? 0
  const atBottom = useCallback(() => area.current?.isAtBottom() ?? true, [area])

  const setTail = useCallback((value: boolean) => {
    following.current = value
    setTailState(value)
  }, [])

  const loaded = useCallback(() => {
    // Nối thêm vào một cửa sổ còn cũ thì chưa được gỡ dòng "Chưa tải được".
    if (stale.current) return
    missed.current = undefined
    setLoadFailed(false)
  }, [])

  const arrive = useCallback(
    (seq: number) => setArrived((old) => ({ seq, n: (old?.n ?? 0) + 1 })),
    [],
  )

  const answer = useCallback((message?: ChatMessage) => {
    replying.current = message
    setReplyTo(message)
  }, [])

  const raise = useCallback(
    (seq: number) => {
      if (seq <= newest.current) return
      newest.current = seq
      setLastSeq(seq)
      if (items.current && (!atBottom() || !following.current)) setUnseen(true)
    },
    [atBottom],
  )

  const show = useCallback(
    (next: ChatMessage[]) => {
      const allowed = store.admit(id, next)
      items.current = allowed
      setMessages(allowed)
      if (store.settle(id, allowed)) setAnnouncement('Đã gửi.')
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

  /** Nhận một bản của cuộc: câu trả lời hỏi, hay câu trả lời của một thao tác trên nhóm. */
  const take = useCallback(
    (found: Conversation, at: number, refused: number) => {
      store.conversation(found, at)
      members.current = found.members
      // Người không còn trong nhóm thì quên con trỏ: thêm lại họ là chưa xem gì.
      const present = new Set(found.members.map((it) => it.userId))
      setPointers((old) =>
        Object.keys(old).every((it) => present.has(it))
          ? old
          : Object.fromEntries(Object.entries(old).filter(([it]) => present.has(it))),
      )
      note(found.members)
      setConversation(refused === refusals.current ? found : { ...found, canSend: false })
      setAskFailed(false)
    },
    [store, note],
  )

  const ask = useCallback(() => {
    const mine = ++asks.current
    const refused = refusals.current
    const at = store.ticket()
    messageService.getConversation(id).then(
      (found) => {
        if (mine !== asks.current || !alive.current) return
        take(found, at, refused)
      },
      (error: ApiError) => mine === asks.current && fail(error, setAskFailed),
    )
  }, [id, store, fail, take])

  /** Trang để thay cửa sổ: mới nhất, hoặc quanh tin đang đọc. `keep`: nếu lúc trang về người đọc
   *  đang ở trên mà trang không có tin đang đọc thì hỏi lại quanh tin đó. */
  const fetchPage = useCallback(
    async (around?: number, keep = false) => {
      for (let tries = 1; ; tries++) {
        const at = store.ticket()
        const found = await store
          .getMessages(id, around ? { around } : undefined)
          .catch((error: ApiError) => {
            if (at > replacedAt.current) fail(error, setLoadFailed)
          })
        if (!found || !alive.current || at < replacedAt.current) return
        const reading = keep && tries < 3 && !atBottom() ? area.current?.reading() : undefined
        if (!reading || found.items.some((it) => it.seq === reading)) return { found, at, around }
        around = reading
      }
    },
    [id, store, area, atBottom, fail],
  )

  /** Thay cả cửa sổ bằng một trang. */
  const replace = useCallback(
    (around?: number, keep?: boolean) => {
      const mine = turn.current
      return fetchPage(around, keep).then((page) => {
        if (mine !== turn.current) return false
        if (!page) {
          missed.current = goal.current
          goal.current = undefined
          return false
        }
        const { found, at } = page
        replacedAt.current = at
        const outdated = stale.current
        stale.current = false
        store.dropSent(id)
        raise(found.lastSeq)
        show(found.items)
        heard.current ??= found.lastSeq
        store.page(id, found, at)
        loaded()
        // Trang mới nhất thì là cuối, tin tới trong lúc chờ sẽ được lấy tiếp.
        setTail(page.around === undefined || lastLoaded() >= newest.current)
        if (page.around === undefined) setUnseen(false)
        const target = goal.current
        goal.current = undefined
        if (found.items.some((it) => it.seq === target)) arrive(target!)
        // Tin gốc ngoài cửa sổ mới có thể đã bị thu hồi lúc lỡ tín hiệu: hỏi riêng.
        if (outdated) {
          const quoted = store.pending(id).flatMap((it) => (it.replyTo ? [it.replyTo.seq] : []))
          if (replying.current) quoted.push(replying.current.seq)
          for (const seq of new Set(quoted)) {
            if (!found.items.some((it) => it.seq === seq)) store.refetch(id, seq)
          }
        }
        return true
      })
    },
    [id, store, fetchPage, raise, show, loaded, setTail, arrive],
  )

  /** Một lượt lấy tiếp sau cửa sổ, tới khi đủ. */
  const run = useCallback(async () => {
    for (;;) {
      if (!alive.current) return
      const last = lastLoaded()
      // Cửa sổ còn cũ mà không ai đang thay: thay chứ không nối.
      if (!last || (stale.current && !reloading.current))
        return void (await replace(undefined, true))
      const at = store.ticket()
      const replaced = replacedAt.current
      let found: MessagePage
      try {
        found = await store.getMessages(id, { after: last })
      } catch (error) {
        return void fail(error as ApiError, setLoadFailed)
      }
      // Cửa sổ đã bị thay trong lúc chờ: phần này thuộc cửa sổ cũ.
      if (!alive.current || replaced !== replacedAt.current) return found
      if (found.lastSeq - last > NEAR && goal.current === undefined) {
        // Không do người đọc xin tới cuối thì giữ chỗ nếu họ kéo lên trong lúc chờ.
        const asked = wantsEnd()
        if (asked || atBottom()) await replace(undefined, !asked)
        else {
          raise(found.lastSeq)
          loaded()
        }
        return found
      }
      raise(found.lastSeq)
      extend(found.items)
      store.page(id, found, at)
      const stuck = lastLoaded() === last && last < newest.current
      if (stuck || lastLoaded() >= newest.current || !found.items.length) {
        if (stuck) setLoadFailed(true)
        else {
          loaded()
          if (lastLoaded() >= newest.current) setTail(true)
        }
        return found
      }
    }
  }, [id, store, atBottom, replace, fail, raise, extend, loaded, setTail, wantsEnd])

  const forward = useCallback(() => {
    forwarding.current++
    const next = chain.current.then(run).finally(() => forwarding.current--)
    chain.current = next
    return next
  }, [run])

  const atEnd = useCallback(
    () =>
      following.current &&
      goal.current === undefined &&
      !!items.current &&
      lastLoaded() >= newest.current &&
      atBottom(),
    [atBottom],
  )

  /** Cửa sổ vừa thay mà người đọc ở cuối: lấy nốt tin tới trong lúc chờ. */
  const follow = useCallback(() => {
    if (following.current && atBottom() && lastLoaded() < newest.current) void forward()
  }, [atBottom, forward])

  /** Thay cửa sổ, rồi lấy nốt tin tới trong lúc chờ. */
  const refresh = useCallback(
    async (around?: number, keep?: boolean) => {
      reloading.current++
      const done = await replace(around, keep)
      reloading.current--
      if (done) follow()
      area.current?.report()
    },
    [area, replace, follow],
  )

  /** Lấy phần còn thiếu tới tin mới nhất. */
  const catchUp = useCallback(async () => {
    toEnd.current++
    try {
      if (!stale.current && newest.current - lastLoaded() <= NEAR) await forward()
      // Đang tới một tin gốc thì người đọc đã chọn chỗ đó: không thay cửa sổ đi nơi khác.
      else if (goal.current === undefined) await refresh()
    } finally {
      toEnd.current--
    }
  }, [forward, refresh])

  const toNewest = useCallback(async () => {
    await catchUp()
    // Trong lúc chờ người đọc có thể đã bấm vào một trích dẫn.
    if (away.current) return store.dropSent(id)
    setSent((it) => it + 1)
    setUnseen(false)
  }, [catchUp, id, store])

  const reload = useCallback(async () => {
    // Đang tới một tin gốc thì lần tải lại này đi tới đó luôn; đang đi tới cuối thì tới cuối,
    // không quay lại chỗ sắp rời.
    const target = goal.current
    const ending = wantsEnd()
    const around = target ?? (ending || atEnd() ? undefined : area.current?.reading())
    turn.current++
    stale.current = true
    ask()
    await refresh(around, target === undefined && !ending)
  }, [area, atEnd, ask, refresh, wantsEnd])

  useEffect(() => {
    alive.current = true
    const sync = () => {
      setPending(store.pending(id))
      setReplyTo((old) => old && store.clean(id, old))
    }
    const unsubscribe = store.subscribe(sync)
    sync()
    const detach = store.attach({
      id,
      atEnd,
      latest: (seq) => {
        // Cú nhảy tới tin gốc không giữ cửa sổ "tới cuối": tin tới lúc đó vẫn phải báo.
        const free = !forwarding.current && (!reloading.current || goal.current !== undefined)
        const follow = atEnd() && free
        // Người đọc không ở cuối: cửa sổ thôi đi theo, kéo xuống sẽ nối từng trang.
        if (!follow && free && seq > lastLoaded()) setTail(false)
        raise(seq)
        if (follow && lastLoaded() < seq) void forward()
      },
      forward,
      visible: () => area.current?.visible() ?? true,
      hear: (message) => {
        if (heard.current === undefined || message.seq <= heard.current) return
        heard.current = message.seq
        if (message.recalled) return
        if (document.visibilityState !== 'visible' || area.current?.visible() === false) return
        const find = (userId: string) =>
          members.current.find((it) => it.userId === userId) ?? store.person(userId)
        const words =
          head(message.text, 200) ||
          (message.sharedPostId
            ? SHARED_POST
            : sentPictures(message.attachments.length, message.attachments[0]?.kind))
        const line = message.system
          ? systemSentence(message.senderId, message.system, store.me ?? '', find)
          : `Tin mới từ ${personName(find(message.senderId))}: ${words}`
        spoken.current = { seq: message.seq, line }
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
        if (away.current) return store.dropSent(id)
        // Người kia viết xen vào, hoặc đang đọc tin cũ: lấy nốt rồi về đáy.
        void toNewest()
      },
      changed: (message) => {
        const old = items.current
        if (old?.some((it) => it.seq === message.seq)) show(mergeMessages(old, [message]))
      },
      recalled: () => {
        if (items.current) show(items.current)
        const last = spoken.current
        if (!last || !store.isRecalled(id, last.seq)) return
        setAnnouncement((old) => (old.startsWith(last.line) ? '' : old))
      },
      refused: (error) => {
        if (error.status === 404) return setMissing(true)
        if (error.status === 429) {
          return setAnnouncement(
            error.code === 'VIDEO_LIMIT'
              ? 'Bạn đã gửi 20 video trong 24 giờ, một tin chưa được gửi.'
              : 'Bạn gửi quá nhanh, một tin chưa được gửi.',
          )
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
    toNewest,
    show,
    replace,
    follow,
    setTail,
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
      const found = await store.getMessages(id, { before: first })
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

  /** Người đọc kéo tới gần mép dưới của cửa sổ chưa tới cuối: nối đúng một trang. */
  const loadNewer = async () => {
    const last = lastLoaded()
    if (loadingNewer.current || forwarding.current || goal.current !== undefined) return
    if (!last || last >= newest.current) return
    loadingNewer.current = true
    const at = store.ticket()
    try {
      const found = await store.getMessages(id, { after: last })
      if (alive.current && at > replacedAt.current) {
        raise(found.lastSeq)
        extend(found.items)
        store.page(id, found, at)
        loaded()
        if (lastLoaded() >= newest.current) setTail(true)
      }
    } catch (error) {
      fail(error as ApiError, setLoadFailed)
    }
    loadingNewer.current = false
  }

  /** Tới tin gốc của một trích dẫn: đã tải thì đưa vào khung, chưa thì thay cửa sổ quanh nó. */
  const jump = (seq: number) => {
    turn.current++
    away.current = true
    missed.current = undefined
    if (items.current?.some((it) => it.seq === seq)) {
      goal.current = undefined
      arrive(seq)
      // Lần tải lại vừa bị bỏ: làm thay, không đưa tiêu điểm lần nữa vì người đọc có thể đang gõ.
      if (stale.current) void refresh(seq, true)
      return
    }
    goal.current = seq
    void refresh(seq)
  }

  const post = useCallback((dispatch: () => void) => {
    away.current = false
    setSent((it) => it + 1)
    setAnnouncement('Đang gửi tin.')
    dispatch()
  }, [])
  // Giữ nguyên qua các lần vẽ: tín hiệu đã xem không được vẽ lại ô soạn.
  const send = useCallback(
    (text: string, pictures?: LocalPicture[]) => {
      const original = replying.current
      post(() => store.send(id, text, original && quoteOf(original), pictures))
      answer(undefined)
    },
    [post, store, id, answer],
  )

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
    tail,
    arrived,
    replyTo,
    reply: answer,
    jump,
    loadNewer,
    announcement,
    hasNew: behind || unseen,
    /** Có tin mới thật sự, khác với chỉ là đang ở giữa cuộc. */
    unseen,
    loadOlder,
    send,
    /** Một thao tác trên nhóm vừa xong: nhận bản mới và lấy dòng hệ thống, không chờ tín hiệu. */
    changed: (found?: Conversation) => {
      if (found) {
        // Câu trả lời đang bay được hỏi trước thao tác này.
        asks.current++
        take(found, store.ticket(), refusals.current)
      } else ask()
      if (atEnd()) void forward()
    },
    cancel: (message: PendingMessage) => store.cancel(id, message.clientMessageId),
    resend: (message: PendingMessage) => post(() => store.resend(id, message)),
    retry: () => {
      if (missed.current !== undefined) {
        if (askFailed) ask()
        return jump(missed.current)
      }
      if (stale.current) return void reload()
      ask()
      if (!following.current && lastLoaded() < newest.current) void loadNewer()
      else void forward()
    },
    /** Nút tới tin mới. */
    goNewest: async () => {
      turn.current++
      away.current = false
      goal.current = undefined
      missed.current = undefined
      setUnseen(false)
      await toNewest()
    },
    /** Người đọc vừa cuộn về tới đáy. */
    bottomed: () => {
      // Tự cuộn về đáy là đã chọn cuối cuộc.
      if (following.current) away.current = false
      if (lastLoaded() >= newest.current) return setUnseen(false)
      if (!following.current) return
      setUnseen(false)
      if (items.current && !forwarding.current) void catchUp()
    },
    nearBottom: () => {
      // Trang sau vừa hỏng thì chờ "Thử lại", không hỏi lại ở mỗi lần cuộn.
      if (!following.current && !loadFailed) void loadNewer()
    },
    seen: (seq: number) => store.see(id, seq),
  }
}
