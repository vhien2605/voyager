import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { MessagePage } from '@/types/api'
import { messageTime, receiptMarks } from '@/utils/chat'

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
  return {
    ...real,
    messageTime: vi.fn(real.messageTime),
    // Gọi đúng một lần mỗi lần danh sách vẽ.
    receiptMarks: vi.fn(real.receiptMarks),
  }
})

const real = await vi.importActual<typeof import('@/utils/chat')>('@/utils/chat')
const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  vi.mocked(messageTime).mockImplementation(real.messageTime)
  vi.mocked(receiptMarks).mockImplementation(real.receiptMarks)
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

/** c1: seq 1 "chào" và 2 "khoẻ không" của Bình, seq 3 "khoẻ" của mình. */
async function open() {
  server.add('c1')
  server.write('c1', 'chào')
  server.write('c1', 'khoẻ không')
  server.write('c1', 'khoẻ', 'me')
  return h.start('/messages/c1')
}
const locked = () =>
  service.getConversation.mockImplementation(async (id) => ({
    ...server.conversation(id),
    canSend: false,
  }))
const touch = (seq: number, type: 'pointerDown' | 'pointerMove' | 'pointerUp', x = 10) =>
  act(
    async () =>
      void fireEvent[type](c.bubbleAt(seq), { pointerType: 'touch', clientX: x, clientY: 10 }),
  )

describe('1. nút của một tin', () => {
  it('has no buttons until a message is pointed at, then only for that one', async () => {
    await open()
    expect(c.actions()).toEqual([])

    await c.hover(2)
    expect(c.actions()).toEqual(['2 Trả lời'])

    await c.hover(3)
    expect(c.actions()).toEqual(['3 Trả lời', '3 Thu hồi'])
  })

  it('positions only the rows that need it: one box per row makes every key press slower', async () => {
    server.add('c1')
    server.write('c1', 'chào')
    server.write('c1', 'khoẻ', 'me')
    server.write('c1', 'chào lại', 'me', 1)
    await h.start('/messages/c1')
    const positioned = () =>
      [1, 2, 3].filter((seq) => c.bubbleAt(seq).parentElement!.classList.contains('relative'))
    // Trích dẫn nằm dưới mép bong bóng nên dòng đó cần khung định vị.
    expect(positioned()).toEqual([3])

    await c.hover(2)
    expect(positioned()).toEqual([2, 3])
  })

  it('takes them away when the mouse leaves the messages', async () => {
    await open()
    await c.hover(2)

    await act(
      async () => void fireEvent.pointerLeave(c.line(2).closest('ol')!, { pointerType: 'mouse' }),
    )

    expect(c.actions()).toEqual([])
  })

  it('shows them for the focused message, and the mouse moved later wins', async () => {
    await open()
    await c.focus(c.bubbleAt(3))
    expect(c.actions()).toEqual(['3 Trả lời', '3 Thu hồi'])

    await c.hover(1)
    expect(c.actions()).toEqual(['1 Trả lời'])
  })

  it('does not take away the button that has the focus when the mouse moves', async () => {
    await open()
    await c.focus(c.bubbleAt(3))
    const button = within(c.line(3)).getByRole('button', { name: 'Thu hồi' })
    await c.focus(button)

    await c.hover(1)

    expect(c.actions()).toEqual(['3 Trả lời', '3 Thu hồi'])
    expect(document.activeElement).toBe(button)
  })

  it('shows them after half a second with a finger, not before', async () => {
    await open()
    await touch(2, 'pointerDown')
    await h.settle(499)
    expect(c.actions()).toEqual([])

    await h.settle(1)
    await touch(2, 'pointerUp')
    expect(c.actions()).toEqual(['2 Trả lời'])

    await act(async () => void fireEvent.pointerDown(document.body, { pointerType: 'touch' }))
    expect(c.actions()).toEqual([])
  })

  it('is not a long press when the finger moves more than 10px, or lifts early', async () => {
    await open()
    await touch(2, 'pointerDown')
    await touch(2, 'pointerMove', 21)
    await h.settle(600)
    expect(c.actions()).toEqual([])

    await touch(2, 'pointerDown')
    await touch(2, 'pointerMove', 18)
    await h.settle(300)
    await touch(2, 'pointerUp')
    await h.settle(600)
    expect(c.actions()).toEqual([])
  })

  it('does not count the focus that a tap gives', async () => {
    await open()
    await touch(2, 'pointerDown')
    await touch(2, 'pointerUp')
    await c.focus(c.bubbleAt(2))

    expect(c.actions()).toEqual([])
  })

  it('counts the focus again after a key pressed outside the messages', async () => {
    await open()
    await touch(2, 'pointerDown')
    await touch(2, 'pointerUp')

    await c.press(c.composer(), 'Tab')
    await c.focus(c.bubbleAt(3))

    expect(c.actions()).toEqual(['3 Trả lời', '3 Thu hồi'])
  })

  it('offers nothing on a message that is not stored yet, a system line or a recalled one', async () => {
    server.add('c1')
    server.write('c1', 'đã vào nhóm')
    server.write('c1', 'đã gỡ')
    // Dòng hệ thống ghi tên mình là người làm: vẫn không có nút.
    Object.assign(server.get('c1').messages[0], { kind: 'SYSTEM', senderId: 'me' })
    server.recall('c1', 2)
    service.send.mockRejectedValueOnce({ status: 0 })
    await h.start('/messages/c1')
    await c.write('chưa đi')

    for (const element of h.bubbles()) {
      await c.mouse(element.closest('li')!, 10, h.bubbles().indexOf(element) * 40)
      await h.settle(80)
      expect(c.actions(), element.textContent!).toEqual([])
    }
  })

  it('keeps Thu hồi but not Trả lời while the composer is locked', async () => {
    locked()
    await open()

    await c.hover(3)
    expect(c.actions()).toEqual(['3 Thu hồi'])
    await c.hover(2)
    expect(c.actions()).toEqual([])
  })
})

