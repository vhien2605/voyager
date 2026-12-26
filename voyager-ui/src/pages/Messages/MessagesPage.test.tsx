import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ChatProvider } from '@/contexts/ChatProvider'
import { MessagesPage } from '@/pages/Messages/MessagesPage'
import { messageService } from '@/services/messageService'
import type { ChatMessage, Conversation, MessagePage } from '@/types/api'

vi.mock('@/services/messageService', () => ({
  messageService: {
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    markRead: vi.fn(),
    send: vi.fn(),
    getAttachments: vi.fn(),
  },
}))
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))
const service = vi.mocked(messageService)

const member = (userId: string, displayName: string | null) => ({
  userId,
  username: displayName && userId,
  displayName,
  avatar: { url512: null, url128: null },
  role: 'MEMBER' as const,
  deliveredSeq: 0,
  readSeq: 0,
})
const conversation = (changes: Partial<Conversation> = {}): Conversation => ({
  id: 'c1',
  kind: 'DIRECT',
  name: null,
  version: 0,
  lastSeq: 0,
  canSend: true,
  blockedByMe: false,
  muted: false,
  members: [member('me', 'An Nguyễn'), member('binh', 'Bình Trần')],
  ...changes,
})
const message = (seq: number, senderId = 'binh', more: Partial<ChatMessage> = {}): ChatMessage => ({
  seq,
  senderId,
  kind: 'TEXT',
  text: `tin ${seq}`,
  system: null,
  sentAt: new Date(Date.UTC(2026, 11, 24, 3, 0, seq)).toISOString(),
  replyTo: null,
  recalled: false,
  attachments: [],
  ...more,
})
const page = (items: ChatMessage[], lastSeq = items.at(-1)?.seq ?? 0): MessagePage => ({
  items,
  people: [],
  lastSeq,
  unreadCount: 0,
})
const range = (from: number, to: number) =>
  Array.from({ length: to - from + 1 }, (_, i) => message(from + i))

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}

function Switch() {
  const navigate = useNavigate()
  return <button onClick={() => void navigate('/messages/c2')}>sang c2</button>
}

const open = (path = '/messages/c1') =>
  render(
    <ChatProvider>
      <MemoryRouter initialEntries={[path]}>
        <Switch />
        <Routes>
          <Route path="/messages" element={<MessagesPage />} />
          <Route path="/messages/:conversationId" element={<MessagesPage />} />
        </Routes>
      </MemoryRouter>
    </ChatProvider>,
  )

const composer = () => screen.findByRole<HTMLTextAreaElement>('textbox', { name: 'Tin nhắn' })
const type = async (text: string) => {
  const box = await composer()
  fireEvent.change(box, { target: { value: text } })
  return box
}
const enter = async (text: string, keys: object = {}) => {
  const box = await type(text)
  fireEvent.keyDown(box, { key: 'Enter', ...keys })
  return box
}
const list = () => screen.getByRole('list', { name: /^Tin nhắn với/ })
const texts = () => [...list().querySelectorAll('[data-anchor]')].map((it) => it.textContent)
const LOCKED = 'Bạn không thể gửi tin nhắn trong cuộc trò chuyện này.'

/** Câu trả lời cho lần gửi: tin đã lưu với clientMessageId của yêu cầu. */
const stored = (seq: number) => async (_: string, clientMessageId: string, text: string) =>
  message(seq, 'me', { clientMessageId, text })
const keys = () => service.send.mock.calls.map((call) => call[1])

