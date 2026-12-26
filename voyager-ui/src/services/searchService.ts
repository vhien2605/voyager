import { http } from '@/services/http'
import type { PeoplePage } from '@/types/api'
import type { PostPage } from '@/types/post'

export interface FoundTag {
  tag: string
  /** Số người đang nói tới trong 7 ngày. */
  people: number
}

export interface PastSearch {
  id: string
  text: string
  searchedAt: string
}

const HISTORY = '/users/me/searches'
const MODERATION = '/moderation/hashtags'

/** Từ khoá luôn đi trong thân request để không vào log. */
export const searchService = {
  posts: async (q: string, cursor?: string) =>
    (await http.post<PostPage>('/search/posts', { q, cursor, size: 20 })).data,
  hashtags: async (q: string, limit: number) =>
    (await http.post<{ items: FoundTag[] }>('/search/hashtags', { q, limit })).data.items,
  trending: async () => (await http.get<{ items: FoundTag[] }>('/hashtags/trending')).data.items,
  people: async (q: string, page: number, size = 20) =>
    (await http.post<PeoplePage>('/users/search', { q, page, size })).data,
  history: async () => (await http.get<{ items: PastSearch[] }>(HISTORY)).data.items,
  remember: async (text: string) => {
    await http.post(HISTORY, { text })
  },
  forget: async (id: string) => {
    await http.delete(`${HISTORY}/${encodeURIComponent(id)}`)
  },
  forgetAll: async () => {
    await http.delete(HISTORY)
  },
  hideTag: async (tag: string) => {
    await http.post(`${MODERATION}/hide`, { tag })
  },
  showTag: async (tag: string) => {
    await http.post(`${MODERATION}/show`, { tag })
  },
  tagStatus: async (tag: string) =>
    (await http.post<{ hidden: boolean }>(`${MODERATION}/status`, { tag })).data.hidden,
}