describe('1b. chuột đứng yên, chuột đi và bánh xe', () => {
  const mine = ['3 Trả lời', '3 Thu hồi']
  const wheel = () =>
    act(async () => void fireEvent.wheel(c.line(1).closest('ol')!, { deltaY: 100 }))
  const leave = () =>
    act(async () => void fireEvent.pointerLeave(c.line(1).closest('ol')!, { pointerType: 'mouse' }))

  it('R1 leaves the buttons with the focused message when only the content moved', async () => {
    await open()
    await c.hover(1)
    await c.focus(c.bubbleAt(3))

    // Khung cuộn theo tiêu điểm: tin khác nằm dưới con chuột, chuột vẫn ở chỗ cũ.
    await c.mouse(c.line(2), 10, 40)
    await h.settle(80)

    expect(c.actions()).toEqual(mine)
  })

  it('R2 lets a mouse that really moved win, inside one element too, then the focus again', async () => {
    await open()
    await c.hover(1)
    await c.focus(c.bubbleAt(3))

    await c.mouse(c.line(1), 11, 40, 'pointerMove')
    expect(c.actions()).toEqual(['1 Trả lời'])

    await c.focus(c.bubbleAt(2))
    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R3 takes the buttons away while the wheel turns, gives them to where it rests', async () => {
    await open()
    await c.hover(2)

    await wheel()
    expect(c.actions()).toEqual([])
    await h.settle(79)
    await wheel()
    await h.settle(79)
    expect(c.actions()).toEqual([])

    await h.settle(1)
    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R3 counts the wheel as use of the mouse, over the focus', async () => {
    await open()
    await c.hover(2)
    await c.focus(c.bubbleAt(3))

    await wheel()
    await h.settle(80)

    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R4 draws no row for a mouse passing over 20 messages, one where it rests', async () => {
    server.add('c1', 'binh', 40)
    await h.start('/messages/c1')
    const drawn = () => new Set(vi.mocked(messageTime).mock.calls.map(([at]) => at)).size
    vi.mocked(messageTime).mockClear()

    for (let seq = 11; seq <= 30; seq++) {
      await c.mouse(c.line(seq), 10, seq * 40)
      await h.settle(20)
    }
    await h.settle(59)
    expect(drawn()).toBe(0)

    await h.settle(1)
    expect(drawn()).toBe(1)
    expect(c.actions()).toEqual(['30 Trả lời'])
  })

  it('R5 counts a trembling of less than 10px as resting', async () => {
    await open()
    await c.mouse(c.line(2), 10, 80)
    await h.settle(50)
    await c.mouse(c.line(2), 20, 80, 'pointerMove')

    await h.settle(30)

    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R5 starts the wait again when the mouse goes farther', async () => {
    await open()
    await c.mouse(c.line(2), 10, 80)
    await h.settle(50)
    await c.mouse(c.line(2), 21, 80, 'pointerMove')

    await h.settle(79)
    expect(c.actions()).toEqual([])
    await h.settle(1)
    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R6 changes nothing while the mouse moves inside the row that shows its buttons', async () => {
    await open()
    await c.hover(3)

    await c.mouse(c.line(3), 300, 130, 'pointerMove')
    expect(c.actions()).toEqual(mine)
    await c.mouse(within(c.line(3)).getByRole('button', { name: 'Thu hồi' }), 500, 120)
    expect(c.actions()).toEqual(mine)
  })

  it('R7 keeps the buttons a resting mouse shows out of the Tab order until they have the focus', async () => {
    const stops = () => {
      const all = h
        .bubbles()
        .flatMap((it) => [it, ...within(it.closest('li')!).queryAllByRole('button')])
      return all.filter((it) => it.tabIndex === 0)
    }
    await open()
    await c.focus(c.bubbleAt(1))
    await c.focus(c.composer())

    // Shift+Tab từ ô soạn phải về tin đang đọc, không vào tin tình cờ nằm dưới chuột.
    await c.hover(3)
    expect(c.actions()).toEqual(mine)
    expect(stops()).toEqual([c.bubbleAt(1)])

    const [reply, recall] = within(c.line(3)).getAllByRole('button')
    await c.focus(reply)
    expect(stops()).toEqual([c.bubbleAt(3), reply, recall])
  })

  it('R7 forgets what it was waiting for when the mouse leaves the list', async () => {
    await open()
    await c.mouse(c.line(2), 10, 80)
    await h.settle(50)

    await leave()
    await h.settle(200)

    expect(c.actions()).toEqual([])
  })

  it('R7 leaves no timer behind when the conversation is left', async () => {
    await open()
    await h.settle(60_000)
    cleanup()
    const before = vi.getTimerCount()

    await open()
    await h.settle(60_000)
    await c.mouse(c.line(2), 10, 80)
    cleanup()

    expect(vi.getTimerCount()).toBe(before)
  })

  it('R8 drops the message held by a finger when a mouse is used', async () => {
    await open()
    await touch(2, 'pointerDown')
    await h.settle(500)
    await touch(2, 'pointerUp')

    await c.hover(1)

    expect(c.actions()).toEqual(['1 Trả lời'])
  })

  it('R10 lets go of the message held by a finger once Trả lời is chosen, not of a mouse', async () => {
    await open()
    await touch(2, 'pointerDown')
    await h.settle(500)
    await touch(2, 'pointerUp')
    const button = within(c.line(2)).getByRole('button', { name: 'Trả lời' })

    // Chạm vào nút: trình duyệt đưa tiêu điểm tới nút rồi mới báo click.
    await act(async () => void fireEvent.pointerDown(button, { pointerType: 'touch' }))
    await c.focus(button)
    await c.click(button)

    expect(c.actions()).toEqual([])
    expect(document.activeElement).toBe(c.composer())

    await c.choose(2, 'Trả lời')
    expect(c.actions()).toEqual(['2 Trả lời'])
  })

  it('R9 shows no buttons for a message on its way, nor those of the one before', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await c.write('chưa đi')
    await c.hover(3)

    await c.mouse(c.bubble('chưa đi').closest('li')!, 10, 400)
    expect(c.actions()).toEqual([])
    await h.settle(80)
    expect(c.actions()).toEqual([])
  })
})

