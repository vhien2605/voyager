import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, MemoryRouter, Route, RouterProvider, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { testPost } from '@/components/post/testPost'
import { PATHS } from '@/constants/paths'
import { AuthContext } from '@/contexts/authContext'
import { PostPage } from '@/pages/Post/PostPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { router } from '@/routes/router'
import { authService } from '@/services/authService'
import { postService } from '@/services/postService'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/authService', () => ({ authService: { login: vi.fn() } }))
const posts = vi.mocked(postService)

const value = (user: unknown) => ({
  user: user as never,
  loading: false,
  refresh: async () => {},
})

function open() {
  render(
    <AuthContext value={value({ profile: { sub: 'me' } })}>
      <MemoryRouter initialEntries={['/posts/p1']}>
        <Routes>
          <Route path="/posts/:postId" element={<PostPage />} />
          <Route path="/" element={<p>Trang chủ</p>} />
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  )
}

describe('PostPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('is registered for signed-in people', () => {
    const signedIn = router.routes[0].children!.find((it) => it.children)!
    expect(signedIn.children!.map((it) => it.path)).toContain(PATHS.post)
  })

  it('shows loading, then the post', async () => {
    posts.get.mockResolvedValue(testPost())
    open()
    expect(screen.getByRole('status').textContent).toContain('Đang tải bài viết')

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
