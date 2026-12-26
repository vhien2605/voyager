import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationBell } from '@/components/social/NotificationBell'
import { PeopleGridPage } from '@/pages/Friends/PeopleGridPage'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { userService } from '@/services/userService'
import { AuthContext } from '@/contexts/authContext'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { notificationService } from '@/services/notificationService'
import { socialService } from '@/services/socialService'
import type { NotificationItem } from '@/types/api'

vi.mock('@/services/notificationService', () => ({
  notificationService: {
    getPage: vi.fn(),
    getUnreadCount: vi.fn(),
    read: vi.fn(),
    readAll: vi.fn(),
  },
}))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: () => () => {} } }))
vi.mock('@/services/socialService', () => ({
  socialService: { getRequests: vi.fn(), getConnections: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getByUsername: vi.fn() } }))
const api = vi.mocked(notificationService)
const getRequests = vi.mocked(socialService.getRequests)

const person = (name: string | null) => ({
  userId: name ?? 'x',
  username: name && name.toLowerCase(),
  displayName: name,
  avatar: { url512: null, url128: null },
})
const item = (id: number, over: Partial<NotificationItem> = {}): NotificationItem => ({
  id,
  kind: 'FRIEND_REQUEST',
  createdAt: new Date().toISOString(),
  read: false,
  people: [person('An')],
  peopleCount: 1,
  position: id,
  postId: null,
  commentId: null,
  contentKind: null,
  contentAt: null,
  ...over,
})

function show() {
  const auth = { user: { profile: { sub: '1' } }, loading: false } as never
  render(
    <AuthContext value={auth}>
      <NotificationsProvider>
        <MemoryRouter>
          <NotificationBell />
          <Routes>
            <Route path="/" element="nhà" />
            <Route path="/friends" element="trang lời mời" />
            <Route path="*" element="trang khác" />
          </Routes>
        </MemoryRouter>
      </NotificationsProvider>
    </AuthContext>,
  )
}
const openBell = async (name: string | RegExp = /^Thông báo/) =>
  fireEvent.click(await screen.findByRole('button', { name }))

