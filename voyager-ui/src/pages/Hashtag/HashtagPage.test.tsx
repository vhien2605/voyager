import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { testPost } from '@/components/post/testPost'
import { hashtagPath, PATHS } from '@/constants/paths'
import { AuthContext } from '@/contexts/authContext'
import { HashtagPage } from '@/pages/Hashtag/HashtagPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { router } from '@/routes/router'
import { authService } from '@/services/authService'
import { feedService } from '@/services/feedService'

vi.mock('@/services/feedService', () => ({
  feedService: { feed: vi.fn(), ofAuthor: vi.fn(), byTag: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))
const feed = vi.mocked(feedService)

function open(path: string, user: unknown = { profile: { sub: 'me' } }) {
  const memory = createMemoryRouter(
    [{ element: <RequireAuth />, children: [{ path: PATHS.hashtag, element: <HashtagPage /> }] }],
    { initialEntries: [path] },
  )
  render(
    <AuthContext value={{ user: user as never, loading: false, refresh: async () => {} }}>
      <RouterProvider router={memory} />
    </AuthContext>,
  )
  return memory
}

describe('HashtagPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('is registered for signed-in people', () => {
    const signedIn = router.routes[0].children!.find((it) => it.children)!
    expect(signedIn.children!.map((it) => it.path)).toContain('/hashtag/:tag')
  })

  it('shows the heading and the posts of the tag, and follows another tag', async () => {
    feed.byTag.mockImplementation(async (tag) => ({
      items: [testPost({ id: tag, text: `bài của ${tag}` })],
      nextCursor: null,
    }))
    const memory = open(hashtagPath('ĐàNẵng'))

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('#ĐàNẵng')
    expect(await screen.findByText('bài của ĐàNẵng')).toBeTruthy()
    expect(feed.byTag).toHaveBeenCalledWith('ĐàNẵng', undefined)

    await memory.navigate(hashtagPath('biển'))
    expect(await screen.findByText('bài của biển')).toBeTruthy()
    expect(screen.queryByText('bài của ĐàNẵng')).toBeNull()
  })

  it('explains an empty page without hinting at hidden posts', async () => {
    feed.byTag.mockResolvedValue({ items: [], nextCursor: null })
    open(hashtagPath('danang'))

    expect(await screen.findByText('Chưa có bài nào để xem')).toBeTruthy()
    expect(document.body.textContent).not.toMatch(/ẩn|quyền|riêng tư/)
  })

  it('asks nothing for what is not a hashtag', () => {
    open('/hashtag/2026')

    expect(screen.getByText('Chưa có bài nào để xem')).toBeTruthy()
    expect(feed.byTag).not.toHaveBeenCalled()
  })

  it('sends a guest to sign in and comes back to the tag', async () => {
    open(hashtagPath('biển'), null)

    await waitFor(() =>
      expect(authService.login).toHaveBeenCalledWith(`/hashtag/${encodeURIComponent('biển')}`),
    )
    expect(feed.byTag).not.toHaveBeenCalled()
  })
})