describe('2. bàn phím', () => {
  const stops = () => h.bubbles().flatMap((it) => (it.tabIndex === 0 ? [it.textContent] : []))

  it('is one tab stop, first the newest message', async () => {
    await open()
    expect(stops()).toEqual(['khoẻ'])
  })

  it('moves with the arrows, Home and End, and the stop goes along', async () => {
    await open()
    await c.focus(c.bubbleAt(3))

    await c.press(document.activeElement!, 'ArrowUp')
    expect(document.activeElement).toBe(c.bubbleAt(2))
    expect(stops()).toEqual(['khoẻ không'])
    expect(c.actions()).toEqual(['2 Trả lời'])

    await c.press(document.activeElement!, 'Home')
    expect(document.activeElement).toBe(c.bubbleAt(1))
    await c.press(document.activeElement!, 'ArrowUp')
    expect(document.activeElement).toBe(c.bubbleAt(1))
    await c.press(document.activeElement!, 'ArrowDown')
    expect(document.activeElement).toBe(c.bubbleAt(2))
    await c.press(document.activeElement!, 'End')
    expect(document.activeElement).toBe(c.bubbleAt(3))
  })

  it('keeps one stop when the message holding it leaves the window', async () => {
    server.add('c1', 'binh', 80)
    await h.start('/messages/c1')
    await c.focus(c.bubbleAt(31))
    await act(async () => c.bubbleAt(31).blur())
    for (let i = 0; i < 300; i++) server.write('c1')
    await app.signal('c1', 380)
    await h.settle()

    expect(stops()).toEqual(['c1 tin 380'])
  })

  it('does not render the list again for the pointer or the focus, however many rows', async () => {
    server.add('c1', 'binh', 40)
    server.write('c1', 'của mình', 'me')
    await h.start('/messages/c1')
    await c.hover(10)
    vi.mocked(receiptMarks).mockClear()
    vi.mocked(messageTime).mockClear()

    await c.hover(20)
    expect(new Set(vi.mocked(messageTime).mock.calls.map(([at]) => at)).size).toBe(2)
    for (let seq = 21; seq <= 40; seq++) await c.hover(seq)
    await c.focus(c.bubbleAt(41))
    await c.press(document.activeElement!, 'ArrowUp')
    await c.press(document.activeElement!, 'ArrowDown')
    await c.focus(screen.getByRole('button', { name: 'Thu hồi' }))

    expect(receiptMarks).not.toHaveBeenCalled()
    expect(c.actions()).toEqual(['41 Trả lời', '41 Thu hồi'])
  })

  it('redraws only the two rows a hover or an arrow key changes, and none for a receipt', async () => {
    server.add('c1', 'binh', 40)
    await h.start('/messages/c1')
    await c.hover(10)
    const drawn = async (act: () => Promise<unknown>) => {
      vi.mocked(messageTime).mockClear()
      await act()
      // StrictMode vẽ hai lần: đếm theo tin (mỗi tin một giờ riêng).
      return new Set(vi.mocked(messageTime).mock.calls.map(([at]) => at)).size
    }

    expect(await drawn(() => c.hover(20))).toBe(2)
    expect(await drawn(() => c.hover(20)), 'vẫn tin đó').toBe(0)

    await c.focus(c.bubbleAt(40))
    expect(await drawn(() => c.press(document.activeElement!, 'ArrowUp'))).toBe(2)

    expect(
      await drawn(() =>
        app.emit('chat.receipts', {
          conversationId: 'c1',
          receipts: [{ userId: 'binh', deliveredSeq: 40, readSeq: 0 }],
        }),
      ),
    ).toBe(0)
  })
})

