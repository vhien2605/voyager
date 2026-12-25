import { act, cleanup, fireEvent, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { MessagePage } from '@/types/api'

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

const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>
const observer = () =>
  IntersectionObserver as unknown as { show: (f?: (target: Element) => boolean) => void }

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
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
  observer().show()
  vi.restoreAllMocks()
  delete (HTMLElement.prototype as { checkVisibility?: unknown }).checkVisibility
  vi.useRealTimers()
  sessionStorage.clear()
  localStorage.clear()
})

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}
const click = async (name: string) => {
  await act(async () => void fireEvent.click(screen.getByRole('button', { name })))
  await h.settle()
}
const unread = (name: string) => h.row(name).textContent!.includes('Chưa đọc')
const box = () => screen.getByTestId('scroll')

/** jsdom không dàn trang: mỗi tin cao 20px, khung 300px, nội dung 5000px. */
function layRows() {
  let top = box().scrollTop
  Object.defineProperties(box(), {
    scrollTop: {
      get: () => top,
      set: (value: number) => {
        top = value
      },
      configurable: true,
    },
    scrollHeight: { get: () => 5000, configurable: true },
    clientHeight: { get: () => 300, configurable: true },
  })
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (
    this: HTMLElement,
  ) {
    const i = [...box().querySelectorAll('[data-anchor]')].indexOf(this)
    const y = i < 0 ? 0 : i * 20 - box().scrollTop
    return { top: y, bottom: y + (i < 0 ? 300 : 20) } as DOMRect
  })
}
const scrollAt = (top: number) =>
  act(async () => {
    box().scrollTop = top
    fireEvent.scroll(box())
  })
const bubble = (text: string) => h.bubbles().find((it) => it.textContent === text)

describe('cuộc đang mở mà danh sách chưa giữ', () => {
  const first = async () => {
    server.add('c1', 'binh', 1)
    server.add('c9', 'dung')
    await h.start('/messages/c9')
  }
  const arrive = async () => {
    server.write('c9', 'chào bạn')
    await app.signal('c9', 1)
    await h.settle(1000)
  }

  it('puts it on top, read, when the reader is looking', async () => {
    await first()
    await arrive()

    expect(h.rows()[0].textContent).toContain('Dũng Phạm')
    expect(unread('Dũng')).toBe(false)
    expect(h.number()).toBe(0)
  })

  it('never shows a number while the reader is looking', async () => {
    await first()
    server.write('c9', 'chào bạn')
    await app.signal('c9', 1)
    // Lần báo đọc còn đợi 300 ms.
    expect(service.markRead).not.toHaveBeenCalled()
    expect(h.number()).toBe(0)
  })

  it('puts it on top, unread, with the tab hidden, and reads it on return', async () => {
    await first()
    await h.hidden(true)
    await arrive()
    expect(unread('Dũng')).toBe(true)
    expect(h.number()).toBe(1)

    await h.hidden(false)
    await h.settle(1000)

    expect(unread('Dũng')).toBe(false)
    expect(h.number()).toBe(0)
  })

  it('takes in an open chat that is older than the loaded pages', async () => {
    observer().show(() => false)
    for (let i = 1; i <= 25; i++) server.add(`p${i}`, `u${i}`, 1)
    await h.start('/messages/p1')
    observer().show((target) => !!target.closest('[data-testid="scroll"]'))
    expect(h.rows()).toHaveLength(20)

    server.write('p1', 'lâu rồi')
    await app.signal('p1', 2)
    await h.settle(1000)

    expect(h.rows()[0].textContent).toContain('lâu rồi')
  })
})

