import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, Link, MemoryRouter, Route, RouterProvider, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenOf } from '@/components/post/testComments'
import { testPost } from '@/components/post/testPost'
import type { Post } from '@/types/post'
import { changeKeptPost } from '@/hooks/usePostList'
import { PATHS } from '@/constants/paths'
import { AuthContext } from '@/contexts/authContext'
import { PostPage } from '@/pages/Post/PostPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { router } from '@/routes/router'
import { authService } from '@/services/authService'
import { moderationService } from '@/services/moderationService'
import { postService } from '@/services/postService'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))
vi.mock('@/services/moderationService', () => ({
  moderationService: { removePost: vi.fn(), removeComment: vi.fn() },
}))
const posts = vi.mocked(postService)
vi.mock('@/hooks/usePostList', () => ({ changeKeptPost: vi.fn() }))
vi.mock('@/components/post/Comments', () => ({
  Comments: ({
    post,
    focusId,
    onChange,
    onGone,
  }: {
    post: Post
    focusId?: string
    onChange: (update: (post: Post) => Post) => void
    onGone: () => void
  }) => (
    <>
      <p>
        bình luận của {post.id}, mở {focusId ?? 'không'}
      </p>
      <textarea data-comment-field aria-label="Viết bình luận" />
      <button type="button" onClick={() => onChange((it) => ({ ...it, text: 'đã đổi' }))}>
        đổi bài
      </button>
      <button type="button" onClick={onGone}>
        mất bài
      </button>
    </>
  ),
}))

const value = (user: unknown) => ({
  user: user as never,
  loading: false,
  refresh: async () => {},
})

function open(path = '/posts/p1', user: unknown = { profile: { sub: 'me' } }) {
  render(
    <AuthContext value={value(user)}>
      <MemoryRouter initialEntries={[path]}>
        <Link to="/posts/p1?comment=c2">dòng chuông khác</Link>
        <Routes>
          <Route path="/posts/:postId" element={<PostPage />} />
          <Route path="/" element={<p>Trang chủ</p>} />
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  )
}

