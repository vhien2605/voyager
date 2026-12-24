import { http } from '@/services/http'
import type { ChatMessage, Conversation, MessagePage } from '@/types/api'

const at = (id: string) => `/conversations/${encodeURIComponent(id)}`

export const messageService = {
  openDirect: async (userId: string) =>
    (await http.post<Conversation>('/conversations/direct', { userId })).data,
  getConversation: async (id: string) => (await http.get<Conversation>(at(id))).data,
  /** Không truyền hướng nào thì lấy trang mới nhất. */
  getMessages: async (id: string, params?: { before: number } | { after: number }) =>
    (await http.get<MessagePage>(`${at(id)}/messages`, { params })).data,
  /** Gửi lặp cùng clientMessageId trả lại đúng tin đã lưu. */
  send: async (id: string, clientMessageId: string, text: string) =>
    (await http.post<ChatMessage>(`${at(id)}/messages`, { clientMessageId, text })).data,
}
