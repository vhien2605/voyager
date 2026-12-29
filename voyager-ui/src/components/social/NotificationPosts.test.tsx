import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationBell } from '@/components/social/NotificationBell'
import { NotificationNotice } from '@/components/social/NotificationNotice'
import { AuthContext } from '@/contexts/authContext'
import { ChatContext } from '@/contexts/chatContext'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { NotificationsPage } from '@/pages/Notifications/NotificationsPage'
import { notificationService } from '@/services/notificationService'
import { realtimeService, type RealtimeHandlers } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { NotificationItem, NotificationKind } from '@/types/api'

vi.mock('@/services/notificationService', () => ({
  notificationService: {
    getPage: vi.fn(),
    getUnreadCount: vi.fn(),
    read: vi.fn(),
    readAll: vi.fn(),
  },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
const api = vi.mocked(notificationService)
let server: RealtimeHandlers

const person = (name: string) => ({
  userId: name,
  username: name.toLowerCase(),
  displayName: name,
  avatar: { url512: null, url128: null },
})
const item = (
  id: number,
  kind: NotificationKind,
  over: Partial<NotificationItem> = {},
): NotificationItem => ({
  id,
  kind,
  createdAt: new Date().toISOString(),
  read: false,
  people: [person('An')],
  peopleCount: 1,
  position: id,
  postId: 'p1',
  commentId: null,
  contentKind: null,
  contentAt: null,
  ...over,
})
// Giờ theo máy đang chạy test, nên viết bằng giờ địa phương.
const writtenAt = new Date(2026, 11, 20, 14, 30).toISOString()
const removed = (id: number, contentKind: 'POST' | 'COMMENT' = 'POST') =>
  item(id, 'CONTENT_REMOVED', {
    people: [],
    peopleCount: 0,
    postId: null,
    contentKind,
    contentAt: writtenAt,
  })
const two = [person('An'), person('Bình')]

const ALL: NotificationItem[] = [
  item(20, 'POST_REACTION', { people: [...two, person('Chi')], peopleCount: 12 }),
  item(19, 'COMMENT_REACTION', { people: two, peopleCount: 2, commentId: 'c1' }),
  item(18, 'POST_COMMENT', { commentId: 'c2' }),
  item(17, 'COMMENT_REPLY', { commentId: 'c3' }),
  item(16, 'MENTION'),
  item(15, 'MENTION', { commentId: 'c4' }),
  removed(14),
  removed(13, 'COMMENT'),
  item(12, 'FRIEND_REQUEST', { postId: null }),
]
const SENTENCES = [
  'An, Bình và 10 người khác đã bày tỏ cảm xúc về bài viết của bạn.',
  'An và Bình đã bày tỏ cảm xúc về bình luận của bạn.',
  'An đã bình luận về bài viết của bạn.',
  'An đã trả lời trong một cuộc bình luận bạn tham gia.',
  'An đã nhắc đến bạn trong một bài viết.',
  'An đã nhắc đến bạn trong một bình luận.',
  'Bài viết bạn đăng lúc 14:30 ngày 20/12/2026 đã bị gỡ vì vi phạm quy định.',
  'Bình luận bạn viết lúc 14:30 ngày 20/12/2026 đã bị gỡ vì vi phạm quy định.',
  'An đã gửi cho bạn lời mời kết bạn.',
]

function Address() {
  const { pathname, search } = useLocation()
  return <span data-testid="address">{pathname + search}</span>
}
const chat = vi.fn()

function show(page = false) {
  const auth = { user: { profile: { sub: '1' } }, loading: false } as never
  render(
    <AuthContext value={auth}>
      <ChatContext value={{ feed: chat } as never}>
        <NotificationsProvider>
          <MemoryRouter>
            {page ? <NotificationsPage /> : <NotificationBell />}
            <NotificationNotice />
            <Address />
          </MemoryRouter>
        </NotificationsProvider>
      </ChatContext>
    </AuthContext>,
  )
}
const openBell = async () => fireEvent.click(screen.getByRole('button', { name: /^Thông báo/ }))
const list = () => screen.getByRole('list', { name: 'Danh sách thông báo' })
const rows = () => within(list()).getAllByRole('listitem')
const texts = () => rows().map((it) => it.querySelector('.text-sm')!.textContent)
const listed = () => waitFor(() => expect(rows().length).toBeGreaterThan(0))
const address = () => screen.getByTestId('address').textContent
const notice = () => screen.queryByRole('status')
let sent = 0
const emit = (type: string, data: object) =>
  act(async () => server.onEvent({ id: `e${++sent}`, type, data } as never))
const push = (line: NotificationItem, merged: boolean) =>
  emit('notification.created', { ...line, merged })
const serve = (...items: NotificationItem[]) =>
  api.getPage.mockResolvedValue({ items, nextCursor: null })

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(realtimeService.connect).mockImplementation((handlers) => {
    server = handlers
    return () => {}
  })
  api.getUnreadCount.mockResolvedValue(1)
  api.read.mockResolvedValue()
  api.readAll.mockResolvedValue()
  vi.mocked(socialService.getRequests).mockResolvedValue({ items: [], total: 0 } as never)
  serve(...ALL)
})
afterEach(cleanup)

describe('what happens on posts, in the bell', () => {
  it.each([
    ['the bell', false],
    ['the page', true],
  ])('says all nine kinds in %s, lines without people included', async (_, page) => {
    show(page)
    if (!page) await openBell()
    await listed()

    expect(texts()).toEqual(SENTENCES)
    // Tên in đậm, không có chữ của bài hay bình luận.
    expect([...rows()[0].querySelectorAll('strong')].map((it) => it.textContent)).toEqual([
      'An',
      'Bình',
    ])
    const icons = rows().map((it) => it.querySelector('.material-symbols-outlined')!.textContent)
    expect(new Set(icons.slice(0, 5)).size).toBe(5)
    expect(rows()[6].querySelector('img, strong')).toBeNull()
  })

  it.each([
    [0, '/posts/p1'],
    [1, '/posts/p1?comment=c1'],
    [2, '/posts/p1?comment=c2'],
    [3, '/posts/p1?comment=c3'],
    [4, '/posts/p1'],
    [5, '/posts/p1?comment=c4'],
  ])('reads line %i and opens %s', async (index, target) => {
    show()
    await openBell()
    await listed()
    fireEvent.click(within(rows()[index]).getByRole('link'))

    expect(address()).toBe(target)
    await waitFor(() => expect(api.read).toHaveBeenCalledWith(ALL[index].id))
  })

  it('only reads a removed content and opens nothing', async () => {
    show()
    await openBell()
    await listed()

    expect(within(rows()[6]).queryByRole('link')).toBeNull()
    fireEvent.click(within(rows()[6]).getByRole('button', { name: /đã bị gỡ.*Chưa đọc/ }))

    await waitFor(() => expect(api.read).toHaveBeenCalledWith(14))
    expect(address()).toBe('/')
    expect(list()).toBeTruthy()
  })

  it('announces a removed content in a short notice that opens nothing', async () => {
    serve()
    show()
    await push(removed(30), false)

    expect(notice()!.textContent).toContain('Bài viết bạn đăng lúc 14:30 ngày 20/12/2026')
    expect(within(notice()!).queryByRole('link')).toBeNull()
    fireEvent.click(within(notice()!).getByRole('button', { name: /đã bị gỡ/ }))

    expect(api.read).toHaveBeenCalledWith(30)
    expect(address()).toBe('/')
    expect(notice()).toBeNull()
  })

  it('keeps 1,000 people in one short line', async () => {
    serve(item(20, 'POST_REACTION', { people: [...two, person('Chi')], peopleCount: 1000 }))
    show()
    await openBell()
    await listed()

    expect(texts()).toEqual(['An, Bình và 998 người khác đã bày tỏ cảm xúc về bài viết của bạn.'])
  })

  it('leaves out a kind it does not know, in the list and as a notice', async () => {
    const unknown = item(30, 'SOMETHING_NEW' as NotificationKind)
    serve(unknown, item(18, 'POST_COMMENT'))
    show()
    await openBell()
    await listed()
    await push(unknown, false)

    expect(texts()).toEqual(['An đã bình luận về bài viết của bạn.'])
    expect(notice()).toBeNull()
    // Đọc tất cả chỉ gồm những gì danh sách đang hiện.
    fireEvent.click(screen.getByRole('button', { name: 'Đọc tất cả' }))
    await waitFor(() => expect(api.readAll).toHaveBeenCalledWith(18))
  })

  it('orders by position, pages by it, and reads all up to the largest one shown', async () => {
    api.getPage.mockResolvedValueOnce({
      items: [item(3, 'POST_COMMENT', { position: 50 }), item(9, 'MENTION', { position: 40 })],
      nextCursor: 40,
    })
    api.getPage.mockResolvedValueOnce({ items: [item(5, 'FRIEND_REQUEST')], nextCursor: null })
    show()
    await openBell()
    await listed()
    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))
    await waitFor(() => expect(rows()).toHaveLength(3))

    expect(api.getPage).toHaveBeenLastCalledWith(40)
    expect(texts()[0]).toContain('đã bình luận')
    fireEvent.click(screen.getByRole('button', { name: 'Đọc tất cả' }))
    await waitFor(() => expect(api.readAll).toHaveBeenCalledWith(50))
  })
})

