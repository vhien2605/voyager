import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { moderationService } from '@/services/moderationService'
import { reviewService } from '@/services/reviewService'

vi.mock('@/services/http', () => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

const get = vi.mocked(http.get)

describe('reviewService', () => {
  beforeEach(() => vi.resetAllMocks())

  it('reads as a guest through the public route only', async () => {
    get.mockResolvedValue({ data: 'page' })

    await expect(reviewService.list('p/1', { sort: 'NEWEST', photos: false }, false)).resolves.toBe(
      'page',
    )

    expect(get.mock.calls).toEqual([
      ['/places/p%2F1/reviews', { params: { sort: 'NEWEST', photos: undefined } }],
    ])
  })

  it('reads as a member, and as a guest again once the session is gone', async () => {
    get.mockRejectedValueOnce({ status: 401 }).mockResolvedValueOnce({ data: 'public' })

    await expect(reviewService.list('p1', { photos: true }, true)).resolves.toBe('public')

    expect(get.mock.calls).toEqual([
      ['/reviews', { params: { placeId: 'p1', photos: true } }],
      ['/places/p1/reviews', { params: { photos: true } }],
    ])
  })

  it('does not hide another failure of the member route', async () => {
    get.mockRejectedValue({ status: 503 })

    await expect(reviewService.list('p1', {}, true)).rejects.toEqual({ status: 503 })
    expect(get).toHaveBeenCalledTimes(1)
  })

  it('calls every other route of the design', async () => {
    get.mockResolvedValue({ data: { review: null } })
    vi.mocked(http.post).mockResolvedValue({ data: { items: ['slot'] } })
    vi.mocked(http.put).mockResolvedValue({ data: 'voted' })
    vi.mocked(http.delete).mockResolvedValue({ data: 'unvoted' })
    const body = { comment: 'x' } as never

    await reviewService.getRating('p1')
    await expect(reviewService.getMine('p1')).resolves.toBeNull()
    await reviewService.listByAuthor('u1', 'HIGHEST', 'c')
    await reviewService.create(body)
    await reviewService.update('r1', body)
    await reviewService.setAiChoice('r1', false, 1)
    await reviewService.remove('r1')
    await expect(reviewService.vote('r1', 'NO')).resolves.toBe('voted')
    await expect(reviewService.vote('r1', null)).resolves.toBe('unvoted')
    await expect(
      reviewService.requestPhotos([{ contentType: 'image/png', size: 1 }]),
    ).resolves.toEqual(['slot'])
    await moderationService.removeReview('r1', 3)

    expect(get.mock.calls).toEqual([
      ['/places/p1/rating'],
      ['/reviews/mine', { params: { placeId: 'p1' } }],
      ['/reviews', { params: { authorId: 'u1', sort: 'HIGHEST', cursor: 'c' } }],
    ])
    expect(vi.mocked(http.post).mock.calls).toEqual([
      ['/reviews', body],
      ['/reviews/photos', { files: [{ contentType: 'image/png', size: 1 }] }],
    ])
    expect(vi.mocked(http.put).mock.calls).toEqual([
      ['/reviews/r1', body],
      ['/reviews/r1/ai-choice', { aiAllowed: false, aiNoticeVersion: 1 }],
      ['/reviews/r1/vote', { choice: 'NO' }],
    ])
    expect(vi.mocked(http.delete).mock.calls).toEqual([
      ['/reviews/r1'],
      ['/reviews/r1/vote'],
      ['/moderation/reviews/r1', { params: { version: 3 } }],
    ])
  })
})
