import { http } from '@/services/http'
import type { ApiError } from '@/types/api'
import type {
  HelpfulChoice,
  MyReview,
  NewReview,
  PhotoUpload,
  PlaceRating,
  ReviewEdit,
  ReviewFilter,
  ReviewPage,
  ReviewSort,
} from '@/types/review'

const at = (reviewId: string) => `/reviews/${encodeURIComponent(reviewId)}`
const ofPlace = (placeId: string) => `/places/${encodeURIComponent(placeId)}`

export const reviewService = {
  getRating: async (placeId: string) =>
    (await http.get<PlaceRating>(`${ofPlace(placeId)}/rating`)).data,
  /** Phiên hết hạn (401) thì đọc như khách, qua đường công khai. */
  list: async (placeId: string, filter: ReviewFilter, signedIn: boolean) => {
    const params = { ...filter, photos: filter.photos || undefined }
    if (signedIn) {
      try {
        return (await http.get<ReviewPage>('/reviews', { params: { placeId, ...params } })).data
      } catch (failure) {
        if ((failure as ApiError).status !== 401) throw failure
      }
    }
    return (await http.get<ReviewPage>(`${ofPlace(placeId)}/reviews`, { params })).data
  },
  /** Cho tab Đánh giá ở hồ sơ; mỗi dòng có thêm `place`. */
  listByAuthor: async (
    authorId: string,
    sort: Extract<ReviewSort, 'NEWEST' | 'HIGHEST'>,
    cursor?: string,
  ) => (await http.get<ReviewPage>('/reviews', { params: { authorId, sort, cursor } })).data,
  getMine: async (placeId: string) =>
    (await http.get<{ review: MyReview | null }>('/reviews/mine', { params: { placeId } })).data
      .review,
  create: async (review: NewReview) => {
    await http.post('/reviews', review)
  },
  update: async (reviewId: string, review: ReviewEdit) => {
    await http.put(at(reviewId), review)
  },
  setAiChoice: async (reviewId: string, aiAllowed: boolean, aiNoticeVersion: number) => {
    await http.put(`${at(reviewId)}/ai-choice`, { aiAllowed, aiNoticeVersion })
  },
  remove: async (reviewId: string) => {
    await http.delete(at(reviewId))
  },
  /** `choice` null là bỏ lựa chọn. */
  vote: async (reviewId: string, choice: HelpfulChoice | null) => {
    type Answer = { helpfulCount: number; myVote: HelpfulChoice | null }
    const url = `${at(reviewId)}/vote`
    return (await (choice ? http.put<Answer>(url, { choice }) : http.delete<Answer>(url))).data
  },
  /** Mỗi file một link, đúng thứ tự đã hỏi. */
  requestPhotos: async (files: { contentType: string; size: number }[]) =>
    (await http.post<{ items: PhotoUpload[] }>('/reviews/photos', { files })).data.items,
}
