import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { StrictMode, type ReactNode } from 'react'
import { MemoryRouter, useNavigate } from 'react-router'
import { Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostList } from '@/components/post/PostList'
import { changeKeptPost, forgetKeptLists } from '@/hooks/usePostList'
import type { ListedPage } from '@/hooks/usePostList'
import { socialService } from '@/services/socialService'
import type { Post } from '@/types/post'

const who = { sub: 'an' }
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: who }, loading: false }) }))
vi.mock('@/components/post/PostCard', () => ({
  PostCard: ({
    post,
    onChange,
    onRemove,
    follow,
  }: {
    post: Post
    follow?: ReactNode
    onChange: (update: (post: Post) => Post) => void
    onRemove: () => void
  }) => (
    <article>
      {post.text}
      {follow}
      <button type="button" onClick={() => onChange((it) => ({ ...it, text: `${it.text} sửa` }))}>
        đổi {post.id}
      </button>
      <button type="button" onClick={onRemove}>
        gỡ {post.id}
      </button>
    </article>
  ),
}))
vi.mock('@/components/post/ComposerBox', () => ({
  ComposerBox: ({ onPosted }: { onPosted: (post: Post) => void }) => (
    <button type="button" onClick={() => onPosted({ id: 'moi', text: 'bài mới' } as Post)}>
      viết
    </button>
  ),
}))

vi.mock('@/services/socialService', () => ({
  socialService: { follow: vi.fn(), unfollow: vi.fn() },
}))

const post = (id: string) => ({ id, text: `bài ${id}`, author: { userId: `u${id[0]}` } }) as Post
const page = (ids: string[], more: Partial<ListedPage> = {}): ListedPage => ({
  items: ids.map(post),
  nextCursor: null,
  emptyCircle: false,
  ...more,
})
const texts = () => screen.queryAllByRole('article').map((it) => it.firstChild?.textContent)
const view = () =>
  window.IntersectionObserver as unknown as { show: (next?: (it: Element) => boolean) => void }

let run = 0
const load = vi.fn<(cursor?: string) => Promise<ListedPage>>()

/** Mỗi test một khoá lịch sử riêng, để không ai dùng lại danh sách của test trước. */
function open({
  composer = false,
  strict = false,
  second = false,
  onMissing = undefined as undefined | (() => void),
} = {}) {
  function Other() {
    const navigate = useNavigate()
    return (
      <>
        <button type="button" onClick={() => void navigate(-1)}>
          về
        </button>
        {second && <PostList name="posts" load={load} empty={<p>chưa có gì</p>} />}
      </>
    )
  }
  function List() {
    const navigate = useNavigate()
    return (
      <>
        <button type="button" onClick={() => void navigate('/bai')}>
          mở bài
        </button>
        <PostList
          name="feed"
          load={load}
          composer={composer}
          empty={<p>chưa có gì</p>}
          onMissing={onMissing}
        />
      </>
    )
  }
  const tree = (
    <MemoryRouter initialEntries={[{ pathname: '/', key: `k${++run}` }]}>
      <Routes>
        <Route path="/" element={<List />} />
        <Route path="/bai" element={<Other />} />
      </Routes>
    </MemoryRouter>
  )
  render(strict ? <StrictMode>{tree}</StrictMode> : tree)
}

