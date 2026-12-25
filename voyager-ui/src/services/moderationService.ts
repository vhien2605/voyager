import { http } from '@/services/http'

/** Kiểm duyệt viên gỡ nội dung của người khác; server tự kiểm quyền. */
export const moderationService = {
  removePost: async (id: string) => {
    await http.delete(`/moderation/posts/${encodeURIComponent(id)}`)
  },
  removeComment: async (id: string) => {
    await http.delete(`/moderation/comments/${encodeURIComponent(id)}`)
  },
}
