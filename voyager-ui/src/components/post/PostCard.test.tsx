import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostCard } from '@/components/post/PostCard'
import { tokenOf } from '@/components/post/testComments'
import { testPost } from '@/components/post/testPost'
import { AuthContext } from '@/contexts/authContext'
import { commentService } from '@/services/commentService'
import { moderationService } from '@/services/moderationService'
import { postService } from '@/services/postService'
import { reactionService } from '@/services/reactionService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/commentService', () => ({ commentService: { setCommenting: vi.fn() } }))
vi.mock('@/services/reactionService', () => ({
  reactionService: { put: vi.fn(), remove: vi.fn(), people: vi.fn() },
}))
vi.mock('@/components/post/PostDialog', () => ({
  PostDialog: ({ onClose }: { onClose: () => void }) => (
    <button type="button" onClick={onClose}>
      hộp bài
    </button>
  ),
}))
vi.mock('@/services/moderationService', () => ({
  moderationService: { removePost: vi.fn(), removeComment: vi.fn() },
}))
const posts = vi.mocked(postService)

const onChange = vi.fn()
const onRemove = vi.fn()

function show(post: Post, me = 'me', onComment?: () => void) {
  const user = { profile: { sub: me } } as never
  return render(
    <AuthContext value={{ user, loading: false, refresh: async () => {} }}>
      <MemoryRouter>
        <PostCard post={post} onChange={onChange} onRemove={onRemove} onComment={onComment} />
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

const busy = {
  commentCount: 3,
  shareCount: 2,
  reactions: {
    total: 1,
    counts: { LIKE: 1, LOVE: 0, HAHA: 0, WOW: 0, SAD: 0, ANGRY: 0 },
    mine: null,
  },
}
/** Áp mọi lần `onChange` lên bài, như cha của thẻ làm. */
const applied = (post: Post) => onChange.mock.calls.reduce((now, [update]) => update(now), post)

describe('PostCard with its parts', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(userService.getMe).mockReturnValue(new Promise(() => {}))
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('shows the counts and the row of buttons, with room for the menu of reactions', () => {
    const { container } = show(testPost(busy))

    expect(screen.getByRole('button', { name: /1 cảm xúc/ })).toBeTruthy()
    expect(screen.getByRole('button', { name: '3 bình luận' })).toBeTruthy()
    expect(screen.getByText('2 lượt chia sẻ')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Thích' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Bình luận' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Chia sẻ' })).toBeTruthy()
    expect(container.querySelector('.overflow-hidden [aria-keyshortcuts]')).toBeNull()
  })

  it('says nothing about a number that is 0', () => {
    show(testPost())
    expect(screen.queryByText(/\d+ (bình luận|lượt chia sẻ|cảm xúc)/)).toBeNull()
  })

  it('leaves out only the number that is 0', () => {
    show(testPost({ shareCount: 2 }))
    expect(screen.queryByText('0 bình luận')).toBeNull()
    cleanup()
    show(testPost({ commentCount: 3 }))
    expect(screen.queryByText('0 lượt chia sẻ')).toBeNull()
  })

  it('has neither line for a read-only post', () => {
    show(testPost({ ...busy, readOnly: true }))
    expect(
      screen.queryByRole('button', { name: /bình luận|Bình luận|Thích|cảm xúc|Chia sẻ/ }),
    ).toBeNull()
    expect(screen.queryByText('2 lượt chia sẻ')).toBeNull()
  })

  it.each(['Bình luận', '3 bình luận'])('"%s" opens the box over the page', (name) => {
    show(testPost(busy))
    expect(screen.queryByText('hộp bài')).toBeNull()
    click(name)
    click('hộp bài')
    expect(screen.queryByText('hộp bài')).toBeNull()
  })

  it.each(['Bình luận', '3 bình luận'])('"%s" calls onComment when given', (name) => {
    const onComment = vi.fn()
    show(testPost(busy), 'me', onComment)
    click(name)
    expect(onComment).toHaveBeenCalled()
    expect(screen.queryByText('hộp bài')).toBeNull()
  })

  it.each([
    [true, 'Tắt bình luận', false],
    [false, 'Bật bình luận', true],
  ])('turns commenting (open %s) with "%s"', async (commentsOpen, name, next) => {
    vi.mocked(commentService.setCommenting).mockResolvedValue()
    show(testPost({ commentsOpen }))
    click('Tuỳ chọn bài viết')
    click(name)

    await waitFor(() => expect(onChange).toHaveBeenCalled())
    expect(commentService.setCommenting).toHaveBeenCalledWith('p1', next)
    expect(applied(testPost({ commentsOpen })).commentsOpen).toBe(next)
  })

  it('says when commenting could not be turned off, and changes nothing', async () => {
    vi.mocked(commentService.setCommenting).mockRejectedValue({ status: 503 })
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Tắt bình luận')

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa tắt được bình luận')
    expect(onChange).not.toHaveBeenCalled()
  })

  const gone = async () => {
    expect((await screen.findByRole('status')).textContent).toContain('Bài viết không còn xem được')
    expect(screen.queryByText('Sáng nay lên Sơn Trà.')).toBeNull()
  }

  it('a post gone while turning commenting off: a short notice, then it is removed', async () => {
    vi.mocked(commentService.setCommenting).mockRejectedValue({ status: 404 })
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Tắt bình luận')

    await gone()
    expect(onRemove).not.toHaveBeenCalled()
    click('Đóng thông báo')
    expect(onRemove).toHaveBeenCalled()
  })

  it('a post gone while reacting: the notice removes it by itself after a while', async () => {
    vi.useFakeTimers()
    vi.mocked(reactionService.put).mockRejectedValue({ status: 404 })
    show(testPost())
    click('Thích')
    await act(() => vi.advanceTimersByTimeAsync(400))

    expect(screen.getByRole('status').textContent).toContain('Bài viết không còn xem được')
    await act(() => vi.advanceTimersByTimeAsync(6000))
    expect(onRemove).toHaveBeenCalledTimes(1)
  })

  it('a post gone while editing: the text stays, closing the composer removes it', async () => {
    posts.update.mockRejectedValue({ status: 404 })
    show(testPost())
    click('Tuỳ chọn bài viết')
    click('Sửa bài viết')
    fireEvent.change(screen.getByRole('textbox'), { target: { value: 'của tôi' } })
    click('Lưu')

    await screen.findByRole('alert')
    expect((screen.getByRole('textbox') as HTMLTextAreaElement).value).toBe('của tôi')
    expect(onRemove).not.toHaveBeenCalled()
    click('Đóng')
    click('Bỏ thay đổi')
    expect(onRemove).toHaveBeenCalled()
  })
})

describe('PostCard for a moderator', () => {
  const remove = vi.mocked(moderationService.removePost)
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(userService.getMe).mockReturnValue(new Promise(() => {}))
  })
  afterEach(cleanup)

  function as(role: string, post = testPost(), me = 'mod') {
    const user = { profile: { sub: me }, access_token: tokenOf(role) } as never
    render(
      <AuthContext value={{ user, loading: false, refresh: async () => {} }}>
        <MemoryRouter>
          <PostCard post={post} onChange={onChange} onRemove={onRemove} />
        </MemoryRouter>
      </AuthContext>,
    )
  }
  const items = () =>
    ['Sửa bài viết', 'Xoá bài viết', 'Gỡ vì vi phạm'].filter((name) =>
      screen.queryByRole('button', { name }),
    )
  const ask = () => {
    click('Tuỳ chọn bài viết')
    click('Gỡ vì vi phạm')
  }

  it('a user has no menu on the post of somebody else', () => {
    as('USER')
    expect(menu()).toBeNull()
  })

  it.each(['MODERATOR', 'ADMIN', 'SUPER_ADMIN'])(
    '%s only removes the post of somebody else, also a read-only one',
    (role) => {
      as(role, testPost({ readOnly: true }))
      click('Tuỳ chọn bài viết')
      expect(items()).toEqual(['Gỡ vì vi phạm'])
      expect(screen.queryByRole('button', { name: /Thích|Bình luận|Chia sẻ/ })).toBeNull()
    },
  )

  it('a moderator has the usual menu on their own post', () => {
    as('MODERATOR', testPost(), testPost().author.userId)
    click('Tuỳ chọn bài viết')
    expect(items()).toEqual(['Sửa bài viết', 'Xoá bài viết'])
  })

  it('asks first, then removes and says why the post left', async () => {
    remove.mockResolvedValue()
    as('MODERATOR')
    ask()
    expect(screen.getByRole('dialog', { name: 'Gỡ bài viết này?' }).textContent).toContain(
      'Bài cùng bình luận, cảm xúc, ảnh sẽ mất hẳn và người đăng được báo. Không lấy lại được.',
    )
    expect(remove).not.toHaveBeenCalled()

    click('Gỡ')

    await waitFor(() => expect(onRemove).toHaveBeenCalledWith('moderated'))
    expect(remove).toHaveBeenCalledWith('p1')
    expect(posts.remove).not.toHaveBeenCalled()
  })

  it('a post already gone: the usual notice, not "removed"', async () => {
    remove.mockRejectedValue({ status: 404 })
    as('MODERATOR')
    ask()
    click('Gỡ')

    expect((await screen.findByRole('status')).textContent).toContain('Bài viết không còn xem được')
    expect(onRemove).not.toHaveBeenCalled()
    click('Đóng thông báo')
    expect(onRemove).toHaveBeenCalled()
  })

  it.each([
    [403, 'Bạn không còn quyền gỡ nội dung'],
    [503, 'Chưa gỡ được. Vui lòng thử lại.'],
  ])('on %i says so and keeps the post', async (status, message) => {
    remove.mockRejectedValue({ status })
    as('MODERATOR')
    ask()
    click('Gỡ')

    expect((await screen.findByRole('alert')).textContent).toContain(message)
    expect(onRemove).not.toHaveBeenCalled()
  })
})