describe('PostList', () => {
  beforeEach(() => {
    load.mockReset()
    who.sub = 'an'
    view().show()
  })
  afterEach(cleanup)

  it('loads on scrolling, goes on after short and empty pages, stops at the end', async () => {
    load
      .mockResolvedValueOnce(page(['1'], { nextCursor: 'a' }))
      .mockResolvedValueOnce(page([], { nextCursor: 'b' }))
      .mockResolvedValueOnce(page(['2']))
    open()

    expect(await screen.findByText('Bạn đã xem hết')).toBeTruthy()
    expect(texts()).toEqual(['bài 1', 'bài 2'])
    expect(load.mock.calls.map(([cursor]) => cursor)).toEqual([undefined, 'a', 'b'])
  })

  it('does not ask for more while the end is far away', async () => {
    view().show(() => false)
    load.mockResolvedValue(page(['1'], { nextCursor: 'a' }))
    open()

    await screen.findByText('bài 1')
    await act(async () => {})
    expect(load).toHaveBeenCalledTimes(1)

    load.mockResolvedValue(page(['2']))
    act(() => view().show())
    expect(await screen.findByText('bài 2')).toBeTruthy()
  })

  it('asks once for each cursor, also under StrictMode', async () => {
    load.mockResolvedValueOnce(page(['1'], { nextCursor: 'a' })).mockResolvedValueOnce(page(['2']))
    open({ strict: true })

    await screen.findByText('Bạn đã xem hết')
    expect(load.mock.calls.map(([cursor]) => cursor)).toEqual([undefined, 'a'])
  })

  it('draws a post once even when two pages bring it', async () => {
    load
      .mockResolvedValueOnce(page(['1', '2'], { nextCursor: 'a' }))
      .mockResolvedValueOnce(page(['2', '3']))
    open()

    await screen.findByText('bài 3')
    expect(texts()).toEqual(['bài 1', 'bài 2', 'bài 3'])
  })

  it('keeps the posts after a 503 and tries the same cursor again', async () => {
    load
      .mockResolvedValueOnce(page(['1'], { nextCursor: 'a' }))
      .mockRejectedValueOnce({ status: 503 })
      .mockResolvedValueOnce(page(['2']))
    open()

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được bài viết')
    expect(texts()).toEqual(['bài 1'])
    expect(load).toHaveBeenCalledTimes(2)
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByText('bài 2')).toBeTruthy()
    expect(load).toHaveBeenLastCalledWith('a')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('is one list, with no line between the posts of the circle and the others', async () => {
    load.mockResolvedValueOnce(page(['1'], { nextCursor: 'a' })).mockResolvedValueOnce(page(['2']))
    open()

    await screen.findByText('bài 2')
    expect(screen.queryByRole('heading', { level: 2 })).toBeNull()
  })

  it('invites a person without friends', async () => {
    load.mockResolvedValue(page(['1'], { emptyCircle: true }))
    open()

    await screen.findByText('bài 1')
    expect(screen.getByRole('link', { name: 'Tìm bạn bè' }).getAttribute('href')).toBe('/people')
  })

  it('shows the friendly page when there is no post, without "đã xem hết"', async () => {
    load.mockResolvedValue(page([]))
    open()

    expect(await screen.findByText('chưa có gì')).toBeTruthy()
    expect(screen.queryByText('Bạn đã xem hết')).toBeNull()
    expect(screen.queryByRole('heading', { level: 2 })).toBeNull()
  })

  it('puts a new post on top at once and never twice', async () => {
    view().show(() => false)
    load.mockResolvedValueOnce(page(['1'], { nextCursor: 'a' }))
    open({ composer: true })
    await screen.findByText('bài 1')

    fireEvent.click(screen.getByRole('button', { name: 'viết' }))
    expect(texts()).toEqual(['bài mới', 'bài 1'])

    load.mockResolvedValueOnce(page(['moi', '2']))
    act(() => view().show())
    await screen.findByText('bài 2')
    expect(texts()).toEqual(['bài mới', 'bài 1', 'bài 2'])
  })

  it('keeps what a card changes and drops what it removes', async () => {
    load.mockResolvedValue(page(['1', '2']))
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'đổi 1' }))
    fireEvent.click(screen.getByRole('button', { name: 'gỡ 2' }))

    expect(texts()).toEqual(['bài 1 sửa'])
  })

  it('shows the same posts again on the way back, at the same place', async () => {
    const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    load.mockResolvedValue(page(['1']))
    open()
    await screen.findByText('bài 1')
    Object.defineProperty(window, 'scrollY', { value: 640, configurable: true })

    fireEvent.click(screen.getByRole('button', { name: 'mở bài' }))
    Object.defineProperty(window, 'scrollY', { value: 0, configurable: true })
    fireEvent.click(screen.getByRole('button', { name: 'về' }))

    await waitFor(() => expect(texts()).toEqual(['bài 1']))
    expect(load).toHaveBeenCalledTimes(1)
    expect(scrollTo).toHaveBeenLastCalledWith(0, 640)
    scrollTo.mockRestore()
  })

  it.each([
    ['another person signed in', () => (who.sub = 'binh')],
    ['five minutes passed', () => vi.spyOn(Date, 'now').mockReturnValue(Date.now() + 300_001)],
  ])('loads again on the way back when %s', async (_, happens) => {
    load.mockResolvedValue(page(['1']))
    open()
    await screen.findByText('bài 1')
    fireEvent.click(screen.getByRole('button', { name: 'mở bài' }))
    happens()
    fireEvent.click(screen.getByRole('button', { name: 'về' }))

    await waitFor(() => expect(load).toHaveBeenCalledTimes(2))
    vi.mocked(Date.now).mockRestore?.()
  })

  it('keeps what is loaded when the feed expired and starts again on request', async () => {
    const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    load
      .mockResolvedValueOnce(page(['1'], { nextCursor: 'a' }))
      .mockRejectedValueOnce({ status: 410, code: 'FEED_EXPIRED' })
      .mockResolvedValueOnce(page(['9']))
    open()

    expect((await screen.findByRole('alert')).textContent).toContain('đã mở quá lâu')
    expect(texts()).toEqual(['bài 1'])
    expect(screen.queryByRole('button', { name: 'Thử lại' })).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Tải lại' }))

    await screen.findByText('bài 9')
    expect(texts()).toEqual(['bài 9'])
    expect(load).toHaveBeenLastCalledWith(undefined)
    expect(screen.queryByRole('alert')).toBeNull()
    scrollTo.mockRestore()
  })

  it('follows from the card at once, keeps the place, and goes back on error', async () => {
    const follow = vi.mocked(socialService.follow)
    let answer!: () => void
    follow.mockReturnValueOnce(new Promise((done) => (answer = () => done(undefined as never))))
    // Hai bài '2a', '2b' cùng một người đăng.
    load.mockResolvedValue(page(['1', '2a', '2b'], { followable: ['2a', '2b'] }))
    open()
    await screen.findByText('bài 2a', { exact: false })
    const names = () => screen.queryAllByRole('article').map((it) => it.firstChild?.textContent)
    expect(screen.getAllByRole('button', { name: 'Theo dõi' })).toHaveLength(2)

    fireEvent.click(screen.getAllByRole('button', { name: 'Theo dõi' })[0])

    expect(screen.getAllByRole('button', { name: 'Đang theo dõi' })).toHaveLength(2)
    expect(follow).toHaveBeenCalledWith('u2')
    expect(names()).toEqual(['bài 1', 'bài 2a', 'bài 2b'])
    await act(async () => answer())
    expect(screen.getAllByRole('button', { name: 'Đang theo dõi' })).toHaveLength(2)

    vi.mocked(socialService.unfollow).mockRejectedValueOnce({ status: 503 })
    fireEvent.click(screen.getAllByRole('button', { name: 'Đang theo dõi' })[0])

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa làm được')
    expect(screen.getAllByRole('button', { name: 'Đang theo dõi' })).toHaveLength(2)
  })

  it('tells the caller when the person cannot be read at all', async () => {
    const onMissing = vi.fn()
    load.mockRejectedValue({ status: 404 })
    open({ onMissing })

    await waitFor(() => expect(onMissing).toHaveBeenCalled())
    expect(screen.queryByRole('alert')).toBeNull()
  })

  const leaveAndReturn = async (meanwhile: () => void) => {
    load.mockResolvedValue(page(['1', '2']))
    open()
    await screen.findByText('bài 2')
    fireEvent.click(screen.getByRole('button', { name: 'mở bài' }))
    meanwhile()
    fireEvent.click(screen.getByRole('button', { name: 'về' }))
    await screen.findByRole('button', { name: 'mở bài' })
  }

  it('shows on the way back what was changed or deleted elsewhere', async () => {
    await leaveAndReturn(() => {
      changeKeptPost('1', (it) => ({ ...it, text: 'bài đã sửa' }))
      changeKeptPost('2')
    })
    expect(texts()).toEqual(['bài đã sửa'])
    expect(load).toHaveBeenCalledTimes(1)
  })

  it('takes what one list changes or drops into the lists left before', async () => {
    load.mockResolvedValue(page(['1', '2']))
    open({ second: true })
    await screen.findByText('bài 2')
    fireEvent.click(screen.getByRole('button', { name: 'mở bài' }))
    fireEvent.click(await screen.findByRole('button', { name: 'đổi 1' }))
    fireEvent.click(screen.getByRole('button', { name: 'gỡ 2' }))
    fireEvent.click(screen.getByRole('button', { name: 'về' }))
    await screen.findByRole('button', { name: 'mở bài' })

    expect(texts()).toEqual(['bài 1 sửa'])
    expect(load).toHaveBeenCalledTimes(2)
  })

  it('loads again after the lists were forgotten', async () => {
    await leaveAndReturn(forgetKeptLists)
    await waitFor(() => expect(load).toHaveBeenCalledTimes(2))
  })

  it('does not remember a list that was on screen when the lists were forgotten', async () => {
    load.mockResolvedValue(page(['1']))
    open()
    await screen.findByText('bài 1')
    forgetKeptLists()
    fireEvent.click(screen.getByRole('button', { name: 'mở bài' }))
    fireEvent.click(screen.getByRole('button', { name: 'về' }))
    await waitFor(() => expect(load).toHaveBeenCalledTimes(2))
  })
})
