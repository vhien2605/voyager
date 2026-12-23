import { act, cleanup, render, screen } from '@testing-library/react'
import { StrictMode, useContext } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { AuthContext } from '@/contexts/authContext'
import { NotificationsContext } from '@/contexts/notificationsContext'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { PresenceProvider } from '@/contexts/PresenceProvider'
import { notificationService } from '@/services/notificationService'
import { realtimeService, type RealtimeHandlers } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'

vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
const connect = vi.mocked(realtimeService.connect)

let server: RealtimeHandlers
let live = 0
let bellRenders = 0

function Bell() {
  useContext(NotificationsContext)
  bellRenders++
  return null
}
const bell = <Bell />

function tree(sub: string | null) {
  const auth = { user: sub ? { profile: { sub } } : null, loading: false } as never
  return (
    <StrictMode>
      <AuthContext value={auth}>
        <PresenceProvider>
          <NotificationsProvider>
            {bell}
            {['an', 'chi'].map((id) => (
              <OnlineBadge key={id} userId={id}>
                <span data-testid={id} />
              </OnlineBadge>
            ))}
          </NotificationsProvider>
        </PresenceProvider>
      </AuthContext>
    </StrictMode>
  )
}
const flush = () => act(async () => {})
let sent = 0
const emit = (type: string, data: object) =>
  act(async () => server.onEvent({ id: `p${++sent}`, type, data } as never))
const snapshot = (online: string[], known = true) => emit('presence.snapshot', { known, online })
const changed = (userId: string, online: boolean) => emit('presence.changed', { userId, online })
const online = () =>
  ['an', 'chi'].filter((id) =>
    screen.getByTestId(id).parentElement!.querySelector('[aria-label="Đang online"]'),
  )

describe('presence', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    live = 0
    connect.mockImplementation((handlers) => {
      server = handlers
      live++
      return () => void live--
    })
    vi.mocked(notificationService.getUnreadCount).mockResolvedValue(0)
    vi.mocked(socialService.getRequests).mockResolvedValue({ items: [], total: 0 })
  })
  afterEach(cleanup)

  it('marks only those the server names, on the one connection', async () => {
    render(tree('1'))
    await flush()
    expect(online()).toEqual([])

    await snapshot(['an'])

    expect(online()).toEqual(['an'])
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(1)
    expect(live).toBe(1)
  })

  it('follows changes and lets a new snapshot replace everything', async () => {
    render(tree('1'))
    await flush()
    await snapshot(['an'])

    await changed('chi', true)
    expect(online()).toEqual(['an', 'chi'])
    await changed('an', false)
    expect(online()).toEqual(['chi'])
    await snapshot(['an'])
    expect(online()).toEqual(['an'])
    await snapshot([])
    expect(online()).toEqual([])
  })

  it('shows nothing while unknown, whatever changes arrive', async () => {
    render(tree('1'))
    await flush()
    await snapshot(['an'])

    await snapshot(['an'], false)
    await changed('chi', true)

    expect(online()).toEqual([])
  })

  it('forgets everything when the connection is lost, until the next snapshot', async () => {
    render(tree('1'))
    await flush()
    await snapshot(['an'])

    await act(async () => server.onLost())
    expect(online()).toEqual([])
    await changed('chi', true)
    expect(online()).toEqual([])
    await snapshot(['chi'])
    expect(online()).toEqual(['chi'])
  })

  it('keeps nothing across sign-out or another user', async () => {
    const view = render(tree('1'))
    await flush()
    await snapshot(['an'])

    view.rerender(tree('2'))
    await flush()
    expect(online()).toEqual([])
    view.rerender(tree('1'))
    await flush()
    expect(online()).toEqual([])
    await snapshot(['an'])
    view.rerender(tree(null))
    expect(online()).toEqual([])
    view.rerender(tree('1'))
    await flush()
    expect(online()).toEqual([])
  })

  it('leaves the bell alone when someone comes or goes', async () => {
    render(tree('1'))
    await flush()
    bellRenders = 0
    vi.mocked(notificationService.getUnreadCount).mockClear()
    vi.mocked(socialService.getRequests).mockClear()

    await snapshot(['an'])
    await changed('chi', true)

    expect(online()).toEqual(['an', 'chi'])
    expect(bellRenders).toBe(0)
    expect(notificationService.getUnreadCount).not.toHaveBeenCalled()
    expect(socialService.getRequests).not.toHaveBeenCalled()
  })
})
