import { beforeEach, describe, expect, it, vi } from 'vitest'
import { commentService } from '@/services/commentService'
import { http } from '@/services/http'

vi.mock('@/services/http', () => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

describe('commentService', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    for (const call of [http.get, http.post, http.put]) {
      vi.mocked(call).mockResolvedValue({ data: 'body' })
    }
  })

  it('reads with the addresses of the design', async () => {
    await expect(commentService.list('p 1', 'c1')).resolves.toBe('body')
    await commentService.replies('k1')
    await commentService.get('k1')

    expect(vi.mocked(http.get).mock.calls).toEqual([
      ['/posts/p%201/comments', { params: { cursor: 'c1' } }],
      ['/comments/k1/replies', { params: { cursor: undefined } }],
      ['/comments/k1'],
    ])
  })

  it('writes with the addresses of the design', async () => {
    await commentService.create('p1', { clientCommentId: 'x', text: 'a' })
    await commentService.update('k1', { version: 2, text: 'b' })
    await commentService.remove('k1')
    await commentService.setCommenting('p1', false)

    expect(http.post).toHaveBeenCalledWith('/posts/p1/comments', {
      clientCommentId: 'x',
      text: 'a',
    })
    expect(vi.mocked(http.put).mock.calls).toEqual([
      ['/comments/k1', { version: 2, text: 'b' }],
      ['/posts/p1/commenting', { open: false }],
    ])
    expect(http.delete).toHaveBeenCalledWith('/comments/k1')
  })
})