describe('NotificationBell', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.getUnreadCount.mockResolvedValue(2)
    api.getPage.mockResolvedValue({ items: [item(9)], nextCursor: null })
    api.read.mockResolvedValue()
    api.readAll.mockResolvedValue()
    getRequests.mockResolvedValue({ items: [], total: 0 } as never)
  })
  afterEach(cleanup)

  it('says how many are unread and lists who did what', async () => {
    api.getPage.mockResolvedValue({
      items: [
        item(9),
        item(8, { kind: 'FRIEND_ACCEPTED', people: [person('Bình')], read: true }),
        item(7, {
          kind: 'NEW_FOLLOWERS',
          people: [person('Chi'), person('Dũng'), person('Em')],
          peopleCount: 5,
        }),
        item(6, { kind: 'NEW_FOLLOWERS', people: [person('Gia'), person('Hà')], peopleCount: 2 }),
      ],
      nextCursor: null,
    })
    show()
    await openBell('Thông báo, 2 chưa đọc')

    const rows = (await screen.findAllByRole('listitem')).map((it) => it.textContent)
    expect(rows[0]).toContain('An đã gửi cho bạn lời mời kết bạn.')
    expect(rows[1]).toContain('Bình đã chấp nhận lời mời kết bạn của bạn.')
    expect(rows[2]).toContain('Chi và 4 người khác đã bắt đầu theo dõi bạn.')
    expect(rows[3]).toContain('Gia và Hà đã bắt đầu theo dõi bạn.')
    expect(screen.getAllByRole('img', { name: 'Chưa đọc' })).toHaveLength(3)
  })

  it('marks the opened one read, refreshes the number and goes to its page', async () => {
    show()
    await openBell()
    api.getUnreadCount.mockResolvedValue(1)
    fireEvent.click(await screen.findByRole('link', { name: /An đã gửi/ }))

    expect(await screen.findByText('trang lời mời')).toBeTruthy()
    expect(api.read).toHaveBeenCalledWith(9)
    expect(await screen.findByRole('button', { name: 'Thông báo, 1 chưa đọc' })).toBeTruthy()
    expect(screen.queryByRole('list')).toBeNull()
  })

  it('reads everything only up to the newest line on screen', async () => {
    api.getPage.mockResolvedValue({ items: [item(9), item(4)], nextCursor: null })
    show()
    await openBell()
    fireEvent.click(await screen.findByRole('button', { name: 'Đọc tất cả' }))

    await waitFor(() => expect(api.readAll).toHaveBeenCalledWith(9))
    await waitFor(() => expect(api.getUnreadCount).toHaveBeenCalledTimes(2))
  })

  it('adds the next page without repeating a line', async () => {
    api.getPage.mockResolvedValueOnce({ items: [item(9), item(8)], nextCursor: 8 })
    api.getPage.mockResolvedValueOnce({ items: [item(8), item(7)], nextCursor: null })
    show()
    await openBell()
    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))

    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(3))
    expect(api.getPage).toHaveBeenLastCalledWith(8)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('still opens when the server could not get the names', async () => {
    api.getPage.mockResolvedValue({
      items: [item(9, { people: [person(null)] })],
      nextCursor: null,
    })
    show()
    await openBell()

    expect(await screen.findByText('Một người dùng')).toBeTruthy()
  })

  it('explains an empty bell and closes with Escape', async () => {
    api.getUnreadCount.mockResolvedValue(0)
    api.getPage.mockResolvedValue({ items: [], nextCursor: null })
    show()
    await openBell('Thông báo')
    fireEvent.keyDown(await screen.findByText('Chưa có thông báo nào'), { key: 'Escape' })

    expect(screen.queryByText('Chưa có thông báo nào')).toBeNull()
  })

  it('says so when the list cannot be loaded and keeps the page working', async () => {
    api.getUnreadCount.mockRejectedValue({ status: 503 })
    api.getPage.mockRejectedValue({ status: 503 })
    show()
    await openBell('Thông báo')

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa tải được')
    expect(screen.getByText('nhà')).toBeTruthy()
  })

  const listPage = (ids: number[], nextCursor: number | null) => ({
    items: ids.map((id) => item(id, { people: [person(`P${id}`)] })),
    nextCursor,
  })
  const lines = () => screen.getAllByRole('listitem').map((it) => it.textContent)

  it('keeps the loaded pages on a refresh, drops withdrawn lines and updates read state', async () => {
    let first = listPage([9, 8], 8)
    let second = listPage([7, 6], null)
    api.getPage.mockImplementation(async (cursor) => (cursor === undefined ? first : second))
    show()
    await openBell()
    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(4))

    first = listPage([10, 9], 9)
    second = { items: [item(7, { people: [person('P7')], read: true })], nextCursor: null }
    fireEvent.focus(window)

    await waitFor(() => expect(lines().join()).toContain('P10'))
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(3))
    expect(lines().join()).not.toContain('P8')
    expect(screen.getAllByRole('img', { name: 'Chưa đọc' })).toHaveLength(2)
  })

  it('does not mix a running load more with a refresh', async () => {
    let answer: () => void = () => {}
    let first = listPage([9, 8], 8)
    api.getPage.mockImplementation((cursor) =>
      cursor === undefined
        ? Promise.resolve(first)
        : new Promise((resolve) => (answer = () => resolve(listPage([7], null)))),
    )
    show()
    await openBell()
    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))
    first = listPage([10, 9], 9)
    fireEvent.focus(window)
    await waitFor(() => expect(api.getPage).toHaveBeenCalledWith(8))
    // Lượt tải lại đợi lượt Xem thêm xong rồi mới chạy trên danh sách mới.
    api.getPage.mockImplementation(async (cursor) =>
      cursor === undefined ? first : listPage([8, 7], null),
    )
    await act(async () => answer())

    await waitFor(() => expect(lines().join()).toContain('P10'))
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(4))
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('returns focus to the bell after Escape, and keeps it inside after reading all', async () => {
    show()
    await openBell()
    const readAll = await screen.findByRole('button', { name: 'Đọc tất cả' })
    api.getPage.mockResolvedValue({ items: [item(9, { read: true })], nextCursor: null })
    readAll.focus()
    fireEvent.click(readAll)
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Đọc tất cả' })).toBeNull())
    expect(document.activeElement?.textContent).toBe('Thông báo')

    fireEvent.keyDown(document.activeElement!, { key: 'Escape' })

    expect(screen.queryByRole('list')).toBeNull()
    expect(document.activeElement?.getAttribute('aria-label')).toMatch(/^Thông báo/)
  })

  it('says "hơn 99" when the count is capped', async () => {
    api.getUnreadCount.mockResolvedValue(100)
    show()

    expect(await screen.findByRole('button', { name: 'Thông báo, hơn 99 chưa đọc' })).toBeTruthy()
  })

  it('shows that the list is loading', async () => {
    api.getPage.mockImplementation(() => new Promise(() => {}))
    show()
    await openBell()

    expect(await screen.findByText('Đang tải…')).toBeTruthy()
  })
})

