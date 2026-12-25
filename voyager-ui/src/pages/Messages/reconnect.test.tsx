import { act, cleanup, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { MessagePage } from '@/types/api'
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

const THEIRS = 'Tin nhắn đã được thu hồi'
const nowhere = (text: string) => expect(document.body.innerHTML).not.toContain(text)
const seqs = () => h.bubbles().map((it) => Number(it.dataset.seq))
const range = (from: number, to: number) =>
  Array.from({ length: to - from + 1 }, (_, i) => from + i)
const bar = () => screen.queryByRole('group', { name: /^Đang trả lời/ })
const asked = () => service.getMessages.mock.calls.map(([, params]) => params)
const changed = (seq: number) => app.emit('chat.changed', { conversationId: 'c1', seq })
const click = async (element: Element) => {
  await c.click(element)
  await h.settle()
}
/** Lần hỏi tin kế tiếp chờ tới khi được thả; `send` trả lời bằng dữ liệu của máy chủ lúc hỏi. */
function hold() {
  const answer = c.deferred<MessagePage>()
  let params: Record<string, number> | undefined
  let found: MessagePage
  service.getMessages.mockImplementationOnce((id, next) => {
    params = next as Record<string, number> | undefined
    found = server.page(id, params)
    return answer.promise
  })
  return {
    params: () => params,
    release: async () => {
      await act(async () => answer.resolve(found))
      await h.settle()
    },
    fail: async () => {
      await act(async () => answer.reject({ status: 500 }))
      await h.settle()
    },
  }
}
/** c1: `count` tin của Bình, rồi các tin trả lời những tin trong `replies`. */
async function long(count: number, ...replies: number[]) {
  server.add('c1', 'binh', count)
  for (const seq of replies) server.write('c1', `đáp ${seq}`, undefined, seq)
  server.get('c1').read = count + replies.length
  await h.start('/messages/c1')
}

describe('cửa sổ có thể đã cũ: nối lại rồi người đọc chọn chỗ khác', () => {
  /** c1: seq 1 "gốc", 2 "bí mật", 3 đáp seq 1. Mất mạng: 2 bị thu hồi, thêm một tin. */
  async function reconnect() {
    server.add('c1')
    server.write('c1', 'gốc')
    server.write('c1', 'bí mật')
    server.write('c1', 'đáp', 'me', 1)
    await h.start('/messages/c1')
    server.recall('c1', 2)
    server.write('c1', 'lỡ khi mất mạng')
    const reload = hold()
    await app.socketOpen()
    return reload
  }

  it('a click on a loaded quote takes over the reload, without stealing the focus later', async () => {
    const reload = await reconnect()
    const second = hold()

    await c.click(c.quote(3)!)
    expect(document.activeElement).toBe(c.bubbleAt(1))
    await c.focus(c.composer())
    await reload.release()
    await second.release()

    nowhere('bí mật')
    expect(h.texts()).toContain('lỡ khi mất mạng')
    expect(document.activeElement).toBe(c.composer())
  })

  it('says it could not load when that fails, and Thử lại works', async () => {
    const reload = await reconnect()
    const second = hold()

    await c.click(c.quote(3)!)
    await reload.release()
    await second.fail()
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')

    await click(screen.getByRole('button', { name: 'Thử lại' }))
    nowhere('bí mật')
    expect(h.texts()).toContain('lỡ khi mất mạng')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('Tin nhắn mới replaces the window instead of only appending', async () => {
    server.add('c1', 'binh', 60)
    server.write('c1', 'bí mật')
    for (let i = 0; i < 5; i++) server.write('c1')
    await h.start('/messages/c1')
    await h.scrollTo('old')
    server.write('c1', 'mới')
    await app.signal('c1', 67)
    await h.settle()
    server.recall('c1', 61)
    const reload = hold()
    await app.socketOpen()

    expect(c.newest()!.textContent).toBe('Tin nhắn mới')
    await click(c.newest()!)
    await reload.release()

    nowhere('bí mật')
    expect(seqs().at(-1)).toBe(67)
    expect(c.scroll().scrollTop).toBe(c.scroll().scrollHeight)
  })

  it('Tới tin mới nhất does too', async () => {
    await long(120, 3)
    await click(c.quote(121)!)
    expect(c.newest()!.textContent).toBe('Tới tin mới nhất')
    server.recall('c1', 10)
    const reload = hold()
    await app.socketOpen()

    await click(c.newest()!)
    await reload.release()

    expect(seqs().at(-1)).toBe(121)
    expect(document.body.innerHTML).not.toContain('>c1 tin 10<')
  })

  it('a reconnect on the way to the newest messages still ends at the newest ones', async () => {
    await long(120, 3)
    await h.scrollTo('old')
    server.write('c1', 'mới')
    await app.signal('c1', 122)
    await h.settle()
    // jsdom không dàn trang: chỉ rõ tin đang ở đầu khung.
    for (const it of h.bubbles()) {
      it.getBoundingClientRect = () =>
        ({ bottom: Number(it.dataset.seq) >= 90 ? 10 : -10, top: 0 }) as DOMRect
    }
    const forward = hold()
    await c.click(c.newest()!)
    // Nhiều tin tới lúc mất mạng: tin đang đọc không còn trong trang mới nhất.
    for (let i = 0; i < 100; i++) server.write('c1')
    const reload = hold()
    await app.socketOpen()

    await reload.release()
    await forward.release()

    expect(reload.params()).toBeUndefined()
    expect(seqs()).toEqual(range(173, 222))
    expect(c.scroll().scrollTop).toBe(c.scroll().scrollHeight)
  })
})

describe('trích dẫn của tin không còn trong cửa sổ, sau khi nối lại', () => {
  /** c1: "bí mật" rồi `after` tin. */
  async function secret(after = 10) {
    server.add('c1')
    server.write('c1', 'bí mật')
    for (let i = 0; i < after; i++) server.write('c1')
    await h.start('/messages/c1')
  }
  const failReply = async () => {
    service.send.mockRejectedValueOnce({ status: 0 })
    await c.choose(1, 'Trả lời')
    await c.write('hỏng')
  }
  /** Trong lúc mất mạng: tin gốc bị thu hồi và nhiều tin mới đẩy nó ra khỏi trang mới nhất. */
  const offline = async (more = 80) => {
    server.recall('c1', 1)
    for (let i = 0; i < more; i++) server.write('c1')
    service.getMessage.mockClear()
    await app.socketOpen()
    await h.settle()
  }
  const pendingQuote = () =>
    within(c.bubble('hỏng').closest('li')!).getByRole('button', { name: /^Tới tin gốc/ })

  it('asks for the original of the reply bar', async () => {
    await secret()
    await c.choose(1, 'Trả lời')

    await offline()

    expect(service.getMessage.mock.calls).toEqual([['c1', 1]])
    expect(bar()!.textContent).toContain(THEIRS)
    nowhere('bí mật')
  })

  it('asks for the original of a reply that failed', async () => {
    await secret()
    await failReply()

    await offline()

    expect(service.getMessage.mock.calls).toEqual([['c1', 1]])
    expect(pendingQuote().textContent).toBe(THEIRS)
    nowhere('bí mật')
  })

  it('asks once for an original quoted by the bar and by a failed reply', async () => {
    await secret()
    await failReply()
    await c.choose(1, 'Trả lời')

    await offline()

    expect(service.getMessage.mock.calls).toEqual([['c1', 1]])
  })

  it('asks for it once when one comes back to the conversation', async () => {
    server.add('c2', 'chi')
    server.write('c2', 'chào')
    await secret()
    await failReply()
    await h.navigateTo('/messages/c2')
    await h.settle()
    await offline()
    service.getMessage.mockClear()

    await h.navigateTo('/messages/c1')
    await h.settle()

    expect(service.getMessage.mock.calls).toEqual([['c1', 1]])
    expect(pendingQuote().textContent).toBe(THEIRS)
    nowhere('bí mật')
  })

  it('asks nothing for an original that is in the new window, or when nothing is quoted', async () => {
    await secret()
    await offline(0)
    expect(service.getMessage).not.toHaveBeenCalled()

    server.write('c1', 'còn đây')
    await app.socketOpen()
    await h.settle()
    await c.choose(12, 'Trả lời')
    service.getMessage.mockClear()
    await app.socketOpen()
    await h.settle()

    expect(service.getMessage).not.toHaveBeenCalled()
  })
})

describe('lấy lại một tin bị hỏng', () => {
  async function one() {
    server.add('c1')
    server.write('c1', 'bí mật')
    await h.start('/messages/c1')
    server.recall('c1', 1)
    service.getMessage.mockClear()
  }
  const calls = () => service.getMessage.mock.calls.length
  const fails = (times: number, status = 503) => {
    for (let i = 0; i < times; i++) service.getMessage.mockRejectedValueOnce({ status })
  }

  it('tries again after 5 s, then 10, 20, 40 and at most 60', async () => {
    await one()
    fails(6)
    await changed(1)

    for (const [at, wait] of [5, 10, 20, 40, 60, 60].entries()) {
      await h.settle(wait * 1000 - 1)
      expect(calls(), `trước lần ${at + 2}`).toBe(at + 1)
      await h.settle(1)
      expect(calls(), `lần ${at + 2}`).toBe(at + 2)
    }
    expect(c.bubbleAt(1).textContent).toBe(THEIRS)
    nowhere('bí mật')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('does not try again on 404', async () => {
    await one()
    fails(1, 404)

    await changed(1)
    await h.settle(120_000)

    expect(calls()).toBe(1)
  })

  it('stops when the page is left', async () => {
    await one()
    fails(1)
    await changed(1)

    cleanup()
    await h.settle(120_000)

    expect(calls()).toBe(1)
  })

  it('does not start a retry for an answer that fails after the page is left', async () => {
    await one()
    const answer = c.deferred<never>()
    service.getMessage.mockReturnValueOnce(answer.promise)
    await changed(1)

    cleanup()
    await act(async () => answer.reject({ status: 503 }))
    await h.settle(120_000)

    expect(calls()).toBe(1)
  })

  it('has one retry waiting after two signals', async () => {
    await one()
    fails(2)
    await changed(1)
    await changed(1)

    await h.settle(5_000)

    expect(calls()).toBe(3)
    await h.settle(120_000)
    expect(calls()).toBe(3)
  })

  it('leaves no retry behind when two requests on their way fail and the page is left', async () => {
    await one()
    const answers = [c.deferred<never>(), c.deferred<never>()]
    for (const it of answers) service.getMessage.mockReturnValueOnce(it.promise)
    await changed(1)
    await changed(1)

    for (const it of answers) await act(async () => it.reject({ status: 503 }))
    cleanup()
    await h.settle(120_000)

    expect(calls()).toBe(2)
  })

  it('lets a new signal replace the waiting retry', async () => {
    await one()
    fails(1)
    await changed(1)

    await changed(1)
    await h.settle(120_000)

    expect(calls()).toBe(2)
  })
})

describe('người đọc đã chọn một tin gốc', () => {
  const slowSend = () => {
    const answer = c.deferred<void>()
    const send = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await answer.promise
      return send(...args)
    })
    return async () => {
      await act(async () => answer.resolve())
      await h.settle()
    }
  }
  const stays = () => {
    expect(seqs()).toEqual(range(1, 50))
    expect(document.activeElement).toBe(c.bubbleAt(3))
  }

  it('is not taken away when a slow send is stored afterwards', async () => {
    await long(500, 3)
    const stored = slowSend()
    await c.write('chậm')
    await click(c.quote(501)!)
    service.getMessages.mockClear()

    await stored()

    stays()
    expect(asked()).toEqual([])
    expect(h.texts()).not.toContain('chậm')
  })

  it('is not taken away when the click comes while the stored message is being caught up', async () => {
    await long(500, 3)
    for (let i = 0; i < 200; i++) server.write('c1')
    const catching = hold()
    await c.write('của tôi')

    await click(c.quote(501)!)
    c.scroll().scrollTop = 100
    await catching.release()

    stays()
    expect(c.scroll().scrollTop).not.toBe(c.scroll().scrollHeight)
  })

  it('stays at a loaded original when the messages being appended turn out to be far ahead', async () => {
    await long(100, 60)
    await h.scrollTo('old')
    server.write('c1', 'mới')
    await app.signal('c1', 102)
    await h.settle()
    for (let i = 0; i < 300; i++) server.write('c1')
    const forward = hold()
    await c.click(c.newest()!)

    await click(c.quote(101)!)
    c.scroll().scrollTop = 100
    await forward.release()

    expect(seqs()[0]).toBe(52)
    expect(document.activeElement).toBe(c.bubbleAt(60))
    expect(c.scroll().scrollTop).toBe(100)
  })

  it.each(['send', 'resend'])('goes to the newest messages again after %s', async (how) => {
    await long(500, 3)
    if (how === 'resend') {
      service.send.mockRejectedValueOnce({ status: 0 })
      await c.write('lại')
    }
    await click(c.quote(501)!)

    if (how === 'send') await c.write('lại')
    else await click(screen.getByRole('button', { name: 'Gửi lại' }))

    expect(seqs().at(-1)).toBe(502)
    expect(c.scroll().scrollTop).toBe(c.scroll().scrollHeight)
  })
})

describe('Thử lại hỏi lại cả cuộc trò chuyện', () => {
  it('asks the conversation again when that had failed, also when a jump is to be retried', async () => {
    await long(500, 3)
    service.getConversation.mockRejectedValueOnce({ status: 500 })
    service.getMessages.mockRejectedValueOnce({ status: 500 })
    await h.hidden(true)
    await h.hidden(false)
    await click(c.quote(501)!)
    service.getConversation.mockClear()

    await click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(service.getConversation).toHaveBeenCalled()
    expect(seqs()).toEqual(range(1, 50))
    expect(screen.queryByRole('alert')).toBeNull()
  })
})

describe('sau một lần tải lại hỏng', () => {
  async function failed() {
    server.add('c1')
    server.write('c1', 'bí mật')
    server.write('c1', 'còn đây')
    await h.start('/messages/c1')
    server.recall('c1', 1)
    service.getMessages.mockRejectedValueOnce({ status: 500 })
    await app.socketOpen()
    await h.settle()
  }
  const news = async () => {
    server.write('c1', 'tin mới tới')
    await app.signal('c1', 3)
    await h.settle()
  }

  it('replaces the window when a new message comes, instead of appending to it', async () => {
    await failed()
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')

    await news()

    nowhere('bí mật')
    expect(h.texts()).toContain('tin mới tới')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('keeps saying so when that replacement fails too, and Thử lại works', async () => {
    await failed()
    service.getMessages.mockRejectedValueOnce({ status: 500 })

    await news()
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')

    await click(screen.getByRole('button', { name: 'Thử lại' }))
    nowhere('bí mật')
    expect(h.texts()).toContain('tin mới tới')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('keeps saying so when a page after the window arrives afterwards', async () => {
    await long(120, 3)
    await click(c.quote(121)!)
    const next = hold()
    await h.scrollTo('old')
    await h.scrollTo('bottom')
    expect(next.params()).toEqual({ after: 50 })
    service.getMessages.mockRejectedValueOnce({ status: 500 })
    await app.socketOpen()
    await h.settle()

    await next.release()

    expect(seqs().at(-1)).toBe(100)
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')
  })
})

describe('lựa chọn sau cùng của người đọc', () => {
  const slowSend = () => {
    const answer = c.deferred<void>()
    const send = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await answer.promise
      return send(...args)
    })
    return async () => {
      await act(async () => answer.resolve())
      await h.settle()
    }
  }
  /** jsdom không dàn trang: chỉ rõ tin đang ở đầu khung. */
  const top = (seq: number) => {
    for (const it of h.bubbles()) {
      it.getBoundingClientRect = () =>
        ({ bottom: Number(it.dataset.seq) >= seq ? 10 : -10, top: 0 }) as DOMRect
    }
  }

  it('is the end again after scrolling back to the bottom by hand', async () => {
    await long(10, 3)
    const stored = slowSend()
    await c.write('của tôi')
    await click(c.quote(11)!)
    await h.scrollTo('old')
    await h.scrollTo('bottom')
    server.write('c1', 'xen vào')

    await stored()

    expect(h.texts()).toContain('xen vào')
    expect(h.texts()).toContain('của tôi')
  })

  it('leaves no stored message below a window that does not follow it', async () => {
    await long(500, 480)
    for (let i = 0; i < 200; i++) server.write('c1')
    const catching = hold()
    await c.write('của tôi')

    await click(c.quote(501)!)
    await catching.release()

    expect(seqs().at(-1)).toBe(501)
    expect(h.texts()).not.toContain('của tôi')
  })

  it('wins over the button when the socket reconnects', async () => {
    await long(100, 80)
    await h.scrollTo('old')
    server.write('c1', 'mới')
    await app.signal('c1', 102)
    await h.settle()
    const forward = hold()
    await c.click(c.newest()!)
    await click(c.quote(101)!)
    for (let i = 0; i < 100; i++) server.write('c1')
    top(80)
    c.scroll().scrollTop = 100
    service.getMessages.mockClear()

    await app.socketOpen()
    await h.settle()
    await forward.release()

    expect(asked()[0]).toEqual({ around: 80 })
    expect(seqs()).toContain(80)
    expect(c.scroll().scrollTop).toBe(100)
  })
})