describe('3. trả lời', () => {
  const bar = () => screen.queryByRole('group', { name: /^Đang trả lời/ })

  it('shows who and what above the composer and moves the focus there', async () => {
    await open()
    await c.choose(2, 'Trả lời')

    expect(screen.getByRole('group', { name: 'Đang trả lời Bình Trần' }).textContent).toContain(
      'khoẻ không',
    )
    expect(document.activeElement).toBe(c.composer())
  })

  it('says chính mình for an own message', async () => {
    await open()
    await c.choose(3, 'Trả lời')

    expect(screen.getByRole('group', { name: 'Đang trả lời chính mình' })).toBeTruthy()
  })

  it('closes with the button or Esc and keeps the typed text', async () => {
    await open()
    fireEvent.change(c.composer(), { target: { value: 'đang gõ' } })
    await c.choose(2, 'Trả lời')

    await c.click(screen.getByRole('button', { name: 'Bỏ trả lời' }))
    expect(bar()).toBeNull()
    expect(c.composer().value).toBe('đang gõ')
    expect(document.activeElement).toBe(c.composer())

    await c.choose(2, 'Trả lời')
    await c.press(c.composer(), 'Escape')
    expect(bar()).toBeNull()
    expect(c.composer().value).toBe('đang gõ')
  })

  it('sends replyToSeq, clears the bar and shows the quote on the way', async () => {
    await open()
    const answer = c.deferred<void>()
    const send = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await answer.promise
      return send(...args)
    })
    await c.choose(2, 'Trả lời')

    await c.write('ổn cả')

    expect(service.send).toHaveBeenCalledWith('c1', expect.any(String), 'ổn cả', 2)
    expect(bar()).toBeNull()
    const sending = c.bubble('ổn cả').closest('li')!
    expect(sending.querySelector('[data-caption]')!.textContent).toBe('Bạn đã trả lời Bình Trần')
    expect(within(sending).getByRole('button', { name: 'Tới tin gốc: khoẻ không' })).toBeTruthy()

    await act(async () => answer.resolve())
    await h.settle()
    expect(c.quote(4)).toBeTruthy()

    await c.write('tin thường')
    expect(service.send.mock.calls.at(-1)![3]).toBeUndefined()
    expect(c.quote(5)).toBeNull()
  })

  it('sends the same replyToSeq again with Gửi lại', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await c.choose(1, 'Trả lời')
    await c.write('hỏng')

    await c.click(screen.getByRole('button', { name: 'Gửi lại' }))
    await h.settle()

    const [first, second] = service.send.mock.calls
    expect(second).toEqual(first)
    expect(second[3]).toBe(1)
    expect(c.quote(4)).toBeTruthy()
  })
})

