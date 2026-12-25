import { http } from '@/services/http'
import type { Post, PostVisibility } from '@/types/post'

/** Không xem được thì `post` trống. */
export interface PostCardAnswer {
  id: string
  available: boolean
  post: Post | null
}

const at = (id: string) => `/posts/${encodeURIComponent(id)}`

export const postService = {
  /** Gửi lại cùng clientPostId trả đúng bài đã lưu. */
  create: async (body: {
    clientPostId: string
    text: string
    visibility: PostVisibility
    sharedPostId?: string
  }) => (await http.post<Post>('/posts', body)).data,
  /** Thẻ bài trong chat, tối đa 20 mã một lần. */
  cards: async (ids: string[]) =>
    (
      await http.get<{ items: PostCardAnswer[] }>('/posts/cards', {
        params: { ids: ids.join(',') },
      })
    ).data.items,
  get: async (id: string) => (await http.get<Post>(at(id))).data,
  /** `version` là bản đang sửa; bài đã đổi ở nơi khác thì 409. */
  update: async (
    id: string,
    body: { version: number; text: string; visibility: PostVisibility; attachmentIds: string[] },
  ) => (await http.put<Post>(at(id), body)).data,
  remove: async (id: string) => {
    await http.delete(at(id))
  },
}
