import type { MyReview, PlaceRating, Review } from '@/types/review'

export const testReview = (changes: Partial<Review> = {}): Review => ({
  id: 'r1',
  version: 1,
  author: { userId: 'u1', username: 'lan', displayName: 'Lan', avatarUrl128: null },
  scores: [
    { code: 'LOCATION', stars: 5 },
    { code: 'ROOM', stars: 4 },
    { code: 'SERVICE', stars: 4 },
    { code: 'VALUE', stars: 5 },
  ],
  comment: 'Phòng sạch, gần biển.',
  tags: ['QUIET'],
  visitedMonth: '2026-10',
  photos: [],
  helpfulCount: 2,
  createdAt: '2026-11-02T03:00:00Z',
  editedAt: null,
  ...changes,
})

export const myReview = (changes: Partial<MyReview> = {}): MyReview => ({
  ...testReview({
    id: 'mine',
    author: { userId: 'me', username: 'toi', displayName: 'Tôi', avatarUrl128: null },
    comment: 'Đánh giá của chính tôi.',
  }),
  aiAllowed: true,
  ...changes,
})

export const hotelRating: PlaceRating = {
  average: 4,
  count: 2,
  criteria: [
    { code: 'LOCATION', average: 4 },
    { code: 'ROOM', average: 3.5 },
    { code: 'SERVICE', average: 4 },
    { code: 'VALUE', average: null },
  ],
}
