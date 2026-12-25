import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostCard } from '@/components/post/PostCard'
import { testPost } from '@/components/post/testPost'
import { AuthContext } from '@/contexts/authContext'
import { postService } from '@/services/postService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
const posts = vi.mocked(postService)

const onChange = vi.fn()
const onRemove = vi.fn()

function show(post: Post, me = 'me') {
  const user = { profile: { sub: me } } as never
  return render(
    <AuthContext value={{ user, loading: false, refresh: async () => {} }}>
      <MemoryRouter>
        <PostCard post={post} onChange={onChange} onRemove={onRemove} />
      </MemoryRouter>
    </AuthContext>,
  )
}
const menu = () => screen.queryByRole('button', { name: 'Tuỳ chọn bài viết' })
const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }))

describe('PostCard', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(userService.getMe).mockReturnValue(new Promise(() => {}))
  })
  afterEach(cleanup)

  it('shows who wrote it, when, for whom, and links to the profile and the page of the post', () => {
    show(testPost({ visibility: 'FRIENDS' }))

    expect(screen.getByRole('link', { name: 'Minh Anh' }).getAttribute('href')).toBe('/u/minhanh')
    const time = screen.getByRole('link', { name: /trước|Vừa xong/ })
    expect(time.getAttribute('href')).toBe('/posts/p1')
    expect(time.getAttribute('title')).toContain('2026')
    expect(screen.getByText('Bạn bè')).toBeTruthy()
    expect(screen.queryByText('Đã chỉnh sửa')).toBeNull()
  })

  it('says that a post was edited', () => {
    show(testPost({ editedAt: '2026-01-06T03:00:00Z' }))
    expect(screen.getByText('Đã chỉnh sửa')).toBeTruthy()
  })

  it('shows markup as text and keeps line breaks', () => {
    const text = '<script>alert(1)</script>\n<img src=x onerror=alert(2)>'
    const { container } = show(testPost({ text }))

    const shown = screen.getByText((_, node) => node?.tagName === 'P' && node.textContent === text)
    expect(shown.className).toContain('whitespace-pre-wrap')
    expect(shown.className).toContain('wrap-anywhere')
    expect(container.querySelector('script, img[src="x"]')).toBeNull()
  })

  it('cuts a long text until asked for more', () => {
    const text = `${'a'.repeat(1000)} hết`
    show(testPost({ text }))
    expect(screen.queryByText(/hết$/)).toBeNull()

    click('Xem thêm')

    expect(screen.getByText(text)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('cuts a text of many short lines too, and leaves a short one whole', () => {
    show(testPost({ text: Array.from({ length: 30 }, (_, i) => `dòng ${i}`).join('\n') }))
    expect(screen.queryByText(/dòng 29/)).toBeNull()
    cleanup()
    show(testPost())
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('has no link and no name for an author who cannot be shown', () => {
    const author = { ...testPost().author, userId: 'x', username: null, displayName: null }
    show(testPost({ author }))

    expect(screen.getByText('Người dùng Voyager')).toBeTruthy()
    expect(screen.getAllByRole('link')).toHaveLength(1)
  })

  it('has a menu only on my own post', () => {
    show(testPost(), 'somebody-else')
    expect(menu()).toBeNull()
  })

  it('opens the composer to edit and gives the new version to the list', async () => {
    posts.update.mockResolvedValue(testPost({ text: 'mới', version: 2 }))
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Sửa bài viết')

    fireEvent.change(screen.getByRole('textbox'), { target: { value: 'mới' } })
    click('Lưu')

    await waitFor(() => expect(onChange).toHaveBeenCalled())
    expect(onChange.mock.calls[0][0](testPost())).toEqual(testPost({ text: 'mới', version: 2 }))
  })

  it('asks before deleting and says that it cannot be undone', async () => {
    posts.remove.mockResolvedValue()
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Xoá bài viết')

    expect(screen.getByRole('dialog').textContent).toContain('không thể hoàn tác')
    expect(posts.remove).not.toHaveBeenCalled()
    click('Huỷ')
    expect(screen.queryByRole('dialog')).toBeNull()

    click('Tuỳ chọn bài viết')
    click('Xoá bài viết')
    click('Xoá')

    await waitFor(() => expect(onRemove).toHaveBeenCalled())
    expect(posts.remove).toHaveBeenCalledWith('p1')
  })

  it('keeps the post when deleting fails', async () => {
    posts.remove.mockRejectedValue({ status: 503 })
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Xoá bài viết')
    click('Xoá')

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa làm được')
    expect(onRemove).not.toHaveBeenCalled()
  })

  it('closes the menu with Escape', () => {
    show(testPost())
    click('Tuỳ chọn bài viết')
    fireEvent.keyDown(screen.getByRole('button', { name: 'Sửa bài viết' }), { key: 'Escape' })
    expect(screen.queryByRole('button', { name: 'Sửa bài viết' })).toBeNull()
  })
})
