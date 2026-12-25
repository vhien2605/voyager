/**
 * Kho chat của một người đăng nhập (đổi người là kho mới). Sự thật của từng thứ trên màn hình:
 * - cửa sổ tin [first..last] và lastSeq của cuộc đang mở: ở `useChat`; chỉ nối thêm ở một đầu
 *   hoặc thay cả cửa sổ, câu trả lời hỏi trước lần thay gần nhất bị bỏ.
 * - dòng danh sách: tin có `seq` lớn nhất đã thấy; trang hỏi trước lần thay gần nhất bị bỏ.
 * - chưa đọc: `unread` của máy chủ, nhưng không quá `seq` mình đã đọc, đang báo đọc, hay đang nhìn.
 * - số ở tab: câu trả lời được hỏi muộn nhất; đang chờ hoặc đang báo đọc thì hỏi sau.
 * - muted, tên nhóm: điều biết muộn nhất (câu trả lời hay lần bấm).
 * - cuộc đã mất (404): câu trả lời hỏi trước đó không đem dòng trở lại.
 * - tên người cho câu của dòng hệ thống: `directory`, học từ mọi câu trả lời có `people`.
 * - tin chưa gửi: chỉ ở bộ nhớ này.
 * - đã thu hồi là vĩnh viễn: `seq` đã biết là thu hồi ở `recalled`; mọi tin, trích dẫn, dòng danh
 *   sách đi qua `clean` hay `admit` trước khi hiện, nên câu trả lời cũ về muộn không đem chữ lại.
 * - file đã xử lý (READY, FAILED) là vĩnh viễn: ở `finals`, tin cũ về muộn không đưa nó về đang chờ.
 * - ảnh trên máy người gửi: ở `locals` cho tới khi ảnh từ CDN tải xong.
 * Thứ tự "sớm, muộn" đo bằng `ticket()`.
 */
import { forgetUploads, uploadFiles, type UploadFile } from '@/contexts/chatUploads'
import { messageService } from '@/services/messageService'
import { uploadService } from '@/services/uploadService'
import type {
  ApiError,
  Attachment,
  ChatEvent,
  ChatMember,
  ChatMessage,
  ChatPerson,
  ChatQuote,
  ChatReceipt,
  Conversation,
  ConversationSummary,
  MessagePage,
} from '@/types/api'
import { head, personName, preview } from '@/utils/chat'

/** Một ảnh còn nằm trên máy người gửi. */
export interface LocalPicture {
  file: File
  url: string
  width: number
  height: number
  durationMs?: number
}

/** Cột "Ảnh và video đã gửi" của cuộc đang mở. */
export interface FileWatcher {
  /** Vừa lấy được những tin này. */
  messages: (messages: ChatMessage[]) => void
  /** Có thể đã lỡ tín hiệu. */
  reload: () => void
}

export interface PendingMessage {
  clientMessageId: string
  text: string
  createdAt: string
  replyTo?: ChatQuote
  /** `sent`: máy chủ đã lưu nhưng cửa sổ tin chưa nối tới. */
  status: 'sending' | 'failed' | 'limited' | 'sent'
  retryAt?: string
  /** `limited` vì hết lượt video trong 24 giờ. */
  videoLimit?: boolean
  /** Chỉ có khi `sent`. */
  seq?: number
  pictures?: LocalPicture[]
  /** Phần trăm đã tải lên, của tất cả ảnh. */
  progress?: number
  /** Ảnh đã lên, tin đang được gửi: không huỷ được nữa. */
  posting?: boolean
}

/** Khung chat đang mở trong tab này. */
export interface OpenChat {
  id: string
  /** Cửa sổ đã tới tin mới nhất và người đọc đang ở đáy. */
  atEnd: () => boolean
  latest: (seq: number) => void
  /** Lấy tiếp các tin sau cửa sổ; trả trang cuối cùng đã lấy. */
  forward: () => Promise<MessagePage | undefined>
  /** Khung tin không bị che. */
  visible: () => boolean
  /** Tin mới nhất của người khác vừa lấy được. */
  hear: (message: ChatMessage) => void
  reload: () => void
  ask: () => void
  stored: (message: ChatMessage) => void
  changed: (message: ChatMessage) => void
  /** Vừa biết thêm tin đã thu hồi: lọc lại những gì đang hiện. */
  recalled: () => void
  refused: (error: ApiError) => void
  gone: () => void
  /** Con trỏ của những người khác trong cuộc này vừa đổi. */
  receipts: (entries: ChatReceipt[]) => void
}

export interface ConversationListState {
  rows: ConversationSummary[]
  status: 'loading' | 'ready' | 'failed'
  more: 'none' | 'idle' | 'loading' | 'failed'
}

export interface ChatNoticeItem {
  seq: number
  key: string
  conversationId: string
  name: string
  peer: ChatPerson | null
  text: string
}

