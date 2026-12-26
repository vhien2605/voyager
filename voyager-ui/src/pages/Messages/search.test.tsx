/** Tìm trong tin nhắn (FR-024): ô tìm, kết quả, tới đúng tin, tìm trong một cuộc. */
import { cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { SearchFound, SearchHit, SearchPage } from '@/types/api'

vi.mock('@/services/messageService', () => ({
  messageService: {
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
    search: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))

const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
const observer = () => IntersectionObserver as unknown as { show: (f?: () => boolean) => void }

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  server = h.fakeServer(service)
  h.fakeApp(vi.mocked(realtimeService), vi.mocked(notificationService), vi.mocked(socialService))
  service.search.mockResolvedValue(found({}))
})
afterEach(() => {
  cleanup()
  observer().show()
  vi.useRealTimers()
})

const direct: SearchFound = {
  id: 'c1',
  kind: 'DIRECT',
  name: null,
  peer: h.named('binh'),
  faces: [],
}
const group: SearchFound = { id: 'g1', kind: 'GROUP', name: 'Hội Đà Nẵng', peer: null, faces: [] }
const hit = (
  seq: number,
  snippet: string,
  conversation = direct,
  senderId = 'binh',
): SearchHit => ({
  conversation,
  seq,
  senderId,
  sentAt: '2026-12-20T03:00:00Z',
  snippet,
})
const found = (page: Partial<SearchPage>): SearchPage => ({
  conversations: [],
  messages: [],
  people: [h.named('binh'), h.named('chi')],
  nextCursor: null,
  messagesUnavailable: false,
  ...page,
})

const box = () => screen.getByRole<HTMLInputElement>('searchbox', { name: 'Tìm trong tin nhắn' })
const results = () => screen.queryByRole('navigation', { name: 'Kết quả tìm kiếm' })
const links = () => within(results()!).queryAllByRole('link')
const list = () => screen.queryByRole('navigation', { name: 'Danh sách tin nhắn' })
const type = async (value: string, wait = 300) => {
  fireEvent.change(box(), { target: { value } })
  await h.settle(wait)
}
const said = () =>
  screen
    .getAllByRole('status')
    .map((it) => it.textContent)
    .filter((it) => /kết quả/.test(it ?? ''))
const scopeLine = () => screen.queryByText(/^Đang tìm trong/)

/** c1 với Bình: 120 tin đã đọc. */
async function open(path = '/messages') {
  server.add('c1', 'binh', 120)
  return h.start(path)
}

describe('ô tìm và kết quả', () => {
  it('asks only from 2 characters, 300 ms after the last key, without blanks around', async () => {
    await open()
    await type('đ')
    expect(screen.getByText('Gõ ít nhất 2 ký tự để tìm.')).toBeTruthy()
    await type(' a ')
    expect(service.search).not.toHaveBeenCalled()
    expect(list()).toBeTruthy()

    await type('da', 299)
    await type(' da nang ', 299)
    expect(service.search).not.toHaveBeenCalled()
    await h.settle(1)

    expect(service.search.mock.calls).toEqual([['da nang', undefined]])
    expect(list()).toBeNull()
  })

  it('does not ask for more than 100 characters', async () => {
    await open()
    await type('a'.repeat(101))

    expect(screen.getByText('Từ khoá tối đa 100 ký tự.')).toBeTruthy()
    expect(service.search).not.toHaveBeenCalled()
  })

  it('shows conversations, then messages with conversation, sender and time', async () => {
    service.search.mockResolvedValue(
      found({
        conversations: [group],
        messages: [hit(7, 'Mai đi Đà Nẵng', direct, 'me'), hit(3, 'Đà Nẵng nhé', group, 'chi')],
      }),
    )
    await open()
    await type('da nang')

    expect(
      within(results()!)
        .getAllByRole('heading')
        .map((it) => it.textContent),
    ).toEqual(['Cuộc trò chuyện', 'Tin nhắn'])
    const [first, mine, theirs] = links().map((it) => it.textContent)
    expect(first).toContain('Hội Đà Nẵng')
    expect(mine).toContain('Bình Trần')
    expect(mine).toContain('Bạn: Mai đi Đà Nẵng')
    expect(mine).toContain('20/12')
    expect(theirs).toContain('Chi Lê: Đà Nẵng nhé')
    // Nhóm chưa có `faces`: dấu nhóm thường, không hỏi GET /{id}.
    expect(results()!.querySelectorAll('[data-faces]')).toHaveLength(2)
    expect(service.getConversation).not.toHaveBeenCalled()
  })

  it('never shows the answer to an older word', async () => {
    const slow = c.deferred<SearchPage>()
    service.search.mockReturnValueOnce(slow.promise)
    service.search.mockResolvedValue(found({ messages: [hit(2, 'chữ mới')] }))
    await open()
    await type('cũ cũ')
    await type('mới')
    slow.resolve(found({ messages: [hit(1, 'chữ cũ')] }))
    await h.settle()

    expect(links().map((it) => it.textContent)).toEqual([expect.stringContaining('chữ mới')])
  })

  it('drops the old results as soon as the word changes', async () => {
    service.search.mockResolvedValueOnce(found({ messages: [hit(1, 'chữ cũ')] }))
    await open()
    await type('cũ cũ')
    await type('mới', 0)

    expect(screen.queryByText(/chữ cũ/)).toBeNull()
    expect(screen.getByText('Đang tìm…')).toBeTruthy()
  })

  it.each([
    ['emptying the box', () => fireEvent.change(box(), { target: { value: '' } })],
    [
      'the clear button',
      () => fireEvent.click(screen.getByRole('button', { name: 'Xoá từ khoá' })),
    ],
    ['Esc', () => fireEvent.keyDown(box(), { key: 'Escape' })],
    ['Esc on a result', () => fireEvent.keyDown(links()[0], { key: 'Escape' })],
  ])('brings the list back at its place after %s', async (_, leave) => {
    service.search.mockResolvedValue(found({ messages: [hit(1, 'thấy')] }))
    await open()
    const scroller = screen.getByTestId('conversations')
    scroller.scrollTop = 40
    fireEvent.scroll(scroller)
    await type('thấy')
    // Trình duyệt có thể quên chỗ cuộn của phần tử bị ẩn.
    scroller.scrollTop = 0
    leave()
    await h.settle(300)

    expect(results()).toBeNull()
    expect(list()).toBeTruthy()
    expect(box().value).toBe('')
    expect(scroller.scrollTop).toBe(40)
  })

  it('has its own sentence for loading, nothing found and an error that can be retried', async () => {
    const slow = c.deferred<SearchPage>()
    service.search.mockReturnValueOnce(slow.promise)
    await open()
    await type('không có')
    expect(screen.getByText('Đang tìm…')).toBeTruthy()
    slow.resolve(found({}))
    await h.settle()
    expect(screen.getByText('Không tìm thấy kết quả.')).toBeTruthy()

    service.search.mockRejectedValueOnce({ status: 500 })
    await type('lỗi')
    expect(screen.getByRole('alert').textContent).toContain('Chưa tìm được')
    service.search.mockResolvedValue(found({ messages: [hit(1, 'hết lỗi')] }))
    await c.click(screen.getByRole('button', { name: 'Thử lại' }))
    await h.settle()

    expect(links()).toHaveLength(1)
    expect(document.activeElement).toBe(box())
  })

  it('loads the next page when scrolled down and says the number once', async () => {
    observer().show(() => false)
    service.search.mockResolvedValueOnce(
      found({ conversations: [group], messages: [hit(45, 'tin 45')], nextCursor: 'trang2' }),
    )
    service.search.mockRejectedValueOnce({ status: 500 })
    service.search.mockResolvedValueOnce(found({ messages: [hit(25, 'tin 25')] }))
    await open()
    await type('tin')
    expect(said()).toEqual(['Tìm thấy hơn 2 kết quả.'])

    observer().show()
    await h.settle()
    await c.focus(screen.getByRole('button', { name: 'Thử tải thêm lần nữa' }))
    await c.click(document.activeElement!)
    await h.settle()

    expect(service.search.mock.calls.slice(1)).toEqual([
      ['tin', undefined, 'trang2'],
      ['tin', undefined, 'trang2'],
    ])
    expect(links().map((it) => /tin \d+/.exec(it.textContent!)?.[0])).toEqual([
      undefined,
      'tin 45',
      'tin 25',
    ])
    expect(said()).toEqual(['Tìm thấy hơn 2 kết quả.'])
    // Nút vừa biến mất: tiêu điểm về kết quả cuối đang có lúc đó.
    expect(document.activeElement).toBe(links()[1])
  })

  it('does not append the next page of an older word', async () => {
    observer().show(() => false)
    const slow = c.deferred<SearchPage>()
    service.search.mockResolvedValueOnce(
      found({ messages: [hit(9, 'chữ cũ')], nextCursor: 'trang2' }),
    )
    service.search.mockReturnValueOnce(slow.promise)
    service.search.mockResolvedValueOnce(found({ messages: [hit(2, 'chữ mới')] }))
    await open()
    await type('cũ cũ')
    await c.click(screen.getByRole('button', { name: 'Tải thêm' }))
    await type('mới')
    slow.resolve(found({ messages: [hit(1, 'trang hai cũ')] }))
    await h.settle()

    expect(links().map((it) => it.textContent)).toEqual([expect.stringContaining('chữ mới')])
  })

  it('hides the words of a hit that is recalled while it is shown', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(120, 'bí mật', direct)] }))
    await open('/messages/c1')
    await type('bí mật')
    server.recall('c1', 120)
    await h.navigateTo('/messages')
    await h.navigateTo('/messages/c1')
    await h.settle()

    expect(links()[0].textContent).not.toContain('bí mật')
    expect(links()[0].textContent).toContain('Tin nhắn đã được thu hồi')
  })
})

