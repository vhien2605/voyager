import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAuth } from '@/hooks/useAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { authService } from '@/services/authService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: vi.fn() }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn(), register: vi.fn() } }))

function open(value: unknown) {
  vi.mocked(useAuth).mockReturnValue(value as ReturnType<typeof useAuth>)
  render(
    <MemoryRouter>
      <HomePage />
    </MemoryRouter>,
  )
}

describe('HomePage', () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(cleanup)

  it('invites a visitor to sign up or sign in', () => {
    open({ user: null, loading: false })

    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))
    fireEvent.click(screen.getByRole('button', { name: 'Tôi đã có tài khoản' }))

    expect(authService.register).toHaveBeenCalledOnce()
    expect(authService.login).toHaveBeenCalledOnce()
  })

  it('greets a signed-in user and links to what already works', () => {
    open({ user: { profile: { name: 'An Nguyen' } }, loading: false })

    expect(screen.getByText('Chào An Nguyen,')).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
    expect(screen.getAllByRole('link').map((link) => link.getAttribute('href'))).toEqual([
      '/preferences',
      '/people',
      '/profile',
      '/preferences',
      '/ai-consent',
      '/activity',
    ])
  })

  it('shows neither choice while the session is still being checked', () => {
    open({ user: null, loading: true })

    expect(screen.queryByRole('button')).toBeNull()
  })
})
