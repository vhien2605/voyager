import { http } from '@/services/http'
import type { NotificationPage } from '@/types/api'

export const notificationService = {
  getPage: async (cursor?: number) =>
    (await http.get<NotificationPage>('/notifications', { params: { cursor } })).data,
  /** Tối đa 100, tức là "99+". */
  getUnreadCount: async () =>
    (await http.get<{ count: number }>('/notifications/unread-count')).data.count,
  read: async (id: number) => {
    await http.put(`/notifications/${id}/read`)
  },
  readAll: async (upTo: number) => {
    await http.put('/notifications/read-all', { upTo })
  },
}
