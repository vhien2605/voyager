import type { TripGoal, TripRole, TripStatus, TripTab } from '@/types/trip'

export const TRIP_STATUS_LABELS: Record<TripStatus, string> = {
  DRAFT: 'Nháp',
  PLANNING: 'Đang lên kế hoạch',
  CONFIRMED: 'Đã xác nhận',
  IN_PROGRESS: 'Đang diễn ra',
  COMPLETED: 'Hoàn thành',
  CANCELLED: 'Đã huỷ',
}

/** Thứ tự các tab của trang Chuyến đi (RULE-23). */
export const TRIP_TABS: { tab: TripTab; label: string }[] = [
  { tab: 'ALL', label: 'Tất cả' },
  { tab: 'PLANNING', label: 'Đang lên kế hoạch' },
  { tab: 'CONFIRMED', label: 'Đã xác nhận' },
  { tab: 'HISTORY', label: 'Lịch sử' },
  { tab: 'CANCELLED', label: 'Đã huỷ' },
]

/** 8 mục tiêu cố định, theo thứ tự của enum ở trip-service. */
export const TRIP_GOALS: { goal: TripGoal; label: string }[] = [
  { goal: 'RELAXATION', label: 'Nghỉ dưỡng' },
  { goal: 'FOOD', label: 'Ẩm thực' },
  { goal: 'ADVENTURE', label: 'Khám phá' },
  { goal: 'CULTURE', label: 'Văn hoá' },
  { goal: 'NATURE', label: 'Thiên nhiên' },
  { goal: 'SHOPPING', label: 'Mua sắm' },
  { goal: 'FAMILY', label: 'Gia đình' },
  { goal: 'PHOTOGRAPHY', label: 'Chụp ảnh' },
]

export const TRIP_ROLE_LABELS: Record<TripRole, string> = {
  OWNER: 'Chủ chuyến đi',
  EDITOR: 'Cùng lên kế hoạch',
  VIEWER: 'Chỉ xem',
}

/** Giới hạn của TripDetails (RULE-16) để báo lỗi trước khi gửi. */
export const TRIP_LIMITS = {
  nameMax: 120,
  descriptionMax: 2000,
  goalNoteMax: 500,
  maxDays: 30,
  travelersMax: 50,
  budgetMax: 100_000_000_000,
  destinationsMax: 20,
} as const

/** Giới hạn của Activity (FR-009), như trip-service kiểm. */
export const ACTIVITY_LIMITS = { titleMax: 120, noteMax: 500 }
