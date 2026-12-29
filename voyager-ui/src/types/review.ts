import type { PlaceCategory, RegionRef } from './place'

/** Hợp đồng đánh giá của place-service (place-review, `03-design.md`, Components and interfaces). */
export type CriterionCode =
  | 'LOCATION'
  | 'ROOM'
  | 'SERVICE'
  | 'VALUE'
  | 'FOOD'
  | 'STAFF'
  | 'SPACE'
  | 'SCENERY'
  | 'UNCROWDED'
  | 'CLEANLINESS'
  | 'SAFETY'
  | 'GOODS'
  | 'ATMOSPHERE'

export type ReviewTag =
  | 'QUIET'
  | 'LIVELY'
  | 'GOOD_VIEW'
  | 'PHOTOGENIC'
  | 'WORTH_THE_MONEY'
  | 'FAMILY'
  | 'COUPLE'
  | 'FRIENDS'
  | 'SOLO'
  | 'EASY_PARKING'
  | 'BOOK_AHEAD'
  | 'RAINY_DAY'

/** Điểm hiện ra của một địa điểm, một chữ số thập phân; null khi chưa có đánh giá nào đang hiện. */
export interface PlaceRatingSummary {
  average: number
  count: number
}

/** `GET /api/places/{placeId}/rating`. `criteria` luôn đủ bộ hiện tại, theo thứ tự hiện ra. */
export interface PlaceRating {
  average: number | null
  count: number
  criteria: { code: CriterionCode; average: number | null }[]
}

export interface ReviewAuthor {
  userId: string
  username: string | null
  displayName: string
  avatarUrl128: string | null
}

export type ReviewPhotoStatus = 'PROCESSING' | 'READY' | 'FAILED'

/** Mức `url480` tới `url2048` chỉ có khi READY; link hết hạn sau tối đa 10 phút. */
export interface ReviewPhoto {
  id: string
  status: ReviewPhotoStatus
  width: number | null
  height: number | null
  url480: string | null
  url1080: string | null
  url2048: string | null
  /** Chỉ người viết nhận được, ở `GET /api/reviews/mine`. */
  error: 'INVALID_FILE' | 'TOO_MANY_PIXELS' | 'PROCESSING_FAILED' | null
}

export type HelpfulChoice = 'YES' | 'NO'

/** Địa điểm của một đánh giá, chỉ có ở `GET /api/reviews?authorId=`. */
export interface ReviewedPlace {
  id: string
  name: string
  province: RegionRef
  destination: RegionRef | null
  categories: PlaceCategory[]
  thumbnailUrl: string | null
}

export interface Review {
  id: string
  version: number
  /** null khi chưa hỏi được tên: hiện "Người dùng Voyager". */
  author: ReviewAuthor | null
  /** Theo đúng thứ tự hiện ra của bộ tiêu chí lúc viết. */
  scores: { code: CriterionCode; stars: number }[]
  comment: string
  tags: ReviewTag[]
  /** "YYYY-MM" */
  visitedMonth: string | null
  photos: ReviewPhoto[]
  helpfulCount: number
  createdAt: string
  editedAt: string | null
  /** Chỉ có khi đọc bằng tài khoản đã đăng nhập. */
  myVote?: HelpfulChoice | null
  place?: ReviewedPlace
}

/** Đánh giá của chính mình, `GET /api/reviews/mine`. */
export interface MyReview extends Review {
  aiAllowed: boolean
}

export interface ReviewPage {
  items: Review[]
  nextCursor: string | null
}

export type ReviewSort = 'HELPFUL' | 'NEWEST' | 'HIGHEST' | 'LOWEST'
export type ReviewLevel = 'POSITIVE' | 'NEUTRAL' | 'NEGATIVE'

export interface ReviewFilter {
  sort?: ReviewSort
  level?: ReviewLevel
  photos?: boolean
  tag?: ReviewTag
  cursor?: string
  size?: number
}

export interface ReviewContent {
  scores: Partial<Record<CriterionCode, number>>
  comment: string
  tags: ReviewTag[]
  visitedMonth: string | null
  photoIds: string[]
  aiAllowed: boolean
  aiNoticeVersion: number
}

export interface NewReview extends ReviewContent {
  /** App sinh một lần cho mỗi form: gửi lại sau khi mất mạng không thành đánh giá thứ hai. */
  reviewId: string
  placeId: string
}

export interface ReviewEdit extends ReviewContent {
  version: number
}

export interface PhotoUpload {
  photoId: string
  uploadUrl: string
  expiresAt: string
}
