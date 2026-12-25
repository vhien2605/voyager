import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { StrictMode } from 'react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationBell } from '@/components/social/NotificationBell'
import { NotificationNotice } from '@/components/social/NotificationNotice'
import { AuthContext } from '@/contexts/authContext'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { postSignals } from '@/contexts/postSignals'
import { notificationService } from '@/services/notificationService'
import { realtimeService, type RealtimeHandlers } from '@/services/realtimeService'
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
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
const api = vi.mocked(notificationService)
const getRequests = vi.mocked(socialService.getRequests)
const connect = vi.mocked(realtimeService.connect)

let live = 0
let server: RealtimeHandlers

const item = (id: number): NotificationItem => ({
  id,
  kind: 'FRIEND_REQUEST',
  createdAt: new Date().toISOString(),
  read: false,
  people: [
    { userId: 'a', username: 'an', displayName: 'An', avatar: { url512: null, url128: null } },
  ],
  peopleCount: 1,
  position: id,
  postId: null,
  commentId: null,
  contentKind: null,
  contentAt: null,
})

function tree(sub: string | null) {
  const auth = { user: sub ? { profile: { sub } } : null, loading: false } as never
  return (
    <StrictMode>
      <AuthContext value={auth}>
        <NotificationsProvider>
          <MemoryRouter>
            <NotificationBell />
            <NotificationNotice />
            <Routes>
              <Route path="/" element="nhà" />
              <Route path="/friends" element="trang lời mời" />
            </Routes>
          </MemoryRouter>
        </NotificationsProvider>
      </AuthContext>
    </StrictMode>
  )
}
const flush = () => act(() => vi.advanceTimersByTimeAsync(0))
const later = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms))
async function emit(event: object) {
  act(() => server.onEvent(event as never))
  await flush()
}
const created = (id: string, itemId = 9) =>
  emit({ id, type: 'notification.created', data: item(itemId) })
const bell = () => screen.getByRole('button', { name: /^Thông báo/ })
const clear = () => [api.getUnreadCount, api.getPage, getRequests].forEach((it) => it.mockClear())

describe('realtime notifications', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    live = 0
    connect.mockImplementation((handlers) => {
      server = handlers
      live++
      return () => void live--
    })
    api.getUnreadCount.mockResolvedValue(0)
    api.getPage.mockResolvedValue({ items: [], nextCursor: null })
    api.read.mockResolvedValue()
    getRequests.mockResolvedValue({ items: [], total: 0 } as never)
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('hands post.changed on to whoever shows that post', async () => {
    render(tree('1'))
    await flush()
    const heard = vi.fn()
    const stop = postSignals.listen('p1', heard)

    await emit({ id: 's1', type: 'post.changed', data: { postId: 'p1', commentId: null } })
    await emit({ id: 's2', type: 'post.changed', data: { postId: 'p2', commentId: null } })
    stop()

    expect(heard.mock.calls).toEqual([[null]])
  })

  it('holds exactly one connection, only while someone is signed in', async () => {
    const view = render(tree('1'))
    await flush()
    expect(live).toBe(1)

    view.rerender(tree(null))
    expect(live).toBe(0)
  })

  it('fetches the number, the open list and the invitations again on every open', async () => {
    render(tree('1'))
    await flush()
    fireEvent.click(bell())
    await flush()
    clear()

    act(() => server.onOpen())
    await flush()

    expect(api.getUnreadCount).toHaveBeenCalledTimes(1)
    expect(api.getPage).toHaveBeenCalledTimes(1)
    expect(getRequests).toHaveBeenCalledTimes(1)
  })

  it('shows the pushed number without asking, and reloads the list and invitations', async () => {
    render(tree('1'))
    await flush()
    fireEvent.click(bell())
    await flush()
    clear()

    await emit({ id: 'm1', type: 'notification.unread', data: { count: 4 } })

    expect(bell().getAttribute('aria-label')).toBe('Thông báo, 4 chưa đọc')
    expect(api.getUnreadCount).not.toHaveBeenCalled()
    expect(api.getPage).toHaveBeenCalledTimes(1)
    expect(getRequests).toHaveBeenCalledTimes(1)
  })

  it('does not let a slower answer overwrite a newer pushed number', async () => {
    let answer: (count: number) => void = () => {}
    api.getUnreadCount.mockImplementation(() => new Promise((resolve) => (answer = resolve)))
    render(tree('1'))
    await flush()

    await emit({ id: 'm1', type: 'notification.unread', data: { count: 4 } })
    answer(1)
    await flush()

    expect(bell().getAttribute('aria-label')).toBe('Thông báo, 4 chưa đọc')
  })

  it('announces a new notification for five seconds', async () => {
    render(tree('1'))
    await flush()
    expect(screen.queryByRole('status')).toBeNull()

    await created('m1')

    expect(screen.getByRole('status').textContent).toContain('An đã gửi cho bạn lời mời kết bạn.')
    await later(4_999)
    expect(screen.queryByRole('status')).not.toBeNull()
    await later(1)
    expect(screen.queryByRole('status')).toBeNull()
  })

  it('stays while the keyboard is on it, and can be closed', async () => {
    render(tree('1'))
    await flush()
    await created('m1')

    const close = screen.getByRole('button', { name: 'Đóng thông báo' })
    act(() => close.focus())
    await later(20_000)
    expect(screen.queryByRole('status')).not.toBeNull()
    fireEvent.click(close)

    expect(screen.queryByRole('status')).toBeNull()
  })

  it('opens the same page as the line in the bell and marks it read', async () => {
    render(tree('1'))
    await flush()
    await created('m1')

    fireEvent.click(screen.getByRole('link', { name: /An đã gửi/ }))
    await flush()

    expect(screen.getByText('trang lời mời')).toBeTruthy()
    expect(api.read).toHaveBeenCalledWith(9)
    expect(screen.queryByRole('status')).toBeNull()
  })

  it('takes the notice away when that notification is withdrawn', async () => {
    render(tree('1'))
    await flush()
    await created('m1')

    await emit({ id: 'm2', type: 'notification.removed', data: { id: 8 } })
    expect(screen.queryByRole('status')).not.toBeNull()
    await emit({ id: 'm3', type: 'notification.removed', data: { id: 9 } })

    expect(screen.queryByRole('status')).toBeNull()
  })

  it('does not take another kind of event for a withdrawn notification', async () => {
    render(tree('1'))
    await flush()
    await created('m1')

    await emit({ id: 'm2', type: 'chat.message', data: { conversationId: 'c1', id: 9 } })

    expect(screen.queryByRole('status')).not.toBeNull()
  })

  it('does not carry a notice over to another account', async () => {
    const view = render(tree('1'))
    await flush()
    await created('m1')

    view.rerender(tree('2'))
    await flush()

    expect(screen.queryByRole('status')).toBeNull()
  })
})
