import { http } from './http'

export interface UserProfile {
  id: string
  displayName: string
}

// Ví dụ mẫu: user-service chưa có API này, sửa theo contract thật khi backend xong.
export const userService = {
  getMe: async () => (await http.get<UserProfile>('/users/me')).data,
}
