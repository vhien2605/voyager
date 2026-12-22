import { http } from './http'
import type { UserProfile } from '@/types/api'

export const userService = {
  getMe: async () => (await http.get<UserProfile>('/users/me')).data,
}
