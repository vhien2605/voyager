import { beforeEach, describe, expect, it, vi } from 'vitest'
import { feedService } from '@/services/feedService'
import { http } from '@/services/http'

vi.mock('@/services/http', () => ({ http: { get: vi.fn() } }))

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
})
