import { act, cleanup, fireEvent, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { ChatMember, ChatReceipt, Conversation, MessagePage } from '@/types/api'
import { checkText, listTime, messageTime } from '@/utils/chat'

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
// Đếm lần vẽ: giờ của tin chỉ được tính khi dòng tin vẽ lại, checkText khi ô soạn vẽ lại,
// listTime khi dòng của danh sách vẽ lại.
vi.mock('@/utils/chat', async (original) => {
  const real = await original<typeof import('@/utils/chat')>()
  return {
    ...real,
    messageTime: vi.fn(real.messageTime),
    checkText: vi.fn(real.checkText),
    listTime: vi.fn(real.listTime),
  }
})

const real = await vi.importActual<typeof import('@/utils/chat')>('@/utils/chat')
const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>
/** Con trỏ của những người khác mà "máy chủ" trả trong `GET /{id}`. */
let others: ChatMember[]

const member = (userId: string, name: string | null, read = 0, delivered = read): ChatMember => ({
  ...h.person(userId, name),
  role: 'MEMBER',
  deliveredSeq: delivered,
  readSeq: read,
})

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  vi.mocked(messageTime).mockImplementation(real.messageTime)
  vi.mocked(checkText).mockImplementation(real.checkText)
  vi.mocked(listTime).mockImplementation(real.listTime)
  server = h.fakeServer(service)
  app = h.fakeApp(
    vi.mocked(realtimeService),
    vi.mocked(notificationService),
    vi.mocked(socialService),
  )
  others = [member('binh', 'Bình Trần')]
  service.getConversation.mockImplementation(async (id) => conversation(id))
})
afterEach(async () => {
  cleanup()
  await h.hidden(false)
  vi.restoreAllMocks()
  vi.useRealTimers()
  sessionStorage.clear()
  localStorage.clear()
})

function conversation(id: string): Conversation {
  const found = server.conversation(id)
  return { ...found, members: [found.members[0], ...others.map((it) => ({ ...it }))] }
}
function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((yes) => (resolve = yes))
  return { promise, resolve }
}
const pointer = (userId: string, readSeq: number, deliveredSeq = readSeq): ChatReceipt => ({
  userId,
  readSeq,
  deliveredSeq,
})
const receipts = (entries: ChatReceipt[], conversationId = 'c1') =>
  app.emit('chat.receipts', { conversationId, receipts: entries })

/** Mọi thứ đang ghi dưới các tin: "chữ của tin | dấu". */
const marks = () =>
  [...screen.getByTestId('scroll').querySelectorAll('li')].flatMap((item) => {
    const text = item.querySelector('[data-anchor]')!.textContent
    return [...item.querySelectorAll('span')]
      .map((it) => it.textContent!)
      .filter((it) => /^(Đã gửi|Đã nhận|Đang gửi…|Đã xem: .*)$/.test(it))
      .map((it) => `${text} | ${it}`)
  })
const composer = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Tin nhắn' })
const write = async (text: string) => {
  fireEvent.change(composer(), { target: { value: text } })
  fireEvent.keyDown(composer(), { key: 'Enter' })
  await h.settle()
}

/** c1: hai tin của Bình (seq 1, 2), rồi hai tin của mình "a" (3) và "b" (4). */
async function open() {
  server.add('c1', 'binh', 2)
  server.write('c1', 'a', 'me')
  server.write('c1', 'b', 'me')
  await h.start('/messages/c1')
}

describe('Đã gửi và Đã nhận', () => {
  it('says Đã gửi under the newest own message only', async () => {
    await open()
    expect(marks()).toEqual(['b | Đã gửi'])
  })

  it('says Đã nhận once a delivered pointer reaches it, not before', async () => {
    await open()
    await receipts([pointer('binh', 2, 3)])
    expect(marks()).toEqual(['b | Đã gửi'])

    await receipts([pointer('binh', 2, 4)])
    expect(marks()).toEqual(['b | Đã nhận'])
  })

  it('shows it from GET /{id} at once', async () => {
    others = [member('binh', 'Bình Trần', 0, 4)]
    await open()
    expect(marks()).toEqual(['b | Đã nhận'])
  })

  it('keeps it under the stored one while the next is on its way, then moves it', async () => {
    await open()
    const answer = deferred<void>()
    const send = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await answer.promise
      return send(...args)
    })

    await write('c')
    expect(marks()).toEqual(['b | Đã gửi', 'c | Đang gửi…'])

    await act(async () => answer.resolve())
    await h.settle()
    expect(marks()).toEqual(['c | Đã gửi'])
  })

  it('keeps it under the stored one when the next one failed', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await write('c')
    expect(marks()).toEqual(['b | Đã gửi'])
    expect(screen.getByText('Chưa gửi được.')).toBeTruthy()
  })

  it('says Đã gửi at once for a stored message the window has not reached yet', async () => {
    await open()
    // Người kia viết xen vào: tin của mình được seq 6, khung còn phải lấy tin 5.
    server.write('c1', 'xen')
    const later = deferred<MessagePage>()
    service.getMessages.mockReturnValueOnce(later.promise)

    await write('c')

    expect(marks()).toEqual(['c | Đã gửi'])
    await receipts([pointer('binh', 5, 6)])
    expect(marks()).toEqual(['c | Đã nhận'])
  })

  it('moves to a message sent from another tab', async () => {
    others = [member('binh', 'Bình Trần', 3)]
    await open()
    server.write('c1', 'tab khác', 'me')
    await app.signal('c1', 5)

    expect(marks()).toEqual(['a | Đã xem: Bình Trần', 'tab khác | Đã gửi'])
  })
})