describe('4. trích dẫn', () => {
  it('says who answered whom', async () => {
    server.add('c1')
    server.write('c1', 'của Bình')
    server.write('c1', 'của mình', 'me')
    server.write('c1', 'a', 'me', 1)
    server.write('c1', 'b', undefined, 2)
    server.write('c1', 'c', 'me', 2)
    server.write('c1', 'd', undefined, 1)
    await h.start('/messages/c1')

    expect([3, 4, 5, 6].map(c.caption)).toEqual([
      'Bạn đã trả lời Bình Trần',
      'Bình Trần đã trả lời bạn',
      'Bạn đã trả lời chính mình',
      'Bình Trần đã trả lời chính mình',
    ])
    expect(c.quote(3)!.textContent).toBe('của Bình')
    expect(c.quote(3)!.querySelector('.line-clamp-2')).toBeTruthy()
    expect(c.caption(1)).toBeUndefined()
  })

  it('does not redraw a row when a reload brings the same quote again', async () => {
    server.add('c1')
    server.write('c1', 'gốc')
    server.write('c1', 'đáp', 'me', 1)
    // Tin cuối đứng riêng: giờ của nó còn được dòng danh sách dùng.
    server.write('c1', 'cuối')
    await h.start('/messages/c1')
    vi.mocked(messageTime).mockClear()
    service.getMessages.mockClear()

    await app.socketOpen()
    await h.settle()

    expect(service.getMessages).toHaveBeenCalled()
    const reply = server.get('c1').messages[1].sentAt
    expect(vi.mocked(messageTime).mock.calls.filter(([at]) => at === reply)).toEqual([])
  })

  it('adds no tab stop for the quote of a message on its way', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await c.choose(1, 'Trả lời')
    await c.write('hỏng')

    const waiting = c.bubble('hỏng').closest('li')!
    expect(within(waiting).getByRole('button', { name: /^Tới tin gốc/ }).tabIndex).toBe(-1)
  })

  it('is in the tab order only for the message that holds the tab stop', async () => {
    await open()
    server.write('c1', 'trả lời', 'me', 1)
    server.write('c1', 'thêm')
    await app.signal('c1', 5)
    expect(c.quote(4)!.tabIndex).toBe(-1)

    await c.focus(c.bubbleAt(4))
    expect(c.quote(4)!.tabIndex).toBe(0)
  })
})