describe('a notification opened on its own target page', () => {
  const auth = { user: { profile: { sub: '1' } }, loading: false } as never
  const an = { ...person('An'), relationship: 'INCOMING' as const }
  const at = (path: string) =>
    render(
      <AuthContext value={auth}>
        <NotificationsProvider>
          <MemoryRouter initialEntries={[path]}>
            <NotificationBell />
            <Routes>
              <Route path="/friends" element={<PeopleGridPage source="INCOMING" />} />
              <Route path="/u/:username" element={<PublicProfilePage />} />
            </Routes>
          </MemoryRouter>
        </NotificationsProvider>
      </AuthContext>,
    )

  beforeEach(() => {
    vi.resetAllMocks()
    api.getUnreadCount.mockResolvedValue(1)
    // Đã đọc rồi: không có gì khác làm trang tải lại.
    api.getPage.mockResolvedValue({ items: [item(9, { read: true })], nextCursor: null })
  })
  afterEach(cleanup)

  it('reloads the invitations', async () => {
    getRequests.mockResolvedValue({ items: [], total: 0 } as never)
    at('/friends')
    expect(await screen.findByText('Chưa có lời mời nào')).toBeTruthy()
    getRequests.mockResolvedValue({ items: [an], total: 1 } as never)

    fireEvent.click(screen.getByRole('button', { name: /^Thông báo/ }))
    fireEvent.click(await screen.findByRole('link', { name: /An đã gửi/ }))

    expect(await screen.findByRole('button', { name: 'Chấp nhận An' })).toBeTruthy()
  })

  it('reloads the profile', async () => {
    const profile = { ...an, username: 'an', displayName: 'An', following: false }
    getRequests.mockResolvedValue({ items: [], total: 0 } as never)
    api.getPage.mockResolvedValue({
      items: [item(9, { kind: 'FRIEND_ACCEPTED', read: true })],
      nextCursor: null,
    })
    vi.mocked(userService.getByUsername).mockResolvedValue({ ...profile, relationship: 'OUTGOING' })
    at('/u/an')
    expect(await screen.findByRole('button', { name: 'Huỷ lời mời' })).toBeTruthy()
    vi.mocked(userService.getByUsername).mockResolvedValue({ ...profile, relationship: 'FRIENDS' })

    fireEvent.click(screen.getByRole('button', { name: /^Thông báo/ }))
    fireEvent.click(await screen.findByRole('link', { name: /An đã chấp nhận/ }))

    expect(await screen.findByRole('button', { name: 'Bạn bè' })).toBeTruthy()
  })
})
