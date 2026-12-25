import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { MessagePage } from '@/types/api'
import { messageTime, needsSeparator } from '@/utils/chat'
import { unreadLabel } from '@/utils/unreadLabel'

vi.mock('@/services/messageService', () => ({
  messageService: {
    openDirect: vi.fn(),
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    getMessage: vi.fn(),
    send: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    recall: vi.fn(),
    getAttachments: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
// Đếm số lần vẽ: giờ của tin và nhãn chuông chỉ được tính khi phần đó vẽ lại.
vi.mock('@/utils/chat', async (original) => {
  const real = await original<typeof import('@/utils/chat')>()
  return {
    ...real,
    messageTime: vi.fn(real.messageTime),
    // Chỉ khung tin dùng hàm này.
    needsSeparator: vi.fn(real.needsSeparator),
  }
})
vi.mock('@/utils/unreadLabel', async (original) => {
  const real = await original<typeof import('@/utils/unreadLabel')>()
  return { unreadLabel: vi.fn(real.unreadLabel) }
})

const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  // resetAllMocks bỏ luôn hàm thật của hai spy đếm lần vẽ.
  vi.mocked(messageTime).mockImplementation((iso) => iso.slice(11, 16))
  vi.mocked(unreadLabel).mockReturnValue('Thông báo')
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
  ;(IntersectionObserver as unknown as { show: () => void }).show()
  vi.useRealTimers()
  sessionStorage.clear()
  localStorage.clear()
})

const inView = (show: (target: Element) => boolean) =>
  act(async () =>
    (IntersectionObserver as unknown as { show: (f: typeof show) => void }).show(show),
  )
/** Những lần hỏi tin: cuộc và hướng. */
const asked = () => service.getMessages.mock.calls.map(([id, params]) => [id, params])
const forget = () => vi.clearAllMocks()
function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}
const composer = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Tin nhắn' })
const write = async (text: string) => {
  fireEvent.change(composer(), { target: { value: text } })
  fireEvent.keyDown(composer(), { key: 'Enter' })
  await h.settle()
}
const newButton = () => screen.queryByRole('button', { name: 'Tin nhắn mới' })

/** Hai cuộc: c1 với Bình (3 tin đã đọc), c2 với Chi (2 tin đã đọc, mới hơn). */
function two() {
  server.add('c1', 'binh', 3)
  server.add('c2', 'chi', 2)
}

/** jsdom không dàn trang: mỗi tin cao 20px, khung bắt đầu ở 0. */
function layRows() {
  const box = screen.getByTestId('scroll')
  return vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (
    this: HTMLElement,
  ) {
    const i = [...box.querySelectorAll('[data-anchor]')].indexOf(this)
    const y = i < 0 ? 0 : i * 20 - box.scrollTop
    return { top: y, bottom: y + (i < 0 ? 300 : 20) } as DOMRect
  })
}

describe('1. tín hiệu đã biết', () => {
  it('asks nothing for a seq that is already known, also when repeated or out of order', async () => {
    two()
    await h.start('/messages')
    forget()

    await app.signal('c1', 3)
    await app.signal('c1', 2)
    await app.signal('c2', 2)

    expect(service.getMessages).not.toHaveBeenCalled()
    expect(service.getConversations).not.toHaveBeenCalled()
  })

  it('knows what this tab sent: the row moves up and its signal asks nothing', async () => {
    two()
    await h.start('/messages/c1')
    await write('của tôi')
    expect(h.rows()[0].textContent).toContain('Bạn: của tôi')
    forget()

    await app.signal('c1', 4)

    expect(service.getMessages).not.toHaveBeenCalled()
    expect(h.number()).toBe(0)
  })

  it('loads the first page of the list again for the first message of a new conversation', async () => {
    two()
    server.add('c9', 'dung')
    await h.start('/messages/c9')
    expect(h.rows()).toHaveLength(2)
    forget()

    await write('chào Dũng')

    expect(service.getConversations).toHaveBeenCalledTimes(1)
    expect(h.rows()[0].textContent).toContain('Dũng Phạm')
    expect(h.rows()[0].textContent).toContain('Bạn: chào Dũng')
  })
})

