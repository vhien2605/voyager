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
    // Trước đây hồ sơ không có nền xám; nay mọi trang trong khung đều có.
    for (const path of ['/profile', '/preferences', '/activity', '/ai-consent', '/admin/users'])
      expect(canvas(path, user), path).toBe(true)
    expect(canvas('/', null)).toBe(false)
    expect(canvas('/khong-co', user)).toBe(false)
  })

  it('leaves searching to the box inside the search page', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { profile: { sub: 'me', name: 'An' } },
      loading: false,
    } as unknown as ReturnType<typeof useAuth>)
    for (const [path, boxes] of [
      ['/friends', 1],
      ['/search', 0],
    ] as const) {
      render(
        <MemoryRouter initialEntries={[path]}>
          <MainLayout />
        </MemoryRouter>,
      )
      expect(screen.queryAllByRole('combobox', { name: 'Tìm kiếm' }), path).toHaveLength(boxes)
      cleanup()
    }
  })
})