describe('tới đúng tin', () => {
  const marked = (seq: number) => c.bubbleAt(seq).hasAttribute('data-marked')

  it('opens the conversation at the hit, marked, and keeps the results', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(3, 'c1 tin 3')] }))
    await open()
    await type('tin 3')
    await c.click(links()[0])
    await h.settle(80)

    expect(h.router.pathname).toBe('/messages/c1')
    expect(h.router.state).toEqual({ fromList: true, jump: 3 })
    expect(service.getMessages).toHaveBeenLastCalledWith('c1', { around: 3 })
    expect(document.activeElement).toBe(c.bubbleAt(3))
    expect(marked(3)).toBe(true)
    expect(links()).toHaveLength(1)
    expect(box().value).toBe('tin 3')
  })

  it('marks the hit even when the conversation answers after its messages', async () => {
    const slow = c.deferred<ReturnType<typeof server.conversation>>()
    service.search.mockResolvedValue(found({ messages: [hit(3, 'c1 tin 3')] }))
    await open()
    service.getConversation.mockReturnValue(slow.promise)
    await type('tin 3')
    await c.click(links()[0])
    await h.settle()
    slow.resolve(server.conversation('c1'))
    await h.settle(80)

    expect(marked(3)).toBe(true)
  })

  it('jumps inside the conversation that is already open, again when chosen again', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(3, 'c1 tin 3')] }))
    await open('/messages/c1')
    await type('tin 3')
    for (let times = 0; times < 2; times++) {
      await c.click(links()[0])
      await h.settle(80)
      expect(document.activeElement).toBe(c.bubbleAt(3))
      expect(marked(3)).toBe(true)
      await h.settle(2_000)
      await c.focus(links()[0])
    }
    // Không phải từ danh sách: Quay lại không được lùi ra ngoài.
    expect(h.router.state).toEqual({ fromList: false, jump: 3 })
  })

  it('closes the information panel and leaves the focus on the hit', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(120, 'c1 tin 120')] }))
    await open('/messages/c1')
    await type('tin 120')
    const panel = screen.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
    await c.click(panel)
    await c.click(links()[0])
    await h.settle(80)

    expect(panel.getAttribute('aria-expanded')).toBe('false')
    expect(document.activeElement).toBe(c.bubbleAt(120))
  })

  it('opens a conversation of the results without jumping', async () => {
    service.search.mockResolvedValue(found({ conversations: [direct] }))
    await open()
    await type('bình')
    await c.click(links()[0])
    await h.settle()

    expect(h.router.pathname).toBe('/messages/c1')
    expect(h.router.state).toEqual({ fromList: true })
    expect(service.getMessages).toHaveBeenLastCalledWith('c1', undefined)
  })

  it('says a conversation of the results cannot be seen any more and keeps them', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(2, 'đã rời', group)] }))
    await open()
    await type('đã rời')
    await c.click(links()[0])
    await h.settle()

    expect(screen.getByText('Bạn không còn xem được cuộc trò chuyện này.')).toBeTruthy()
    expect(links()).toHaveLength(1)
  })

  it('never puts the word into the address or the state of the history', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(3, 'c1 tin 3')] }))
    await open()
    await type('từ-kín')
    await c.click(links()[0])
    await h.settle()

    expect(h.router.pathname + JSON.stringify(h.router.state)).not.toContain('kín')
  })
})