describe('2. đang ở cuối đúng cuộc đó', () => {
  it('fetches after the last known seq and shows it, even with the tab hidden', async () => {
    two()
    await h.start('/messages/c1')
    await h.hidden(true)
    forget()

    server.write('c1', 'mới tới')
    await app.signal('c1', 4)

    expect(asked()).toEqual([['c1', { after: 3 }]])
    expect(h.texts().at(-1)).toBe('mới tới')
    expect(h.rows()[0].textContent).toContain('mới tới')
    expect(h.number()).toBe(1)
    expect(service.markRead).not.toHaveBeenCalled()
  })

  it('shows one message once, whatever order and how often its signals come', async () => {
    two()
    await h.start('/messages/c1')
    server.write('c1')
    server.write('c1')

    await app.signal('c1', 5)
    await app.signal('c1', 4)
    await app.signal('c1', 5)

    expect(h.texts()).toEqual([1, 2, 3, 4, 5].map((i) => `c1 tin ${i}`))
  })

  it('never flashes unread and gives no notice for the conversation one looks at', async () => {
    two()
    await h.start('/messages/c1')
    const answer = deferred<void>()
    service.markRead.mockImplementation(() => answer.promise)
    // Ghi lại mọi thứ từng được vẽ, kể cả chỉ trong một khoảnh khắc.
    const drawn: string[] = []
    const watch = new MutationObserver((records) =>
      records.forEach((it) => it.addedNodes.forEach((node) => drawn.push(node.textContent!))),
    )
    watch.observe(h.chatList(), { childList: true, subtree: true })

    server.write('c1')
    await app.signal('c1', 4)

    expect(h.number()).toBe(0)
    expect(h.row('Bình').textContent).toContain('c1 tin 4')
    expect(drawn.join()).not.toContain('Chưa đọc')
    expect(h.notice()).toBeNull()
    watch.disconnect()
  })
})

describe('3. mọi trường hợp khác', () => {
  it('fetches only the newest, moves the row up, counts it and gives a short notice', async () => {
    two()
    await h.start('/')
    forget()

    server.write('c1', 'đi Đà Lạt không')
    await app.signal('c1', 4)

    expect(asked()).toEqual([['c1', { size: 1 }]])
    expect(h.number()).toBe(1)
    expect(h.notice()!.textContent).toContain('Bình Trần')
    expect(h.notice()!.textContent).toContain('đi Đà Lạt không')
    fireEvent.click(h.notice()!)
    await h.settle()
    expect(h.router.pathname).toBe('/messages/c1')
    expect(h.notice()).toBeNull()
    expect(h.rows()[0].textContent).toContain('đi Đà Lạt không')
  })

  it('asks the list again for a conversation it does not hold', async () => {
    for (let i = 0; i < 20; i++) server.add(`n${i}`, `p${i}`, 1)
    server.add('old', 'dung', 1)
    // Cuộc "old" mới nhất bị đẩy ra khỏi trang đầu bằng cách cho 20 cuộc kia viết thêm.
    for (let i = 0; i < 20; i++) server.write(`n${i}`, 'đẩy', 'me')
    // Sentinel cuối danh sách ngoài khung: chỉ có trang đầu.
    await inView(() => false)
    await h.start('/messages')
    expect(
      h
        .rows()
        .map((it) => it.textContent)
        .join(),
    ).not.toContain('Dũng')
    forget()

    server.write('old', 'còn nhớ mình không')
    await app.signal('old', 2)

    expect(asked()).toEqual([['old', { size: 1 }]])
    expect(service.getConversations.mock.calls).toEqual([[]])
    expect(h.rows()[0].textContent).toContain('Dũng Phạm')
    expect(h.notice()!.textContent).toContain('Dũng Phạm')
  })
})

