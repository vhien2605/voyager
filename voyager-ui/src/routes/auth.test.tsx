import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MainLayout } from '@/components/layout/MainLayout'
import { AuthProvider } from '@/contexts/AuthProvider'
import { AuthCallbackPage } from '@/pages/AuthCallback/AuthCallbackPage'
import { ProfilePage } from '@/pages/Profile/ProfilePage'
import { RequireAuth } from '@/routes/RequireAuth'
import { authService } from '@/services/authService'
import { userService } from '@/services/userService'

vi.mock('@/services/authService', () => ({
  authService: {
    currentUser: vi.fn(),
    login: vi.fn(),
    register: vi.fn(),
    logout: vi.fn(),
    changePassword: vi.fn(),
    onExpired: vi.fn(),
    completeLogin: vi.fn(),
  },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))

const auth = vi.mocked(authService)
const users = vi.mocked(userService)
const signedIn = { profile: { name: 'Nguyen An' } } as never
const profile = {
  userId: '1',
  username: 'user_abc123',
  usernameChangeableAt: null,
  visibility: 'MEMBERS' as const,
  version: 0,
  email: 'an@example.test',
  displayName: 'Nguyen An',
  language: 'vi',
  currency: 'VND',
  consents: {},
  bio: null,
  location: null,
  phone: null,
  birthDate: null,
  preferences: {
    styles: [],
    interests: [],
    budgetMinor: null,
    budgetCurrency: null,
    personalized: true,
    inviteDismissed: false,
  },
  avatar: { status: 'NONE' as const, url512: null, url128: null, error: null },
}

function open(path: string) {
  render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<MainLayout />}>
            <Route path="/" element={<p>Trang chủ</p>} />
            <Route path="/explore" element={<p>Trang khám phá</p>} />
            <Route path="/auth/callback" element={<AuthCallbackPage />} />
            <Route element={<RequireAuth />}>
              <Route path="/profile" element={<ProfilePage />} />
            </Route>
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthProvider>,
  )
}

describe('authentication screens', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    auth.onExpired.mockReturnValue(() => {})
  })
  afterEach(cleanup)

  it('offers sign in and sign up to a guest', async () => {
    auth.currentUser.mockResolvedValue(null)
    open('/')

    fireEvent.click(await screen.findByRole('button', { name: 'Đăng nhập' }))
    fireEvent.click(screen.getByRole('button', { name: 'Đăng ký' }))

    expect(auth.login).toHaveBeenCalled()
    expect(auth.register).toHaveBeenCalled()
  })

  it('lets a guest open Explore from the header', async () => {
    auth.currentUser.mockResolvedValue(null)
    open('/')

    const link = await screen.findByRole('link', { name: 'Khám phá' })
    expect(link.className).not.toContain('bg-pc text-primary')
    fireEvent.click(link)

    await screen.findByText('Trang khám phá')
    expect(screen.getByRole('link', { name: 'Khám phá' }).className).toContain('bg-pc text-primary')
  })

  it('sends a guest asking for the profile to sign in', async () => {
    auth.currentUser.mockResolvedValue(null)
    open('/profile')

    await vi.waitFor(() => expect(auth.login).toHaveBeenCalledWith('/profile'))
    expect(users.getMe).not.toHaveBeenCalled()
  })

  it('shows the profile and signs out', async () => {
    auth.currentUser.mockResolvedValue(signedIn)
    users.getMe.mockResolvedValue(profile)
    auth.logout.mockResolvedValue()
    open('/profile')

    expect(await screen.findByText('an@example.test')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Đăng xuất' }))

    await vi.waitFor(() => expect(auth.logout).toHaveBeenCalled())
  })

  it('goes back to sign-in when the session is revoked', async () => {
    let expire = () => {}
    auth.onExpired.mockImplementation((listener) => {
      expire = listener
      return () => {}
    })
    auth.currentUser.mockResolvedValue(signedIn)
    users.getMe.mockResolvedValue(profile)
    open('/profile')
    await screen.findByText('an@example.test')

    act(() => expire())

    expect(auth.login).toHaveBeenCalledWith('/profile')
    expect(screen.queryByText('an@example.test')).toBeNull()
  })

  it('lets the signed-in user change the password', async () => {
    auth.currentUser.mockResolvedValue(signedIn)
    users.getMe.mockResolvedValue(profile)
    open('/profile')

    fireEvent.click(await screen.findByRole('button', { name: 'Đổi mật khẩu' }))

    expect(auth.changePassword).toHaveBeenCalled()
  })

  it('says so when the Keycloak session could not be ended', async () => {
    auth.currentUser.mockResolvedValue(signedIn)
    auth.logout.mockRejectedValue({ status: 503 })
    open('/')

    fireEvent.click(await screen.findByRole('button', { name: 'Đăng xuất' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa đăng xuất được')
  })

  it('reports a profile that cannot be loaded', async () => {
    auth.currentUser.mockResolvedValue(signedIn)
    users.getMe.mockRejectedValue({ status: 500 })
    open('/profile')

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được hồ sơ')
  })

  it('returns to the asked page after the Keycloak redirect', async () => {
    auth.currentUser.mockResolvedValue(signedIn)
    auth.completeLogin.mockResolvedValue('/')
    open('/auth/callback')

    expect(await screen.findByText('Trang chủ')).toBeTruthy()
  })

  it('explains a failed redirect', async () => {
    auth.currentUser.mockResolvedValue(null)
    auth.completeLogin.mockRejectedValue(new Error('bad state'))
    open('/auth/callback')

    expect((await screen.findByRole('alert')).textContent).toContain('Đăng nhập không thành công')
    expect(screen.getByRole('alert').textContent).toContain('đã hết hạn')
    expect(auth.login).not.toHaveBeenCalled()

    fireEvent.click(within(screen.getByRole('main')).getByRole('button', { name: 'Đăng nhập' }))

    expect(auth.login).toHaveBeenCalledTimes(1)
  })
})
