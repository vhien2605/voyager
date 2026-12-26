import { beforeEach, describe, expect, it, vi } from 'vitest'
import { feedService } from '@/services/feedService'
import { http } from '@/services/http'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), post: vi.fn() } }))

describe('feedService', () => {
  beforeEach(() => vi.mocked(http.get).mockResolvedValue({ data: { items: [] } }))

  it('reads the feed and the posts of one person, with the cursor', async () => {
    await feedService.feed()
    expect(http.get).toHaveBeenLastCalledWith('/feed', { params: { cursor: undefined } })
    await feedService.feed('c2')
    expect(http.get).toHaveBeenLastCalledWith('/feed', { params: { cursor: 'c2' } })
    await feedService.ofAuthor('u1', 'c3')
    expect(http.get).toHaveBeenLastCalledWith('/posts', {
      params: { authorId: 'u1', cursor: 'c3' },
    })
  })

  it('gives the feed as posts, with the ones whose author can be followed', async () => {
    vi.mocked(http.get).mockResolvedValue({
      data: {
        items: [
          { post: { id: 'a' }, followable: false },
          { post: { id: 'b' }, followable: true },
        ],
        nextCursor: 'n',
        emptyCircle: false,
      },
    })

    await expect(feedService.feed()).resolves.toEqual({
      items: [{ id: 'a' }, { id: 'b' }],
      followable: ['b'],
      nextCursor: 'n',
      emptyCircle: false,
    })
  })

  it('asks for the posts of a hashtag with the tag in the body', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: { items: [] } })
    await feedService.byTag('biển', 'c4')
    expect(http.post).toHaveBeenLastCalledWith('/hashtags/posts', { tag: 'biển', cursor: 'c4' })
  })
})