describe('rời cuộc khi đang lấy tin', () => {
  it.each(['resolve', 'reject'] as const)(
    'still moves the row, counts and gives a notice (%s)',
    async (end) => {
      server.add('c1', 'binh', 3)
      server.add('c2', 'chi', 2)
      await h.start('/messages/c1')
      server.write('c1', 'tin quan trọng')
      const answer = deferred<MessagePage>()
      const page = server.page('c1', { after: 3 })
      service.getMessages.mockReturnValueOnce(answer.promise)
      await app.signal('c1', 4)
      await h.navigateTo('/messages/c2')
      await h.settle()

      await act(async () =>
        end === 'resolve' ? answer.resolve(page) : answer.reject({ status: 503 }),
      )
      await h.settle(1000)

      expect(h.rows()[0].textContent).toContain('tin quan trọng')
      expect(unread('Bình')).toBe(true)
      expect(h.number()).toBe(1)
      expect(h.notice()!.textContent).toContain('tin quan trọng')
    },
  )

  it.each(['resolve', 'reject'] as const)(
    'sends nothing after the store stopped (%s)',
    async (end) => {
      server.add('c1', 'binh', 3)
      const view = await h.start('/messages/c1')
      server.write('c1')
      const answer = deferred<MessagePage>()
      const page = server.page('c1', { after: 3 })
      service.getMessages.mockReturnValueOnce(answer.promise)
      await app.signal('c1', 4)
      view.unmount()
      service.getMessages.mockClear()
      service.getUnreadCount.mockClear()

      await act(async () =>
        end === 'resolve' ? answer.resolve(page) : answer.reject({ status: 503 }),
      )
      await h.settle(1000)

      expect(service.getMessages).not.toHaveBeenCalled()
      expect(service.getUnreadCount).not.toHaveBeenCalled()
    },
  )
})

describe('chỗ đọc sau khi nối lại', () => {
  /** Cửa sổ 101..200. */
  const hundred = async () => {
    server.add('c1', 'binh', 200)
    await h.start('/messages/c1')
    await click('Tải tin cũ hơn')
    layRows()
  }
  const reconnect = async (around?: number) => {
    const answer = deferred<MessagePage>()
    const page = server.page('c1', around ? { around } : {})
    service.getMessages.mockClear()
    service.getMessages.mockReturnValueOnce(answer.promise)
    await app.socketOpen()
    return async () => {
      await act(async () => answer.resolve(page))
      await h.settle()
    }
  }
  const asked = () => service.getMessages.mock.calls.map(([, params]) => params)

  it('asks around what is read when the reader scrolled up before the answer', async () => {
    await hundred()
    await scrollAt(4700)
    const answer = await reconnect()
    await scrollAt(100)
    const top = bubble('c1 tin 106')!.getBoundingClientRect().top

    await answer()

    expect(asked()).toEqual([undefined, { around: 106 }])
    expect(bubble('c1 tin 106')!.getBoundingClientRect().top).toBe(top)
  })

  it('asks again when the reader went further than the page around', async () => {
    await hundred()
    await scrollAt(100)
    const answer = await reconnect(106)
    await scrollAt(900)
    const top = bubble('c1 tin 146')!.getBoundingClientRect().top

    await answer()

    expect(asked()).toEqual([{ around: 106 }, { around: 146 }])
    expect(bubble('c1 tin 146')!.getBoundingClientRect().top).toBe(top)
  })

  it('stops after three requests', async () => {
    await hundred()
    await scrollAt(100)
    service.getMessages.mockClear()
    service.getMessages.mockImplementation(async () => {
      await scrollAt(box().scrollTop + 800)
      // Trang chỉ có một tin ở rất xa: không bao giờ chứa tin đang đọc.
      return { ...server.page('c1'), items: server.page('c1').items.slice(-1) }
    })

    await app.socketOpen()
    await h.settle()

    expect(asked()).toHaveLength(3)
    expect(h.texts()).toEqual(['c1 tin 200'])
  })
})

describe('thiếu hơn 150 tin mà người đọc ở trên hoặc vừa kéo lên', () => {
  it('keeps the window, drops the error and offers the way down', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    service.getMessages.mockRejectedValueOnce({ status: 503 })
    server.write('c1')
    await app.signal('c1', 81)
    layRows()
    await scrollAt(100)
    const reading = bubble('c1 tin 36')!
    const top = reading.getBoundingClientRect().top
    for (let i = 0; i < 200; i++) server.write('c1')

    await click('Thử lại')

    expect(screen.queryByRole('alert')).toBeNull()
    expect(bubble('c1 tin 36')).toBe(reading)
    expect(reading.getBoundingClientRect().top).toBe(top)

    await click('Tin nhắn mới')
    expect(h.texts().at(-1)).toBe('c1 tin 281')
  })

  it('keeps the place when the reader scrolls up while a far catch-up replaces', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    layRows()
    await scrollAt(4700)
    for (let i = 0; i < 200; i++) server.write('c1')
    const after = server.page('c1', { after: 80 })
    const latest = server.page('c1')
    const answer = deferred<MessagePage>()
    service.getMessages.mockResolvedValueOnce(after).mockReturnValueOnce(answer.promise)
    await app.signal('c1', 280)
    await scrollAt(100)
    const top = bubble('c1 tin 36')!.getBoundingClientRect().top

    await act(async () => answer.resolve(latest))
    await h.settle()

    expect(service.getMessages).toHaveBeenCalledWith('c1', { around: 36 })
    expect(bubble('c1 tin 36')!.getBoundingClientRect().top).toBe(top)
  })
})

