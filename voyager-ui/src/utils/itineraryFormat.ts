import type { ActivityFormValues } from '@/components/trip/ActivityDialog'
import type { ActivityPatch, ActivityView, ActivityWarning, TravelLeg } from '@/types/trip'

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

/** Thời điểm lưu phiên bản theo giờ Việt Nam: "02/01/2027 10:04". */
export function formatVersionTime(iso: string) {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-GB', {
      timeZone: 'Asia/Ho_Chi_Minh',
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(new Date(iso))
      .map((p) => [p.type, p.value]),
  )
  return `${parts.day}/${parts.month}/${parts.year} ${parts.hour}:${parts.minute}`
}

export const activityCountLabel = (count: number) => `${count} hoạt động`

const KM = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 })

/** Giây → "37 phút", "1 giờ 5 phút"; làm tròn lên phút như trip-service. */
export function formatTravelTime(seconds: number) {
  const minutes = Math.ceil(seconds / 60)
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (!hours) return `${rest} phút`
  return rest ? `${hours} giờ ${rest} phút` : `${hours} giờ`
}

/** Tổng di chuyển của một ngày: giây → "0h37" (FR-011), làm tròn lên phút. */
export function formatDuration(seconds: number) {
  const minutes = Math.ceil(seconds / 60)
  return `${Math.floor(minutes / 60)}h${String(minutes % 60).padStart(2, '0')}`
}

export const formatDistance = (meters: number) =>
  meters < 1000 ? `${meters} m` : `${KM.format(meters / 1000)} km`

/** Nguồn ESTIMATE là đường chim bay nhân hệ số (RULE-21): nói rõ là ước tính. */
export const legLabel = (leg: TravelLeg) =>
  `Di chuyển ${formatTravelTime(leg.durationSeconds)} · ${formatDistance(leg.distanceMeters)}` +
  (leg.source === 'ESTIMATE' ? ' (ước tính)' : '')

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
