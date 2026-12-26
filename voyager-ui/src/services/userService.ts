import { http } from './http'
import type {
  ActivityList,
  Avatar,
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
  putPreferences: async (preferences: Preferences) =>
    (await http.put<Preferences>('/users/me/preferences', preferences)).data,
  setPersonalization: async (enabled: boolean) => {
    await http.put('/users/me/preferences/personalization', { enabled })
  },
  /** Chỉ thay sở thích; phong cách, ngân sách giữ nguyên. */
  putInterests: async (interests: string[]) => {
    await http.put('/users/me/preferences/interests', { interests })
  },
  dismissInvite: async () => {
    await http.put('/users/me/preferences/invite', { dismissed: true })
  },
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