describe('báo đọc hỏng thì tự thử lại', () => {
  const calls = () => service.markRead.mock.calls.length
  const failing = async () => {
    server.add('c1', 'binh', 3)
    server.get('c1').read = 0
    const working = service.markRead.getMockImplementation()!
    service.markRead.mockRejectedValue({ status: 503 })
    const view = await h.start('/messages/c1')
    await h.settle(300)
    expect(calls()).toBe(1)
    return { view, working }
  }
  const after = async (ms: number) => {
    const before = calls()
    await h.settle(ms - 1)
    expect(calls()).toBe(before)
    await h.settle(1)
    expect(calls()).toBe(before + 1)
  }

  it('waits 5, 10, 20, 40, then 60 seconds, and ends with success', async () => {
    const { working } = await failing()
    for (const gap of [5, 10, 20, 40, 60, 60]) await after(gap * 1000)
    expect(unread('Bình')).toBe(true)

    service.markRead.mockImplementation(working)
    await after(60_000)

    expect(unread('Bình')).toBe(false)
    expect(h.number()).toBe(0)
    const done = calls()
    await h.settle(200_000)
    expect(calls()).toBe(done)

    // Lần hỏng sau lại bắt đầu từ 5 giây.
    service.markRead.mockRejectedValue({ status: 503 })
    server.write('c1')
    await app.signal('c1', 4)
    await h.settle(300)
    await after(5000)
  })

  it.each([
    ['the tab is hidden', () => h.hidden(true)],
    ['the chat is left', () => h.navigateTo('/messages')],
  ])('stops when %s', async (_, leave) => {
    await failing()
    await leave()

    await h.settle(200_000)

    expect(calls()).toBe(1)
  })

  it('stops with the store', async () => {
    const { view } = await failing()
    view.unmount()

    await h.settle(200_000)

    expect(calls()).toBe(1)
  })

  it('a late success of another chat leaves the retry of the open one', async () => {
    server.add('c1', 'binh', 5)
    server.add('c2', 'chi', 2)
    server.get('c1').read = 0
    server.get('c2').read = 0
    const late = deferred<void>()
    service.markRead.mockImplementation((id) =>
      id === 'c1' ? late.promise : Promise.reject({ status: 503 }),
    )
    const second = () => service.markRead.mock.calls.filter(([id]) => id === 'c2').length
    await h.start('/messages/c1')
    await h.settle(300)
    await h.navigateTo('/messages/c2')
    await h.settle(300)
    expect(second()).toBe(1)

    await act(async () => late.resolve())
    await h.settle(5000)

    expect(second()).toBe(2)
  })

  it('does not retry a read report answered with 404', async () => {
    server.add('c1', 'binh', 3)
    server.get('c1').read = 0
    service.markRead.mockRejectedValue({ status: 404 })
    await h.start('/messages/c1')

    await h.settle(200_000)

    expect(service.markRead).toHaveBeenCalledTimes(1)
  })
})

describe('thông báo ngắn đang giữ tiêu điểm', () => {
  it('keeps the focus when a newer message notice replaces it', async () => {
    server.add('c1', 'binh', 1)
    server.add('c2', 'chi', 1)
    await h.start('/')
    server.write('c1', 'thứ nhất')
    await app.signal('c1', 2)
    const link = h.notice()!
    act(() => link.focus())
    server.write('c2', 'thứ hai')
    await app.signal('c2', 2)

    expect(h.notice()).toBe(link)
    expect(link.textContent).toContain('thứ hai')
    expect(document.activeElement).toBe(link)
    await h.settle(20_000)
    expect(h.notice()).toBe(link)
    act(() => link.blur())
    await h.settle(5000)
    expect(h.notice()).toBeNull()
  })

  it('does the same for the bell, with 5 seconds for every new content', async () => {
    await h.start('/')
    const emit = (id: number, userId: string, name: string) =>
      app.emit('notification.created', {
        id,
        kind: 'FRIEND_REQUEST',
        createdAt: new Date().toISOString(),
        read: false,
        people: [h.person(userId, name)],
        peopleCount: 1,
      })
    const link = () => screen.getByRole('link', { name: /đã gửi cho bạn lời mời/ })
    await emit(1, 'an', 'An Hà')
    const old = link()
    await h.settle(4000)
    await emit(2, 'le', 'Lê Na')
    expect(link()).toBe(old)
    await h.settle(4999)
    expect(link().textContent).toContain('Lê Na')

    act(() => old.focus())
    await emit(3, 'vu', 'Vũ Bá')
    expect(document.activeElement).toBe(old)
    expect(old.textContent).toContain('Vũ Bá')
  })
})