describe('Đã xem', () => {
  it('puts the picture under the last seen message and drops the word', async () => {
    await open()
    await receipts([pointer('binh', 4)])
    expect(marks()).toEqual(['b | Đã xem: Bình Trần'])
  })

  it('may stand under an older message, with Đã nhận under the newest', async () => {
    await open()
    await receipts([pointer('binh', 3, 4)])
    expect(marks()).toEqual(['a | Đã xem: Bình Trần', 'b | Đã nhận'])
  })

  it('reads the names, keeps the pictures silent and announces nothing', async () => {
    await open()
    const lines = () => screen.getAllByRole('status').map((it) => it.textContent)
    const before = lines()
    await receipts([pointer('binh', 4)])

    const label = screen.getByText('Đã xem: Bình Trần')
    expect(label.className).toContain('sr-only')
    expect(label.closest('[aria-live],[role="status"],[role="alert"]')).toBeNull()
    const picture = label.parentElement!.querySelector('[aria-hidden="true"]')!
    expect(picture.textContent).toBe('B')
    expect(lines()).toEqual(before)
  })

  it('draws nothing at a message of the person, and their answer ends the word', async () => {
    await open()
    server.write('c1', 'trả lời')
    await app.signal('c1', 5)
    expect(marks()).toEqual([])
  })

  it('draws the pointer of one who answered when they have read further', async () => {
    others = [member('binh', 'Bình Trần', 4)]
    server.add('c1', 'binh', 2)
    server.write('c1', 'a', 'me')
    server.write('c1', 'b', 'me')
    await h.start('/messages/c1')
    server.write('c1', 'của Chi', 'chi')
    server.write('c1', 'x', 'me')
    await app.signal('c1', 6)
    await receipts([pointer('binh', 5)])

    expect(marks()).toEqual(['của Chi | Đã xem: Bình Trần', 'x | Đã gửi'])
  })

  it('never draws one’s own pointers', async () => {
    await open()
    await receipts([pointer('me', 3, 4)])
    expect(marks()).toEqual(['b | Đã gửi'])
  })

  it('ignores a userId that is not a member', async () => {
    await open()
    await receipts([pointer('la', 3, 4)])
    expect(marks()).toEqual(['b | Đã gửi'])
  })

  it('calls a locked member Người dùng Voyager, with a neutral picture', async () => {
    others = [member('binh', null, 3)]
    await open()
    expect(marks()).toContain('a | Đã xem: Người dùng Voyager')
    const label = screen.getByText('Đã xem: Người dùng Voyager')
    expect(label.parentElement!.textContent).toContain('person')
    expect(label.parentElement!.querySelector('img')).toBeNull()
  })

  it('places three members each at their own message', async () => {
    others = [
      member('binh', 'Bình Trần', 3),
      member('chi', 'Chi Lê', 2),
      member('dung', 'Dũng Phạm', 0, 4),
    ]
    await open()
    // Chi mới xem tới tin 2 của Bình: ảnh nằm dưới tin của người khác.
    expect(marks()).toEqual(['c1 tin 2 | Đã xem: Chi Lê', 'a | Đã xem: Bình Trần', 'b | Đã nhận'])
  })

  it('draws five pictures and +n, and reads every name', async () => {
    others = Array.from({ length: 7 }, (_, i) => member(`p${i}`, `Người ${i}`, 4))
    await open()

    const names = others.map((it) => it.displayName).join(', ')
    expect(marks()).toEqual([`b | Đã xem: ${names}`])
    const line = screen.getByText(`Đã xem: ${names}`).parentElement!
    const drawn = line.querySelector('[aria-hidden="true"]')!
    expect(drawn.children).toHaveLength(6)
    expect(drawn.lastElementChild!.textContent).toBe('+2')
  })
})

