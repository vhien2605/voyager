import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { Person } from '@/types/api'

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
    createGroup: vi.fn(),
    rename: vi.fn(),
    addMembers: vi.fn(),
    removeMember: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({
  socialService: { getRequests: vi.fn(), getConnections: vi.fn() },
}))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))

const service = vi.mocked(messageService)
const social = vi.mocked(socialService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>

const friend = (userId: string, displayName: string, username = userId): Person => ({
  userId,
  username,
  displayName,
  avatar: { url512: null, url128: null },
  relationship: 'FRIENDS',
})
let friends: Person[]

/** Câu có tên đứng riêng bằng ký tự cách ly hướng chữ; test so phần đọc được. */
const plain = (text: string | null | undefined) => (text ?? '').replace(/[\u2068\u2069]/g, '')
const click = async (element: Element) => {
  await act(async () => void fireEvent.click(element))
  await h.settle()
}
const type = (element: Element, value: string) => fireEvent.change(element, { target: { value } })
const button = (name: string | RegExp, scope: HTMLElement = document.body) =>
  within(scope).getByRole('button', { name })
const dialog = () => screen.getByRole('dialog')
const locked = (element: Element) => element.getAttribute('aria-disabled') === 'true'
const panel = () => screen.getByRole('complementary', { name: 'Thông tin' })
const scroll = () => screen.getByTestId('scroll')
const composer = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Tin nhắn' })
// Truy vấn theo role trên vài chục dòng trong jsdom chậm tới vài giây: lấy thẳng phần tử.
const boxes = () => [...dialog().querySelectorAll<HTMLInputElement>('input[type=checkbox]')]
const box = (name: string) => within(dialog()).getByRole('checkbox', { name: new RegExp(name) })
const search = () => within(dialog()).getByRole('searchbox', { name: 'Tìm bạn bè' })
const nameInput = () => within(dialog()).getByRole('textbox', { name: 'Tên nhóm' })
const chips = () =>
  within(dialog())
    .queryAllByRole('button', { name: /^Bỏ / })
    .map((it) => it.getAttribute('aria-label'))
const systemLines = () =>
  [...scroll().querySelectorAll('[data-system]')].map((it) => plain(it.textContent))
const sentIds = () => service.createGroup.mock.calls.map((it) => it[0])

async function openCreate() {
  await h.start('/messages')
  await click(button('Tạo nhóm'))
}
/** Tên và hai người: đủ để tạo. */
async function fill(name = 'Đà Nẵng') {
  type(nameInput(), name)
  await click(box('Bình'))
  await click(box('Chi'))
}
const submit = () => click(button('Tạo nhóm', dialog()))

async function openGroup(id = 'g1') {
  const view = await h.start(`/messages/${id}`)
  return view
}
async function openInfo() {
  await click(button('Thông tin cuộc trò chuyện'))
}
const memberRow = (name: string) => within(panel()).getByText(name).closest('li')!

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  server = h.fakeServer(service)
  app = h.fakeApp(vi.mocked(realtimeService), vi.mocked(notificationService), social)
  friends = [
    friend('binh', 'Bình Trần', 'btran'),
    friend('chi', 'Chi Lê', 'kem_dau'),
    friend('dung', 'Đặng Dũng', 'dung.d'),
  ]
  social.getConnections.mockImplementation(async (_, __, page) => ({
    items: friends.slice(page * 20, page * 20 + 20),
    total: friends.length,
  }))
  server.add('c1', 'binh', 1)
})
afterEach(() => {
  cleanup()
  vi.useRealTimers()
})

