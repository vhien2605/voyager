import { http } from '@/services/http'
import type { BlockedList, ConnectionKind, PeopleList, Relationship } from '@/types/api'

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
  follow: async (userId: string) => {
    await http.put(`/users/me/following/${userId}`)
  },
  unfollow: async (userId: string) => {
    await http.delete(`/users/me/following/${userId}`)
  },
  block: async (userId: string) => {
    await http.put(`/users/me/blocks/${userId}`)
  },
  unblock: async (userId: string) => {
    await http.delete(`/users/me/blocks/${userId}`)
  },
  getBlocked: async (page: number) =>
    (await http.get<BlockedList>('/users/me/blocks', { params: { page, size: 20 } })).data,
  getConnections: async (userId: string, kind: ConnectionKind, page: number) =>
    (await http.get<PeopleList>(`/users/${userId}/${kind}`, { params: { page, size: 20 } })).data,
  getRequests: async (direction: 'INCOMING' | 'OUTGOING', page: number, size = 20) =>
    (await http.get<PeopleList>(REQUESTS, { params: { direction, page, size } })).data,
}
