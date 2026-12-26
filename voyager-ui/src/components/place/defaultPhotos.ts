import attraction from '@/assets/places/default-attraction.svg'
import beach from '@/assets/places/default-beach.svg'
import cafe from '@/assets/places/default-cafe.svg'
import culture from '@/assets/places/default-culture.svg'
import entertainment from '@/assets/places/default-entertainment.svg'
import hotel from '@/assets/places/default-hotel.svg'
import market from '@/assets/places/default-market.svg'
import nature from '@/assets/places/default-nature.svg'
import restaurant from '@/assets/places/default-restaurant.svg'
import village from '@/assets/places/default-village.svg'
import type { PlaceCategory } from '@/types/place'

/** Ảnh do dự án tự vẽ, dùng khi Place chưa có ảnh hoặc ảnh tải lỗi; không cần ghi công. */
export const DEFAULT_PHOTOS: Record<PlaceCategory, string> = {
  ATTRACTION: attraction,
  RESTAURANT: restaurant,
  CAFE: cafe,
  BEACH: beach,
  CULTURE: culture,
  ENTERTAINMENT: entertainment,
  HOTEL: hotel,
  NATURE: nature,
  MARKET: market,
  VILLAGE: village,
}
