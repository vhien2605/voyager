import { http } from '@/services/http'
import type {
  AttachmentKind,
  AttachmentPage,
  ChatMessage,
  Conversation,
  ConversationPage,
  MessagePage,
  UploadSlot,
} from '@/types/api'

const at = (id: string) => `/conversations/${encodeURIComponent(id)}`

export const messageService = {
  openDirect: async (userId: string) =>
    (await http.post<Conversation>('/conversations/direct', { userId })).data,
  getConversation: async (id: string) => (await http.get<Conversation>(at(id))).data,
  /** Cuộc có tin mới nhất trước; không truyền cursor thì lấy trang đầu. */
  getConversations: async (cursor?: string) =>
    (await http.get<ConversationPage>('/conversations', { params: { cursor } })).data,
  /** Số cuộc có tin chưa đọc, không tính cuộc đã tắt thông báo. */
  getUnreadCount: async () =>
    (await http.get<{ count: number }>('/conversations/unread-count')).data.count,
  setMuted: async (id: string, muted: boolean) => {
    await http.put(`${at(id)}/mute`, { muted })
  },
  markRead: async (id: string, seq: number) => {
    await http.put(`${at(id)}/read`, { seq })
  },
  getMessage: async (id: string, seq: number) =>
    (await http.get<ChatMessage>(`${at(id)}/messages/${seq}`)).data,
  /** Không truyền hướng nào thì lấy trang mới nhất. */
  getMessages: async (
    id: string,
    params?: { before: number } | { after: number } | { around: number } | { size: number },
  ) => (await http.get<MessagePage>(`${at(id)}/messages`, { params })).data,
  /** Gửi lặp cùng clientMessageId trả lại đúng tin đã lưu. */
  send: async (
    id: string,
    clientMessageId: string,
    text: string,
    replyToSeq?: number,
    attachmentIds?: string[],
  ) =>
    (
      await http.post<ChatMessage>(`${at(id)}/messages`, {
        clientMessageId,
        text,
        replyToSeq,
        attachmentIds,
      })
    ).data,
  /** Xin link tải lên, mỗi file một link, đúng thứ tự đã hỏi. */
  requestUploads: async (
    id: string,
    files: { kind: AttachmentKind; contentType: string; size: number }[],
  ) => (await http.post<{ items: UploadSlot[] }>(`${at(id)}/attachments`, { files })).data.items,
  /** Ảnh đã xử lý xong của cuộc, mới nhất trước. */
  getAttachments: async (id: string, cursor?: string) =>
    (await http.get<AttachmentPage>(`${at(id)}/attachments`, { params: { cursor } })).data,
  /** Gỡ tin của mình ở mọi phía; thu hồi lại vẫn thành công. */
  recall: async (id: string, seq: number) => {
    await http.delete(`${at(id)}/messages/${seq}`)
  },
}
