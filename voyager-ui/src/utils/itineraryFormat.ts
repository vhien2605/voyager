import type { ActivityFormValues } from '@/components/trip/ActivityDialog'
import type { ActivityPatch, ActivityView, ActivityWarning } from '@/types/trip'

const WEEKDAY = new Intl.DateTimeFormat('vi-VN', { weekday: 'long', timeZone: 'UTC' })

/** `2027-03-01` → `Thứ Hai, 01/03`. */
export function formatDayHeading(iso: string) {
  const date = new Date(`${iso}T00:00:00Z`)
  const weekday = WEEKDAY.format(date)
  return `${weekday.charAt(0).toUpperCase()}${weekday.slice(1)}, ${formatShortDay(iso)}`
}

/** `2027-03-01` → `01/03`; ICU của vi-VN viết ngày tháng không năm là `01-03`. */
export const formatShortDay = (iso: string) => `${iso.slice(8, 10)}/${iso.slice(5, 7)}`

export function warningLabel(warning: ActivityWarning) {
  switch (warning.code) {
    case 'OVERLAP':
      return 'Trùng giờ'
    case 'TRAVEL_TIME':
      return `Cần ${warning.requiredMinutes} phút di chuyển`
    default:
      return `Có thể đóng cửa · ${warning.openingToday}`
  }
}

export const activityCountLabel = (count: number) => `${count} hoạt động`

/** Chỉ gửi những gì đã đổi (ActivityPatch); bỏ giờ ở ngày cũ là `clearTime`. */
export function activityPatch(a: ActivityView, v: ActivityFormValues): ActivityPatch {
  const patch: ActivityPatch = {}
  if (v.dayIndex !== a.dayIndex) patch.dayIndex = v.dayIndex
  if (v.dayIndex !== null) {
    if (v.startTime && v.endTime) {
      if (v.startTime !== a.startTime || v.endTime !== a.endTime) {
        patch.startTime = v.startTime
        patch.endTime = v.endTime
      }
    } else if (a.startTime) patch.clearTime = true
  }
  if (v.note !== a.note) patch.note = v.note
  if (a.kind === 'CUSTOM' && v.title !== a.title) patch.title = v.title
  return patch
}
