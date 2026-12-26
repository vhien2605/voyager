import { http } from '@/services/http'
import type { AttachmentKind, ChatPerson, UploadSlot } from '@/types/api'
import type { Post, PostVisibility } from '@/types/post'

export interface MentionRequest {
  number: number
  userId: string
}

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
    attachmentIds?: string[]
    mentions?: MentionRequest[]
    sharedPostId?: string
  }) => (await http.post<Post>('/posts', body)).data,
  /** Thẻ bài trong chat, tối đa 20 mã một lần. */
  cards: async (ids: string[]) =>
    (
      await http.get<{ items: PostCardAnswer[] }>('/posts/cards', {
        params: { ids: ids.join(',') },
      })
    ).data.items,
  /** Xin link tải lên, mỗi file một link, đúng thứ tự đã hỏi. */
  requestUploads: async (files: { kind: AttachmentKind; contentType: string; size: number }[]) =>
    (await http.post<{ items: UploadSlot[] }>('/posts/attachments', { files })).data.items,
  get: async (id: string) => (await http.get<Post>(at(id))).data,
  /** `version` là bản đang sửa; bài đã đổi ở nơi khác thì 409. */
  update: async (
    id: string,
    body: {
      version: number
      text: string
      visibility: PostVisibility
      attachmentIds: string[]
      /** Chỉ người mới: số đã lưu giữ nguyên người của nó. */
      mentions?: MentionRequest[]
    },
  ) => (await http.put<Post>(at(id), body)).data,
  /** Người đang có trong bài, để nhắc tên. */
  people: async (id: string, q: string) =>
    (await http.post<{ items: ChatPerson[] }>(`${at(id)}/people`, { q })).data.items,
  /** Đăng lại bài bị huỷ, hoặc thử lại bản sửa hỏng. */
  retryPublishing: async (id: string) => (await http.post<Post>(`${at(id)}/publishing`)).data,
  /** Bỏ bài bị huỷ, hoặc bản sửa hỏng. */
  discardPublishing: async (id: string) => {
    await http.delete(`${at(id)}/publishing`)
  },
  /** Thu hẹp người xem: có hiệu lực ngay, kể cả khi bản sửa đang chờ. */
  narrow: async (id: string, visibility: PostVisibility) =>
    (await http.put<Post>(`${at(id)}/visibility`, { visibility })).data,
  remove: async (id: string) => {
    await http.delete(at(id))
  },
}
