import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { ConversationPage, MessagePage } from '@/types/api'
import { messageTime } from '@/utils/chat'

vi.mock('@/services/messageService', () => ({
  messageService: {
    openDirect: vi.fn(),
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    getMessage: vi.fn(),
    send: vi.fn(),
    recall: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    getAttachments: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
// Đếm số dòng tin vẽ lại: giờ của tin chỉ được tính khi dòng đó vẽ.
vi.mock('@/utils/chat', async (original) => {
  const real = await original<typeof import('@/utils/chat')>()
  return { ...real, messageTime: vi.fn(real.messageTime) }
})

const real = await vi.importActual<typeof import('@/utils/chat')>('@/utils/chat')
const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  vi.mocked(messageTime).mockImplementation(real.messageTime)
  server = h.fakeServer(service)
  app = h.fakeApp(
    vi.mocked(realtimeService),
    vi.mocked(notificationService),
    vi.mocked(socialService),
  )
})
afterEach(async () => {
  cleanup()
  await h.hidden(false)
  vi.useRealTimers()
  sessionStorage.clear()
  localStorage.clear()
})

const MINE = 'Bạn đã thu hồi một tin nhắn'
const THEIRS = 'Tin nhắn đã được thu hồi'

/** c1: seq 1 "bí mật" của Bình, 2 "của mình", 3 đáp seq 1. */
async function open() {
  server.add('c1')
  server.write('c1', 'bí mật')
  server.write('c1', 'của mình', 'me')
  server.write('c1', 'đáp lại', 'me', 1)
  return h.start('/messages/c1')
}
const dialog = () => screen.queryByRole('dialog', { name: 'Thu hồi tin nhắn?' })
const inDialog = (name: string) => within(dialog()!).getByRole('button', { name })
const changed = (seq: number) => app.emit('chat.changed', { conversationId: 'c1', seq })
const nowhere = (text: string) => expect(document.body.innerHTML).not.toContain(text)
const summaries = () => h.chatList().textContent!
/** Người kia thu hồi, rồi tín hiệu tới. */
async function recalled(seq: number) {
  server.recall('c1', seq)
  await changed(seq)
  await h.settle()
}

describe('5. thu hồi', () => {
  it('asks first, with Huỷ focused; cancel and Esc change nothing', async () => {
    await open()
    await c.choose(2, 'Thu hồi')

    expect(dialog()!.textContent).toContain('không thể hoàn tác')
    expect(document.activeElement).toBe(inDialog('Huỷ'))
    await c.click(inDialog('Huỷ'))
    expect(dialog()).toBeNull()
    expect(document.activeElement).toBe(c.bubbleAt(2))

    await c.choose(2, 'Thu hồi')
    await act(async () => void fireEvent(dialog()!, new Event('cancel', { cancelable: true })))
    expect(dialog()).toBeNull()
    expect(document.activeElement).toBe(c.bubbleAt(2))
    expect(service.recall).not.toHaveBeenCalled()
  })

  it('switches the buttons off while waiting and changes the screen at the 204', async () => {
    await open()
    const answer = c.deferred<void>()
    service.recall.mockReturnValueOnce(answer.promise)
    await c.choose(2, 'Thu hồi')

    await c.click(inDialog('Thu hồi'))
    for (const name of ['Huỷ', 'Thu hồi']) {
      expect(inDialog(name).getAttribute('aria-disabled')).toBe('true')
      await c.click(inDialog(name))
    }
    await act(async () => void fireEvent(dialog()!, new Event('cancel', { cancelable: true })))
    expect(dialog()).not.toBeNull()
    expect(service.recall.mock.calls).toEqual([['c1', 2]])
    expect(c.bubbleAt(2).textContent).toBe('của mình')

    await act(async () => answer.resolve())
    await h.settle()

    expect(dialog()).toBeNull()
    expect(c.bubbleAt(2).textContent).toBe(MINE)
    nowhere('của mình')
    expect(document.activeElement).toBe(c.bubbleAt(2))
    expect(service.getMessage, 'không chờ tín hiệu').not.toHaveBeenCalled()
  })

  it('is not changed again by the signal afterwards, however often it comes', async () => {
    await open()
    await c.choose(2, 'Thu hồi')
    await c.click(inDialog('Thu hồi'))
    server.recall('c1', 2)
    vi.mocked(messageTime).mockClear()

    await changed(2)
    await changed(2)
    await h.settle()

    expect(c.bubbleAt(2).textContent).toBe(MINE)
    expect(vi.mocked(messageTime).mock.calls.length, 'không dòng nào vẽ lại').toBe(0)
  })

  it('is fine when the signal comes before the 204', async () => {
    await open()
    const answer = c.deferred<void>()
    service.recall.mockReturnValueOnce(answer.promise)
    await c.choose(2, 'Thu hồi')
    await c.click(inDialog('Thu hồi'))

    await recalled(2)
    await act(async () => answer.resolve())
    await h.settle()

    expect(dialog()).toBeNull()
    expect(c.bubbleAt(2).textContent).toBe(MINE)
    expect(document.activeElement).not.toBe(document.body)
  })

  it('says it failed and lets one try again', async () => {
    await open()
    service.recall.mockRejectedValueOnce({ status: 409 })
    await c.choose(2, 'Thu hồi')

    await c.click(inDialog('Thu hồi'))
    await h.settle()

    expect(within(dialog()!).getByRole('alert').textContent).toContain('Chưa thu hồi được')
    expect(dialog()!.contains(document.activeElement)).toBe(true)
    expect(c.bubbleAt(2).textContent).toBe('của mình')
    server.recall('c1', 2)
    await c.click(inDialog('Thu hồi'))
    await h.settle()
    expect(dialog()).toBeNull()
    expect(c.bubbleAt(2).textContent).toBe(MINE)
  })

  it.each([404, 403])('closes and loads the message again on %i', async (status) => {
    await open()
    service.recall.mockRejectedValueOnce({ status })
    await c.choose(2, 'Thu hồi')

    await c.click(inDialog('Thu hồi'))
    await h.settle()

    expect(dialog()).toBeNull()
    expect(service.getMessage).toHaveBeenCalledWith('c1', 2)
    expect(document.activeElement).not.toBe(document.body)
  })
})

describe('6. tin đã thu hồi', () => {
  it('keeps its place and says who, without buttons, also in the quote and the list', async () => {
    await open()
    await recalled(1)
    server.recall('c1', 3)
    await changed(3)
    await h.settle()

    expect(c.bubbleAt(1).textContent).toBe(THEIRS)
    expect(c.bubbleAt(1).className).toContain('border-dashed')
    expect(c.bubbleAt(1).className).toContain('italic')
    expect(c.bubbleAt(3).textContent).toBe(MINE)
    expect(h.bubbles().map((it) => it.dataset.seq)).toEqual(['1', '2', '3'])
    await c.hover(1)
    expect(c.actions()).toEqual([])
    expect(summaries()).toContain(MINE)
    expect(summaries()).not.toContain('Bạn: ')
    nowhere('bí mật')
    nowhere('đáp lại')
  })

  it('says it in a quote and in the reply bar', async () => {
    await open()
    await c.choose(1, 'Trả lời')

    await recalled(1)

    expect(c.quote(3)!.textContent).toBe(THEIRS)
    expect(screen.getByRole('group', { name: 'Đang trả lời Bình Trần' }).textContent).toContain(
      THEIRS,
    )
    nowhere('bí mật')
  })

  it('updates the quote of an original that is not loaded', async () => {
    server.add('c1')
    server.write('c1', 'bí mật')
    for (let i = 0; i < 80; i++) server.write('c1')
    server.write('c1', 'đáp', 'me', 1)
    await h.start('/messages/c1')
    expect(c.quote(82)!.textContent).toBe('bí mật')

    await recalled(1)

    expect(c.quote(82)!.textContent).toBe(THEIRS)
    nowhere('bí mật')
  })

  it('does not bring the text back with a page asked before the recall', async () => {
    server.add('c1')
    server.write('c1', 'bí mật')
    for (let i = 0; i < 80; i++) server.write('c1')
    await h.start('/messages/c1')
    await h.scrollTo('old')
    const older = c.deferred<MessagePage>()
    const early = server.page('c1', { before: 32 })
    service.getMessages.mockReturnValueOnce(older.promise)
    await c.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))

    await recalled(1)
    await act(async () => older.resolve(early))
    await h.settle()

    expect(c.bubbleAt(1).textContent).toBe(THEIRS)
    nowhere('bí mật')
  })

  it('does not bring it back in a quote of a late page either', async () => {
    await open()
    const late = c.deferred<MessagePage>()
    const early = server.page('c1')
    service.getMessages.mockReturnValueOnce(late.promise)
    await app.socketOpen()

    await recalled(1)
    await act(async () => late.resolve(early))
    await h.settle()

    expect(c.quote(3)!.textContent).toBe(THEIRS)
    expect(c.bubbleAt(1).textContent).toBe(THEIRS)
    nowhere('bí mật')
  })

  it('does not bring it back with a late list', async () => {
    server.add('c1')
    server.write('c1', 'bí mật')
    await h.start('/messages/c1')
    const late = c.deferred<ConversationPage>()
    const early = server.list()
    service.getConversations.mockReturnValueOnce(late.promise)
    await app.socketOpen()

    await recalled(1)
    await act(async () => late.resolve(early))
    await h.settle()

    expect(summaries()).toContain(THEIRS)
    nowhere('bí mật')
  })

  it('takes the recall signal while the first list is still on its way', async () => {
    server.add('c1')
    server.write('c1', 'bí mật')
    server.add('c2', 'chi')
    server.write('c2', 'khác')
    const late = c.deferred<ConversationPage>()
    const early = server.list()
    service.getConversations.mockReturnValue(late.promise)
    await h.start('/messages/c2')

    await recalled(1)
    await act(async () => late.resolve(early))
    await h.settle()

    expect(summaries()).toContain(THEIRS)
    nowhere('bí mật')
  })

  it('learns it from the list alone and cleans the quote in the window', async () => {
    await open()
    server.recall('c1', 1)
    server.write('c1', 'cuối')
    await app.signal('c1', 4)
    await h.settle()
    server.recall('c1', 4)
    // Một cuộc chưa có trong danh sách có tin đầu: kho lấy lại đầu danh sách, không hỏi tin của c1.
    server.add('c2', 'chi')
    server.write('c2', 'chào')
    service.getMessages.mockClear()

    await app.signal('c2', 1)
    await h.settle()

    expect(service.getMessages.mock.calls.filter(([id]) => id === 'c1')).toEqual([])
    expect(c.bubbleAt(4).textContent).toBe(THEIRS)
    nowhere('cuối')
  })

  it('takes a recall signal while the news of an unlisted conversation is on its way', async () => {
    await open()
    server.add('c2', 'chi')
    server.write('c2', 'lỡ lời')
    const news = c.deferred<MessagePage>()
    const early = server.page('c2')
    service.getMessages.mockReturnValueOnce(news.promise)
    await app.signal('c2', 1)

    server.recall('c2', 1)
    await app.emit('chat.changed', { conversationId: 'c2', seq: 1 })
    await h.settle()
    // Thêm một tin nữa: danh sách không còn nói gì về tin đã thu hồi, chỉ tín hiệu vừa rồi biết.
    server.write('c2', 'tin sau')
    await act(async () => news.resolve(early))
    await h.settle()

    expect(summaries()).toContain('tin sau')
    nowhere('lỡ lời')
  })

  it('cleans a reply sent from a bar whose original was recalled meanwhile', async () => {
    await open()
    await c.choose(1, 'Trả lời')
    await recalled(1)
    service.send.mockRejectedValueOnce({ status: 0 })

    await c.write('hỏng')

    const waiting = c.bubble('hỏng').closest('li')!
    expect(within(waiting).getByRole('button', { name: `Tới tin gốc: ${THEIRS}` })).toBeTruthy()
    nowhere('bí mật')
  })

  it('cleans the quote of a message that is still on its way', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await c.choose(1, 'Trả lời')
    await c.write('hỏng')

    await recalled(1)

    const waiting = c.bubble('hỏng').closest('li')!
    expect(within(waiting).getByRole('button', { name: `Tới tin gốc: ${THEIRS}` })).toBeTruthy()
    nowhere('bí mật')
  })

  it('takes the short notice away at once, and gives none for a recalled one', async () => {
    server.add('c1')
    server.write('c1', 'cũ')
    server.add('c2', 'chi')
    server.write('c2', 'khác')
    await h.start('/messages/c2')
    server.write('c1', 'bí mật')
    await app.signal('c1', 2)
    await h.settle()
    expect(h.notice()).not.toBeNull()

    await recalled(2)
    expect(h.notice()).toBeNull()
    nowhere('bí mật')

    server.write('c1', 'thu ngay')
    server.recall('c1', 3)
    await app.signal('c1', 3)
    await h.settle()
    expect(h.notice()).toBeNull()
    expect(summaries()).toContain(THEIRS)
  })

  it('is never read out by the status line, also not left there', async () => {
    await open()
    const status = () =>
      screen
        .getAllByRole('status')
        .map((it) => it.textContent)
        .join(' ')
    server.write('c1', 'bí mật thứ hai')
    await app.signal('c1', 4)
    await h.settle()
    expect(status()).toContain('bí mật thứ hai')

    await recalled(4)
    expect(status()).not.toContain('bí mật thứ hai')

    server.write('c1', 'thu ngay')
    server.recall('c1', 5)
    await app.signal('c1', 5)
    await h.settle()
    expect(status()).not.toContain(THEIRS)
    expect(status()).not.toContain('Tin mới từ')
    nowhere('thu ngay')
  })

  it('moves the focus to the message when its buttons go away with the recall', async () => {
    await open()
    await c.hover(2)
    await c.focus(within(c.line(2)).getByRole('button', { name: 'Thu hồi' }))

    await recalled(2)

    expect(document.activeElement).toBe(c.bubbleAt(2))
  })

  it('closes the dialog when the message is recalled somewhere else', async () => {
    await open()
    await c.choose(2, 'Thu hồi')

    await recalled(2)

    expect(dialog()).toBeNull()
    expect(document.activeElement).toBe(c.bubbleAt(2))
  })

  it('TC-011 shows a message recalled while offline, without the old text, where one reads', async () => {
    server.add('c1')
    for (let i = 0; i < 80; i++) server.write('c1', i === 49 ? 'bí mật' : `tin ${i + 1}`)
    await h.start('/messages/c1')
    await h.scrollTo('old')
    // jsdom không dàn trang: chỉ rõ tin đang ở đầu khung.
    for (const it of h.bubbles()) {
      it.getBoundingClientRect = () =>
        ({ bottom: Number(it.dataset.seq) >= 45 ? 10 : -10, top: 0 }) as DOMRect
    }
    server.recall('c1', 50)
    service.getMessages.mockClear()

    await app.socketOpen()
    await h.settle()

    expect(service.getMessages.mock.calls.at(-1)![1]).toEqual({ around: 45 })
    expect(c.bubbleAt(50).textContent).toBe(THEIRS)
    expect(c.scroll().scrollTop).toBe(100)
    nowhere('bí mật')
  })
})