describe('4. tín hiệu tới khi đang lấy', () => {
  it('folds three signals into exactly one more request, elsewhere', async () => {
    two()
    await h.start('/')
    const first = deferred<MessagePage>()
    server.write('c1')
    const early = server.page('c1', { size: 1 })
    forget()
    service.getMessages.mockReturnValueOnce(first.promise)

    await app.signal('c1', 4)
    for (const seq of [5, 6, 7]) {
      server.write('c1')
      await app.signal('c1', seq)
    }
    expect(service.getMessages).toHaveBeenCalledTimes(1)
    await act(async () => first.resolve(early))
    await h.settle()

    expect(service.getMessages).toHaveBeenCalledTimes(2)
    expect(h.notice()!.textContent).toContain('c1 tin 7')
  })

  it('catches up 120 missed messages in the open chat, then asks exactly once more', async () => {
    two()
    await h.start('/messages/c1')
    const first = deferred<MessagePage>()
    for (let i = 0; i < 120; i++) server.write('c1')
    const early = server.page('c1', { after: 3 })
    forget()
    service.getMessages.mockReturnValueOnce(first.promise)

    await app.signal('c1', 4)
    for (const seq of [50, 90, 123]) await app.signal('c1', seq)
    expect(service.getMessages).toHaveBeenCalledTimes(1)
    await act(async () => first.resolve(early))
    await h.settle()

    expect(asked()).toEqual([
      ['c1', { after: 3 }],
      ['c1', { after: 53 }],
      ['c1', { after: 103 }],
      ['c1', { after: 123 }],
    ])
    expect(h.texts()).toEqual(Array.from({ length: 123 }, (_, i) => `c1 tin ${i + 1}`))
  })
})

describe('5. đang đọc tin cũ', () => {
  const reading = async (missed: number) => {
    two()
    await h.start('/messages/c1')
    await h.scrollTo('old')
    forget()
    for (let i = 0; i < missed; i++) server.write('c1')
    await app.signal('c1', 3 + missed)
  }

  it('does not move what is being read and offers a button', async () => {
    await reading(2)

    expect(asked()).toEqual([['c1', { size: 1 }]])
    expect(h.texts()).toHaveLength(3)
    expect(screen.getByTestId('scroll').scrollTop).toBe(100)
    expect(h.number()).toBe(1)
    expect(h.notice()).toBeNull()

    await act(async () => void fireEvent.click(newButton()!))
    await h.settle()

    expect(asked().at(-1)).toEqual(['c1', { after: 3 }])
    expect(h.texts()).toHaveLength(5)
    expect(screen.getByTestId('scroll').scrollTop).toBe(1000)
    expect(newButton()).toBeNull()
  })

  it('takes the newest page and lets the old ones go when too far behind', async () => {
    await reading(300)

    await act(async () => void fireEvent.click(newButton()!))
    await h.settle()

    expect(h.texts()).toEqual(Array.from({ length: 50 }, (_, i) => `c1 tin ${254 + i}`))
    expect(screen.getByRole('button', { name: 'Tải tin cũ hơn' })).toBeTruthy()
  })

  it('loads what is missing when the reader comes back to the end by scrolling', async () => {
    await reading(2)

    await h.scrollTo('bottom')
    await h.settle()

    expect(asked().at(-1)).toEqual(['c1', { after: 3 }])
    expect(h.texts()).toHaveLength(5)
  })

  it('drops an older page asked before the window was replaced, so there is no hole', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    await h.scrollTo('old')
    const older = deferred<MessagePage>()
    const early = server.page('c1', { before: 31 })
    service.getMessages.mockReturnValueOnce(older.promise)
    fireEvent.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))
    for (let i = 0; i < 300; i++) server.write('c1')
    await app.signal('c1', 380)
    await act(async () => void fireEvent.click(newButton()!))
    await h.settle()

    await act(async () => older.resolve(early))

    expect(h.texts()[0]).toBe('c1 tin 331')
    expect(h.texts()).toHaveLength(50)
  })
})