describe('gộp con trỏ', () => {
  it('never goes back on repeated and out-of-order signals', async () => {
    await open()
    await receipts([pointer('binh', 4)])
    await receipts([pointer('binh', 3)])
    await receipts([pointer('binh', 4)])
    await receipts([pointer('binh', 0, 0)])

    expect(marks()).toEqual(['b | Đã xem: Bình Trần'])
  })

  it('takes the larger of each pointer on its own', async () => {
    await open()
    await receipts([pointer('binh', 3, 3)])
    await receipts([pointer('binh', 2, 4)])
    // Delivered tăng, read cũ hơn: ảnh không lùi.
    expect(marks()).toEqual(['a | Đã xem: Bình Trần', 'b | Đã nhận'])

    await receipts([pointer('binh', 4, 2)])
    expect(marks()).toEqual(['b | Đã xem: Bình Trần'])
  })

  it('keeps a signal over a GET asked earlier that answers later', async () => {
    const late = deferred<Conversation>()
    await open()
    const old = conversation('c1')
    service.getConversation.mockReturnValueOnce(late.promise)
    await app.socketOpen()
    await receipts([pointer('binh', 4)])

    await act(async () => late.resolve(old))

    expect(marks()).toEqual(['b | Đã xem: Bình Trần'])
  })

  it('keeps a signal that came before the first GET answered', async () => {
    const late = deferred<Conversation>()
    service.getConversation.mockReturnValue(late.promise)
    await open()
    const old = conversation('c1')
    await receipts([pointer('binh', 4)])

    await act(async () => late.resolve(old))

    expect(marks()).toEqual(['b | Đã xem: Bình Trần'])
  })

  it('merges the GET after a reconnect the same way', async () => {
    others = [member('binh', 'Bình Trần', 3), member('chi', 'Chi Lê', 0)]
    await open()
    await receipts([pointer('chi', 4)])
    others = [member('binh', 'Bình Trần', 4), member('chi', 'Chi Lê', 0)]

    await app.socketOpen()
    await h.settle()

    expect(marks()).toEqual(['b | Đã xem: Bình Trần, Chi Lê'])
  })

  it('takes nothing from a signal of another conversation', async () => {
    server.add('c2', 'chi', 2)
    await open()
    await receipts([pointer('binh', 4)], 'c2')
    expect(marks()).toEqual(['b | Đã gửi'])
  })
})

describe('cửa sổ tin chưa tới cuối', () => {
  /** 80 tin, mình viết tin 80; đang đọc tin cũ (31..80) thì có thêm hai tin. */
  const behind = async () => {
    server.add('c1', 'binh', 79)
    server.write('c1', 'của tôi', 'me')
    others = [member('binh', 'Bình Trần', 0)]
    await h.start('/messages/c1')
  }

  it('draws a pointer beyond the window under the last one only when at the end', async () => {
    await behind()
    await receipts([pointer('binh', 85)])
    expect(marks()).toEqual(['của tôi | Đã xem: Bình Trần'])
  })

  it('draws nothing for it, and no word, while newer messages are not loaded', async () => {
    await behind()
    await h.scrollTo('old')
    server.write('c1')
    server.write('c1')
    await app.signal('c1', 82)
    expect(marks()).toEqual([])

    await receipts([pointer('binh', 82)])
    expect(marks()).toEqual([])
  })

  it('draws nothing for a pointer before the window', async () => {
    server.add('c1', 'chi', 79)
    server.write('c1', 'của tôi', 'me')
    others = [member('binh', 'Bình Trần', 5)]
    await h.start('/messages/c1')
    expect(marks()).toEqual(['của tôi | Đã gửi'])
  })
})

