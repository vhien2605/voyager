// oxlint-disable react/only-export-components -- đồ dùng cho test, không chạy trên trình duyệt.
/** Dùng chung cho các test của trang Tin nhắn: máy chủ giả trong bộ nhớ và cả khung ứng dụng.
 *  Mỗi file test tự `vi.mock` các service rồi đưa vào đây. */
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { StrictMode, useEffect } from 'react'
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router'
import { vi } from 'vitest'
import { MainLayout } from '@/components/layout/MainLayout'
import { AuthContext } from '@/contexts/authContext'
import { ChatProvider } from '@/contexts/ChatProvider'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { PresenceProvider } from '@/contexts/PresenceProvider'
import { MessagesPage } from '@/pages/Messages/MessagesPage'
import type { messageService } from '@/services/messageService'
import type { notificationService } from '@/services/notificationService'
import type { realtimeService, RealtimeHandlers } from '@/services/realtimeService'
import type { socialService } from '@/services/socialService'
import type { Attachment, ChatMessage, ChatPerson, ConversationSummary } from '@/types/api'

export const person = (userId: string, displayName: string | null): ChatPerson => ({
  userId,
  username: displayName && userId,
  displayName,
  avatar: { url512: null, url128: null },
})
const NAMES: Record<string, string> = { binh: 'Bình Trần', chi: 'Chi Lê', dung: 'Dũng Phạm' }

type Saved = Omit<ChatMessage, 'replyTo'> & { replyToSeq?: number }
interface Stored {
  id: string
  peer: ChatPerson
  messages: Saved[]
  read: number
  muted: boolean
}

