import { http } from './http'
import type { PlaceDetail } from '@/types/place'

/** Danh mục Place công khai; gateway bỏ token trước khi tới place-service. */
export const placeService = {
  getPlace: async (id: string) =>
    (await http.get<PlaceDetail>(`/places/${encodeURIComponent(id)}`)).data,
}