describe('tìm trong một cuộc trò chuyện', () => {
  const inside = async () => {
    await c.click(screen.getByRole('button', { name: 'Thông tin cuộc trò chuyện' }))
    await c.click(screen.getByRole('button', { name: 'Tìm trong cuộc trò chuyện' }))
  }

  it('searches this conversation only, says so, and widens with one click', async () => {
    await open('/messages/c1')
    await inside()

    expect(document.activeElement).toBe(box())
    expect(scopeLine()!.textContent).toBe('Đang tìm trong Bình Trần')
    await type('tin')
    expect(service.search.mock.lastCall).toEqual(['tin', 'c1'])

    await c.click(screen.getByRole('button', { name: 'Tìm trong tất cả' }))
    await h.settle(300)
    expect(service.search.mock.lastCall).toEqual(['tin', undefined])
    expect(scopeLine()).toBeNull()
  })

  it('brings the left column to the front on a narrow screen until a hit is chosen', async () => {
    service.search.mockResolvedValue(found({ messages: [hit(3, 'c1 tin 3')] }))
    await open('/messages/c1')
    const column = () => box().closest('section')!
    expect(column().className).toContain('max-md:invisible')
    await inside()
    expect(column().className).not.toContain('max-md:invisible')

    await type('tin 3')
    await c.click(links()[0])
    await h.settle()
    expect(column().className).toContain('max-md:invisible')
  })

  it('gives up the scope with Esc, and the second Esc goes back to the chat', async () => {
    await open('/messages/c1')
    await inside()
    await type('tin')
    fireEvent.keyDown(box(), { key: 'Escape' })
    await h.settle()
    expect(scopeLine()).toBeNull()
    expect(box().closest('section')!.className).not.toContain('max-md:invisible')

    fireEvent.keyDown(box(), { key: 'Escape' })
    await h.settle()
    expect(box().closest('section')!.className).toContain('max-md:invisible')
  })

  it('says when the searched conversation cannot be seen any more', async () => {
    await open('/messages/c1')
    await inside()
    service.search.mockRejectedValue({ status: 404 })
    await type('tin')

    expect(screen.getByText('Bạn không còn xem được cuộc trò chuyện này.')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Thử lại' })).toBeNull()
  })
})

describe('tìm trong tin nhắn đang tạm ngừng', () => {
  const NOTICE = 'Tạm thời chưa tìm được trong tin nhắn'
  const down = (page: Partial<SearchPage> = {}) => found({ messagesUnavailable: true, ...page })
  const spoken = () =>
    screen
      .getAllByRole('status')
      .map((it) => it.textContent)
      .join(' ')
  const again = () => screen.getByRole('button', { name: 'Thử lại' })

  it('says so instead of saying nothing was found', async () => {
    service.search.mockResolvedValue(down())
    await open()
    await type('tin')

    expect(screen.getByText(NOTICE)).toBeTruthy()
    expect(again()).toBeTruthy()
    expect(screen.queryByText('Không tìm thấy kết quả.')).toBeNull()
    expect(spoken()).toContain(NOTICE)
    expect(spoken()).not.toContain('Tìm thấy')
  })

  it('still shows the conversations found by name', async () => {
    service.search.mockResolvedValue(down({ conversations: [group] }))
    await open()
    await type('đà nẵng')

    expect(links().map((it) => it.textContent)).toEqual([expect.stringContaining('Hội Đà Nẵng')])
    expect(
      within(results()!)
        .getAllByRole('heading')
        .map((it) => it.textContent),
    ).toEqual(['Cuộc trò chuyện'])
    expect(screen.getByText(NOTICE)).toBeTruthy()
    expect(spoken()).toContain(`Tìm thấy 1 kết quả. ${NOTICE}.`)
  })

  it('asks again with the same word and shows the messages', async () => {
    service.search.mockResolvedValueOnce(down())
    service.search.mockResolvedValueOnce(found({ messages: [hit(1, 'đã có lại')] }))
    await open()
    await type('có lại')
    await c.click(again())
    await h.settle()

    expect(service.search.mock.calls).toEqual([
      ['có lại', undefined],
      ['có lại', undefined],
    ])
    expect(links()).toHaveLength(1)
    expect(screen.queryByText(NOTICE)).toBeNull()
    expect(document.activeElement).toBe(box())
  })

  it('keeps the messages and the cursor when the next page cannot be searched', async () => {
    observer().show(() => false)
    service.search.mockResolvedValueOnce(
      found({ messages: [hit(45, 'tin 45')], nextCursor: 'trang2' }),
    )
    service.search.mockResolvedValueOnce(down())
    service.search.mockResolvedValueOnce(found({ messages: [hit(25, 'tin 25')] }))
    await open()
    await type('tin')
    await c.click(screen.getByRole('button', { name: 'Tải thêm' }))
    await h.settle()

    expect(links().map((it) => it.textContent)).toEqual([expect.stringContaining('tin 45')])
    expect(screen.queryByText(NOTICE)).toBeNull()
    await c.click(screen.getByRole('button', { name: 'Thử tải thêm lần nữa' }))
    await h.settle()

    expect(service.search.mock.lastCall).toEqual(['tin', undefined, 'trang2'])
    expect(links()).toHaveLength(2)
  })

  it('drops the answer of the retry when the word has changed', async () => {
    const slow = c.deferred<SearchPage>()
    service.search.mockResolvedValueOnce(down())
    service.search.mockReturnValueOnce(slow.promise)
    service.search.mockResolvedValueOnce(found({ messages: [hit(2, 'chữ mới')] }))
    await open()
    await type('cũ cũ')
    await c.click(again())
    await type('mới')
    slow.resolve(down({ conversations: [group] }))
    await h.settle()

    expect(links().map((it) => it.textContent)).toEqual([expect.stringContaining('chữ mới')])
    expect(screen.queryByText(NOTICE)).toBeNull()
  })
})
