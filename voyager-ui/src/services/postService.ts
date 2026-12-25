import { http } from '@/services/http'
import type { AttachmentKind, UploadSlot } from '@/types/api'
import type { Post, PostVisibility } from '@/types/post'

const at = (id: string) => `/posts/${encodeURIComponent(id)}`

export const postService = {
  /** Gửi lại cùng clientPostId trả đúng bài đã lưu. */
  create: async (body: {
    clientPostId: string
    text: string
    visibility: PostVisibility
    attachmentIds?: string[]
  }) => (await http.post<Post>('/posts', body)).data,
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
      mentions?: { number: number; userId: string }[]
    },
  ) => (await http.put<Post>(at(id), body)).data,
  remove: async (id: string) => {
    await http.delete(at(id))
  },
}