describe('tạo nhóm (brief 1)', () => {
  it('is offered next to the title and on the page without any conversation', async () => {
    await h.start('/messages')
    const heading = screen.getByRole('heading', { name: 'Tin nhắn' })
    expect(within(heading.parentElement!).getByRole('button', { name: 'Tạo nhóm' })).toBeTruthy()
    cleanup()

    server = h.fakeServer(service)
    await openCreate()
    expect(within(dialog()).getByRole('heading', { name: 'Tạo nhóm' })).toBeTruthy()
  })

  it('takes every page of friends and searches name and username without accents or case', async () => {
    friends = [
      ...Array.from({ length: 41 }, (_, i) => friend(`p${i}`, `Người ${i}`, `user_${i}`)),
      ...friends,
    ]
    await openCreate()

    expect(social.getConnections.mock.calls.map((it) => it.slice(0, 3))).toEqual(
      expect.arrayContaining([
        ['me', 'friends', 0],
        ['me', 'friends', 1],
        ['me', 'friends', 2],
      ]),
    )
    expect(boxes()).toHaveLength(44)

    type(search(), 'DANG dung')
    expect(boxes()).toHaveLength(1)
    expect(box('Đặng Dũng')).toBeTruthy()
    type(search(), '@KEM_')
    expect(boxes()).toHaveLength(1)
    expect(box('Chi Lê')).toBeTruthy()
    type(search(), 'không có ai')
    expect(boxes()).toHaveLength(0)
    expect(within(dialog()).getByText('Không tìm thấy người bạn nào.')).toBeTruthy()
  })

  it('keeps the chosen people as chips that can be taken off, with their count', async () => {
    await openCreate()
    await click(box('Bình'))
    await click(box('Chi'))
    type(search(), 'dung')

    expect(chips()).toEqual(['Bỏ Bình Trần', 'Bỏ Chi Lê'])
    expect(within(dialog()).getByText('Đã chọn 2/49')).toBeTruthy()

    await click(button('Bỏ Bình Trần', dialog()))
    expect(chips()).toEqual(['Bỏ Chi Lê'])
    expect(within(dialog()).getByText('Đã chọn 1/49')).toBeTruthy()
  })

  it.each([
    ['', 2, true],
    ['   ', 2, true],
    ['\u200b', 2, true],
    ['a\u0007b', 2, true],
    ['x'.repeat(51), 2, true],
    ['x'.repeat(50), 2, false],
    ['😀'.repeat(50), 2, false],
    ['Đà Nẵng', 1, true],
    ['Đà Nẵng', 2, false],
  ])('locks the button until it is valid (%j, %i người)', async (name, people, off) => {
    await openCreate()
    type(nameInput(), name)
    for (const it of boxes().slice(0, people)) await click(it)

    expect(locked(button('Tạo nhóm', dialog()))).toBe(off)
    await submit()
    expect(service.createGroup).toHaveBeenCalledTimes(off ? 0 : 1)
  })

  // 49 lần bấm trên 50 dòng: một mình hết hơn 3 giây, chạy cùng cả bộ test thì quá 5 giây.
  it('stops at 49 chosen people', { timeout: 30_000 }, async () => {
    friends = Array.from({ length: 50 }, (_, i) => friend(`p${i}`, `Người ${i}`))
    await openCreate()
    for (const it of boxes().slice(0, 49)) fireEvent.click(it)

    expect(boxes()[49].disabled).toBe(true)
    expect(boxes()[0].disabled).toBe(false)
    expect(within(dialog()).getByText('Đã chọn 49/49')).toBeTruthy()
  })

  it('keeps what was typed and the same request id when a try fails', async () => {
    service.createGroup.mockRejectedValueOnce({ status: 0 }).mockRejectedValueOnce({ status: 503 })
    await openCreate()
    await fill('  Đà Nẵng ')
    await submit()

    expect(within(dialog()).getByRole('alert').textContent).toContain('Chưa tạo được nhóm')
    expect((nameInput() as HTMLInputElement).value).toBe('  Đà Nẵng ')
    expect(chips()).toHaveLength(2)

    await submit()
    await submit()

    expect(service.createGroup).toHaveBeenCalledTimes(3)
    expect(new Set(sentIds()).size).toBe(1)
    expect(sentIds()[0]).toMatch(/^[0-9a-f-]{36}$/)
    expect(service.createGroup.mock.calls[0].slice(1)).toEqual(['Đà Nẵng', ['binh', 'chi']])
  })

  it('uses a new request id when the name or the people changed', async () => {
    service.createGroup.mockRejectedValue({ status: 503 })
    await openCreate()
    await fill()
    await submit()
    type(nameInput(), 'Huế')
    await submit()
    await click(box('Dũng'))
    await submit()
    await submit()

    const ids = sentIds()
    expect(new Set(ids.slice(0, 3)).size).toBe(3)
    expect(ids[3]).toBe(ids[2])
  })

  it('names the people who are not friends any more', async () => {
    service.createGroup.mockRejectedValue({
      status: 403,
      code: 'NOT_MESSAGEABLE',
      userIds: ['chi', 'binh'],
    })
    await openCreate()
    await fill()
    await submit()

    expect(plain(within(dialog()).getByRole('alert').textContent)).toContain(
      'Bình Trần, Chi Lê không còn là bạn bè của bạn.',
    )
    expect(chips()).toHaveLength(2)
  })

  it('does not send twice while the first try is on its way', async () => {
    service.createGroup.mockReturnValue(new Promise(() => {}))
    await openCreate()
    await fill()
    await submit()
    await submit()

    expect(service.createGroup).toHaveBeenCalledTimes(1)
  })

  it('opens the new group with the focus in the composer', async () => {
    await openCreate()
    await fill()
    await submit()
    await h.settle()

    expect(h.router.pathname).toBe('/messages/g-new')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(composer())
    expect(plain(h.row('Đà Nẵng').textContent)).toContain('Bạn đã tạo nhóm “Đà Nẵng”')
  })

  it('gives the focus back to the button when closed, and says when there are no friends', async () => {
    friends = []
    await h.start('/messages')
    button('Tạo nhóm').focus()
    await click(button('Tạo nhóm'))

    expect(within(dialog()).getByText(/Bạn chưa có người bạn nào/)).toBeTruthy()
    await click(button('Huỷ', dialog()))
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(button('Tạo nhóm'))
  })

  it('offers to load the friends again when that fails', async () => {
    const answer = social.getConnections.getMockImplementation()!
    social.getConnections.mockRejectedValue({ status: 0 })
    await openCreate()
    expect(within(dialog()).getByRole('alert').textContent).toContain('Chưa tải được')

    social.getConnections.mockImplementation(answer)
    await click(button('Thử lại', dialog()))

    expect(boxes()).toHaveLength(3)
    expect(within(dialog()).queryByRole('alert')).toBeNull()
  })
})