/** c1 có `count` tin của Bình; các tin cuối trả lời những tin trong `replies`. */
async function long(count: number, ...replies: number[]) {
  server.add('c1', 'binh', count)
  for (const seq of replies) server.write('c1', `đáp ${seq}`, undefined, seq)
  server.get('c1').read = count + replies.length
  await h.start('/messages/c1')
}
const seqs = () => h.bubbles().map((it) => Number(it.dataset.seq))
const range = (from: number, to: number) =>
  Array.from({ length: to - from + 1 }, (_, i) => from + i)
const arrived = (seq: number) => {
  expect(document.activeElement).toBe(c.bubbleAt(seq))
  expect(c.bubbleAt(seq).hasAttribute('data-marked')).toBe(true)
}
const asked = () => service.getMessages.mock.calls.map(([, params]) => params)
const down = async () => {
  await h.scrollTo('bottom')
  await h.settle()
}

describe('4b. tới tin gốc', () => {
  it('brings a loaded original into view, focuses and marks it, then unmarks', async () => {
    await long(20, 3)
    service.getMessages.mockClear()

    await c.click(c.quote(21)!)

    arrived(3)
    expect(service.getMessages).not.toHaveBeenCalled()
    await h.settle(2_000)
    expect(c.bubbleAt(3).hasAttribute('data-marked')).toBe(false)
  })

  it('loads one page around an original that is not loaded and replaces the window', async () => {
    await long(500, 3)
    service.getMessages.mockClear()

    await c.click(c.quote(501)!)
    await h.settle()

    expect(asked()).toEqual([{ around: 3 }])
    expect(seqs()).toEqual(range(1, 50))
    arrived(3)
    expect(c.newest()!.textContent).toBe('Tới tin mới nhất')
  })

  it('says Tin nhắn mới only when there are new ones', async () => {
    await long(500, 3)
    await c.click(c.quote(501)!)
    await h.settle()

    server.write('c1', 'mới')
    await app.signal('c1', 502)
    await h.settle()

    expect(c.newest()!.textContent).toBe('Tin nhắn mới')
    expect(seqs()).toEqual(range(1, 50))
  })

  it('appends page by page near the lower edge, without gap, jump or duplicate', async () => {
    await long(180, 3)
    await c.click(c.quote(181)!)
    await h.settle()
    service.getMessages.mockClear()

    await down()
    expect(asked()).toEqual([{ after: 50 }])
    expect(seqs()).toEqual(range(1, 100))
    expect(c.scroll().scrollTop, 'chỗ đang đọc bị dịch').toBe(700)

    await down()
    await down()
    await down()
    expect(seqs()).toEqual(range(1, 181))
    expect(c.scroll().scrollTop).toBe(700)
    expect(c.newest()).toBeNull()

    // Cửa sổ đã tới cuối: từ đây lại đi theo tin mới.
    await h.scrollTo('bottom')
    c.scroll().scrollTop = 700
    server.write('c1', 'mới')
    await app.signal('c1', 182)
    await h.settle()
    expect(seqs().at(-1)).toBe(182)
    expect(c.scroll().scrollTop).toBe(1000)
  })

  it('goes straight to the newest messages with the button', async () => {
    await long(500, 3)
    await c.click(c.quote(501)!)
    await h.settle()

    await c.click(c.newest()!)
    await h.settle()

    expect(seqs()).toEqual(range(452, 501))
    expect(c.scroll().scrollTop).toBe(c.scroll().scrollHeight)
    expect(c.newest()).toBeNull()
    expect(document.activeElement).not.toBe(document.body)
  })

  it('takes the second click when its answer comes first', async () => {
    await long(500, 3, 200)
    const first = c.deferred<MessagePage>()
    const early = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(first.promise)

    await c.click(c.quote(501)!)
    await c.click(c.quote(502)!)
    await h.settle()
    await act(async () => first.resolve(early))
    await h.settle()

    expect(seqs()).toEqual(range(175, 224))
    arrived(200)
  })

  it('is not undone by the first answer when the second target was loaded', async () => {
    await long(500, 3, 480)
    const first = c.deferred<MessagePage>()
    const early = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(first.promise)

    await c.click(c.quote(501)!)
    await c.click(c.quote(502)!)
    await act(async () => first.resolve(early))
    await h.settle()

    expect(seqs()).toEqual(range(453, 502))
    arrived(480)
  })

  it('does not mix windows when a new message comes meanwhile', async () => {
    await long(500, 3)
    const jump = c.deferred<MessagePage>()
    const found = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(jump.promise)
    await c.click(c.quote(501)!)

    server.write('c1', 'mới')
    await app.signal('c1', 502)
    await h.settle()
    await act(async () => jump.resolve(found))
    await h.settle()

    expect(seqs()).toEqual(range(1, 50))
    arrived(3)
    expect(c.newest()!.textContent).toBe('Tin nhắn mới')
  })

  it('still arrives when the socket reconnects meanwhile', async () => {
    await long(500, 3)
    const jump = c.deferred<MessagePage>()
    const found = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(jump.promise)
    await c.click(c.quote(501)!)

    await app.socketOpen()
    await h.settle()
    await act(async () => jump.resolve(found))
    await h.settle()

    expect(seqs()).toEqual(range(1, 50))
    arrived(3)
  })

  it('is not undone by an own message stored meanwhile, far ahead of the window', async () => {
    await long(500, 3)
    const jump = c.deferred<MessagePage>()
    const found = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(jump.promise)
    await c.click(c.quote(501)!)

    for (let i = 0; i < 200; i++) server.write('c1')
    await c.write('của tôi')
    await act(async () => jump.resolve(found))
    await h.settle()

    expect(seqs()).toEqual(range(1, 50))
    arrived(3)
  })

  it('is dropped when one goes to the newest messages meanwhile', async () => {
    await long(500, 3)
    await h.scrollTo('old')
    server.write('c1')
    await app.signal('c1', 502)
    await h.settle()
    const jump = c.deferred<MessagePage>()
    const found = server.page('c1', { around: 3 })
    service.getMessages.mockReturnValueOnce(jump.promise)

    await c.click(c.quote(501)!)
    await c.click(c.newest()!)
    await h.settle()
    await act(async () => jump.resolve(found))
    await h.settle()

    expect(seqs().at(-1)).toBe(502)
    expect(seqs()[0]).toBe(452)
  })

  it('does not ask a failed next page again on every scroll, only with Thử lại', async () => {
    await long(180, 3)
    await c.click(c.quote(181)!)
    await h.settle()
    service.getMessages.mockClear()
    service.getMessages.mockRejectedValueOnce({ status: 500 })

    await down()
    await down()
    expect(asked()).toEqual([{ after: 50 }])
    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')

    await c.click(screen.getByRole('button', { name: 'Thử lại' }))
    await h.settle()
    expect(seqs()).toEqual(range(1, 100))
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('says it could not load, keeps the window, and tries the jump again', async () => {
    await long(500, 3)
    service.getMessages.mockRejectedValueOnce({ status: 500 })

    await c.click(c.quote(501)!)
    await h.settle()

    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được')
    expect(seqs()).toEqual(range(452, 501))
    expect(document.activeElement).not.toBe(document.body)

    await c.click(screen.getByRole('button', { name: 'Thử lại' }))
    await h.settle()
    expect(seqs()).toEqual(range(1, 50))
    arrived(3)
  })
})