describe('5. câu trả lời cũ về muộn', () => {
  it('does not bring old content back into the replaced window', async () => {
    server.add('c1', 'binh', 60)
    await h.start('/messages/c1')
    await h.scrollTo('old')
    const older = deferred<MessagePage>()
    const early = server.page('c1', { before: 11 })
    service.getMessages.mockReturnValueOnce(older.promise)
    fireEvent.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))
    server.get('c1').messages[4].text = 'bản mới của tin 5'
    const rect = layRows()

    await app.socketOpen()
    await h.settle()
    await act(async () => older.resolve(early))
    rect.mockRestore()

    expect(h.texts()[4]).toBe('bản mới của tin 5')
  })

  it('does not join an older page to a window that moved far away meanwhile', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    await h.scrollTo('old')
    for (let i = 0; i < 300; i++) server.write('c1')
    await app.signal('c1', 380)
    const far = deferred<MessagePage>()
    const older = deferred<MessagePage>()
    const early = server.page('c1', { before: 31 })
    service.getMessages.mockReturnValueOnce(far.promise).mockReturnValueOnce(older.promise)
    fireEvent.click(newButton()!)
    fireEvent.click(screen.getByRole('button', { name: 'Tải tin cũ hơn' }))

    await act(async () => far.resolve(server.page('c1')))
    await act(async () => older.resolve(early))

    expect(h.texts()[0]).toBe('c1 tin 331')
    expect(h.texts()).toHaveLength(50)
  })
})

describe('6. thông báo ngắn', () => {
  it.each([
    ['the conversation is open', '/messages/c1', () => server.write('c1')],
    ['it was sent by me in another tab', '/', () => server.write('c1', 'x', 'me')],
  ])('gives none when %s', async (_, path, write) => {
    two()
    await h.start(path)
    if (path !== '/') await h.scrollTo('old')

    write()
    await app.signal('c1', 4)

    expect(h.notice()).toBeNull()
  })

  it('gives none for a muted conversation and does not count it, but the row stays bold', async () => {
    two()
    server.get('c1').muted = true
    await h.start('/messages')

    server.write('c1')
    await app.signal('c1', 4)

    expect(h.notice()).toBeNull()
    expect(h.number()).toBe(0)
    expect(h.row('Bình').textContent).toContain('Chưa đọc')
  })

  it('shows one at a time, the newer one, for five seconds unless pointed at', async () => {
    two()
    await h.start('/')
    server.write('c1', 'thứ nhất')
    await app.signal('c1', 4)
    await h.settle(4000)
    server.write('c2', 'thứ hai')
    await app.signal('c2', 3)

    expect(screen.getAllByRole('link', { name: /^Tin mới từ/ })).toHaveLength(1)
    expect(h.notice()!.textContent).toContain('thứ hai')
    await h.settle(4999)
    expect(h.notice()).not.toBeNull()
    await h.settle(1)
    expect(h.notice()).toBeNull()

    server.write('c1')
    await app.signal('c1', 5)
    fireEvent.pointerEnter(h.notice()!.parentElement!)
    await h.settle(20_000)
    expect(h.notice()).not.toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Đóng tin mới' }))
    expect(h.notice()).toBeNull()
  })

  it('stands together with a notice of the bell', async () => {
    two()
    await h.start('/')
    await app.emit('notification.created', {
      id: 1,
      kind: 'FRIEND_REQUEST',
      createdAt: new Date().toISOString(),
      read: false,
      people: [h.person('an', 'An Hà')],
      peopleCount: 1,
    })
    server.write('c1')
    await app.signal('c1', 4)

    expect(screen.getByRole('link', { name: /đã gửi cho bạn lời mời/ })).toBeTruthy()
    expect(h.notice()).not.toBeNull()
  })
})