describe('hộp tạo nhóm khi trang đổi dạng', () => {
  const kept = (input: HTMLElement) => {
    expect((input as HTMLInputElement).value).toBe('Đà Nẵng')
    expect(input.isConnected).toBe(true)
    expect(document.activeElement).toBe(input)
  }

  it('keeps the text and the focus when the list turns out to be empty', async () => {
    let answer!: () => void
    const found = { items: [], people: [], nextCursor: null }
    service.getConversations.mockReturnValue(new Promise((done) => (answer = () => done(found))))
    await openCreate()
    type(nameInput(), 'Đà Nẵng')
    const input = nameInput()
    input.focus()

    await act(async () => answer())
    await h.settle()

    expect(screen.getByText(/Bạn chưa có cuộc trò chuyện nào/)).toBeTruthy()
    kept(input)
  })

  it('keeps them when the first conversation arrives', async () => {
    server = h.fakeServer(service)
    await openCreate()
    type(nameInput(), 'Đà Nẵng')
    const input = nameInput()
    input.focus()

    server.add('c1', 'binh', 0)
    server.write('c1')
    await app.signal('c1', 1)
    await h.settle()

    expect(screen.queryByText(/Bạn chưa có cuộc trò chuyện nào/)).toBeNull()
    kept(input)
  })
})

describe('dòng của nhóm ở danh sách (brief 2)', () => {
  const line = () => plain(h.row('Đà Nẵng').textContent)

  it('shows the name, two pictures and the name of the sender', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'])
    server.write('g1', 'chào', 'binh')
    await h.start('/messages')

    expect(line()).toContain('Bình Trần: chào')
    expect(h.row('Đà Nẵng').querySelector('[data-faces]')!.textContent).toBe('BC')
    server.write('g1', 'chào nha', 'me')
    await app.signal('g1', 3)
    await h.settle()

    expect(line()).toContain('Bạn: chào nha')
  })

  it('redraws the pictures when the members of a group that is not open change', async () => {
    const group = server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi', 'dung'])
    await h.start('/messages')
    group.group!.members = group.group!.members.filter((it) => it.userId !== 'binh')

    await app.emit('chat.conversation', { conversationId: 'g1' })
    await h.settle()

    expect(h.row('Đà Nẵng').querySelector('[data-faces]')!.textContent).toBe('CD')
  })

  it('draws the pictures from the list itself and asks for no conversation', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['dung', 'chi', 'binh'])
    server.write('g1', 'chào', 'binh')
    await h.start('/messages')
    await h.settle(1000)

    expect(h.row('Đà Nẵng').querySelector('[data-faces]')!.textContent).toBe('DC')
    expect(service.getConversation).not.toHaveBeenCalled()
  })

  it('writes a System line as a sentence without prefix', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'], 'binh')
    await h.start('/messages')

    expect(line()).toContain('Bình Trần đã tạo nhóm “Đà Nẵng”')
    expect(line()).not.toContain('Bình:')
  })

  it('uses the sentence in the short notice and the chat read aloud', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'])
    await h.start('/messages')
    server.system('g1', 'binh', { action: 'ADDED', userIds: ['dung'], count: 1 })
    await app.signal('g1', 2)
    await h.settle()

    expect(plain(h.notice()!.getAttribute('aria-label'))).toBe(
      'Tin mới từ Đà Nẵng: Bình Trần đã thêm Dũng Phạm',
    )
    server.write('g1', 'hi', 'chi')
    await app.signal('g1', 3)
    await h.settle()
    expect(plain(h.notice()!.getAttribute('aria-label'))).toBe('Tin mới từ Đà Nẵng: Chi Lê: hi')

    await click(h.row('Đà Nẵng'))
    server.system('g1', 'binh', { action: 'LEFT' })
    await app.signal('g1', 4)
    await h.settle()
    expect(
      plain(
        screen
          .getAllByRole('status')
          .map((it) => it.textContent)
          .join(),
      ),
    ).toContain('Bình Trần đã rời nhóm')
  })
})

