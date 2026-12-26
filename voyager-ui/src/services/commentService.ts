import { http } from '@/services/http'
import type { MentionRequest } from '@/services/postService'
import type { PostComment } from '@/types/post'

export interface CommentPage {
  items: PostComment[]
  nextCursor: string | null
}

const post = (id: string) => `/posts/${encodeURIComponent(id)}`
const comment = (id: string) => `/comments/${encodeURIComponent(id)}`

export const commentService = {
  /** Bình luận gốc, mới nhất trước. */
  list: async (postId: string, cursor?: string) =>
    (await http.get<CommentPage>(`${post(postId)}/comments`, { params: { cursor } })).data,
  /** Câu trả lời, cũ trước. */
  replies: async (commentId: string, cursor?: string) =>
    (await http.get<CommentPage>(`${comment(commentId)}/replies`, { params: { cursor } })).data,
  /** Một bình luận kèm bình luận gốc của nó, để mở từ chuông. */
  get: async (commentId: string) =>
    (await http.get<{ comment: PostComment; root: PostComment | null }>(comment(commentId))).data,
  /** Gửi lặp cùng clientCommentId trả lại đúng bình luận đã lưu. */
  create: async (
    postId: string,
    body: {
      clientCommentId: string
      replyToId?: string
      text: string
      attachmentId?: string
      mentions?: MentionRequest[]
    },
  ) => (await http.post<PostComment>(`${post(postId)}/comments`, body)).data,
  /** `attachmentId` là trạng thái cuối: thiếu là gỡ ảnh. */
  update: async (
    id: string,
    body: { version: number; text: string; attachmentId?: string; mentions?: MentionRequest[] },
  ) => (await http.put<PostComment>(comment(id), body)).data,
  remove: async (id: string) => {
    await http.delete(comment(id))
  },
  /** Người đăng tắt hoặc bật phần bình luận của bài. */
  setCommenting: async (postId: string, open: boolean) => {
    await http.put(`${post(postId)}/commenting`, { open })
  },
}
