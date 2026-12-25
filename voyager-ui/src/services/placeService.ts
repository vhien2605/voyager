import { http } from './http'
import type { PlaceDetail, PlacePage, PlaceSearch } from '@/types/place'

/** Query string của tìm kiếm; dùng URLSearchParams để tham số lặp lại (category) giữ đúng dạng. */
function searchParams({ q, page }: PlaceSearch) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (page) params.set('page', String(page))
  return params
}

/** Danh mục Place công khai; gateway bỏ token trước khi tới place-service. */
export const placeService = {
  searchPlaces: async (search: PlaceSearch) =>
    (await http.get<PlacePage>('/places', { params: searchParams(search) })).data,
  getPlace: async (id: string) =>
    (await http.get<PlaceDetail>(`/places/${encodeURIComponent(id)}`)).data,
}
