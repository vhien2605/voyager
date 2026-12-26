import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { createMemoryRouter, parsePath, RouterProvider, type InitialEntry } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { testPost } from '@/components/post/testPost'
import { PATHS, searchPath } from '@/constants/paths'
import { AuthContext } from '@/contexts/authContext'
import { forgetKeptLists } from '@/hooks/usePostList'
import { PeopleRedirect } from '@/pages/People/PeopleRedirect'
import { SearchPage } from '@/pages/Search/SearchPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { router } from '@/routes/router'
import { authService } from '@/services/authService'
import { searchService } from '@/services/searchService'

vi.mock('@/services/searchService', () => ({
  searchService: {
    posts: vi.fn(),
    people: vi.fn(),
    hashtags: vi.fn(),
    trending: vi.fn(),
    history: vi.fn(),
    remember: vi.fn(),
  },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))
const api = vi.mocked(searchService)

const person = (username: string) => ({
  userId: username,
  username,
  displayName: `Tên ${username}`,
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
})

function open(path: string | InitialEntry[], user: unknown = { profile: { sub: 'me' } }) {
  const memory = createMemoryRouter(
    [
      {
        element: <RequireAuth />,
        children: [
          { path: PATHS.search, element: <SearchPage /> },
          { path: PATHS.people, element: <PeopleRedirect /> },
        ],
      },
    ],
    { initialEntries: Array.isArray(path) ? path : [path] },
  )
  render(
    <AuthContext value={{ user: user as never, loading: false, refresh: async () => {} }}>
      <RouterProvider router={memory} />
    </AuthContext>,
  )
  return memory
}
const part = (name: string) => screen.queryByRole('region', { name })
const where = (memory: ReturnType<typeof open>) =>
  memory.state.location.pathname + decodeURIComponent(memory.state.location.hash)

describe('SearchPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.people.mockResolvedValue({ items: [person('an')], hasNext: true })
    api.hashtags.mockResolvedValue([{ tag: 'dalat', people: 7 }])
    api.posts.mockResolvedValue({ items: [testPost({ text: 'bài về Đà Lạt' })], nextCursor: null })
    api.trending.mockResolvedValue([{ tag: 'bien', people: 3 }])
    api.history.mockResolvedValue([])
  })
  afterEach(() => {
    cleanup()
    // Danh sách bài đã rời được nhớ giữa các lần vẽ.
    forgetKeptLists()
  })

  it('has a box to type in on every tab, ready for typing, and stays on that tab', async () => {
    const asks = { all: 'Tên người', posts: 'bài viết', people: '@username', tags: 'hashtag' }
    for (const [tab, hint] of Object.entries(asks)) {
      const memory = open(searchPath('', tab as keyof typeof asks))
      const box = screen.getByRole<HTMLInputElement>('combobox', { name: 'Tìm kiếm' })
      expect(box.placeholder, tab).toContain(hint)
      expect(document.activeElement, tab).toBe(box)
      // Con trỏ tự vào ô thì bảng lịch sử chưa bung ra che trang.
      expect(api.history).not.toHaveBeenCalled()

      api.remember.mockResolvedValue()
      fireEvent.change(box, { target: { value: 'da lat' } })
      await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Tìm' })))
      expect(where(memory)).toBe(tab === 'all' ? '/search#q=da+lat' : `/search#q=da+lat&tab=${tab}`)
      cleanup()
    }
  })

  it('leaves the cursor alone when results are opened from a link', async () => {
    open(searchPath('da lat'))
    await screen.findByText('bài về Đà Lạt')
    expect(document.activeElement).toBe(document.body)
  })

  it('is registered for signed-in people, and the old address too', () => {
    // Khung có cột bên nay bọc ngoài, nên tìm đúng nhóm trang đòi đăng nhập.
    const signedIn = router.routes[0]
      .children!.flatMap((it) => [it, ...(it.children ?? [])])
      .find((it) => (it.element as { type?: unknown } | undefined)?.type === RequireAuth)!
    const all = signedIn.children!.flatMap((it) => [it, ...(it.children ?? [])])
    expect(all.map((it) => it.path)).toEqual(expect.arrayContaining(['/search', '/people']))
  })

  it('sends a guest to sign in and keeps the words and the tab', async () => {
    open(searchPath('đà lạt', 'posts'), null)

    await waitFor(() =>
      expect(authService.login).toHaveBeenCalledWith(searchPath('đà lạt', 'posts')),
    )
    expect(api.posts).not.toHaveBeenCalled()
  })

  it('leads the old people address to the people tab', async () => {
    const memory = open('/people?q=an')

    expect(await screen.findByText('@an')).toBeTruthy()
    expect(where(memory)).toBe('/search#q=an&tab=people')
    expect(memory.state.location.search).toBe('')
    expect(api.posts).not.toHaveBeenCalled()
  })

  it('puts some people and 3 hashtags above the posts, each with a way to see all', async () => {
    open(searchPath('đà lạt'))

    expect(await screen.findByText('bài về Đà Lạt')).toBeTruthy()
    expect(api.people).toHaveBeenCalledWith('đà lạt', 0, 3)
    expect(api.hashtags).toHaveBeenCalledWith('đà lạt', 3)
    expect(api.posts).toHaveBeenCalledWith('đà lạt', undefined)
    const people = within(part('Mọi người')!)
    expect(people.getByRole('link', { name: 'Xem tất cả' }).getAttribute('href')).toBe(
      searchPath('đà lạt', 'people'),
    )
    expect(people.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
    const tags = within(part('Hashtag')!)
    expect(tags.getByRole('link', { name: /#dalat/ }).getAttribute('href')).toBe('/hashtag/dalat')
    expect(tags.getByText('7 người đang nói tới')).toBeTruthy()
    expect(part('Bài viết')).toBeTruthy()
  })

  it('switches tabs inside the address', async () => {
    const memory = open(searchPath('an'))
    const tabs = within(screen.getByRole('navigation', { name: 'Loại kết quả' }))
    expect(tabs.getByRole('link', { name: 'Tất cả' }).getAttribute('aria-current')).toBe('page')

    fireEvent.click(tabs.getByRole('link', { name: 'Hashtag' }))

    await waitFor(() => expect(api.hashtags).toHaveBeenLastCalledWith('an', 50))
    expect(where(memory)).toBe('/search#q=an&tab=tags')
  })

  it('hides a part with no results, and says so when there is nothing at all', async () => {
    api.people.mockResolvedValue({ items: [], hasNext: false })
    api.hashtags.mockResolvedValue([])
    open(searchPath('an'))
    await screen.findByText('bài về Đà Lạt')
    await waitFor(() => expect(part('Mọi người')).toBeNull())
    expect(part('Hashtag')).toBeNull()
    expect(screen.queryByText('Không tìm thấy kết quả')).toBeNull()
    cleanup()

    api.posts.mockResolvedValue({ items: [], nextCursor: null })
    open(searchPath('zz'))

    expect(await screen.findByText('Không tìm thấy kết quả')).toBeTruthy()
    expect(part('Bài viết')).toBeNull()
  })

  it('lets each part fail and retry on its own', async () => {
    api.people.mockRejectedValueOnce({ status: 500 })
    api.hashtags.mockRejectedValueOnce({ status: 503 })
    open(searchPath('an'))

    expect(await screen.findByText('bài về Đà Lạt')).toBeTruthy()
    const people = within(part('Mọi người')!)
    expect((await people.findByRole('alert')).textContent).toContain('Chưa tìm được người')
    fireEvent.click(people.getByRole('button', { name: 'Thử lại' }))
    expect(await people.findByText('@an')).toBeTruthy()
    expect(within(part('Hashtag')!).getByRole('alert').textContent).toContain(
      'Chưa tìm được hashtag',
    )
    expect(api.hashtags).toHaveBeenCalledTimes(1)
    expect(api.posts).toHaveBeenCalledTimes(1)
  })

  it('says when posts can be searched again', async () => {
    api.posts.mockRejectedValueOnce({ status: 429, retryAt: '2026-12-26T03:00:05Z' })
    open(searchPath('an', 'posts'))

    expect(await screen.findByText(/Thử lại được sau .*:00:05/)).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))
    expect(await screen.findByText('bài về Đà Lạt')).toBeTruthy()
    expect(screen.queryByText(/Thử lại được sau/)).toBeNull()
  })

  it('says so when no post matches', async () => {
    api.posts.mockResolvedValue({ items: [], nextCursor: null })
    open(searchPath('zz', 'posts'))

    expect(await screen.findByText('Không tìm thấy bài viết')).toBeTruthy()
  })

  it('searches again when only the words after # are changed by hand', async () => {
    // Sửa trên thanh địa chỉ thì trình duyệt không cho mã mới: hai địa chỉ cùng key.
    const typed = (q: string) => ({ ...parsePath(searchPath(q, 'posts')), key: 'default' })
    const memory = open([typed('khac'), typed('dalat')])
    expect(await screen.findByText('bài về Đà Lạt')).toBeTruthy()
    api.posts.mockResolvedValue({ items: [], nextCursor: null })

    await act(async () => void memory.navigate(-1))

    expect(await screen.findByText('Không tìm thấy bài viết')).toBeTruthy()
    expect(api.posts).toHaveBeenLastCalledWith('khac', undefined)
  })

  it('offers the trending box before anything is typed', async () => {
    open(PATHS.search)

    expect(await screen.findByText('#bien')).toBeTruthy()
    expect(screen.getByText('Bạn muốn tìm gì?')).toBeTruthy()
    expect(api.posts).not.toHaveBeenCalled()
    expect(api.people).not.toHaveBeenCalled()
    expect(api.hashtags).not.toHaveBeenCalled()
  })

  it('asks for more characters instead of searching', () => {
    open(searchPath('#a'))

    expect(screen.getByText('Gõ ít nhất 2 ký tự để tìm.')).toBeTruthy()
    expect(api.posts).not.toHaveBeenCalled()
  })

  it('shows markup in the words as plain text', async () => {
    open(searchPath('<img src=x>', 'tags'))

    expect(screen.getByRole('heading', { level: 1 }).textContent).toContain('<img src=x>')
    expect(document.querySelector('img')).toBeNull()
  })
})
