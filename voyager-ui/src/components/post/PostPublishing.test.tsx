import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { useState } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostCard } from '@/components/post/PostCard'
import { testPost } from '@/components/post/testPost'
import { AuthContext } from '@/contexts/authContext'
import { postSignals } from '@/contexts/postSignals'
import { PublishedContext } from '@/contexts/publishedContext'
import { postService } from '@/services/postService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: {
    create: vi.fn(),
    get: vi.fn(),
    update: vi.fn(),
    remove: vi.fn(),
    retryPublishing: vi.fn(),
    discardPublishing: vi.fn(),
    narrow: vi.fn(),
  },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/commentService', () => ({ commentService: { setCommenting: vi.fn() } }))

const posts = vi.mocked(postService)
const onRemove = vi.fn()
const published = vi.fn()

function Card({ first }: { first: Post }) {
  const [post, setPost] = useState(first)
  return <PostCard post={post} onChange={(update) => setPost(update)} onRemove={onRemove} />
}

function show(post: Post) {
  const user = { profile: { sub: 'me' } } as never
  render(
    <AuthContext value={{ user, loading: false, refresh: async () => {} }}>
      <MemoryRouter>
        <PublishedContext value={published}>
          <Card first={post} />
        </PublishedContext>
      </MemoryRouter>
    </AuthContext>,
  )
}
const click = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }))
const button = (name: string | RegExp) => screen.queryByRole('button', { name })
const menuItems = () => {
  click('Tuỳ chọn bài viết')
  const menu = screen.getByRole('button', { name: 'Tuỳ chọn bài viết' }).parentElement!
  return within(menu)
    .getAllByRole('button')
    .slice(1)
    .map((it) => it.lastChild!.textContent)
}

const publishing = testPost({ publishing: { state: 'PUBLISHING', draft: null } })
const cancelled = testPost({ publishing: { state: 'CANCELLED', draft: null } })
const draft = {
  text: 'Chữ của bản sửa',
  visibility: 'FRIENDS' as const,
  attachments: [],
  mentions: [],
}
const saving = testPost({ publishing: { state: 'SAVING', draft } })
const failed = testPost({ publishing: { state: 'SAVE_FAILED', draft } })