export function fakeServer(service: ReturnType<typeof vi.mocked<typeof messageService>>) {
  const all = new Map<string, Stored>()
  let clock = Date.UTC(2026, 11, 24, 3, 0, 0)
  const of = (id: string) => {
    const found = all.get(id)
    if (!found) throw { status: 404 }
    return found
  }
  const last = (it: Stored) => it.messages.at(-1)!
  /** Mốc 5 phút của link; tăng thì mọi link đổi phần sau dấu ?. */
  let period = 1
  let uploads = 0
  const linked = (file: Attachment): Attachment => {
    if (file.status !== 'READY') return { ...file }
    const link = (name: string) => `http://cdn.test/voyager-chat/${file.id}/${name}.jpg?e=${period}`
    return { ...file, small: link('480'), large: link('2048') }
  }
  const attachment = (id: string): Attachment => ({
    id,
    kind: 'IMAGE',
    status: 'PROCESSING',
    width: null,
    height: null,
    durationMs: null,
    error: null,
    small: null,
    large: null,
  })
  const unreadCount = () =>
    [...all.values()].filter((it) => !it.muted && it.messages.length && last(it).seq > it.read)
      .length
  /** Tin như máy chủ trả lúc này: trích dẫn đọc từ tin gốc, tin thu hồi không còn chữ. */
  const view = (it: Stored, message: Saved): ChatMessage => {
    const { replyToSeq, ...rest } = message
    const original = it.messages.find((one) => one.seq === replyToSeq)
    return {
      ...rest,
      attachments: message.attachments.map(linked),
      replyTo:
        message.recalled || !original
          ? null
          : {
              seq: original.seq,
              senderId: original.senderId,
              text: [...original.text].slice(0, 100).join(''),
              recalled: original.recalled,
              attachment: original.attachments[0]?.kind ?? null,
            },
    }
  }
  const summary = (it: Stored): ConversationSummary => {
    const { clientMessageId: _, replyToSeq: __, attachments, ...rest } = last(it)
    const lastMessage = {
      ...rest,
      attachment: attachments[0]?.kind ?? null,
      attachments: attachments.length,
    }
    return {
      id: it.id,
      kind: 'DIRECT',
      name: null,
      peer: it.peer,
      lastMessage,
      unread: lastMessage.seq > it.read,
      muted: it.muted,
    }
  }
  const server = {
    get: of,
    unreadCount,
    /** Thêm cuộc với một người, `count` tin đầu đã đọc. */
    add(id: string, userId = 'binh', count = 0) {
      all.set(id, {
        id,
        peer: person(userId, NAMES[userId] ?? `Bạn ${userId}`),
        messages: [],
        read: 0,
        muted: false,
      })
      for (let i = 0; i < count; i++) server.write(id)
      of(id).read = count
      return of(id)
    },
    /** Người kia (hoặc `from`) viết thêm một tin; không phát tín hiệu. */
    write(id: string, text?: string, from?: string, replyToSeq?: number): ChatMessage {
      const it = of(id)
      const seq = (it.messages.at(-1)?.seq ?? 0) + 1
      const message: Saved = {
        seq,
        senderId: from ?? it.peer.userId,
        kind: 'TEXT',
        text: text ?? `${id} tin ${seq}`,
        sentAt: new Date((clock += 1000)).toISOString(),
        recalled: false,
        attachments: [],
        replyToSeq,
      }
      it.messages.push(message)
      if (from === 'me') it.read = seq
      return view(it, message)
    },
    /** Thu hồi ở "máy chủ"; không phát tín hiệu. */
    recall(id: string, seq: number) {
      const found = of(id).messages.find((it) => it.seq === seq)
      if (!found) throw { status: 404 }
      Object.assign(found, { text: '', recalled: true, attachments: [] })
    },
    /** Người kia (hoặc `from`) gửi một tin kèm `count` ảnh đang chờ xử lý. */
    writePictures(id: string, count: number, text = '', from?: string) {
      const { seq } = server.write(id, text, from)
      of(id).messages.at(-1)!.attachments = Array.from({ length: count }, (_, i) =>
        attachment(`${id}-${seq}-${i + 1}`),
      )
      return server.message(id, seq)
    },
    /** Kết quả xử lý của ảnh thứ `n` (từ 1); không có `error` là xong. */
    process(id: string, seq: number, n: number, error?: Attachment['error']) {
      const file = of(id).messages.find((it) => it.seq === seq)!.attachments[n - 1]
      Object.assign(
        file,
        error ? { status: 'FAILED', error } : { status: 'READY', width: 2048, height: 1536 },
      )
    },
    /** Sang mốc 5 phút mới: mọi link đổi. */
    newLinks: () => void period++,
    attachments(id: string, cursor?: string) {
      const all = of(id)
        .messages.toReversed()
        .flatMap((it) =>
          it.attachments
            .filter((file) => file.status === 'READY')
            .toReversed()
            .map((file) => ({ seq: it.seq, attachment: linked(file) })),
        )
      const from = Number(cursor ?? 0)
      return {
        items: all.slice(from, from + 30),
        nextCursor: all.length > from + 30 ? String(from + 30) : null,
      }
    },
    /** Một tin như máy chủ trả lúc này. */
    message(id: string, seq: number) {
      const it = of(id)
      const found = it.messages.find((one) => one.seq === seq)
      if (!found) throw { status: 404 }
      return view(it, found)
    },
    conversation: (id: string) => {
      const it = of(id)
      const member = (who: ChatPerson, readSeq: number) => ({
        ...who,
        role: 'MEMBER' as const,
        deliveredSeq: readSeq,
        readSeq,
      })
      return {
        id,
        kind: 'DIRECT' as const,
        name: null,
        version: 0,
        lastSeq: it.messages.at(-1)?.seq ?? 0,
        canSend: true,
        blockedByMe: false,
        muted: it.muted,
        members: [member(person('me', 'An Nguyễn'), it.read), member(it.peer, 0)],
      }
    },
    page(id: string, params: Record<string, number> = {}) {
      const it = of(id)
      const { messages } = it
      const size = params.size ?? 50
      let items = messages.slice(-size)
      if (params.before) items = messages.filter((it) => it.seq < params.before).slice(-size)
      if (params.after) items = messages.filter((it) => it.seq > params.after).slice(0, size)
      if (params.around) {
        const from = Math.max(1, params.around - Math.floor(size / 2))
        items = messages.filter((it) => it.seq >= from).slice(0, size)
      }
      return {
        // Bản sao, như qua mạng: sửa ở "máy chủ" không tự đổi cái giao diện đang giữ.
        items: items.map((one) => view(it, one)),
        people: [],
        lastSeq: messages.at(-1)?.seq ?? 0,
        unreadCount: unreadCount(),
      }
    },
    list(cursor?: string) {
      const rows = [...all.values()]
        .filter((it) => it.messages.length)
        .sort((a, b) => last(b).sentAt.localeCompare(last(a).sentAt))
        .map(summary)
      const from = Number(cursor ?? 0)
      return {
        items: rows.slice(from, from + 20),
        nextCursor: rows.length > from + 20 ? String(from + 20) : null,
      }
    },
  }

  service.getConversations.mockImplementation(async (cursor) => server.list(cursor))
  service.getUnreadCount.mockImplementation(async () => unreadCount())
  service.getConversation.mockImplementation(async (id) => server.conversation(id))
  service.getMessages.mockImplementation(async (id, params) =>
    server.page(id, params as Record<string, number> | undefined),
  )
  service.getMessage.mockImplementation(async (id, seq) => server.message(id, seq))
  service.recall.mockImplementation(async (id, seq) => server.recall(id, seq))
  service.markRead.mockImplementation(async (id, seq) => {
    of(id).read = Math.max(of(id).read, seq)
  })
  service.setMuted.mockImplementation(async (id, muted) => {
    of(id).muted = muted
  })
  service.getAttachments?.mockImplementation(async (id, cursor) => server.attachments(id, cursor))
  service.requestUploads?.mockImplementation(async (_, files) =>
    files.map(() => ({
      attachmentId: `up-${++uploads}`,
      uploadUrl: `http://rustfs.test/put/up-${uploads}`,
      expiresAt: '2026-12-24T03:10:00Z',
    })),
  )
  service.send.mockImplementation(async (id, clientMessageId, text, replyToSeq, attachmentIds) => {
    // Cùng mã thì trả đúng tin đã lưu, như máy chủ.
    const had = of(id).messages.find((it) => it.clientMessageId === clientMessageId)
    if (had) return server.message(id, had.seq)
    const { seq } = server.write(id, text, 'me', replyToSeq)
    of(id).messages.at(-1)!.clientMessageId = clientMessageId
    of(id).messages.at(-1)!.attachments = (attachmentIds ?? []).map(attachment)
    return server.message(id, seq)
  })
  return server
}

