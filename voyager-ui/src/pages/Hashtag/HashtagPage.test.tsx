import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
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
import { searchService } from '@/services/searchService'

vi.mock('@/services/feedService', () => ({
  feedService: { feed: vi.fn(), ofAuthor: vi.fn(), byTag: vi.fn() },
}))
vi.mock('@/services/searchService', () => ({
  searchService: { tagStatus: vi.fn(), hideTag: vi.fn(), showTag: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))
const feed = vi.mocked(feedService)
const tags = vi.mocked(searchService)

const withRole = (role: string) => ({
  profile: { sub: 'me' },
  access_token: `x.${btoa(JSON.stringify({ realm_access: { roles: [role] } }))}.y`,
})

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
    // Khung có cột bên nay bọc ngoài, nên tìm đúng nhóm trang đòi đăng nhập.
    const signedIn = router.routes[0]
      .children!.flatMap((it) => [it, ...(it.children ?? [])])
      .find((it) => (it.element as { type?: unknown } | undefined)?.type === RequireAuth)!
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

  it('offers no trending control to an ordinary user', async () => {
    feed.byTag.mockResolvedValue({ items: [], nextCursor: null })
    open(hashtagPath('danang'), withRole('USER'))
    await screen.findByText('Chưa có bài nào để xem')

    expect(screen.queryByRole('button', { name: /thịnh hành|hiện lại/ })).toBeNull()
    expect(tags.tagStatus).not.toHaveBeenCalled()
  })

  it.each(['MODERATOR', 'ADMIN'])(
    'lets %s remove a tag from trending and put it back',
    async (role) => {
      feed.byTag.mockResolvedValue({ items: [], nextCursor: null })
      tags.tagStatus.mockResolvedValue(false)
      tags.hideTag.mockResolvedValue()
      tags.showTag.mockResolvedValue()
      open(hashtagPath('ĐàNẵng'), withRole(role))

      fireEvent.click(await screen.findByRole('button', { name: 'Gỡ khỏi thịnh hành' }))
      expect(tags.tagStatus).toHaveBeenCalledWith('ĐàNẵng')
      expect(tags.hideTag).not.toHaveBeenCalled()
      fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Gỡ' }))

      fireEvent.click(await screen.findByRole('button', { name: 'Cho hiện lại' }))
      expect(tags.hideTag).toHaveBeenCalledWith('ĐàNẵng')
      fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cho hiện' }))

      expect(await screen.findByRole('button', { name: 'Gỡ khỏi thịnh hành' })).toBeTruthy()
      expect(tags.showTag).toHaveBeenCalledWith('ĐàNẵng')
    },
  )

  it('retries when the trending state cannot be read', async () => {
    feed.byTag.mockResolvedValue({ items: [], nextCursor: null })
    tags.tagStatus.mockRejectedValueOnce({ status: 503 })
    tags.tagStatus.mockResolvedValue(true)
    open(hashtagPath('biển'), withRole('MODERATOR'))

    expect((await screen.findByRole('alert')).textContent).toContain('trạng thái thịnh hành')
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByRole('button', { name: 'Cho hiện lại' })).toBeTruthy()
  })
})