describe('a post that is not out yet', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(userService.getMe).mockReturnValue(new Promise(() => {}))
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('says it is being posted and only lets the author delete it', () => {
    show(publishing)

    expect(screen.getByText('Đang đăng')).toBeTruthy()
    for (const name of [/Thích/, 'Bình luận', 'Chia sẻ']) expect(button(name)).toBeNull()
    expect(menuItems()).toEqual(['Xoá bài viết'])
  })

  it('asks again every 3 seconds for 30 seconds, and the label goes when it is out', async () => {
    vi.useFakeTimers()
    posts.get.mockResolvedValue(publishing)
    show(publishing)

    await act(() => vi.advanceTimersByTimeAsync(60_000))

    expect(posts.get).toHaveBeenCalledTimes(10)

    cleanup()
    posts.get.mockReset().mockResolvedValue(testPost())
    show(publishing)
    await act(() => vi.advanceTimersByTimeAsync(3_000))
    expect(screen.queryByText('Đang đăng')).toBeNull()
    expect(button('Bình luận')).toBeTruthy()
    await act(() => vi.advanceTimersByTimeAsync(30_000))
    expect(posts.get).toHaveBeenCalledTimes(1)
  })

  it('asks on a signal, and asks nothing for a post that waits for nothing', async () => {
    vi.useFakeTimers()
    posts.get.mockResolvedValue(testPost())
    show(publishing)

    await act(async () => postSignals.tell({ postId: 'p1', commentId: null }))

    expect(screen.queryByText('Đang đăng')).toBeNull()
    await act(() => vi.advanceTimersByTimeAsync(60_000))
    expect(posts.get).toHaveBeenCalledTimes(1)
  })

  it('keeps the content of a cancelled post and posts it again', async () => {
    posts.retryPublishing
      .mockRejectedValueOnce({ status: 429, code: 'POST_LIMIT' })
      .mockResolvedValueOnce(publishing)
    show(cancelled)

    expect(screen.getByText('Chưa đăng được')).toBeTruthy()
    expect(screen.getByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    expect(button('Bình luận')).toBeNull()
    expect(button('Tuỳ chọn bài viết')).toBeNull()

    click('Đăng lại')
    expect((await screen.findByRole('alert')).textContent).toContain('50 bài')

    click('Đăng lại')
    expect(await screen.findByText('Đang đăng')).toBeTruthy()
    expect(posts.retryPublishing).toHaveBeenLastCalledWith('p1')
  })

  it('drops a cancelled post only after asking', async () => {
    posts.discardPublishing.mockResolvedValue()
    show(cancelled)

    click('Bỏ')
    expect(posts.discardPublishing).not.toHaveBeenCalled()
    click('Bỏ bài')

    await waitFor(() => expect(onRemove).toHaveBeenCalled())
    expect(posts.discardPublishing).toHaveBeenCalledWith('p1')
  })

  it('shows the author the edit that is being saved', () => {
    show(saving)

    expect(screen.getByText('Đang lưu')).toBeTruthy()
    expect(screen.getByText('Chữ của bản sửa')).toBeTruthy()
    expect(screen.queryByText('Sáng nay lên Sơn Trà.')).toBeNull()
    expect(screen.getByText('Bạn bè')).toBeTruthy()
    expect(button('Bình luận')).toBeTruthy()
    expect(menuItems()).toEqual(['Thu hẹp người xem', 'Xoá bài viết'])
  })

  it('narrows who may see it while the edit waits', async () => {
    posts.narrow
      .mockRejectedValueOnce({ status: 409, code: 'POST_PUBLISHING' })
      .mockResolvedValueOnce(
        testPost({
          visibility: 'ONLY_ME',
          publishing: { state: 'SAVING', draft: { ...draft, visibility: 'ONLY_ME' } },
        }),
      )
    show(saving)
    click('Tuỳ chọn bài viết')
    click(/Thu hẹp người xem/)

    expect(screen.queryByRole('radio', { name: /Công khai/ })).toBeNull()
    fireEvent.click(screen.getByRole('radio', { name: /Chỉ mình tôi/ }))
    click('Thu hẹp')
    expect((await screen.findByRole('alert')).textContent).toContain('đang được đăng')

    click('Thu hẹp')
    await waitFor(() => expect(screen.queryByRole('radio')).toBeNull())
    expect(posts.narrow).toHaveBeenLastCalledWith('p1', 'ONLY_ME')
    expect(screen.getByText('Chỉ mình tôi')).toBeTruthy()
  })

  it('shows the live post when saving failed, with the edit still in the dialog', async () => {
    posts.update.mockRejectedValue({ status: 409, code: 'POST_PUBLISHING' })
    posts.get.mockResolvedValue(saving)
    show(failed)

    expect(screen.getByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    expect(screen.getByText(/Chưa lưu được bản sửa/)).toBeTruthy()

    click('Tuỳ chọn bài viết')
    click(/Sửa bài viết/)
    const box = screen.getByRole('textbox', { name: 'Nội dung bài viết' }) as HTMLTextAreaElement
    expect(box.value).toBe('Chữ của bản sửa')
    expect(screen.getByRole('button', { name: 'Người xem: Bạn bè' })).toBeTruthy()

    click('Lưu')

    expect((await screen.findByRole('alert')).textContent).toContain('đang được đăng')
    expect(posts.update).toHaveBeenCalledWith('p1', {
      version: 1,
      text: 'Chữ của bản sửa',
      mentions: undefined,
      visibility: 'FRIENDS',
      attachmentIds: [],
    })
  })

  it('tries a failed edit again, or drops it and keeps the live post', async () => {
    posts.retryPublishing.mockResolvedValue(saving)
    show(failed)
    click('Thử lại')
    expect(await screen.findByText('Đang lưu')).toBeTruthy()
    cleanup()

    posts.discardPublishing.mockResolvedValue()
    show(failed)
    click('Bỏ')
    click('Bỏ bản sửa')

    await waitFor(() => expect(screen.queryByText(/Chưa lưu được bản sửa/)).toBeNull())
    expect(screen.getByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    expect(onRemove).not.toHaveBeenCalled()
  })

  it('a share that is still being posted goes up at once and counts nothing yet', async () => {
    const shared = testPost({ id: 'p2', publishing: { state: 'PUBLISHING', draft: null } })
    posts.create.mockResolvedValue({ ...shared, text: '' })
    vi.mocked(userService.getMe).mockResolvedValue({ visibility: 'MEMBERS' } as never)
    show(testPost())

    click('Chia sẻ')
    click(/Chia sẻ lên trang của bạn/)
    const send = await screen.findByRole('button', { name: 'Đăng' })
    await waitFor(() => expect(send.getAttribute('aria-disabled')).toBe('false'))
    fireEvent.click(send)

    expect(await screen.findByText(/Bài chia sẻ đang được đăng/)).toBeTruthy()
    expect(published).toHaveBeenCalledWith(expect.objectContaining({ id: 'p2' }))
    expect(screen.queryByText(/lượt chia sẻ/)).toBeNull()
  })
})
