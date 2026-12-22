import { cleanup, fireEvent, render, screen } from '@testing-library/react'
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
    completeLogin: vi.fn(),
  },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))

const auth = vi.mocked(authService)
const users = vi.mocked(userService)
const signedIn = { profile: { name: 'Nguyen An' } } as never
const profile = {
  userId: '1',
  email: 'an@example.test',
  displayName: 'Nguyen An',
  language: 'vi',
  currency: 'VND',
  consents: {},
}

function open(path: string) {
  render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<MainLayout />}>
            <Route path="/" element={<p>Trang chủ</p>} />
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
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('offers sign in and sign up to a guest', async () => {
    auth.currentUser.mockResolvedValue(null)
    open('/')

    fireEvent.click(await screen.findByRole('button', { name: 'Đăng nhập' }))
    fireEvent.click(screen.getByRole('button', { name: 'Đăng ký' }))

    expect(auth.login).toHaveBeenCalled()
    expect(auth.register).toHaveBeenCalled()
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

  it('says so when signing out could not revoke the session', async () => {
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
  })
})