/** Kết nối realtime giả và các service khác mà khung ứng dụng cần. */
export function fakeApp(
  realtime: ReturnType<typeof vi.mocked<typeof realtimeService>>,
  notifications: ReturnType<typeof vi.mocked<typeof notificationService>>,
  social: ReturnType<typeof vi.mocked<typeof socialService>>,
) {
  let handlers: RealtimeHandlers
  let sent = 0
  notifications.getUnreadCount.mockResolvedValue(0)
  social.getRequests.mockResolvedValue({ items: [], total: 0 } as never)
  realtime.connect.mockImplementation((next) => {
    handlers = next
    return () => {}
  })
  const emit = (type: string, data: object) =>
    act(async () => handlers.onEvent({ id: `e${++sent}`, type, data } as never))
  return {
    emit,
    signal: (conversationId: string, seq: number) => emit('chat.message', { conversationId, seq }),
    socketOpen: () => act(async () => handlers.onOpen()),
  }
}

/** Đường dẫn đang đứng và cách đi tới nơi khác, do component dưới ghi lại. */
export const router = {
  pathname: '',
  state: null as unknown,
  go: (() => {}) as (path: string) => void,
}
export const navigateTo = (path: string) => act(async () => router.go(path))

function useSpy() {
  const navigate = useNavigate()
  const { pathname, state } = useLocation()
  useEffect(() => {
    Object.assign(router, { pathname, state, go: (path: string) => void navigate(path) })
  })
}

function Spy() {
  useSpy()
  return null
}

