import type { PlaceArea, PlaceCategory } from '@/types/place'

/** Tên hiển thị, theo thứ tự của FR-005. */
export const PLACE_CATEGORIES: Record<PlaceCategory, string> = {
  ATTRACTION: 'Điểm tham quan',
  RESTAURANT: 'Nhà hàng',
  CAFE: 'Cà phê',
  BEACH: 'Biển',
  CULTURE: 'Văn hoá',
  ENTERTAINMENT: 'Giải trí',
  HOTEL: 'Khách sạn',
}

export const PLACE_AREAS: Record<PlaceArea, string> = {
  DA_NANG: 'Đà Nẵng',
  HOI_AN: 'Hội An',
}

export const WEEKDAYS = ['Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ nhật']
