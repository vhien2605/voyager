import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostCardMedia } from '@/components/post/PostCardMedia'
import { testFile } from '@/components/post/testFiles'
import { testPost } from '@/components/post/testPost'
import { AuthContext } from '@/contexts/authContext'
import { postSignals } from '@/contexts/postSignals'
import { postService } from '@/services/postService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({ postService: { get: vi.fn(), update: vi.fn() } }))
const posts = vi.mocked(postService)
const onGone = vi.fn()
/** Bài như nơi giữ nó đang thấy. */
let held: Post
const onChange = vi.fn((update: (post: Post) => Post) => void (held = update(held)))

function show(post: Post, me = 'me') {
  held = post
  const user = { profile: { sub: me } } as never
  return render(
    <AuthContext value={{ user, loading: false, refresh: async () => {} }}>
      <PostCardMedia post={post} onChange={onChange} onGone={onGone} />
    </AuthContext>,
  )
}
const signal = (postId: string, commentId: string | null = null) =>
  act(async () => postSignals.tell({ postId, commentId }))

const waiting = testFile('a', { status: 'PROCESSING', small: null, medium: null, large: null })
const broken = testFile('x', { status: 'FAILED', error: 'INVALID_FILE' })

describe('PostCardMedia', () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(cleanup)

  it('reads the post again when its files are done, and only then', async () => {
    const done = testPost({ attachments: [testFile('a')] })
    posts.get.mockResolvedValue(done)
    const view = show(testPost({ attachments: [waiting] }))

    await signal('another')
    await signal('p1', 'a-comment')
    expect(posts.get).not.toHaveBeenCalled()

    await signal('p1')
    expect(posts.get).toHaveBeenCalledWith('p1')
    expect(held).toEqual(done)

    view.unmount()
    await signal('p1')
    expect(posts.get).toHaveBeenCalledTimes(1)
  })

  it('reads once more for a signal that came while reading', async () => {
    let answer = (_: Post) => {}
    posts.get.mockReturnValueOnce(new Promise((done) => (answer = done)))
    posts.get.mockResolvedValue(testPost({ attachments: [testFile('a')] }))
    show(testPost({ attachments: [waiting] }))

    await signal('p1')
    await signal('p1')
    await signal('p1')
    await act(async () => answer(testPost({ attachments: [waiting] })))

    expect(posts.get).toHaveBeenCalledTimes(2)
    expect(held.attachments[0].status).toBe('READY')
  })

  it('does not put an older version over a newer one', async () => {
    posts.get.mockResolvedValue(testPost({ version: 1, text: 'cũ' }))
    show(testPost({ version: 2, text: 'mới', attachments: [waiting] }))

    await signal('p1')

    expect(held.text).toBe('mới')
  })

  it('reports a post that may no longer be seen when a link expires', async () => {
    posts.get.mockRejectedValue({ status: 404 })
    const { container } = show(testPost({ attachments: [testFile('a')] }))

    await act(async () => fireEvent.error(container.querySelector('img')!))

    expect(onGone).toHaveBeenCalledTimes(1)
  })

  it('drops a failed item by saving the post without it, mentions kept', async () => {
    const person = { ...testPost().author, userId: 'u2' }
    const saved = testPost({ version: 2, attachments: [testFile('a')] })
    posts.update.mockResolvedValue(saved)
    show(
      testPost({
        attachments: [testFile('a'), broken],
        mentions: [
          { number: 1, person },
          { number: 2, person: null },
        ],
      }),
    )

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Bỏ mục này' })))

    expect(posts.update).toHaveBeenCalledWith('p1', {
      version: 1,
      text: 'Sáng nay lên Sơn Trà.',
      visibility: 'PUBLIC',
      attachmentIds: ['a'],
      mentions: [{ number: 1, userId: 'u2' }],
    })
    expect(held).toEqual(saved)
  })

  it('reads the newer version when the post changed elsewhere', async () => {
    posts.update.mockRejectedValue({ status: 409, code: 'VERSION_CONFLICT' })
    posts.get.mockResolvedValue(testPost({ version: 3, text: 'bản kia' }))
    show(testPost({ attachments: [broken] }))

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Bỏ mục này' })))

    expect(held.text).toBe('bản kia')
    expect(screen.getByRole('alert')).toBeTruthy()
  })

  it.each([
    ['somebody else', 'other', false],
    ['a moderator who may only read', 'me', true],
  ])('offers no dropping to %s', (_, me, readOnly) => {
    show(testPost({ attachments: [broken], readOnly }), me)
    expect(screen.queryByRole('button', { name: 'Bỏ mục này' })).toBeNull()
  })
})