describe('7. nối lại', () => {
  it('loads every loaded page of the list again and swaps them in together', async () => {
    for (let i = 0; i < 25; i++) server.add(`n${i}`, `p${i}`, 1)
    await h.start('/messages')
    await h.settle()
    expect(h.rows()).toHaveLength(25)
    server.write('n0', 'tin lỡ')
    const second = deferred<ReturnType<typeof server.list>>()
    forget()
    service.getConversations.mockImplementationOnce(async () => server.list())
    service.getConversations.mockReturnValueOnce(second.promise)

    await app.socketOpen()

    expect(h.rows()).toHaveLength(25)
    expect(h.rows()[0].textContent).not.toContain('tin lỡ')
    await act(async () => second.resolve(server.list('20')))
    await h.settle()
    expect(service.getConversations.mock.calls).toEqual([[], ['20']])
    expect(h.rows()).toHaveLength(25)
    expect(h.rows()[0].textContent).toContain('tin lỡ')
    expect(h.number()).toBe(1)
  })

  it('replaces the open chat: GET it and the newest page at the end, not blank meanwhile', async () => {
    two()
    await h.start('/messages/c1')
    server.get('c1').messages[1].text = 'đã đổi lúc mất mạng'
    for (let i = 0; i < 55; i++) server.write('c1')
    const answer = deferred<MessagePage>()
    forget()
    service.getMessages.mockReturnValueOnce(answer.promise)

    await app.socketOpen()

    expect(h.texts()).toHaveLength(3)
    await act(async () => answer.resolve(server.page('c1')))
    await h.settle()
    expect(service.getConversation).toHaveBeenCalledWith('c1')
    expect(asked()).toEqual([['c1', undefined]])
    expect(h.texts()).toEqual(Array.from({ length: 50 }, (_, i) => `c1 tin ${9 + i}`))
  })

  it('asks around the message being read and keeps the reader in place', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    await h.scrollTo('old')
    const box = screen.getByTestId('scroll')
    const rect = layRows()
    server.get('c1').messages[35].text = 'đã đổi'
    for (let i = 0; i < 100; i++) server.write('c1')
    forget()

    await app.socketOpen()
    await h.settle()

    // Cửa sổ 31..80, scrollTop 100: tin đầu khung là dòng thứ 6, seq 36.
    expect(asked()).toEqual([['c1', { around: 36 }]])
    expect(h.texts()[0]).toBe('c1 tin 11')
    expect(h.texts()).toContain('đã đổi')
    // Tin 36 vốn ở y=0, nay là dòng thứ 26: khung cuộn theo để nó đứng yên.
    expect(box.scrollTop).toBe(500)
    expect(newButton()).not.toBeNull()
    rect.mockRestore()
  })

  it('keeps what is on screen when that fails, says so and tries again', async () => {
    two()
    await h.start('/messages/c1')
    server.get('c1').messages[0].text = 'bản mới'
    service.getMessages.mockRejectedValueOnce({ status: 503 })

    await app.socketOpen()
    await h.settle()

    expect(h.texts()[0]).toBe('c1 tin 1')
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')
    await act(async () => void fireEvent.click(screen.getByRole('button', { name: 'Thử lại' })))
    await h.settle()
    expect(h.texts()[0]).toBe('bản mới')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('never shows a late answer of the conversation left meanwhile', async () => {
    two()
    await h.start('/messages/c1')
    const late = deferred<MessagePage>()
    service.getMessages.mockReturnValueOnce(late.promise)
    await app.socketOpen()

    await h.navigateTo('/messages/c2')
    await h.settle()
    await act(async () => late.resolve(server.page('c1')))

    expect(h.texts()).toEqual(['c2 tin 1', 'c2 tin 2'])
  })
})

describe('8. đã xem', () => {
  it('reports the highest seq really in view, a few at a time', async () => {
    two()
    await inView((target) => target.textContent !== 'c1 tin 3')
    server.get('c1').read = 0
    await h.start('/messages/c1')
    expect(service.markRead).not.toHaveBeenCalled()

    await h.settle(300)

    expect(service.markRead.mock.calls).toEqual([['c1', 2]])
    await inView(() => true)
    await h.settle(300)
    expect(service.markRead.mock.calls).toEqual([
      ['c1', 2],
      ['c1', 3],
    ])
    await inView(() => true)
    await h.settle(300)
    expect(service.markRead).toHaveBeenCalledTimes(2)
  })

  it('reports nothing with the tab hidden, and does when it comes back', async () => {
    two()
    server.get('c1').read = 0
    await h.hidden(true)
    await h.start('/messages/c1')
    await h.settle(1000)
    expect(service.markRead).not.toHaveBeenCalled()

    await h.hidden(false)
    await h.settle(300)

    expect(service.markRead.mock.calls).toEqual([['c1', 3]])
  })

  it('reports nothing for what was already read', async () => {
    two()
    await h.start('/messages/c1')
    await h.settle(1000)

    expect(service.markRead).not.toHaveBeenCalled()
  })
})

describe('8. báo đọc hỏng', () => {
  /** Hai lần báo đọc (seq 2 rồi 3) cùng đang bay. */
  const twoReports = async () => {
    two()
    server.get('c1').read = 0
    await inView((target) => target.textContent !== 'c1 tin 3')
    const answers = [deferred<void>(), deferred<void>()]
    service.markRead.mockReturnValueOnce(answers[0].promise).mockReturnValueOnce(answers[1].promise)
    await h.start('/messages/c1')
    await h.settle(300)
    await inView(() => true)
    await h.settle(300)
    expect(service.markRead.mock.calls).toEqual([
      ['c1', 2],
      ['c1', 3],
    ])
    return answers
  }

  it('leaves the row read when an older report fails and the newer one succeeds', async () => {
    const [older, newer] = await twoReports()

    await act(async () => older.reject({ status: 503 }))
    expect(h.row('Bình').textContent).not.toContain('Chưa đọc')
    await act(async () => newer.resolve())
    await h.settle()

    expect(h.row('Bình').textContent).not.toContain('Chưa đọc')
  })

  it('shows the row unread again when the only report fails', async () => {
    two()
    server.get('c1').read = 0
    const answer = deferred<void>()
    service.markRead.mockReturnValueOnce(answer.promise)
    await h.start('/messages/c1')
    await h.settle(300)
    expect(h.row('Bình').textContent).not.toContain('Chưa đọc')

    await act(async () => answer.reject({ status: 503 }))

    expect(h.row('Bình').textContent).toContain('Chưa đọc')
  })
})

describe('9. số ở tab', () => {
  it('asks on start, socket open and focus, and a slower old answer loses', async () => {
    two()
    const old = deferred<number>()
    service.getUnreadCount.mockReturnValueOnce(old.promise).mockResolvedValue(4)
    await h.start('/')

    await app.socketOpen()
    await h.settle()
    expect(h.number()).toBe(4)
    await act(async () => old.resolve(9))
    expect(h.number()).toBe(4)

    service.getUnreadCount.mockResolvedValue(5)
    await act(async () => void fireEvent.focus(window))
    expect(h.number()).toBe(5)
  })

  it('asks after a read report that is due or running, not before', async () => {
    two()
    server.get('c1').read = 0
    const answer = deferred<void>()
    service.markRead.mockImplementation(async (id, seq) => {
      await answer.promise
      server.get(id).read = seq
    })
    await h.start('/messages/c1')
    forget()

    await act(async () => void fireEvent.focus(window))
    expect(service.getUnreadCount).not.toHaveBeenCalled()
    await h.settle(300)
    await act(async () => void fireEvent.focus(window))
    expect(service.getUnreadCount).not.toHaveBeenCalled()
    await act(async () => answer.resolve())
    await h.settle()

    expect(service.getUnreadCount).toHaveBeenCalledTimes(1)
    expect(h.number()).toBe(0)
  })
})

describe('10. chat.receipts', () => {
  it('takes my own entry only', async () => {
    two()
    server.write('c1')
    await h.start('/messages')
    expect(h.number()).toBe(1)
    forget()

    await app.emit('chat.receipts', {
      conversationId: 'c1',
      receipts: [{ userId: 'binh', deliveredSeq: 4, readSeq: 4 }],
    })
    expect(h.row('Bình').textContent).toContain('Chưa đọc')
    expect(service.getUnreadCount).not.toHaveBeenCalled()

    server.get('c1').read = 4
    await app.emit('chat.receipts', {
      conversationId: 'c1',
      receipts: [{ userId: 'me', deliveredSeq: 4, readSeq: 4 }],
    })
    expect(h.row('Bình').textContent).not.toContain('Chưa đọc')
    expect(h.number()).toBe(0)
  })
})

describe('11. chat.conversation và chat.changed', () => {
  it('loads that conversation again: muted in another tab', async () => {
    two()
    await h.start('/messages/c1')
    server.get('c1').muted = true
    forget()

    await app.emit('chat.conversation', { conversationId: 'c1' })

    expect(service.getConversation.mock.calls).toEqual([['c1']])
    expect(screen.getByRole('switch', { name: 'Tắt thông báo' }).getAttribute('aria-checked')).toBe(
      'true',
    )
    expect(within(h.row('Bình')).getByRole('img', { name: 'Đã tắt thông báo' })).toBeTruthy()
    expect(service.getUnreadCount).toHaveBeenCalled()
  })

  it('loads that one message again', async () => {
    two()
    await h.start('/messages/c1')
    server.get('c1').messages[2].text = 'nội dung mới'
    forget()

    await app.emit('chat.changed', { conversationId: 'c1', seq: 3 })

    expect(service.getMessage.mock.calls).toEqual([['c1', 3]])
    expect(service.getMessages).not.toHaveBeenCalled()
    expect(h.texts()[2]).toBe('nội dung mới')
    expect(h.row('Bình').textContent).toContain('nội dung mới')
  })

  it.each([
    ['chat.conversation', {}],
    ['chat.changed', { seq: 3 }],
  ])('removes the row on 404 of %s', async (type, data) => {
    two()
    await h.start('/messages')
    service.getConversation.mockRejectedValue({ status: 404 })
    service.getMessage.mockRejectedValue({ status: 404 })

    await app.emit(type, { conversationId: 'c1', ...data })

    expect(h.rows().map((it) => it.textContent)).toHaveLength(1)
    expect(h.rows()[0].textContent).toContain('Chi Lê')
  })
})

describe('12, 13. realtime ngừng, người khác đăng nhập', () => {
  it('works without any signal: sends, and the next load has everything', async () => {
    two()
    await h.start('/messages/c1')

    await write('vẫn gửi được')

    expect(h.texts().at(-1)).toBe('vẫn gửi được')
    expect(h.rows()[0].textContent).toContain('vẫn gửi được')
  })

  it('keeps nothing of the previous person and sends nothing for them any more', async () => {
    two()
    const view = await h.start('/messages/c1')
    const first = deferred<never>()
    service.send.mockReturnValue(first.promise)
    await write('đang gửi')
    await write('còn chờ')
    server.write('c2', 'riêng tư')
    await app.signal('c2', 3)
    expect(h.notice()).not.toBeNull()
    forget()
    server = h.fakeServer(service)

    view.rerender(h.app('/messages', 'khac'))
    await h.settle()
    await act(async () => first.reject({ status: 0 }))
    await h.settle()

    expect(h.rows()).toHaveLength(0)
    expect(h.notice()).toBeNull()
    expect(h.number()).toBe(0)
    expect(service.send).not.toHaveBeenCalled()
    await h.navigateTo('/messages/c1')
    expect(screen.queryByText(/đang gửi|còn chờ|riêng tư/)).toBeNull()
  })
})

describe('14. tin chưa gửi ở lại khi rời khung chat', () => {
  const RETRY_AT = new Date(Date.UTC(2026, 11, 24, 3, 1, 7)).toISOString()

  it('keeps waiting, failed and limited ones per conversation, only in memory', async () => {
    two()
    await h.start('/messages/c1')
    service.send
      .mockRejectedValueOnce({ status: 0 })
      .mockRejectedValueOnce({ status: 429, retryAt: RETRY_AT })
    await write('hỏng mạng')
    await write('quá nhanh')

    await h.navigateTo('/messages/c2')
    await h.settle()
    expect(screen.queryByText(/hỏng mạng|quá nhanh/)).toBeNull()
    await h.navigateTo('/messages/c1')
    await h.settle()

    expect(screen.getByText('hỏng mạng')).toBeTruthy()
    expect(screen.getAllByRole('button', { name: 'Gửi lại' })).toHaveLength(2)
    expect(JSON.stringify([{ ...sessionStorage }, { ...localStorage }])).not.toContain('mạng')
    await act(
      async () => void fireEvent.click(screen.getAllByRole('button', { name: 'Gửi lại' })[0]),
    )
    await h.settle()
    expect(screen.getAllByRole('button', { name: 'Gửi lại' })).toHaveLength(1)
    expect(h.texts().filter((it) => it === 'hỏng mạng')).toHaveLength(1)
  })

  it('goes on sending after the switch, in order', async () => {
    two()
    await h.start('/messages/c1')
    const answer = deferred<void>()
    const real = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await answer.promise
      return real(...args)
    })
    await write('một')
    await write('hai')

    await h.navigateTo('/messages/c2')
    await h.settle()
    await act(async () => answer.resolve())
    await h.settle()

    expect(
      server
        .get('c1')
        .messages.map((it) => it.text)
        .slice(3),
    ).toEqual(['một', 'hai'])
    expect(h.texts()).toEqual(['c2 tin 1', 'c2 tin 2'])
    await h.navigateTo('/messages/c1')
    await h.settle()
    expect(h.texts().slice(3)).toEqual(['một', 'hai'])
    expect(screen.queryByText(/Đang gửi|Chưa gửi/)).toBeNull()
  })
})