describe('khung chat của nhóm (brief 3)', () => {
  beforeEach(() => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'])
  })
  const senders = () => [...scroll().querySelectorAll('[data-sender]')].map((it) => it.textContent)

  it('has the name and the number of members in the header', async () => {
    await openGroup()

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Đà Nẵng')
    expect(screen.getByText('3 thành viên')).toBeTruthy()
    expect(document.title).toContain('Đà Nẵng')
  })

  it('names the sender once above each run and shows whose picture it is', async () => {
    server.write('g1', 'một', 'binh')
    server.write('g1', 'hai', 'binh')
    server.write('g1', 'ba', 'chi')
    server.write('g1', 'bốn', 'me')
    server.write('g1', 'năm', 'chi')
    await openGroup()

    expect(senders()).toEqual(['Bình Trần', 'Chi Lê', 'Chi Lê'])
    const first = scroll().querySelector('[data-seq="2"]')!.closest('li')!
    expect(first.querySelector('[data-sender]')!.textContent).toBe('Bình Trần')
    // Ảnh đại diện ở tin cuối của loạt, và đúng người.
    const pictures = [...scroll().querySelectorAll('[data-avatar]')].map((it) => it.textContent)
    expect(pictures).toEqual(['B', 'C', 'C'])
    expect(scroll().querySelector('[data-seq="4"]')!.closest('li')!.textContent).toContain('Chi Lê')
  })

  it('writes a System line small in the middle, without bubble or buttons', async () => {
    server.write('g1', 'một', 'binh')
    server.system('g1', 'binh', { action: 'RENAMED', name: 'Huế' })
    server.write('g1', 'hai', 'binh')
    await openGroup()

    expect(systemLines()).toEqual([
      'Bạn đã tạo nhóm “Đà Nẵng”',
      'Bình Trần đã đổi tên nhóm thành “Huế”',
    ])
    expect(h.texts()).toEqual(['một', 'hai'])
    // Dòng hệ thống cắt loạt tin: tin sau nó lại có tên.
    expect(senders()).toEqual(['Bình Trần', 'Bình Trần'])
    const system = scroll().querySelector<HTMLElement>('[data-system]')!.closest('li')!
    await act(async () => void fireEvent.pointerOver(system, { pointerType: 'mouse', clientX: 5 }))
    await h.settle(200)
    expect(within(system).queryAllByRole('button')).toHaveLength(0)
    expect(system.querySelector('[data-avatar]')).toBeNull()
  })

  it('keeps the Tab stop on the newest message when a System line comes last', async () => {
    server.write('g1', 'một', 'binh')
    server.system('g1', 'binh', { action: 'LEFT' })
    await openGroup()

    const stops = [...scroll().querySelectorAll<HTMLElement>('[data-seq][tabindex="0"]')]
    expect(stops.map((it) => it.textContent)).toEqual(['một'])
  })

  it('says delivered as soon as one person has it, and shows who has seen it', async () => {
    server.write('g1', 'của tôi', 'me')
    server.get('g1').group!.members[1].delivered = 2
    await openGroup()
    const mine = () => scroll().querySelector('[data-seq="2"]')!.closest('li')!

    expect(mine().textContent).toContain('Đã nhận')

    server.system('g1', 'me', { action: 'ADDED', userIds: ['dung'], count: 1 })
    server.get('g1').group!.members.push({ userId: 'dung', role: 'MEMBER', read: 0, delivered: 0 })
    await app.signal('g1', 3)
    await h.settle()
    // Dòng hệ thống không lấy chữ trạng thái của tin mình.
    expect(mine().textContent).toContain('Đã nhận')

    await app.emit('chat.receipts', {
      conversationId: 'g1',
      receipts: [
        { userId: 'binh', deliveredSeq: 3, readSeq: 3 },
        { userId: 'chi', deliveredSeq: 2, readSeq: 2 },
      ],
    })
    // Người mới chưa mở nhóm thì không hiện là đã xem.
    const seen = [...scroll().querySelectorAll('.sr-only')]
      .map((it) => it.textContent)
      .filter((it) => it?.startsWith('Đã xem'))
    expect(seen).toEqual(['Đã xem: Chi Lê', 'Đã xem: Bình Trần'])
  })

  it('quotes and names a person who has left', async () => {
    server.write('g1', 'gốc', 'chi')
    server.write('g1', 'đáp', 'binh', 2)
    server.expel('g1', 'chi')
    await openGroup()

    expect(screen.getByText('2 thành viên')).toBeTruthy()
    expect(plain(scroll().querySelector('[data-caption]')!.textContent)).toBe(
      'Bình Trần đã trả lời Chi Lê',
    )
    expect(scroll().querySelector('[data-seq="2"]')!.closest('li')!.textContent).toContain('Chi Lê')
  })
})

