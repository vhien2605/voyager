import { http } from '@/services/http'

type Presence = { visible: boolean }

export const presenceService = {
  getVisible: async () => (await http.get<Presence>('/presence/me')).data.visible,
  setVisible: async (visible: boolean) =>
    (await http.put<Presence>('/presence/me', { visible })).data.visible,
}