describe('MessagesPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    service.getConversation.mockResolvedValue(conversation())
    service.getMessages.mockResolvedValue(page([]))
    service.getConversations.mockResolvedValue({ items: [], people: [], nextCursor: null })
    service.getUnreadCount.mockResolvedValue(0)
    service.markRead.mockResolvedValue()
    service.getAttachments.mockResolvedValue({ items: [], nextCursor: null })
  })
  afterEach(cleanup)

  it('explains itself and leads to friends when no conversation is chosen', async () => {
    open('/messages')
    const friends = await screen.findByRole('link', { name: 'Đến danh sách bạn bè' })
    expect(friends.getAttribute('href')).toBe('/friends/all')
    expect(service.getConversation).not.toHaveBeenCalled()
  })

  it('invites to write in an empty conversation', async () => {
    open()
    expect(await screen.findByText('Hãy gửi lời chào đầu tiên.')).toBeTruthy()
  })

  it('shows messages with who and when, one picture for a run', async () => {
    service.getMessages.mockResolvedValue(
      page([message(1), message(2), message(3, 'me', { text: 'của tôi' })]),
    )
    open()

    await screen.findByText('tin 1')
    const rows = within(list()).getAllByRole('listitem')
    expect(rows).toHaveLength(3)
    expect(rows[0].textContent).toMatch(/Bình Trần, \d\d:00/)
    expect(rows[2].textContent).toMatch(/Bạn, \d\d:00/)
    expect(list().querySelectorAll('[data-avatar]')).toHaveLength(1)
    expect(screen.getByTestId('scroll').textContent).toContain('Đầu cuộc trò chuyện với Bình Trần')
  })

  it('calls someone without a name a Voyager user', async () => {
    service.getConversation.mockResolvedValue(
      conversation({ members: [member('me', 'An'), member('binh', null)] }),
    )
    open()

    expect(await screen.findByRole('heading', { name: 'Người dùng Voyager' })).toBeTruthy()
    expect(screen.queryByRole('img')).toBeNull()
  })

  it('shows the message at once, then the stored one only', async () => {
    const answer = deferred<ChatMessage>()
    service.send.mockReturnValue(answer.promise)
    open()

    const box = await enter('  chào bạn ')

    expect(screen.getByText('Đang gửi…')).toBeTruthy()
    expect(box.value).toBe('')
    const [, key, text] =
      service.send.mock.calls[0] ?? (await vi.waitFor(() => service.send.mock.calls[0]))
    expect(text).toBe('  chào bạn ')
    expect(key).toMatch(/^[0-9a-f-]{36}$/)
    await act(async () => answer.resolve(message(1, 'me', { clientMessageId: key, text })))

    expect(screen.queryByText('Đang gửi…')).toBeNull()
    expect(texts()).toEqual(['  chào bạn '])
  })

  it('sends one after another and a failed one does not block the next', async () => {
    const first = deferred<ChatMessage>()
    service.send.mockReturnValueOnce(first.promise).mockImplementation(stored(1))
    open()

    await enter('một')
    await enter('hai')
    await act(async () => {})
    expect(service.send).toHaveBeenCalledTimes(1)
    await act(async () => first.reject({ status: 0, message: 'timeout' }))

    expect(service.send.mock.calls.map((call) => call[2])).toEqual(['một', 'hai'])
    expect(screen.getByText('Chưa gửi được.')).toBeTruthy()
    expect(texts()).toEqual(['hai', 'một'])
  })

  it.each([0, 409, 503])('resends with the same id and text after status %i', async (status) => {
    service.send.mockRejectedValueOnce({ status }).mockImplementation(stored(1))
    open()

    await enter('chào')
    fireEvent.click(await screen.findByRole('button', { name: 'Gửi lại' }))

    expect(document.activeElement).toBe(await composer())
    await vi.waitFor(() => expect(screen.queryByText('Đang gửi…')).toBeNull())
    expect(keys()[1]).toBe(keys()[0])
    expect(service.send.mock.calls[1][2]).toBe('chào')
    expect(texts()).toEqual(['chào'])
  })

  it('shows a message once when a page brings it before the answer', async () => {
    let key = ''
    service.send.mockImplementation((_, clientMessageId) => {
      key = clientMessageId
      return Promise.reject({ status: 0 })
    })
    service.getMessages.mockResolvedValueOnce(page(range(51, 60)))
    open()
    await enter('mất phản hồi')
    await screen.findByText('Chưa gửi được.')
    service.getMessages.mockResolvedValueOnce(
      page([message(50, 'me', { clientMessageId: key, text: 'mất phản hồi' })], 60),
    )

    fireEvent.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))

    await vi.waitFor(() => expect(screen.queryByText('Chưa gửi được.')).toBeNull())
    expect(screen.getAllByText('mất phản hồi')).toHaveLength(1)
    // Trước đó đã báo "Một tin chưa gửi được.": phải nói lại là tin đã đi.
    expect(screen.queryByText('Đã gửi.')).not.toBeNull()
  })

  it('keeps the text on 429, says from when, and leaves the composer alone', async () => {
    const answer = deferred<ChatMessage>()
    service.send.mockReturnValueOnce(answer.promise).mockImplementation(stored(1))
    open()
    await enter('nhanh quá')
    await type('đang gõ dở')

    const retryAt = new Date(Date.UTC(2026, 11, 24, 3, 1, 7)).toISOString()
    await act(async () => answer.reject({ status: 429, code: 'MESSAGE_LIMIT', retryAt }))

    const time = new Date(retryAt).toLocaleTimeString('vi-VN', { hour12: false })
    expect(screen.getByText(`Bạn gửi quá nhanh. Gửi lại được từ ${time}.`)).toBeTruthy()
    expect(screen.getByText('nhanh quá')).toBeTruthy()
    expect((await composer()).value).toBe('đang gõ dở')
    fireEvent.click(screen.getByRole('button', { name: 'Gửi lại' }))
    await vi.waitFor(() => expect(keys()).toHaveLength(2))
    expect(keys()[1]).toBe(keys()[0])
  })

  it('locks the composer on refusal, without a reason, and keeps old messages', async () => {
    service.getMessages.mockResolvedValue(page(range(1, 2)))
    service.send.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
    open()

    await enter('còn đó không')

    expect(await screen.findByText(LOCKED)).toBeTruthy()
    expect(screen.queryByRole('textbox')).toBeNull()
    expect(screen.getByText('Chưa gửi được.')).toBeTruthy()
    expect(screen.getByText('tin 1')).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Danh sách đã chặn' })).toBeNull()
    expect(document.activeElement?.textContent).toContain(LOCKED)
  })

  it('hints at the blocked list only to the one who blocked', async () => {
    service.getConversation.mockResolvedValue(conversation({ canSend: false, blockedByMe: true }))
    open()

    expect(await screen.findByText(LOCKED)).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Danh sách đã chặn' }).getAttribute('href')).toBe(
      '/friends/blocked',
    )
  })

  it('asks again when the tab is visible again and unlocks', async () => {
    service.getConversation.mockResolvedValueOnce(conversation({ canSend: false }))
    open()
    await screen.findByText(LOCKED)

    await act(async () => fireEvent(document, new Event('visibilitychange')))

    expect(await composer()).toBeTruthy()
    expect(service.getConversation).toHaveBeenCalledTimes(2)
  })

  const lock = async () => {
    service.getConversation.mockResolvedValue(conversation({ canSend: false }))
    await act(async () => fireEvent(document, new Event('visibilitychange')))
  }
  const LOCK_SPOKEN = 'Ô soạn vừa khoá, bạn không gửi được tin nhắn nữa.'

  it.each(['stored', 'refused'])(
    'keeps resend while locked and lets the server decide: %s',
    async (outcome) => {
      service.send.mockRejectedValueOnce({ status: 0 })
      if (outcome === 'stored') service.send.mockImplementation(stored(1))
      else service.send.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
      open()
      await enter('đã tới nơi chưa')
      await screen.findByText('Chưa gửi được.')
      await lock()

      const resend = screen.getByRole('button', { name: 'Gửi lại' })
      resend.focus()
      fireEvent.click(resend)
      await act(async () => {})

      expect(keys()).toEqual([keys()[0], keys()[0]])
      expect(document.activeElement).not.toBe(document.body)
      expect(screen.queryByRole('textbox')).toBeNull()
      expect(screen.queryByText('Chưa gửi được.') === null).toBe(outcome === 'stored')
      expect(texts()).toEqual(['đã tới nơi chưa'])
    },
  )

  it('does not dim the text of a message that is not sent yet', async () => {
    service.send.mockReturnValue(new Promise(() => {}))
    open()
    await enter('chữ phải đủ đậm')

    expect(screen.getByText('chữ phải đủ đậm').className).not.toContain('opacity')
  })

  it('tells a screen reader when the composer gets locked, once it could send', async () => {
    open()
    await composer()
    expect(screen.getByRole('status').textContent).toBe('')

    await lock()

    expect(screen.getByRole('status').textContent).toBe(LOCK_SPOKEN)
  })

  it('stays quiet when the conversation is already locked on opening', async () => {
    service.getConversation.mockResolvedValue(conversation({ canSend: false }))
    open()
    await screen.findByText(LOCKED)

    expect(screen.getByRole('status').textContent).toBe('')
    expect(document.activeElement).toBe(document.body)
  })

  it('learns after a refusal that I am the one who blocked', async () => {
    service.getConversation
      .mockResolvedValueOnce(conversation())
      .mockResolvedValue(conversation({ canSend: true, blockedByMe: true }))
    service.send.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
    open()

    await enter('chào')

    expect(await screen.findByRole('link', { name: 'Danh sách đã chặn' })).toBeTruthy()
    expect(screen.queryByRole('textbox')).toBeNull()
    await vi.waitFor(() => expect(screen.getByRole('status').textContent).toBe(LOCK_SPOKEN))
  })

  it('is not unlocked by an answer asked before the refusal', async () => {
    const early = deferred<Conversation>()
    service.getConversation
      .mockResolvedValueOnce(conversation())
      .mockReturnValueOnce(early.promise)
      .mockResolvedValue(conversation({ canSend: false }))
    service.send.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
    open()
    await composer()
    await act(async () => fireEvent(document, new Event('visibilitychange')))
    await enter('chào')
    await screen.findByText(LOCKED)

    await act(async () => early.resolve(conversation()))

    expect(screen.queryByRole('textbox')).toBeNull()
  })

  it('leaves for the not found page when sending gets 404', async () => {
    service.send.mockRejectedValue({ status: 404 })
    open()

    await enter('chào')

    expect(await screen.findByText('Không có cuộc trò chuyện này')).toBeTruthy()
  })

  it('ignores the failure of an older question once a newer one succeeded', async () => {
    const early = deferred<Conversation>()
    service.getConversation.mockReturnValueOnce(early.promise)
    open()
    await act(async () => fireEvent(document, new Event('visibilitychange')))
    await composer()

    await act(async () => early.reject({ status: 503 }))

    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('does not send on Shift+Enter or while composing with an input method', async () => {
    open()

    await enter('tiếng', { shiftKey: true })
    await enter('tiếng', { isComposing: true })
    await enter('tiếng', { keyCode: 229 })
    await act(async () => {})

    expect(service.send).not.toHaveBeenCalled()
  })

  it('counts near the limit and blocks over it or with nothing visible', async () => {
    open()

    await type('a'.repeat(1990))
    expect(screen.getByText('Còn 10 ký tự')).toBeTruthy()
    await enter('a'.repeat(2003))
    expect(screen.getByText('Vượt quá 3 ký tự')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Gửi' }).getAttribute('aria-disabled')).toBe('true')
    await enter('\u200b  ')
    fireEvent.click(screen.getByRole('button', { name: 'Gửi' }))
    await act(async () => {})

    expect(service.send).not.toHaveBeenCalled()
  })

  it('keeps focus in the composer after sending with the button', async () => {
    service.send.mockImplementation(stored(1))
    open()
    await type('chào')

    const button = screen.getByRole('button', { name: 'Gửi' })
    button.focus()
    fireEvent.click(button)

    expect(document.activeElement).toBe(await composer())
  })

  it('loads older pages down to the start without holes or duplicates', async () => {
    service.getMessages
      .mockResolvedValueOnce(page(range(71, 120)))
      .mockRejectedValueOnce({ status: 503 })
      .mockResolvedValueOnce(page(range(21, 70), 120))
      .mockResolvedValueOnce(page(range(1, 20), 120))
    open()
    await screen.findByText('tin 120')
    const more = () =>
      fireEvent.click(screen.getByRole('button', { name: /Tải tin cũ hơn|Thử tải/ }))

    more()
    expect(await screen.findByRole('button', { name: 'Thử tải lại tin cũ' })).toBeTruthy()
    more()
    await screen.findByText('tin 21')
    more()
    await screen.findByText('tin 1')

    expect(texts()).toEqual(range(1, 120).map((it) => it.text))
    expect(service.getMessages.mock.calls.slice(1).map((call) => call[1])).toEqual([
      { before: 71 },
      { before: 71 },
      { before: 21 },
    ])
    expect(screen.queryByRole('button', { name: 'Tải tin cũ hơn' })).toBeNull()
  })

  it('fetches what was written in between, so there is no hole', async () => {
    service.getMessages
      .mockResolvedValueOnce(page(range(1, 2)))
      .mockRejectedValueOnce({ status: 503 })
      .mockResolvedValueOnce(page([message(3), message(4)], 4))
    service.send.mockImplementation(stored(4))
    open()

    await enter('của tôi')
    fireEvent.click(await screen.findByRole('button', { name: 'Thử lại' }))

    await screen.findByText('tin 3')
    expect(service.getMessages.mock.calls.at(-1)).toEqual(['c1', { after: 2 }])
    expect(texts()).toEqual(['tin 1', 'tin 2', 'tin 3', 'tin 4'])
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('stops and offers to try again when what comes after does not fill the hole', async () => {
    let asked = 0
    service.getMessages.mockImplementation(async (_, params) => {
      if (!params) return page(range(1, 2))
      // Chỉ trả sai vài lần rồi từ chối, để test đỏ cũng tự dừng.
      if (++asked > 3) throw { status: 503 }
      return page(range(1, 2), 4)
    })
    service.send.mockImplementation(stored(4))
    open()

    await enter('của tôi')

    expect(await screen.findByRole('button', { name: 'Thử lại' })).toBeTruthy()
    expect(asked).toBe(1)
  })

  it('says that a conversation does not exist', async () => {
    service.getConversation.mockRejectedValue({ status: 404 })
    service.getMessages.mockRejectedValue({ status: 404 })
    open()

    expect(await screen.findByText('Không có cuộc trò chuyện này')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Đến danh sách bạn bè' })).toBeTruthy()
  })

  it.each([0, 503])('offers to try again after status %i', async (status) => {
    service.getConversation.mockRejectedValueOnce({ status })
    service.getMessages.mockRejectedValueOnce({ status }).mockResolvedValue(page(range(1, 1)))
    open()

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa tải được')
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByText('tin 1')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('still offers to try again when only the messages fail', async () => {
    const details = deferred<Conversation>()
    service.getConversation.mockReturnValueOnce(details.promise)
    service.getMessages.mockRejectedValueOnce({ status: 503 }).mockResolvedValue(page(range(1, 1)))
    open()
    await screen.findByRole('alert')

    await act(async () => details.resolve(conversation()))
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByText('tin 1')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('keeps what is on screen when asking again fails', async () => {
    service.getMessages.mockResolvedValue(page(range(1, 1)))
    open()
    await screen.findByText('tin 1')
    service.getConversation.mockRejectedValueOnce({ status: 503 })

    await act(async () => fireEvent(document, new Event('visibilitychange')))

    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')
    expect(screen.getByText('tin 1')).toBeTruthy()
  })

  it.each(['stored', 'refused'])(
    'never shows answers of the previous conversation, send %s',
    async (outcome) => {
      const late = deferred<MessagePage>()
      const lateSend = deferred<ChatMessage>()
      service.getMessages.mockImplementation(async (id, params) => {
        // Như máy chủ thật: không có gì mới hơn thì after= trả trang rỗng.
        if (params && 'after' in params) return page([])
        if (id === 'c2') return page([message(1, 'binh', { text: 'của c2' })])
        return params ? late.promise : page(range(51, 52))
      })
      service.getConversation.mockImplementation(async (id) => conversation({ id }))
      service.send.mockReturnValue(lateSend.promise)
      open()
      await enter('gửi ở c1')
      await vi.waitFor(() => expect(service.send).toHaveBeenCalledTimes(1))
      fireEvent.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))

      fireEvent.click(screen.getByRole('button', { name: 'sang c2' }))
      await screen.findByText('của c2')
      const [, clientMessageId, text] = service.send.mock.calls[0]
      await act(async () => {
        late.resolve(page([message(1, 'binh', { text: 'của c1' })]))
        if (outcome === 'stored') {
          lateSend.resolve(message(53, 'me', { clientMessageId, text }))
        } else lateSend.reject({ status: 503 })
      })

      expect(texts()).toEqual(['của c2'])
      expect(screen.queryByText(/Đang gửi|Chưa gửi được/)).toBeNull()
      expect(screen.getByRole('status').textContent).toBe('')
      expect(screen.queryByRole('alert')).toBeNull()
    },
  )

  it('keeps what was typed while the composer is locked', async () => {
    service.getConversation
      .mockResolvedValueOnce(conversation())
      .mockResolvedValueOnce(conversation({ canSend: false }))
    open()
    await type('đang gõ dở')
    const back = () => act(async () => fireEvent(document, new Event('visibilitychange')))

    await back()
    expect(screen.queryByRole('textbox')).toBeNull()
    service.getConversation.mockResolvedValue(conversation())
    await back()

    expect((await composer()).value).toBe('đang gõ dở')
  })

  it('opens the information panel, closes it with Esc and gives focus back', async () => {
    open()
    const button = await screen.findByRole('button', { name: 'Thông tin cuộc trò chuyện' })

    fireEvent.click(button)
    const close = screen.getByRole('button', { name: 'Đóng thông tin' })
    expect(document.activeElement).toBe(close)
    // Cuộc riêng không còn liệt kê thành viên: hồ sơ người kia mở bằng nút "Trang cá nhân".
    expect(screen.getByRole('link', { name: 'Trang cá nhân' }).getAttribute('href')).toBe('/u/binh')
    fireEvent.keyDown(close, { key: 'Escape' })

    expect(document.activeElement).toBe(button)
    expect(button.getAttribute('aria-expanded')).toBe('false')
  })
})