export function app(path: string, sub: string | null = 'me') {
  const auth = {
    user: sub ? { profile: { sub, name: 'An Nguyễn' } } : null,
    loading: false,
  } as never
  return (
    <StrictMode>
      <AuthContext value={auth}>
        <PresenceProvider>
          <ChatProvider>
            <NotificationsProvider>
              <MemoryRouter initialEntries={[path]}>
                <Spy />
                <Routes>
                  <Route element={<MainLayout />}>
                    <Route path="/" element={<p>Trang chủ đây</p>} />
                    <Route path="/messages" element={<MessagesPage />} />
                    <Route path="/messages/:conversationId" element={<MessagesPage />} />
                    <Route path="/friends/all" element={<p>Trang bạn bè</p>} />
                  </Route>
                </Routes>
              </MemoryRouter>
            </NotificationsProvider>
          </ChatProvider>
        </PresenceProvider>
      </AuthContext>
    </StrictMode>
  )
}

export async function start(path: string) {
  const view = render(app(path))
  await settle()
  return view
}

/** Chạy hết các câu trả lời đang chờ và hẹn giờ ngắn. */
export const settle = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms))

export const chatList = () => screen.getByRole('navigation', { name: 'Danh sách tin nhắn' })
export const rows = () => {
  const list = screen.queryByRole('navigation', { name: 'Danh sách tin nhắn' })
  return list ? within(list).queryAllByRole('link') : []
}
export const row = (name: string) =>
  within(chatList()).getByRole('link', { name: new RegExp(name) })
export const tabLink = () =>
  within(screen.getByRole('navigation', { name: 'Chính' })).getByRole('link', {
    name: /^Tin nhắn/,
  })
/** Số ở tab, đọc từ nhãn. */
export const number = () => Number(/(\d+)/.exec(tabLink().getAttribute('aria-label')!)?.[1] ?? 0)
export const notice = () => screen.queryByRole('link', { name: /^Tin mới từ/ })

export const bubbles = () => [
  ...screen.getByTestId('scroll').querySelectorAll<HTMLElement>('[data-anchor]'),
]
export const texts = () => bubbles().map((it) => it.textContent)

/** jsdom không dàn trang: đặt kích thước khung tin để "đang đọc tin cũ" hay "đang ở cuối". */
export function scrollTo(where: 'old' | 'bottom') {
  const box = screen.getByTestId('scroll')
  let top = where === 'old' ? 100 : 700
  Object.defineProperties(box, {
    scrollTop: {
      get: () => top,
      set: (value: number) => {
        top = value
      },
      configurable: true,
    },
    scrollHeight: { get: () => 1000, configurable: true },
    clientHeight: { get: () => 300, configurable: true },
  })
  return act(async () => void fireEvent.scroll(box))
}

export function hidden(value: boolean) {
  Object.defineProperty(document, 'visibilityState', {
    value: value ? 'hidden' : 'visible',
    configurable: true,
  })
  return act(async () => void fireEvent(document, new Event('visibilitychange')))
}

/** jsdom không đọc ảnh và không có object URL: giả theo tên file. Gọi trong `beforeEach`. */
export function fakePictures() {
  const sizes = new Map<string, [number, number] | null>()
  let urls = 0
  const revoked: string[] = []
  URL.createObjectURL = (file: Blob) => `blob:${(file as File).name}#${++urls}`
  URL.revokeObjectURL = (url: string) => void revoked.push(url)
  vi.stubGlobal(
    'Image',
    class {
      naturalWidth = 0
      naturalHeight = 0
      onload?: () => void
      onerror?: () => void
      set src(url: string) {
        const size = sizes.get(url.slice(5, url.lastIndexOf('#')))
        queueMicrotask(() => {
          if (!size) return this.onerror?.()
          ;[this.naturalWidth, this.naturalHeight] = size
          this.onload?.()
        })
      }
    },
  )
  return {
    revoked,
    /** `broken`: trình duyệt không đọc được (PDF đổi đuôi). */
    file(
      name: string,
      { type = 'image/jpeg', size = 1000, width = 400, height = 300, broken = false } = {},
    ) {
      sizes.set(name, broken ? null : [width, height])
      const file = new File(['x'], name, { type })
      Object.defineProperty(file, 'size', { value: size })
      return file
    },
  }
}
