import type { TripDestination } from '@/types/trip'

const DATE = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  timeZone: 'UTC',
})
const VND = new Intl.NumberFormat('vi-VN')

/** `2027-01-26` → `26/01/2027`, không lệch ngày theo múi giờ của máy. */
export const formatDay = (iso: string) => DATE.format(new Date(`${iso}T00:00:00Z`))

export function formatTripDates(startDate: string | null, endDate: string | null) {
  if (!startDate || !endDate) return 'Chưa chọn ngày'
  return `${formatDay(startDate)} – ${formatDay(endDate)}`
}

export const formatVnd = (amount: number) => `${VND.format(amount)} ₫`

export const destinationNames = (destinations: TripDestination[]) =>
  destinations.map((d) => d.name).join(', ')

/** Ngày cuối của chuyến đi dài {@code days} ngày, tính theo lịch, không theo múi giờ. */
export function addDays(iso: string, days: number) {
  const date = new Date(`${iso}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + days)
  return date.toISOString().slice(0, 10)
}