const NOTHING_PENDING: PendingMessage[] = []
const READ_DELAY = 300
const RETRY_FIRST = 5_000
const RETRY_MOST = 60_000

export function createChatStore(me: string | undefined) {
  let stopped = false
  let tickets = 0
  const ticket = () => ++tickets
  const listeners = new Set<() => void>()
  const emit = () => listeners.forEach((listener) => listener())

  const rows = new Map<string, { row: ConversationSummary; at: number }>()
  let list: ConversationListState = { rows: [], status: 'loading', more: 'none' }
  let status: ConversationListState['status'] = 'loading'
  let more: 'idle' | 'loading' | 'failed' = 'idle'
  let cursor: string | null = null
  let pages = 1
  let swappedAt = 0
  let scroll = 0

  let count = 0
  let countAt = 0
  let notice: ChatNoticeItem | undefined
  let open: OpenChat | undefined

  /** `seq` lớn nhất đã có trong tay: tín hiệu tới đó trở xuống thì không hỏi nữa. */
  const known = new Map<string, number>()
  const recalled = new Map<string, Set<number>>()
  /** Số lần hỏi danh sách đang bay: tín hiệu đổi tin lúc này có thể thuộc dòng chưa tới. */
  let listing = 0
  const read = new Map<string, number>()
  const due = new Map<string, number>()
  const reporting = new Map<string, number>()
  let running = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  let retry: ReturnType<typeof setTimeout> | undefined
  let retrySeq = 0
  /** Lần hỏi lại một tin đang chờ, mỗi tin một. */
  const retries = new Map<string, ReturnType<typeof setTimeout>>()
  let pause = RETRY_FIRST
  const muted = new Map<string, { value: boolean; at: number }>()
  const names = new Map<string, { value: string | null; at: number }>()
  /** Cuộc đã trả 404, và lúc biết. */
  const removed = new Map<string, number>()
  const directory = new Map<string, ChatPerson>()
  /** Thành viên của các nhóm, cho ảnh ghép; `asked` là các nhóm đang được hỏi. */
  const faces = new Map<string, ChatMember[]>()
  const asked = new Set<string>()
  const outbox = new Map<string, PendingMessage[]>()
  const queues = new Map<string, Promise<void>>()
  /** Cuộc đang được hỏi; true là có tín hiệu tới trong lúc chờ. */
  const pumps = new Map<string, boolean>()

  /** Việc tải của một tin chưa lưu xong, theo clientMessageId. */
  const jobs = new Map<string, { files: UploadFile[]; abort: AbortController; retried: boolean }>()
  /** Ảnh trên máy đang đứng thay cho ảnh từ CDN, theo mã file. */
  const locals = new Map<string, LocalPicture & { conversation: string; seq: number }>()
  const adopted = new WeakSet<LocalPicture[]>()
  const finals = new Map<string, Attachment>()
  const watchers = new Map<string, Set<FileWatcher>>()
  const freshening = new Map<string, Promise<ChatMessage | undefined>>()

  const revoke = (pictures: LocalPicture[] = []) =>
    pictures.forEach((it) => URL.revokeObjectURL(it.url))
  const release = (attachmentId: string) => {
    const found = locals.get(attachmentId)
    if (!found) return
    locals.delete(attachmentId)
    URL.revokeObjectURL(found.url)
  }

  const isRecalled = (id: string, seq: number) => recalled.get(id)?.has(seq) ?? false

  const cleanQuote = (id: string, quote: ChatQuote): ChatQuote =>
    isRecalled(id, quote.seq) && (quote.text || quote.attachment || !quote.recalled)
      ? { ...quote, text: '', recalled: true, attachment: null }
      : quote

  /** File đang chờ mà đã biết kết quả thì giữ kết quả. */
  const settledFiles = (files: Attachment[]) => {
    const next = files.map((it) => (it.status === 'PROCESSING' && finals.get(it.id)) || it)
    return next.every((it, i) => it === files[i]) ? files : next
  }

  /** Tin như nó được phép hiện; không đổi gì thì trả đúng `it`. */
  const clean = <T extends ChatMessage>(id: string, it: T): T => {
    if (isRecalled(id, it.seq)) {
      if (it.recalled && !it.text && !it.replyTo && !it.attachments.length) return it
      return { ...it, text: '', recalled: true, replyTo: null, attachments: [] }
    }
    const replyTo = it.replyTo && cleanQuote(id, it.replyTo)
    const attachments = settledFiles(it.attachments)
    return replyTo === it.replyTo && attachments === it.attachments
      ? it
      : { ...it, replyTo, attachments }
  }

  /** Dòng cuối ở danh sách, cùng quy tắc. */
  const cleanLast = (id: string, it: ConversationSummary['lastMessage']) =>
    !isRecalled(id, it.seq) || (it.recalled && !it.text && !it.attachments)
      ? it
      : { ...it, text: '', recalled: true, attachment: null, attachments: 0 }

  const publish = () => {
    const sorted = [...rows.values()]
      .map((it) => it.row)
      .sort(
        (a, b) =>
          Date.parse(b.lastMessage.sentAt) - Date.parse(a.lastMessage.sentAt) ||
          b.id.localeCompare(a.id),
      )
    list = { rows: sorted, status, more: cursor ? more : 'none' }
    emit()
  }

  /** Ghi nhận tin đã thu hồi và gỡ chữ của chúng khỏi mọi thứ kho đang giữ. */
  const forget = (id: string, seqs: number[]) => {
    const set = recalled.get(id) ?? new Set<number>()
    const fresh = seqs.filter((seq) => !set.has(seq))
    if (!fresh.length) return
    fresh.forEach((seq) => set.add(seq))
    recalled.set(id, set)
    const found = rows.get(id)
    if (found) {
      const lastMessage = cleanLast(id, found.row.lastMessage)
      rows.set(id, { ...found, row: { ...found.row, lastMessage } })
    }
    if (notice?.conversationId === id && set.has(notice.seq)) notice = undefined
    locals.forEach((it, key) => it.conversation === id && set.has(it.seq) && release(key))
    const waiting = outbox.get(id)
    if (waiting) {
      outbox.set(
        id,
        waiting
          // Đã lưu rồi bị thu hồi trước khi cửa sổ tin tới đó: bản chờ không được hiện nữa.
          .filter((it) => !(it.seq && set.has(it.seq)))
          .map((it) => (it.replyTo ? { ...it, replyTo: cleanQuote(id, it.replyTo) } : it)),
      )
    }
    publish()
    if (open?.id === id) open.recalled()
  }

  /** Cửa vào của mọi tin lấy được: học những gì đã thu hồi rồi trả bản được phép hiện. */
  const admit = (id: string, messages: ChatMessage[]) => {
    forget(
      id,
      messages.flatMap((it) => [
        ...(it.recalled ? [it.seq] : []),
        ...(it.replyTo?.recalled ? [it.replyTo.seq] : []),
      ]),
    )
    for (const file of messages.flatMap((it) => it.attachments)) {
      if (file.status !== 'PROCESSING') finals.set(file.id, file)
    }
    const allowed = messages.map((it) => clean(id, it))
    watchers.get(id)?.forEach((it) => it.messages(allowed))
    return allowed
  }

  const readUpTo = (id: string) =>
    Math.max(read.get(id) ?? 0, due.get(id) ?? 0, reporting.get(id) ?? 0)
  const markRead = (id: string, seq: number) => read.set(id, Math.max(read.get(id) ?? 0, seq))
  const looking = (id: string) =>
    open?.id === id && document.visibilityState === 'visible' && open.visible() && open.atEnd()
  const stillUnread = (id: string, seq: number) => seq > readUpTo(id) && !looking(id)

  const person = (userId: string) => directory.get(userId)
  /** Câu trả lời không tên (user-service im) không xoá tên đã biết. */
  const learnPeople = (people: ChatPerson[] = []) =>
    people.forEach((it) => {
      if (it.displayName || !directory.get(it.userId)?.displayName) directory.set(it.userId, it)
    })

  const patch = (id: string, changes: Partial<ConversationSummary>) => {
    const found = rows.get(id)
    if (!found) return
    rows.set(id, { ...found, row: { ...found.row, ...changes } })
    publish()
  }

  const learn = (id: string, seq: number) => {
    known.set(id, Math.max(known.get(id) ?? 0, seq))
    if (open?.id === id) open.latest(seq)
  }

  /** Giá trị muted đang đúng, sau khi so với một điều biết lúc `at`. */
  const mutedFact = (id: string, value: boolean, at: number) => {
    const found = muted.get(id)
    if (found && found.at > at) return found.value
    muted.set(id, { value, at })
    return value
  }

  const namedFact = (id: string, value: string | null, at: number) => {
    const found = names.get(id)
    if (found && found.at > at) return found.value
    names.set(id, { value, at })
    return value
  }

  const upsert = (next: ConversationSummary, at: number) => {
    if ((removed.get(next.id) ?? 0) > at) return
    if (next.lastMessage.recalled) forget(next.id, [next.lastMessage.seq])
    const old = rows.get(next.id)
    const { seq } = next.lastMessage
    const keep =
      old && (old.row.lastMessage.seq > seq || (old.row.lastMessage.seq === seq && old.at > at))
    const lastMessage = keep ? old.row.lastMessage : next.lastMessage
    const unread = (keep ? old.row.unread : next.unread) && stillUnread(next.id, lastMessage.seq)
    rows.set(next.id, {
      row: {
        ...next,
        lastMessage: cleanLast(next.id, lastMessage),
        unread,
        muted: mutedFact(next.id, next.muted, at),
        name: namedFact(next.id, next.name, at),
      },
      at: keep ? old.at : at,
    })
    learn(next.id, lastMessage.seq)
  }

  /** Một tin vừa lấy được hoặc vừa gửi: cập nhật dòng nếu nó không cũ hơn tin đang hiện. */
  const message = (id: string, raw: ChatMessage, at: number) => {
    const [it] = admit(id, [raw])
    const mine = it.senderId === me
    if (mine) markRead(id, it.seq)
    learn(id, it.seq)
    const found = rows.get(id)
    if (!found) return
    const last = found.row.lastMessage
    if (it.seq < last.seq || (it.seq === last.seq && at < found.at)) return
    const unread = !mine && (it.seq === last.seq ? found.row.unread : stillUnread(id, it.seq))
    const { seq, senderId, kind, system, sentAt, recalled: gone } = it
    const lastMessage = {
      seq,
      senderId,
      kind,
      system,
      sentAt,
      recalled: gone,
      text: head(it.text, 200),
      attachment: it.attachments[0]?.kind ?? null,
      attachments: it.attachments.length,
    }
    rows.set(id, {
      row: { ...found.row, unread, lastMessage },
      at,
    })
    publish()
  }

  /** Một trang tin vừa lấy được: chỉ trang chạm tới lastSeq mới đổi được dòng. */
  const page = (id: string, found: MessagePage, at: number) => {
    const items = admit(id, found.items)
    const newest = items.at(-1)
    if (!newest || newest.seq !== found.lastSeq) return
    message(id, newest, at)
    const other = items.findLast((it) => it.senderId !== me)
    if (other && open?.id === id) open.hear(other)
  }

  const remove = (id: string) => {
    removed.set(id, ticket())
    faces.delete(id)
    if (notice?.conversationId === id) notice = undefined
    if (rows.delete(id)) publish()
  }

  const setCount = (value: number, at: number) => {
    if (stopped || at < countAt) return
    countAt = at
    count = value
    emit()
  }
  const readPending = () => due.size > 0 || running > 0
  const askCount = () => {
    // Báo đọc xong sẽ tự hỏi lại.
    if (readPending()) return
    const at = ticket()
    messageService.getUnreadCount().then(
      (value) => setCount(value, at),
      () => {},
    )
  }

  const cancelRetry = () => {
    clearTimeout(retry)
    retry = undefined
    retrySeq = 0
    pause = RETRY_FIRST
  }
  const onVisibility = () => document.visibilityState !== 'visible' && cancelRetry()

  const retryLater = (id: string, seq: number) => {
    if (stopped || open?.id !== id || document.visibilityState !== 'visible') return
    if (seq <= readUpTo(id)) return
    retrySeq = Math.max(retrySeq, seq)
    if (retry !== undefined) return
    retry = setTimeout(() => {
      retry = undefined
      // Đã được đọc ở nơi khác thì không còn gì để báo.
      if (retrySeq <= readUpTo(id)) return cancelRetry()
      if (!open?.visible()) return
      see(id, retrySeq)
      clearTimeout(timer)
      report()
    }, pause)
    pause = Math.min(pause * 2, RETRY_MOST)
  }

  /** Tin `seq` đang thật sự hiện trên màn hình. */
  const see = (id: string, seq: number) => {
    if (stopped || document.visibilityState !== 'visible' || seq <= readUpTo(id)) return
    due.set(id, seq)
    const row = rows.get(id)?.row
    if (row?.unread && row.lastMessage.seq <= seq) patch(id, { unread: false })
    timer ??= setTimeout(report, READ_DELAY)
  }

  const report = () => {
    timer = undefined
    for (const [id, seq] of due) {
      due.delete(id)
      reporting.set(id, seq)
      running++
      messageService
        .markRead(id, seq)
        .then(
          () => {
            markRead(id, seq)
            // Lần báo muộn của cuộc khác không được huỷ lượt thử lại của cuộc đang mở.
            if (open?.id === id && seq >= retrySeq) cancelRetry()
          },
          (error: ApiError) => {
            // Chỉ bỏ mục của chính lần này: lần báo mới hơn có thể đang bay.
            if (reporting.get(id) === seq) reporting.delete(id)
            const last = rows.get(id)?.row.lastMessage
            if (last && last.senderId !== me && last.seq > readUpTo(id)) {
              patch(id, { unread: true })
            }
            // 404: cuộc không còn với người này, thử lại cũng vô ích.
            if (error.status !== 404) retryLater(id, seq)
          },
        )
        .finally(() => {
          running--
          if (reporting.get(id) === seq) reporting.delete(id)
          if (!stopped) askCount()
        })
    }
  }

  const askList = async (cursor?: string) => {
    listing++
    try {
      const found = await (cursor
        ? messageService.getConversations(cursor)
        : messageService.getConversations())
      learnPeople(found.people)
      return found
    } finally {
      listing--
    }
  }

  /** Tải lại danh sách, đủ số trang đang có, rồi thay một lượt. */
  const load = async () => {
    const at = ticket()
    if (status === 'failed') {
      status = 'loading'
      publish()
    }
    try {
      const items: ConversationSummary[] = []
      let next: string | null = null
      for (let i = 0; i < pages; i++) {
        const found: Awaited<ReturnType<typeof askList>> = await askList(next ?? undefined)
        items.push(...found.items)
        next = found.nextCursor
        if (!next) break
      }
      if (stopped || at < swappedAt) return
      swappedAt = at
      const ids = new Set(items.map((it) => it.id))
      // Dòng vừa đổi trong lúc chờ thì giữ.
      rows.forEach((it, id) => !ids.has(id) && it.at < at && rows.delete(id))
      items.forEach((it) => upsert(it, at))
      cursor = next
      status = 'ready'
      // loadMore còn đang chạy thì để nó tự kết thúc, kẻo một trang bị hỏi hai lần.
      if (more !== 'loading') more = 'idle'
    } catch {
      if (stopped || at < swappedAt) return
      status = 'failed'
    }
    publish()
  }

  const loadMore = async () => {
    if (!cursor || more === 'loading') return
    const at = ticket()
    more = 'loading'
    publish()
    try {
      const found = await askList(cursor)
      if (stopped) return
      more = 'idle'
      if (at > swappedAt) {
        found.items.forEach((it) => upsert(it, at))
        cursor = found.nextCursor
        pages++
      }
    } catch {
      more = 'failed'
    }
    publish()
  }

  /** Lấy lại trang đầu, giữ các trang sau: khi có cuộc mà danh sách chưa giữ. */
  const loadHead = async () => {
    const at = ticket()
    try {
      const found = await askList()
      if (stopped || at < swappedAt) return
      found.items.forEach((it) => upsert(it, at))
      if (status !== 'ready') cursor = found.nextCursor
      status = 'ready'
      publish()
    } catch {
      // Tín hiệu sau hoặc lần nối lại sẽ lấy.
    }
  }

  const conversation = (found: Conversation, at: number) => {
    const mine = found.members.find((it) => it.userId === me)
    if (mine) markRead(found.id, mine.readSeq)
    const value = mutedFact(found.id, found.muted, at)
    const name = namedFact(found.id, found.name, at)
    learnPeople(found.members)
    if (found.kind === 'GROUP') faces.set(found.id, found.members)
    const row = rows.get(found.id)?.row
    if (row) {
      patch(found.id, {
        muted: value,
        name,
        unread: row.unread && row.lastMessage.seq > readUpTo(found.id),
      })
    } else emit()
  }

  /** Trang tin, kèm việc nhớ tên người trong đó. */
  const getMessages = async (...args: Parameters<typeof messageService.getMessages>) => {
    const found = await messageService.getMessages(...args)
    learnPeople(found.people)
    return found
  }

  /** Một lượt hỏi cho tín hiệu có tin mới. */
  const fetchNews = async (id: string) => {
    const at = ticket()
    const before = known.get(id) ?? 0
    const chat = open
    if (chat?.id === id && chat.atEnd()) {
      const found = await chat.forward()
      if (stopped) return
      // Rời cuộc trong lúc chờ, hoặc câu trả lời không được nhận: hỏi như cuộc không mở.
      if (open === chat && !(found && found.lastSeq > (known.get(id) ?? 0))) {
        // Đang nhìn thì số sẽ được hỏi sau khi báo đọc.
        if (!looking(id)) {
          // Cửa sổ còn trống thì forward không trả trang: hỏi số riêng.
          if (!found) askCount()
          else if (!readPending()) setCount(found.unreadCount, at)
        }
        if (!rows.has(id)) await loadHead()
        return
      }
    }
    const found = await getMessages(id, { size: 1 })
    if (stopped) return
    if (!readPending()) setCount(found.unreadCount, at)
    page(id, found, at)
    if (!rows.has(id)) await loadHead()
    const [newest] = admit(id, found.items.slice(-1))
    const row = rows.get(id)?.row
    if (stopped || !newest || !row || newest.seq <= before) return
    if (newest.senderId === me || open?.id === id || row.muted || newest.recalled) return
    const group = row.kind === 'GROUP'
    const { prefix, text } = preview(
      {
        ...row.lastMessage,
        ...newest,
        text: head(newest.text, 200),
        attachments: newest.attachments.length,
        attachment: newest.attachments[0]?.kind ?? null,
      },
      group,
      me ?? '',
      person,
    )
    notice = {
      seq: newest.seq,
      key: `${id}:${newest.seq}`,
      conversationId: id,
      name: row.name ?? personName(row.peer ?? undefined),
      peer: row.peer,
      text: prefix + text,
    }
    emit()
  }

  const pump = async (id: string) => {
    if (pumps.has(id)) return void pumps.set(id, true)
    do {
      pumps.set(id, false)
      try {
        await fetchNews(id)
      } catch (error) {
        if ((error as ApiError).status === 404) remove(id)
      }
    } while (!stopped && pumps.get(id))
    pumps.delete(id)
  }

  const receipts = (id: string, entries: ChatReceipt[]) => {
    if (open?.id === id) open.receipts(entries)
    const mine = entries.find((it) => it.userId === me)
    // Số chưa đọc chỉ đổi khi mình đã đọc xa hơn ở tab khác.
    if (!mine || mine.readSeq <= readUpTo(id)) return
    markRead(id, mine.readSeq)
    const row = rows.get(id)?.row
    if (row) patch(id, { unread: row.unread && row.lastMessage.seq > mine.readSeq })
    askCount()
  }

  const lost = (id: string) => (error: ApiError) => {
    if (error.status !== 404) return
    remove(id)
    if (open?.id === id) open.gone()
  }

  /** Tin vừa lấy lại: cửa sổ, dòng danh sách và cột ảnh đều nhận bản được phép hiện. */
  const apply = (id: string, raw: ChatMessage, at: number) => {
    const [found] = admit(id, [raw])
    if (open?.id === id) open.changed(found)
    message(id, found, at)
    return found
  }

  /** Lấy lại đúng một tin: có tín hiệu nó đổi, hay máy chủ không cho thu hồi. Hỏng thì tự hỏi
   *  lại, thưa dần: chữ đã thu hồi không được nằm lại chỉ vì một lần lỗi. */
  const refetch = (id: string, seq: number, wait = RETRY_FIRST) => {
    const key = `${id}:${seq}`
    clearTimeout(retries.get(key))
    const at = ticket()
    messageService.getMessage(id, seq).then(
      (raw) => {
        if (!stopped) apply(id, raw, at)
      },
      (error: ApiError) => {
        if (stopped) return
        if (error.status === 404) return lost(id)(error)
        clearTimeout(retries.get(key))
        const next = Math.min(wait * 2, RETRY_MOST)
        retries.set(
          key,
          setTimeout(() => refetch(id, seq, next), wait),
        )
      },
    )
  }

  /** Lấy link mới cho ảnh của một tin: mọi ảnh cùng hỏng dùng chung một câu hỏi. Không tự thử
   *  lại, người xem có nút "Thử lại". */
  const freshen = (id: string, seq: number) => {
    const key = `${id}:${seq}`
    let asking = freshening.get(key)
    if (!asking) {
      const at = ticket()
      asking = messageService
        .getMessage(id, seq)
        .then(
          (raw) => (stopped ? undefined : apply(id, raw, at)),
          (error: ApiError) => {
            if (!stopped) lost(id)(error)
            return undefined
          },
        )
        .finally(() => freshening.delete(key))
      freshening.set(key, asking)
    }
    return asking
  }

  const handle = (event: ChatEvent) => {
    const id = event.data.conversationId
    const gone = lost(id)
    switch (event.type) {
      case 'chat.message':
        if (event.data.seq > (known.get(id) ?? 0)) void pump(id)
        break
      case 'chat.changed':
        // Dòng chưa có nhưng đang trên đường tới thì vẫn hỏi, kẻo nó mang chữ cũ.
        if (rows.has(id) || open?.id === id || listing || pumps.has(id)) {
          refetch(id, event.data.seq)
        }
        break
      case 'chat.conversation': {
        askCount()
        if (open?.id === id) open.ask()
        else if (rows.has(id)) {
          const at = ticket()
          messageService.getConversation(id).then((found) => {
            if (!stopped) conversation(found, at)
          }, gone)
        }
        break
      }
      case 'chat.receipts':
        receipts(id, event.data.receipts)
    }
  }

  const setPending = (id: string, next: (list: PendingMessage[]) => PendingMessage[]) => {
    const old = outbox.get(id) ?? NOTHING_PENDING
    const made = next(old)
    if (made.length === old.length && made.every((it, i) => it === old[i])) return
    if (made.length) outbox.set(id, made)
    else outbox.delete(id)
    emit()
  }
  const mark = (id: string, clientMessageId: string, changes: Partial<PendingMessage>) =>
    setPending(id, (all) =>
      all.map((it) =>
        it.clientMessageId === clientMessageId &&
        (Object.keys(changes) as (keyof PendingMessage)[]).some((key) => it[key] !== changes[key])
          ? { ...it, ...changes }
          : it,
      ),
    )
  const drop = (id: string, gone: (it: PendingMessage) => boolean) =>
    setPending(id, (all) => all.filter((it) => !gone(it)))

  /** Tin đã lưu: ảnh trên máy đứng thay cho tới khi ảnh từ CDN tải xong. Đúng một lần cho mỗi
   *  tin, kẻo một link đã huỷ được nhận lại. */
  const adopt = (id: string, pictures: LocalPicture[] | undefined, stored: ChatMessage) => {
    if (!pictures || adopted.has(pictures)) return
    adopted.add(pictures)
    pictures.forEach((it, i) => {
      const file = stored.attachments[i]
      if (file) locals.set(file.id, { ...it, conversation: id, seq: stored.seq })
      else URL.revokeObjectURL(it.url)
    })
  }

  const fail = (id: string, clientMessageId: string, error: ApiError) => {
    mark(id, clientMessageId, {
      status: error.status === 429 ? 'limited' : 'failed',
      retryAt: error.retryAt,
      videoLimit: error.code === 'VIDEO_LIMIT',
      posting: false,
    })
    if (open?.id === id) open.refused(error)
  }

  // Nối đuôi theo cuộc để tin đi lần lượt theo thứ tự gõ, cả khi đã rời khung chat.
  const post = (id: string, waiting: PendingMessage, attachmentIds?: string[]) => {
    const { clientMessageId, text, replyTo, pictures } = waiting
    const next = (queues.get(id) ?? Promise.resolve()).then(async () => {
      // Đã đăng xuất hay đổi người: không gửi bằng token của người khác.
      if (stopped) return
      try {
        const answer = await messageService.send(
          id,
          clientMessageId,
          text,
          replyTo?.seq,
          ...(attachmentIds ? ([attachmentIds] as const) : []),
        )
        if (stopped) return
        const [stored] = admit(id, [answer])
        jobs.delete(clientMessageId)
        adopt(id, pictures, stored)
        const wasUnread = rows.get(id)?.row.unread
        if (open?.id === id && !stored.recalled) {
          mark(id, clientMessageId, { status: 'sent', seq: stored.seq })
          open.stored(stored)
        } else {
          drop(id, (it) => it.clientMessageId === clientMessageId)
          if (open?.id === id) open.stored(stored)
        }
        message(id, stored, ticket())
        if (wasUnread) askCount()
        if (!rows.has(id)) void loadHead()
      } catch (failure) {
        if (stopped) return
        const error = failure as ApiError
        const job = jobs.get(clientMessageId)
        if (job && error.status === 409 && error.code === 'UPLOAD_MISSING') {
          forgetUploads(job.files, error.attachmentIds)
          // Tải lại các file thiếu một lần, ngoài hàng đợi để tin chữ không phải chờ.
          if (!job.retried) {
            job.retried = true
            return void upload(id, waiting)
          }
        }
        if (job && error.status === 400 && error.field === 'attachmentIds') {
          forgetUploads(job.files)
        }
        fail(id, clientMessageId, error)
      }
    })
    queues.set(id, next)
  }

  /** Tải ảnh của một tin rồi mới xếp tin vào hàng gửi: tin chữ viết sau không chờ. */
  const upload = async (id: string, waiting: PendingMessage) => {
    const { clientMessageId } = waiting
    const job = jobs.get(clientMessageId)
    if (!job) return
    job.abort = new AbortController()
    const { signal } = job.abort
    mark(id, clientMessageId, { status: 'sending', posting: false })
    try {
      const ids = await uploadFiles(job.files, {
        request: (files) => messageService.requestUploads(id, files),
        put: uploadService.put,
        signal,
        progress: (progress) => {
          if (!stopped && !signal.aborted) mark(id, clientMessageId, { progress })
        },
      })
      if (stopped || signal.aborted) return
      mark(id, clientMessageId, { posting: true })
      post(id, waiting, ids)
    } catch (error) {
      if (!stopped && !signal.aborted) fail(id, clientMessageId, error as ApiError)
    }
  }

  return {
    me,
    ticket,
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => void listeners.delete(listener)
    },
    list: () => list,
    count: () => count,
    notice: () => notice,
    pending: (id: string) => outbox.get(id) ?? NOTHING_PENDING,
    muted: (id: string) => muted.get(id)?.value ?? false,
    person,
    learnPeople,
    getMessages,
    faces: (id: string) => faces.get(id),
    /** Danh sách không kèm thành viên nhóm: hỏi một lần cho mỗi nhóm. */
    askFaces: (id: string) => {
      if (faces.has(id) || asked.has(id)) return
      asked.add(id)
      const at = ticket()
      messageService
        .getConversation(id)
        .then(
          (found) => !stopped && conversation(found, at),
          (error: ApiError) => !stopped && lost(id)(error),
        )
        .finally(() => asked.delete(id))
    },
    /** Vừa lập nhóm này: lấy dòng của nó mà không chờ tín hiệu. */
    created: (found: Conversation) => {
      learnPeople(found.members)
      void loadHead()
    },
    listScroll: () => scroll,
    setListScroll: (value: number) => void (scroll = value),

    start: () => {
      stopped = false
      window.addEventListener('focus', askCount)
      document.addEventListener('visibilitychange', onVisibility)
      void load()
      askCount()
    },
    stop: () => {
      stopped = true
      window.removeEventListener('focus', askCount)
      document.removeEventListener('visibilitychange', onVisibility)
      cancelRetry()
      retries.forEach((it) => clearTimeout(it))
      clearTimeout(timer)
      timer = undefined
      due.clear()
      jobs.forEach((it) => it.abort.abort())
      jobs.clear()
      outbox.forEach((all) =>
        all.forEach((it) => it.pictures && !adopted.has(it.pictures) && revoke(it.pictures)),
      )
      outbox.clear()
      locals.forEach((_, key) => release(key))
    },
    /** Không kèm tin nghĩa là socket vừa mở: có thể đã lỡ tín hiệu, lấy lại phần đang hiện. */
    feed: (event?: ChatEvent) => {
      if (event) return handle(event)
      open?.reload()
      watchers.forEach((set) => set.forEach((it) => it.reload()))
      void load()
      askCount()
    },

    reload: () => void load(),
    loadMore: () => void loadMore(),
    dismissNotice: () => {
      notice = undefined
      emit()
    },

    attach: (chat: OpenChat) => {
      open = chat
      if (notice?.conversationId === chat.id) notice = undefined
      emit()
      return () => {
        if (open === chat) open = undefined
        cancelRetry()
        drop(chat.id, (it) => it.status === 'sent')
      }
    },
    page,
    conversation,
    remove,
    /** Cửa sổ tin vừa có những tin này: bản chờ tương ứng không còn cần.
     *  Trả true nếu trong đó có tin từng báo chưa gửi được. */
    settle: (id: string, messages: ChatMessage[]) => {
      const stored = new Set(messages.map((it) => it.clientMessageId))
      const last = messages.at(-1)?.seq ?? 0
      const saved = outbox
        .get(id)
        ?.some((it) => it.status === 'failed' && stored.has(it.clientMessageId))
      // Máy chủ đã lưu tin mà câu trả lời còn đang đi hay đã mất.
      for (const it of outbox.get(id) ?? []) {
        const found = messages.find((one) => one.clientMessageId === it.clientMessageId)
        if (!found) continue
        jobs.get(it.clientMessageId)?.abort.abort()
        jobs.delete(it.clientMessageId)
        adopt(id, it.pictures, found)
      }
      drop(id, (it) => stored.has(it.clientMessageId) || (!!it.seq && it.seq <= last))
      return !!saved
    },
    dropSent: (id: string) => drop(id, (it) => it.status === 'sent'),

    see,

    setMuted: async (id: string, value: boolean) => {
      const keep = (next: boolean) => {
        muted.set(id, { value: next, at: ticket() })
        if (rows.has(id)) patch(id, { muted: next })
        else emit()
      }
      keep(value)
      if (value && notice?.conversationId === id) notice = undefined
      try {
        await messageService.setMuted(id, value)
      } catch (error) {
        keep(!value)
        throw error
      }
      keep(value)
      askCount()
    },

    send: (id: string, text: string, replyTo?: ChatQuote, pictures?: LocalPicture[]) => {
      // Một mã cho một tin, gửi lại dùng đúng mã cũ nên máy chủ không lưu hai lần.
      const clientMessageId = crypto.randomUUID()
      const createdAt = new Date().toISOString()
      const waiting: PendingMessage = {
        clientMessageId,
        text,
        createdAt,
        status: 'sending',
        replyTo: replyTo && cleanQuote(id, replyTo),
        ...(pictures?.length && { pictures, progress: 0 }),
      }
      setPending(id, (all) => [...all, waiting])
      if (!waiting.pictures) return post(id, waiting)
      jobs.set(clientMessageId, {
        files: waiting.pictures.map(({ file }) => ({ file })),
        abort: new AbortController(),
        retried: false,
      })
      void upload(id, waiting)
    },
    resend: (id: string, waiting: PendingMessage) => {
      mark(id, waiting.clientMessageId, { status: 'sending' })
      const job = jobs.get(waiting.clientMessageId)
      if (!job) return post(id, waiting)
      job.retried = false
      void upload(id, waiting)
    },
    /** Huỷ một tin có ảnh chưa được gửi đi: dừng tải, không tin nào được lưu. */
    cancel: (id: string, clientMessageId: string) => {
      const waiting = outbox.get(id)?.find((it) => it.clientMessageId === clientMessageId)
      if (!waiting || (waiting.status === 'sending' && waiting.posting)) return
      jobs.get(clientMessageId)?.abort.abort()
      jobs.delete(clientMessageId)
      revoke(waiting.pictures)
      drop(id, (it) => it === waiting)
    },
    /** Máy chủ trả 204 là màn hình đổi ngay, không chờ tín hiệu. */
    recall: async (id: string, seq: number) => {
      await messageService.recall(id, seq)
      if (!stopped) forget(id, [seq])
    },
    refetch,
    freshen,
    local: (attachmentId: string) => locals.get(attachmentId),
    release,
    watch: (id: string, watcher: FileWatcher) => {
      const set = watchers.get(id) ?? new Set<FileWatcher>()
      watchers.set(id, set.add(watcher))
      return () => void set.delete(watcher)
    },
    recalledCount: (id: string) => recalled.get(id)?.size ?? 0,
    admit,
    clean,
    cleanQuote,
    isRecalled,
  }
}

export type ChatStore = ReturnType<typeof createChatStore>
