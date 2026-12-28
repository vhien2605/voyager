import type { CriterionCode, ReviewPhoto, ReviewTag } from '@/types/review'

/** Đổi khi câu báo về AI ở `AiSwitch` đổi nghĩa (US-009). */
export const AI_NOTICE_VERSION = 1

export const CRITERIA: Record<CriterionCode, string> = {
  LOCATION: 'Vị trí',
  ROOM: 'Phòng',
  SERVICE: 'Dịch vụ',
  VALUE: 'Giá trị',
  FOOD: 'Món',
  STAFF: 'Phục vụ',
  SPACE: 'Không gian',
  SCENERY: 'Cảnh quan',
  UNCROWDED: 'Ít chen chúc',
  CLEANLINESS: 'Sạch sẽ',
  SAFETY: 'An toàn',
  GOODS: 'Hàng hoá',
  ATMOSPHERE: 'Không khí',
}

/** Theo thứ tự của D6. */
export const TAGS: Record<ReviewTag, string> = {
  QUIET: 'Yên tĩnh',
  LIVELY: 'Sôi động',
  GOOD_VIEW: 'View đẹp',
  PHOTOGENIC: 'Chụp ảnh đẹp',
  WORTH_THE_MONEY: 'Đáng tiền',
  FAMILY: 'Hợp gia đình',
  COUPLE: 'Hợp cặp đôi',
  FRIENDS: 'Hợp nhóm bạn',
  SOLO: 'Đi một mình ổn',
  EASY_PARKING: 'Dễ đỗ xe',
  BOOK_AHEAD: 'Nên đặt trước',
  RAINY_DAY: 'Hợp ngày mưa',
}

export const PHOTO_ERRORS: Record<NonNullable<ReviewPhoto['error']>, string> = {
  INVALID_FILE: 'không đọc được file',
  TOO_MANY_PIXELS: 'quá 52 triệu điểm ảnh',
  PROCESSING_FAILED: 'chưa xử lý được',
}

const oneDecimal = new Intl.NumberFormat('vi-VN', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
})
export const score = (value: number) => oneDecimal.format(value)

export const day = (iso: string) =>
  new Date(iso).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' })