describe('nút của danh sách biến mất khi đang giữ tiêu điểm', () => {
  it('moves from "Tải thêm" to the last row that was there before', async () => {
    observer().show(() => false)
    for (let i = 1; i <= 25; i++) server.add(`p${i}`, `u${i}`, 1)
    await h.start('/messages')
    const last = h.rows().at(-1)
    const more = screen.getByRole('button', { name: 'Tải thêm' })
    act(() => more.focus())

    await click('Tải thêm')

    expect(h.rows()).toHaveLength(25)
    expect(document.activeElement).toBe(last)
  })

  it('moves from "Thử lại" to the scroll container of the list', async () => {
    server.add('c1', 'binh', 1)
    const working = service.getConversations.getMockImplementation()!
    service.getConversations.mockRejectedValue({ status: 503 })
    await h.start('/messages')
    service.getConversations.mockImplementation(working)
    act(() => screen.getByRole('button', { name: 'Thử lại' }).focus())

    await click('Thử lại')

    expect(document.activeElement).toBe(screen.getByTestId('conversations'))
  })
})

describe('đọc tin tới cho trình đọc màn hình', () => {
  const said = () =>
    screen
      .getAllByRole('status')
      .map((it) => it.textContent)
      .filter((it) => it!.startsWith('Tin mới từ '))
  const opened = async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
  }

  it('says the sender and the text, only the last one, cut to 200', async () => {
    await opened()
    expect(said()).toEqual([])

    server.write('c1', 'một')
    server.write('c1', 'a'.repeat(300))
    await app.signal('c1', 82)

    expect(said()).toEqual([`Tin mới từ Bình Trần: ${'a'.repeat(200)}`])
  })

  it('says it also while old messages are being read', async () => {
    await opened()
    await h.scrollTo('old')
    server.write('c1', 'ở dưới')
    await app.signal('c1', 81)

    expect(said()).toEqual(['Tin mới từ Bình Trần: ở dưới'])
  })

  it('says nothing for own messages of another tab, older pages or a hidden tab', async () => {
    await opened()
    await click('Tải tin cũ hơn')
    server.write('c1', 'tab khác', 'me')
    await app.signal('c1', 81)
    await h.hidden(true)
    server.write('c1', 'khuất')
    await app.signal('c1', 82)

    expect(said()).toEqual([])
  })

  it('changes the status line also for the same text again', async () => {
    server.add('c1', 'binh', 3)
    await h.start('/messages/c1')
    const said: (string | null)[] = []
    for (const seq of [4, 5, 6]) {
      server.write('c1', 'ok')
      await app.signal('c1', seq)
      const line = screen
        .getAllByRole('status')
        .find((it) => it.textContent!.startsWith('Tin mới từ '))
      said.push(line?.textContent ?? null)
    }

    const line = 'Tin mới từ Bình Trần: ok'
    expect(said).toEqual([line, `${line}\u00a0`, line])
  })
})

describe('bảng thông tin che khung chat', () => {
  it('does not count a message as seen', async () => {
    server.add('c1', 'binh', 3)
    await h.start('/messages/c1')
    Object.assign(HTMLElement.prototype, { checkVisibility: () => false })

    server.write('c1', 'bị che')
    await app.signal('c1', 4)
    await h.settle(1000)

    expect(unread('Bình')).toBe(true)
    expect(h.number()).toBe(1)
  })
})

describe('tải lại danh sách khi đang tải thêm', () => {
  it('does not ask for the same page twice', async () => {
    observer().show(() => false)
    for (let i = 1; i <= 45; i++) server.add(`p${i}`, `u${i}`, 1)
    await h.start('/messages')
    service.getConversations.mockReturnValueOnce(new Promise(() => {}))
    await click('Tải thêm')
    service.getConversations.mockClear()

    await app.socketOpen()
    await h.settle()
    await act(
      async () => void fireEvent.click(screen.getByRole('button', { name: /^Đang tải|^Tải thêm/ })),
    )

    expect(service.getConversations.mock.calls.filter(([cursor]) => cursor)).toEqual([])
  })
})
