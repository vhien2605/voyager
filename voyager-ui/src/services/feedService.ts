import { http } from '@/services/http'
import type { FeedPage, PostPage } from '@/types/post'

export const feedService = {
  /** Không truyền cursor thì lấy trang đầu. */
  feed: async (cursor?: string) => {
    const { items, ...page } = (await http.get<FeedPage>('/feed', { params: { cursor } })).data
    return {
      ...page,
      items: items.map((it) => it.post),
      followable: items.filter((it) => it.followable).map((it) => it.post.id),
    }
  },
  ofAuthor: async (authorId: string, cursor?: string) =>
    (await http.get<PostPage>('/posts', { params: { authorId, cursor } })).data,
  /** Thẻ (không có #) đi trong thân request để không vào log. */
  byTag: async (tag: string, cursor?: string) =>
    (await http.post<PostPage>('/hashtags/posts', { tag, cursor })).data,
}
