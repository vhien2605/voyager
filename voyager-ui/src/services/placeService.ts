import { http } from './http'
import type {
  PlaceDetail,
  PlaceFilterOptions,
  PlacePage,
  PlaceSearch,
  ProviderPhoto,
} from '@/types/place'

/** Query string của tìm kiếm: `category` lặp lại, không dùng `category[]` (bảng operation). */
function searchParams(search: PlaceSearch) {
  const { q, categories = [], province, destination, openNow, minRating, sort, page } = search
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  for (const code of categories) params.append('category', code)
  if (province) params.set('province', province)
  if (destination) params.set('destination', destination)
  if (openNow) params.set('openNow', 'true')
  if (minRating) params.set('minRating', String(minRating))
  if (sort) params.set('sort', sort)
  if (page) params.set('page', String(page))
  return params
}

/** Danh mục Place công khai; gateway bỏ token trước khi tới place-service. */
export const placeService = {
  searchPlaces: async (search: PlaceSearch) =>
    (await http.get<PlacePage>('/places', { params: searchParams(search) })).data,
  getPlaceFilters: async () => (await http.get<PlaceFilterOptions>('/places/filters')).data,
  getPlace: async (id: string) =>
    (await http.get<PlaceDetail>(`/places/${encodeURIComponent(id)}`)).data,
  /** Gọi riêng sau khi trang chi tiết đã hiện (ADR-006). */
  getProviderPhotos: async (id: string) =>
    (
      await http.get<{ photos: ProviderPhoto[] }>(
        `/places/${encodeURIComponent(id)}/provider-photos`,
      )
    ).data.photos,
}
