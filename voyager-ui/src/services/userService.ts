import { http } from './http'
import type {
  ActivityList,
  Avatar,
  PeoplePage,
  Preferences,
  ProfileUpdate,
  PublicProfile,
  UserProfile,
  Visibility,
} from '@/types/api'

export const userService = {
  getMe: async () => (await http.get<UserProfile>('/users/me')).data,
  updateMe: async (changes: ProfileUpdate) =>
    (await http.put<UserProfile>('/users/me', changes)).data,
  changeUsername: async (username: string) =>
    (await http.put<UserProfile>('/users/me/username', { username })).data,
  changeVisibility: async (visibility: Visibility) =>
    (await http.put<UserProfile>('/users/me/visibility', { visibility })).data,
  getByUsername: async (username: string) =>
    (await http.get<PublicProfile>(`/users/by-username/${encodeURIComponent(username)}`)).data,
  searchPeople: async (q: string, page: number) =>
    (await http.get<PeoplePage>('/users', { params: { q, page, size: 20 } })).data,
  putPreferences: async (preferences: Preferences) =>
    (await http.put<Preferences>('/users/me/preferences', preferences)).data,
  /** File đi thẳng tới kho ảnh bằng link ký sẵn, không qua service và không kèm token. */
  uploadAvatar: async (file: File) => {
    const ticket = (
      await http.post<{ ticketId: string; uploadUrl: string }>('/users/me/avatar/tickets', {
        contentType: file.type,
        contentLength: file.size,
      })
    ).data
    const sent = await fetch(ticket.uploadUrl, {
      method: 'PUT',
      headers: { 'Content-Type': file.type },
      body: file,
    })
    if (!sent.ok) throw new Error(`Kho ảnh từ chối file: ${sent.status}`)
    return (await http.post<Avatar>(`/users/me/avatar/tickets/${ticket.ticketId}/confirm`)).data
  },
  getActivities: async (page: number, size: number) =>
    (await http.get<ActivityList>('/users/me/activities', { params: { page, size } })).data,
  putConsent: async (group: string, enabled: boolean) =>
    (await http.put<Record<string, boolean>>(`/users/me/consents/${group}`, { enabled })).data,
}