describe('tắt thông báo', () => {
  it('switches at once, and back with a short message when the call fails', async () => {
    two()
    await h.start('/messages/c1')
    const answer = deferred<void>()
    service.setMuted.mockReturnValueOnce(answer.promise)
    const toggle = () => screen.getByRole('switch', { name: 'Tắt thông báo' })

    fireEvent.click(toggle())
    expect(toggle().getAttribute('aria-checked')).toBe('true')
    expect(within(h.row('Bình')).getByRole('img', { name: 'Đã tắt thông báo' })).toBeTruthy()
    await act(async () => answer.reject({ status: 503 }))

    expect(toggle().getAttribute('aria-checked')).toBe('false')
    expect(screen.getByText('Chưa đổi được. Vui lòng thử lại.')).toBeTruthy()
    await act(async () => void fireEvent.click(toggle()))
    expect(service.setMuted).toHaveBeenLastCalledWith('c1', true)
    expect(toggle().getAttribute('aria-checked')).toBe('true')
  })
})

describe('không vẽ lại thừa', () => {
  it('leaves bell and messages alone on chat signals elsewhere and online changes', async () => {
    two()
    await h.start('/messages/c1')
    vi.mocked(unreadLabel).mockClear()
    server.write('c2')
    await app.signal('c2', 3)
    expect(h.number()).toBe(1)
    expect(unreadLabel).not.toHaveBeenCalled()

    const times = vi.mocked(messageTime)
    times.mockClear()
    await app.emit('presence.snapshot', { known: true, online: ['binh'] })
    expect(within(h.row('Bình')).getByRole('img', { name: 'Đang online' })).toBeTruthy()
    expect(times).not.toHaveBeenCalled()
  })

  it('does not redraw the messages when another conversation changes the list', async () => {
    two()
    await h.start('/messages/c1')
    vi.mocked(needsSeparator).mockClear()

    server.write('c2', 'ở cuộc khác')
    await app.signal('c2', 3)

    expect(h.rows()[0].textContent).toContain('ở cuộc khác')
    expect(needsSeparator).not.toHaveBeenCalled()
  })

  it('draws neither list nor messages while typing', async () => {
    two()
    await h.start('/messages/c1')
    vi.mocked(messageTime).mockClear()

    fireEvent.change(composer(), { target: { value: 'đang gõ' } })

    expect(messageTime).not.toHaveBeenCalled()
  })
})