describe('a line that somebody joins', () => {
  const comment = item(18, 'POST_COMMENT', { commentId: 'c2' })
  const mention = item(19, 'MENTION')
  const joined = { ...comment, position: 25, people: two, peopleCount: 2, commentId: 'c9' }
  const joinedText = 'An và Bình đã bình luận về bài viết của bạn.'

  it('is shown once, on top, without a short notice', async () => {
    serve(mention, comment)
    show()
    await openBell()
    await listed()

    serve(joined, mention)
    await push(joined, true)
    // Máy chủ gửi số sau mỗi dòng đẩy; số giữ nguyên khi gộp.
    await emit('notification.unread', { count: 1 })

    await waitFor(() => expect(texts()[0]).toBe(joinedText))
    expect(rows()).toHaveLength(2)
    expect(notice()).toBeNull()
    expect(screen.getByRole('button', { name: 'Thông báo, 1 chưa đọc' })).toBeTruthy()
  })

  it('stays once across pages when a later page still has the old place', async () => {
    api.getPage.mockResolvedValueOnce({ items: [joined, mention], nextCursor: 19 })
    api.getPage.mockResolvedValueOnce({ items: [comment], nextCursor: null })
    show()
    await openBell()
    await listed()
    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull())

    expect(texts()).toEqual([joinedText, SENTENCES[4]])
  })

  it('is not read by "read all" sent before the list showed the join', async () => {
    serve(mention, comment)
    show()
    await openBell()
    await listed()

    // Đã gộp ở máy chủ nhưng danh sách chưa tải lại.
    await push(joined, true)
    fireEvent.click(screen.getByRole('button', { name: 'Đọc tất cả' }))

    await waitFor(() => expect(api.readAll).toHaveBeenCalledWith(19))
  })

  it('changes the short notice that shows it instead of a second one', async () => {
    serve()
    show()
    await push(comment, false)
    await push(joined, true)

    expect(screen.getAllByRole('status')).toHaveLength(1)
    expect(notice()!.textContent).toContain(joinedText)
  })

  it('gives no notice for an id on screen, even with merged false', async () => {
    const follow = item(7, 'NEW_FOLLOWERS', { postId: null })
    serve(follow)
    show()
    await openBell()
    await listed()

    await push({ ...follow, position: 30, people: two, peopleCount: 2 }, false)

    expect(notice()).toBeNull()
  })

  it('announces a new line also after the list was closed', async () => {
    serve(comment)
    show()
    await openBell()
    await listed()
    await openBell()

    await push({ ...comment, position: 31 }, false)

    expect(notice()!.textContent).toContain('An đã bình luận')
  })

  it('gives no notice for a joined line that no list shows', async () => {
    serve()
    show()
    await push(joined, true)

    expect(notice()).toBeNull()
  })
})