describe('PostPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    window.scrollTo = vi.fn()
  })
  afterEach(cleanup)

  const shown = () => screen.findByText('Sáng nay lên Sơn Trà.')

  it('has the comments below the card; the button of the card goes into the field', async () => {
    posts.get.mockResolvedValue(testPost())
    open()
    await shown()

    expect(screen.getByText('bình luận của p1, mở không')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Bình luận' }))
    expect(document.activeElement).toBe(screen.getByRole('textbox', { name: 'Viết bình luận' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('opens the comment of the address, and another one without loading again', async () => {
    posts.get.mockResolvedValue(testPost())
    open('/posts/p1?comment=c1')
    await shown()
    expect(screen.getByText('bình luận của p1, mở c1')).toBeTruthy()

    fireEvent.click(screen.getByRole('link', { name: 'dòng chuông khác' }))

    expect(screen.getByText('bình luận của p1, mở c2')).toBeTruthy()
    expect(posts.get).toHaveBeenCalledTimes(1)
  })

  it('starts at the top, unless the address scrolls to a comment', async () => {
    posts.get.mockResolvedValue(testPost())
    open('/posts/p1?comment=c1')
    await shown()
    expect(window.scrollTo).not.toHaveBeenCalled()
    cleanup()

    open()
    await shown()
    expect(window.scrollTo).toHaveBeenCalledWith(0, 0)
  })

  it('tells the remembered lists what changed here', async () => {
    posts.get.mockResolvedValue(testPost())
    open()
    await shown()

    fireEvent.click(screen.getByRole('button', { name: 'đổi bài' }))

    expect(await screen.findByText('đã đổi')).toBeTruthy()
    const [id, update] = vi.mocked(changeKeptPost).mock.calls[0]
    expect(id).toBe('p1')
    expect(update!(testPost()).text).toBe('đã đổi')
  })

  it('gone while commenting: says so and drops it from the lists', async () => {
    posts.get.mockResolvedValue(testPost())
    open()
    await shown()

    fireEvent.click(screen.getByRole('button', { name: 'mất bài' }))

    expect(screen.getByText('Bài viết không còn xem được')).toBeTruthy()
    expect(changeKeptPost).toHaveBeenCalledWith('p1')
  })

  it('says that a moderator removed the post', async () => {
    posts.get.mockResolvedValue(testPost())
    vi.mocked(moderationService.removePost).mockResolvedValue()
    open('/posts/p1', { profile: { sub: 'mod' }, access_token: tokenOf('MODERATOR') })
    await shown()

    for (const name of ['Tuỳ chọn bài viết', 'Gỡ vì vi phạm', 'Gỡ']) {
      fireEvent.click(screen.getByRole('button', { name }))
    }

    expect(await screen.findByText('Đã gỡ bài viết')).toBeTruthy()
    expect(screen.queryByText('Sáng nay lên Sơn Trà.')).toBeNull()
    expect(changeKeptPost).toHaveBeenCalledWith('p1')
  })

  it('a post that cannot be read is dropped from the lists', async () => {
    posts.get.mockRejectedValue({ status: 404 })
    open()

    await screen.findByText('Bài viết không còn xem được')
    expect(changeKeptPost).toHaveBeenCalledWith('p1')
  })

  it('is registered for signed-in people', () => {
    // Khung có cột bên nay bọc ngoài, nên tìm đúng nhóm trang đòi đăng nhập.
    const signedIn = router.routes[0]
      .children!.flatMap((it) => [it, ...(it.children ?? [])])
      .find((it) => (it.element as { type?: unknown } | undefined)?.type === RequireAuth)!
    expect(signedIn.children!.map((it) => it.path)).toContain(PATHS.post)
  })

  it('shows loading, then the post', async () => {
    posts.get.mockResolvedValue(testPost())
    open()
    expect(screen.getByRole('status', { name: 'Đang tải bài viết' })).toBeTruthy()

    expect(await screen.findByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    expect(posts.get).toHaveBeenCalledWith('p1')
  })

  it.each([404, 400])('says that the post cannot be seen (%i), with a way home', async (status) => {
    posts.get.mockRejectedValue({ status })
    open()

    expect(await screen.findByText('Bài viết không còn xem được')).toBeTruthy()
    fireEvent.click(screen.getByRole('link', { name: 'Về trang chủ' }))
    expect(screen.getByText('Trang chủ')).toBeTruthy()
  })

  it.each([503, 0])('offers to try again (%i)', async (status) => {
    posts.get.mockRejectedValueOnce({ status })
    posts.get.mockResolvedValue(testPost())
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
  })

  it('says it is gone after the post is deleted here', async () => {
    posts.get.mockResolvedValue(testPost())
    posts.remove.mockResolvedValue()
    open()
    fireEvent.click(await screen.findByRole('button', { name: 'Tuỳ chọn bài viết' }))
    fireEvent.click(screen.getByRole('button', { name: 'Xoá bài viết' }))
    fireEvent.click(screen.getByRole('button', { name: 'Xoá' }))

    await waitFor(() => expect(screen.getByText('Bài viết không còn xem được')).toBeTruthy())
  })

  it('sends a guest to sign in and remembers the comment of the link', async () => {
    const memory = createMemoryRouter(
      [{ element: <RequireAuth />, children: [{ path: PATHS.post, element: <PostPage /> }] }],
      { initialEntries: ['/posts/p1?comment=c9'] },
    )
    render(
      <AuthContext value={value(null)}>
        <RouterProvider router={memory} />
      </AuthContext>,
    )

    await waitFor(() => expect(authService.login).toHaveBeenCalledWith('/posts/p1?comment=c9'))
    expect(posts.get).not.toHaveBeenCalled()
  })
})
