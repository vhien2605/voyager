import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAuth } from '@/hooks/useAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { authService } from '@/services/authService'
import { feedService } from '@/services/feedService'
import { userService } from '@/services/userService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: vi.fn() }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn(), register: vi.fn() } }))
vi.mock('@/services/feedService', () => ({ feedService: { feed: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/components/post/ComposerBox', () => ({ ComposerBox: () => <p>ô đăng</p> }))

let run = 0

function open(value: unknown) {
  vi.mocked(useAuth).mockReturnValue(value as ReturnType<typeof useAuth>)
  render(
    <MemoryRouter initialEntries={[{ pathname: '/', key: `home${++run}` }]}>
      <Routes>
        <Route path="/" element={<HomePage />} />
      </Routes>
    </MemoryRouter>,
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

  it('is the feed for a signed-in person', async () => {
    open(signedIn)

    expect(screen.getByRole('heading', { name: 'Bảng tin' })).toBeTruthy()
    expect(screen.getByText('ô đăng')).toBeTruthy()
    expect(await screen.findByText('Chưa có bài viết nào')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Tạo tài khoản' })).toBeNull()
  })
})
