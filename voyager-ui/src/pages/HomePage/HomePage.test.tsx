import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PresenceContext } from '@/contexts/presenceContext'
import { useAuth } from '@/hooks/useAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { authService } from '@/services/authService'
import { feedService } from '@/services/feedService'
import { messageService } from '@/services/messageService'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: vi.fn() }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn(), register: vi.fn() } }))
vi.mock('@/services/feedService', () => ({ feedService: { feed: vi.fn() } }))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/messageService', () => ({ messageService: { openDirect: vi.fn() } }))
vi.mock('@/components/social/TrendingTags', () => ({ TrendingTags: () => <p>thịnh hành</p> }))
vi.mock('@/components/post/ComposerBox', () => ({ ComposerBox: () => <p>ô đăng</p> }))

const friend = (userId: string, displayName: string) => ({
  userId,
  username: `u${userId}`,
  displayName,
  avatar: { url512: null, url128: null },
  relationship: 'FRIENDS' as const,
})

let run = 0

function open(value: unknown, online: string[] = []) {
  vi.mocked(useAuth).mockReturnValue(value as ReturnType<typeof useAuth>)
  render(
    <PresenceContext value={new Set(online)}>
      <MemoryRouter initialEntries={[{ pathname: '/', key: `home${++run}` }]}>
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/messages/:id" element={<p>khung chat</p>} />
        </Routes>
      </MemoryRouter>
    </PresenceContext>,
  )
}
const signedIn = { user: { profile: { sub: 'me', name: 'An Nguyen' } }, loading: false }

describe('HomePage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(feedService.feed).mockResolvedValue({
      items: [],
      followable: [],
      nextCursor: null,
      emptyCircle: true,
    })
    vi.mocked(socialService.getConnections).mockResolvedValue({ items: [], total: 0 })
    vi.mocked(userService.getMe).mockResolvedValue({
      username: 'an.nguyen',
      preferences: { interests: ['BEACH'], personalized: true, inviteDismissed: false },
    } as never)
  })
  afterEach(cleanup)

  it('invites a visitor to sign up or sign in', () => {
    open({ user: null, loading: false })

    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))
    fireEvent.click(screen.getByRole('button', { name: 'Tôi đã có tài khoản' }))

    expect(authService.register).toHaveBeenCalledOnce()
    expect(authService.login).toHaveBeenCalledOnce()
    expect(feedService.feed).not.toHaveBeenCalled()
  })

  it('shows neither choice while the session is still being checked', () => {
    open({ user: null, loading: true })

    expect(screen.queryByRole('button')).toBeNull()
  })

  it('is the feed for a signed-in person, with a menu of what exists', async () => {
    open(signedIn)

    expect(screen.getByRole('heading', { name: 'Bảng tin' })).toBeTruthy()
    expect(screen.getByText('ô đăng')).toBeTruthy()
    expect(await screen.findByText('Chưa có bài viết nào')).toBeTruthy()
    const menu = screen.getByRole('navigation', { name: 'Lối tắt' })
    await vi.waitFor(() =>
      expect([...menu.querySelectorAll('a')].map((it) => it.getAttribute('href'))).toEqual([
        '/u/an.nguyen',
        '/friends',
        '/messages',
        '/notifications',
        '/people',
      ]),
    )
    expect(screen.queryByRole('button', { name: 'Tạo tài khoản' })).toBeNull()
  })

  it('lists friends, the online ones first with their dot, and opens the chat', async () => {
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend('1', 'Chi Lê'), friend('2', 'Bình Trần')],
      total: 2,
    })
    vi.mocked(messageService.openDirect).mockResolvedValue({ id: 'c1' } as never)
    open(signedIn, ['2'])

    const binh = await screen.findByRole('button', { name: /Bình Trần/ })
    const chi = screen.getByRole('button', { name: /Chi Lê/ })
    expect(binh.compareDocumentPosition(chi) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(1)
    expect(socialService.getConnections).toHaveBeenCalledWith('me', 'friends', 0)

    fireEvent.click(binh)

    expect(await screen.findByText('khung chat')).toBeTruthy()
    expect(messageService.openDirect).toHaveBeenCalledWith('2')
  })

  it('says when the chat cannot be opened', async () => {
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend('1', 'Chi Lê')],
      total: 1,
    })
    vi.mocked(messageService.openDirect).mockRejectedValue({ status: 503 })
    open(signedIn)

    fireEvent.click(await screen.findByRole('button', { name: /Chi Lê/ }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa mở được')
  })
})
