import type { PlaceCategory } from '@/types/place'

/** Tên hiển thị, theo thứ tự của FR-005; 3 mã cuối từ place-coverage (ADR-018). */
export const PLACE_CATEGORIES: Record<PlaceCategory, string> = {
  ATTRACTION: 'Điểm tham quan',
  RESTAURANT: 'Nhà hàng',
  CAFE: 'Cà phê',
  BEACH: 'Biển',
  CULTURE: 'Văn hoá',
  ENTERTAINMENT: 'Giải trí',
  HOTEL: 'Khách sạn',
  NATURE: 'Thiên nhiên',
  MARKET: 'Chợ',
  VILLAGE: 'Làng bản',
}

export const WEEKDAYS = ['Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ nhật']