describe('bảng thông tin của nhóm (brief 4)', () => {
  it('lists members, marks the Group admin, dots online friends, links profiles', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'], 'binh')
    await openGroup()
    await app.emit('presence.snapshot', { known: true, online: ['chi'] })
    await openInfo()

    expect(within(memberRow('Bình Trần')).getByText('Quản trị viên nhóm')).toBeTruthy()
    expect(within(panel()).getAllByText('Quản trị viên nhóm')).toHaveLength(1)
    expect(within(memberRow('Chi Lê')).getByRole('img', { name: 'Đang online' })).toBeTruthy()
    expect(within(memberRow('Bình Trần')).queryByRole('img', { name: 'Đang online' })).toBeNull()
    expect(within(memberRow('Chi Lê')).getByRole('link').getAttribute('href')).toBe('/u/chi')
  })

  it('gives a plain member only add and leave', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'], 'binh')
    await openGroup()
    await openInfo()

    expect(button('Thêm người', panel())).toBeTruthy()
    expect(button('Rời nhóm', panel())).toBeTruthy()
    expect(within(panel()).queryByRole('button', { name: 'Đổi tên' })).toBeNull()
    expect(within(panel()).queryByRole('button', { name: /^Xoá / })).toBeNull()
  })

  it('gives the Group admin rename and removal of the others', async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'])
    await openGroup()
    await openInfo()

    expect(button('Đổi tên', panel())).toBeTruthy()
    expect(
      within(panel())
        .getAllByRole('button', { name: /^Xoá .* khỏi nhóm$/ })
        .map((it) => it.getAttribute('aria-label')),
    ).toEqual(['Xoá Bình Trần khỏi nhóm', 'Xoá Chi Lê khỏi nhóm'])
  })

  it('gives a direct conversation none of them', async () => {
    await h.start('/messages/c1')
    await openInfo()

    expect(within(panel()).queryByRole('button', { name: 'Thêm người' })).toBeNull()
    expect(within(panel()).queryByRole('button', { name: 'Rời nhóm' })).toBeNull()
    expect(within(panel()).queryByText('Quản trị viên nhóm')).toBeNull()
  })
})