describe('vẽ lại và chỗ đang đọc', () => {
  /** 200 tin trong khung, tin 199 và 200 là của mình; Bình đang ở tin 199. */
  const many = async () => {
    server.add('c1', 'binh', 198)
    server.write('c1', 'gần cuối', 'me')
    server.write('c1', 'cuối', 'me')
    server.add('c2', 'chi', 2)
    others = [member('binh', 'Bình Trần', 199)]
    service.getMessages.mockImplementation(async (id) => server.page(id, { size: 200 }))
    await h.start('/messages/c1')
    await h.settle(1000)
    expect(h.bubbles()).toHaveLength(200)
    // Danh sách cũng gọi messageTime: chỉ ghi lần gọi từ dòng tin.
    vi.mocked(messageTime).mockImplementation((iso) => {
      if (new Error().stack!.includes('MessageRow')) redrawn.add(iso)
      return real.messageTime(iso)
    })
    redrawn.clear()
    vi.mocked(checkText).mockClear()
    vi.mocked(listTime).mockClear()
  }
  const redrawn = new Set<string>()
  /** Các tin có dòng vừa vẽ lại. */
  const drawn = () =>
    server
      .get('c1')
      .messages.filter((it) => redrawn.has(it.sentAt))
      .map((it) => it.text)

  it('redraws only the two rows a moving picture leaves and reaches', async () => {
    await many()
    await receipts([pointer('binh', 200)])

    expect(marks()).toEqual(['cuối | Đã xem: Bình Trần'])
    expect(drawn()).toEqual(['gần cuối', 'cuối'])
    expect(checkText).not.toHaveBeenCalled()
    expect(listTime).not.toHaveBeenCalled()
  })

  it('redraws one row when Đã gửi becomes Đã nhận, none on a repeated signal', async () => {
    await many()
    await receipts([pointer('binh', 199, 200)])
    expect(drawn()).toEqual(['cuối'])

    redrawn.clear()
    await receipts([pointer('binh', 199, 200)])
    await receipts([pointer('binh', 1, 1)])
    expect(drawn()).toEqual([])
  })

  it('redraws no row when GET answers the same again', async () => {
    await many()
    await app.emit('chat.conversation', { conversationId: 'c1' })
    expect(drawn()).toEqual([])
  })

  it('redraws nothing on a signal for another conversation', async () => {
    await many()
    await receipts([pointer('chi', 2)], 'c2')
    expect(drawn()).toEqual([])
    expect(checkText).not.toHaveBeenCalled()
  })

  it('adds the day to older messages once midnight has passed', async () => {
    const at = Date.parse(server.add('c1', 'binh', 2).messages[0].sentAt)
    vi.setSystemTime(at + 60_000)
    await h.start('/messages/c1')
    expect(h.bubbles()[0].title).toMatch(/^\d\d:\d\d$/)

    vi.setSystemTime(at + 24 * 3_600_000)
    server.write('c1')
    await app.signal('c1', 3)

    expect(h.bubbles()[0].title).toMatch(/^\d\d:\d\d \d\d\/12\/2026$/)
  })

  /** jsdom không dàn trang: mỗi tin cao 20px, có chữ hay ảnh ở dưới thì thêm 20px. */
  function layout(top: number) {
    const box = screen.getByTestId('scroll')
    let at = top
    const items = () => [...box.querySelectorAll('li')]
    const height = (item: Element) => (/Đã (gửi|nhận|xem)/.test(item.textContent!) ? 40 : 20)
    const total = () => items().reduce((sum, it) => sum + height(it), 0)
    Object.defineProperties(box, {
      scrollTop: {
        get: () => at,
        set: (value: number) => {
          at = value
        },
        configurable: true,
      },
      scrollHeight: { get: total, configurable: true },
      clientHeight: { get: () => 30, configurable: true },
    })
    vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (
      this: HTMLElement,
    ) {
      const i = items().indexOf(this.closest('li')!)
      if (i < 0) return { top: 0, bottom: 300 } as DOMRect
      const y =
        items()
          .slice(0, i)
          .reduce((sum, it) => sum + height(it), 0) - at
      return { top: y, bottom: y + 20 } as DOMRect
    })
    return box
  }

  it('does not move what is being read when a picture appears or goes above it', async () => {
    await open()
    server.write('c1', 'c', 'me')
    await app.signal('c1', 5)
    const box = layout(65)
    const read = () => h.bubbles()[3].getBoundingClientRect().top
    const before = read()

    await receipts([pointer('binh', 3, 5)])

    expect(marks()).toContain('a | Đã xem: Bình Trần')
    expect(read()).toBe(before)
    expect(box.scrollTop).toBe(85)

    await receipts([pointer('binh', 5)])
    expect(marks()).toEqual(['c | Đã xem: Bình Trần'])
    expect(read()).toBe(before)
    expect(box.scrollTop).toBe(65)
  })

  it('stays at the end when a line appears', async () => {
    await open()
    const box = layout(0)
    box.scrollTop = box.scrollHeight - 30

    await receipts([pointer('binh', 3, 4)])

    expect(marks()).toHaveLength(2)
    // jsdom không kẹp scrollTop: "xuống đáy" là gán bằng scrollHeight.
    expect(box.scrollTop).toBe(box.scrollHeight)
  })
})
