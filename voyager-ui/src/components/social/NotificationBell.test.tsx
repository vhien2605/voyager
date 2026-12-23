import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationBell } from '@/components/social/NotificationBell'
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
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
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
})
