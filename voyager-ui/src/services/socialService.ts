import { http } from '@/services/http'
import type { FriendRequests, Relationship } from '@/types/api'

const REQUESTS = '/users/me/friend-requests'

export const socialService = {
  invite: async (userId: string) =>
    (await http.post<{ relationship: Relationship }>(REQUESTS, { userId })).data.relationship,
  accept: async (userId: string) =>
    (await http.post<{ relationship: Relationship }>(`${REQUESTS}/${userId}/accept`)).data
      .relationship,
  removeRequest: async (userId: string): Promise<Relationship> => {
    await http.delete(`${REQUESTS}/${userId}`)
    return 'NONE'
  },
  unfriend: async (userId: string): Promise<Relationship> => {
    await http.delete(`/users/me/friends/${userId}`)
    return 'NONE'
  },
  getRequests: async (direction: 'INCOMING' | 'OUTGOING', page: number) =>
    (await http.get<FriendRequests>(REQUESTS, { params: { direction, page, size: 20 } })).data,
}
