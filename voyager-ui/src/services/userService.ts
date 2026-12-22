import { http } from './http'
import type { Preferences, ProfileUpdate, UserProfile } from '@/types/api'

export const userService = {
  getMe: async () => (await http.get<UserProfile>('/users/me')).data,
  updateMe: async (changes: ProfileUpdate) =>
    (await http.put<UserProfile>('/users/me', changes)).data,
  putPreferences: async (preferences: Preferences) =>
    (await http.put<Preferences>('/users/me/preferences', preferences)).data,
  putConsent: async (group: string, enabled: boolean) =>
    (await http.put<Record<string, boolean>>(`/users/me/consents/${group}`, { enabled })).data,
}
