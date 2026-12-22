import { http } from './http'
import type { ProfileUpdate, UserProfile } from '@/types/api'

export const userService = {
  getMe: async () => (await http.get<UserProfile>('/users/me')).data,
  updateMe: async (changes: ProfileUpdate) =>
    (await http.put<UserProfile>('/users/me', changes)).data,
}
