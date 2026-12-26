import { afterEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { searchService } from '@/services/searchService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), post: vi.fn(), delete: vi.fn() } }))

describe('searchService', () => {
  afterEach(() => vi.resetAllMocks())

  it('keeps every search word in the body, never in the address', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: { items: [], hidden: true } })

    await searchService.posts('đà lạt', 'c1')
    await searchService.hashtags('da', 3)
    await searchService.people('an', 1)
    await searchService.remember('an')
    await searchService.hideTag('bien')
    await searchService.showTag('bien')
    expect(await searchService.tagStatus('bien')).toBe(true)

    expect(vi.mocked(http.post).mock.calls).toEqual([
      ['/search/posts', { q: 'đà lạt', cursor: 'c1', size: 20 }],
      ['/search/hashtags', { q: 'da', limit: 3 }],
      ['/users/search', { q: 'an', page: 1, size: 20 }],
      ['/users/me/searches', { text: 'an' }],
      ['/moderation/hashtags/hide', { tag: 'bien' }],
      ['/moderation/hashtags/show', { tag: 'bien' }],
      ['/moderation/hashtags/status', { tag: 'bien' }],
    ])
    expect(http.get).not.toHaveBeenCalled()
  })

  it('reads trending tags and history, and removes history', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { items: [] } })

    await searchService.trending()
    await searchService.history()
    await searchService.forget('1/2')
    await searchService.forgetAll()

    expect(vi.mocked(http.get).mock.calls).toEqual([['/hashtags/trending'], ['/users/me/searches']])
    expect(vi.mocked(http.delete).mock.calls).toEqual([
      ['/users/me/searches/1%2F2'],
      ['/users/me/searches'],
    ])
  })
})