describe('post.changed', () => {
  it('is not taken for a chat signal', async () => {
    serve()
    show()
    await emit('post.changed', { postId: 'p1', commentId: null })

    expect(chat).not.toHaveBeenCalled()
    expect(notice()).toBeNull()
  })
})

describe('place-review: a removed review', () => {
  const line = item(40, 'REVIEW_REMOVED', {
    people: [],
    peopleCount: 0,
    postId: null,
    placeId: 'pl1',
    placeName: 'Chùa Cầu',
  })
  const sentence = 'Đánh giá của bạn về Chùa Cầu đã bị gỡ vì vi phạm quy định cộng đồng.'

  it('names the place but nobody, and opens the place', async () => {
    serve(line)
    show()
    await openBell()
    await listed()

    expect(texts()).toEqual([sentence])
    expect(rows()[0].querySelector('img, strong')).toBeNull()
    fireEvent.click(within(rows()[0]).getByRole('link'))

    expect(address()).toBe('/places/pl1')
    await waitFor(() => expect(api.read).toHaveBeenCalledWith(40))
  })

  it('announces it in a short notice too', async () => {
    serve()
    show()
    await push(line, false)

    expect(notice()!.textContent).toContain(sentence)
    expect(within(notice()!).getByRole('link').getAttribute('href')).toBe('/places/pl1')
  })
})