describe('thêm người (brief 5)', () => {
  beforeEach(async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'], 'binh')
    await openGroup()
    await openInfo()
    await click(button('Thêm người', panel()))
  })

  it('offers the friends who are not in yet and warns about old messages before the button', async () => {
    expect(boxes()).toHaveLength(1)
    const warning = within(dialog()).getByText(
      'Người mới sẽ đọc được toàn bộ tin nhắn cũ của nhóm.',
    )
    const add = button('Thêm', dialog())
    expect(warning.compareDocumentPosition(add) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(locked(add)).toBe(true)
  })

  it('adds them and shows the System line at once', async () => {
    await click(box('Dũng'))
    await click(button('Thêm', dialog()))

    expect(service.addMembers).toHaveBeenCalledWith('g1', ['dung'])
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByText('4 thành viên')).toBeTruthy()
    expect(systemLines().at(-1)).toBe('Bạn đã thêm Dũng Phạm')
  })

  it.each([
    [{ status: 403, code: 'NOT_MESSAGEABLE', userIds: ['dung'] }, 'Đặng Dũng không còn là bạn bè'],
    [{ status: 409, code: 'ALREADY_MEMBER', userIds: ['dung'] }, 'Đặng Dũng đã ở trong nhóm'],
    [{ status: 409, code: 'GROUP_FULL' }, 'Nhóm không còn đủ chỗ'],
    [{ status: 503 }, 'Chưa thêm được'],
  ])('says why it was refused (%j)', async (error, words) => {
    service.addMembers.mockRejectedValueOnce(error)
    await click(box('Dũng'))
    await click(button('Thêm', dialog()))

    expect(plain(within(dialog()).getByRole('alert').textContent)).toContain(words)
    expect(chips()).toHaveLength(1)
  })
})

describe('rời và xoá (brief 6)', () => {
  const setup = async (others: string[], admin = 'me') => {
    server.addGroup('g1', 'Đà Nẵng', others, admin)
    await openGroup()
    await openInfo()
  }

  it('asks first and tells the Group admin who takes over', async () => {
    await setup(['binh', 'chi'])
    await click(button('Rời nhóm', panel()))

    expect(plain(dialog().textContent)).toContain('Bình Trần sẽ là quản trị viên nhóm mới.')
    await click(button('Huỷ', dialog()))
    expect(service.removeMember).not.toHaveBeenCalled()
    expect(h.router.pathname).toBe('/messages/g1')

    await click(button('Rời nhóm', panel()))
    await click(button('Rời nhóm', dialog()))
    expect(service.removeMember).toHaveBeenCalledWith('g1', 'me')
  })

  it('says nothing about a new admin to a plain member', async () => {
    await setup(['binh', 'chi'], 'binh')
    await click(button('Rời nhóm', panel()))

    expect(dialog().textContent).not.toContain('quản trị viên nhóm mới')
    expect(dialog().textContent).not.toContain('bị xoá')
  })

  it('tells the last one that the group, its messages and pictures are deleted', async () => {
    await setup([])
    await click(button('Rời nhóm', panel()))

    expect(dialog().textContent).toContain('nhóm, tin nhắn và ảnh của nhóm sẽ bị xoá')
    expect(dialog().textContent).not.toContain('quản trị viên nhóm mới')
  })

  it('leaves to the list with a sentence, and the row goes', async () => {
    await setup(['binh', 'chi'])
    await click(button('Rời nhóm', panel()))
    await click(button('Rời nhóm', dialog()))

    expect(h.router.pathname).toBe('/messages')
    expect(plain(screen.getByText(/Bạn đã rời nhóm/).textContent)).toBe(
      'Bạn đã rời nhóm “Đà Nẵng”.',
    )
    expect(
      h
        .rows()
        .map((it) => it.textContent)
        .join(),
    ).not.toContain('Đà Nẵng')
    expect(document.activeElement).toBe(screen.getByText(/Bạn đã rời nhóm/))
  })

  it('asks before removing, and the line appears at once', async () => {
    await setup(['binh', 'chi'])
    await click(button('Xoá Bình Trần khỏi nhóm', panel()))
    expect(plain(dialog().textContent)).toContain('Xoá Bình Trần khỏi nhóm?')
    expect(service.removeMember).not.toHaveBeenCalled()

    await click(button('Xoá khỏi nhóm', dialog()))

    expect(service.removeMember).toHaveBeenCalledWith('g1', 'binh')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByText('2 thành viên')).toBeTruthy()
    expect(systemLines().at(-1)).toBe('Bạn đã xoá Bình Trần khỏi nhóm')
    expect(document.activeElement).toBe(panel())
  })

  it('keeps the dialog with a sentence when leaving or removing fails', async () => {
    await setup(['binh', 'chi'])
    service.removeMember.mockRejectedValueOnce({ status: 0 })
    await click(button('Rời nhóm', panel()))
    await click(button('Rời nhóm', dialog()))

    expect(within(dialog()).getByRole('alert').textContent).toContain('Chưa làm được')
    expect(h.router.pathname).toBe('/messages/g1')
  })
})

