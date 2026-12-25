import { http } from '@/services/http'
import type { FeedPage, PostPage } from '@/types/post'

export const feedService = {
  /** Không truyền cursor thì lấy trang đầu. */
  feed: async (cursor?: string) => (await http.get<FeedPage>('/feed', { params: { cursor } })).data,
  ofAuthor: async (authorId: string, cursor?: string) =>
    (await http.get<PostPage>('/posts', { params: { authorId, cursor } })).data,
}
