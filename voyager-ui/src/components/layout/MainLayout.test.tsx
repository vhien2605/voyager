import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MainLayout } from '@/components/layout/MainLayout'
import { useAuth } from '@/hooks/useAuth'

vi.mock('@/hooks/useAuth', () => ({ useAuth: vi.fn() }))
vi.mock('@/components/social/NotificationBell', () => ({ NotificationBell: () => null }))
vi.mock('@/components/social/NotificationNotice', () => ({ NotificationNotice: () => null }))
vi.mock('@/components/chat/ChatNotice', () => ({ ChatNotice: () => null }))

/** Khung ngoài cùng có nền xám của các màn cộng đồng hay không. */
function canvas(path: string, user: unknown) {
  vi.mocked(useAuth).mockReturnValue({ user, loading: false } as ReturnType<typeof useAuth>)
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<MainLayout />}>
          <Route path="*" element={<p>nội dung</p>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  )
  const grey = screen.getByRole('banner').parentElement!.classList.contains('bg-canvas')
  cleanup()
  return grey
}

describe('MainLayout', () => {
  afterEach(cleanup)

  it('gives the community look to the signed-in home, a post and a hashtag', () => {
    const user = { profile: { sub: 'me', name: 'An' } }
    for (const path of ['/', '/posts/1', '/hashtag/bien', '/search'])
      expect(canvas(path, user), path).toBe(true)
    expect(canvas('/', null)).toBe(false)
    expect(canvas('/profile', user)).toBe(false)
  })

  it('links a signed-in user to their trips', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { profile: { sub: 'me', name: 'An' } },
      loading: false,
    } as ReturnType<typeof useAuth>)
    render(
      <MemoryRouter initialEntries={['/trips']}>
        <Routes>
          <Route element={<MainLayout />}>
            <Route path="*" element={<p>nội dung</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    const link = screen.getByRole('link', { name: 'Chuyến đi' })
    expect(link.getAttribute('href')).toBe('/trips')
    expect(link.getAttribute('aria-current')).toBe('page')
  })
})