describe('bị đưa ra khỏi nhóm (brief 7)', () => {
  beforeEach(() => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'], 'binh')
  })
  const changed = () => app.emit('chat.conversation', { conversationId: 'g1' })
  const inList = () =>
    h
      .rows()
      .map((it) => it.textContent)
      .join()

  it.each([
    ['bị xoá', 'binh'],
    ['rời ở tab khác', 'me'],
  ])('goes to the list within 2 seconds with a sentence (%s)', async (_, actor) => {
    await openGroup()
    server.expel('g1', 'me', actor)
    await changed()
    await h.settle(2000)

    expect(h.router.pathname).toBe('/messages')
    expect(plain(screen.getByText(/không còn ở trong nhóm/).textContent)).toBe(
      'Bạn không còn ở trong nhóm “Đà Nẵng”.',
    )
    expect(inList()).not.toContain('Đà Nẵng')
  })

  it('takes the row away when the group is not open', async () => {
    await h.start('/messages/c1')
    expect(inList()).toContain('Đà Nẵng')
    server.expel('g1', 'me', 'binh')
    await changed()
    await h.settle()

    expect(inList()).not.toContain('Đà Nẵng')
    expect(h.router.pathname).toBe('/messages/c1')
  })

  it('does not bring the row back with a list answer asked before', async () => {
    await h.start('/messages/c1')
    const old = server.list()
    let answer!: (value: typeof old) => void
    service.getConversations.mockReturnValueOnce(new Promise((done) => (answer = done)))
    await app.socketOpen()
    server.expel('g1', 'me', 'binh')
    await changed()
    await h.settle()
    await act(async () => answer(old))
    await h.settle()

    expect(inList()).not.toContain('Đà Nẵng')
  })

  it('keeps the old page for a link to a group one is not in', async () => {
    server.expel('g1', 'me', 'binh')
    await openGroup()

    expect(screen.getByText('Không có cuộc trò chuyện này')).toBeTruthy()
    expect(h.router.pathname).toBe('/messages/g1')
  })
})

describe('đổi tên (brief 8)', () => {
  beforeEach(async () => {
    server.addGroup('g1', 'Đà Nẵng', ['binh', 'chi'])
    await openGroup()
    await openInfo()
    await click(button('Đổi tên', panel()))
  })
  const save = () => click(button('Lưu', dialog()))

  it('sends the version it was opened with and shows the new name everywhere', async () => {
    expect((nameInput() as HTMLInputElement).value).toBe('Đà Nẵng')
    type(nameInput(), '  Huế ')
    await save()

    expect(service.rename).toHaveBeenCalledWith('g1', 'Huế', 0)
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Huế')
    expect(h.row('Huế')).toBeTruthy()
  })

  it('locks the button for a name that is not valid', async () => {
    type(nameInput(), '   ')
    expect(locked(button('Lưu', dialog()))).toBe(true)
  })

  it('says somebody changed the name, shows it and keeps what was typed', async () => {
    server.rename('g1', 'Của Bình', 'binh')
    // Tín hiệu tới trong lúc đang gõ không được lặng lẽ đổi phiên bản gửi đi.
    await app.emit('chat.conversation', { conversationId: 'g1' })
    await h.settle()
    type(nameInput(), 'Của tôi')
    await save()

    expect(service.rename).toHaveBeenLastCalledWith('g1', 'Của tôi', 0)
    expect(plain(within(dialog()).getByRole('alert').textContent)).toContain(
      'Có người vừa đổi tên nhóm thành “Của Bình”.',
    )
    expect((nameInput() as HTMLInputElement).value).toBe('Của tôi')

    await save()
    expect(service.rename).toHaveBeenLastCalledWith('g1', 'Của tôi', 1)
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Của tôi')
  })

  it('keeps the dialog when the save fails', async () => {
    service.rename.mockRejectedValueOnce({ status: 0 })
    type(nameInput(), 'Huế')
    await save()

    expect(within(dialog()).getByRole('alert').textContent).toContain('Chưa đổi được')
  })

  it('takes the new name into the list of a group that is not open', async () => {
    await click(button('Huỷ', dialog()))
    await h.navigateTo('/messages/c1')
    server.rename('g1', 'Huế', 'binh')
    await app.emit('chat.conversation', { conversationId: 'g1' })
    await h.settle()

    expect(h.row('Huế')).toBeTruthy()
  })
})
