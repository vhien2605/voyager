import { WEEKDAYS } from '@/constants/places'
import type { OpeningDay, OpeningPeriod } from '@/types/place'

const period = (p: OpeningPeriod) => (p.allDay ? 'Mở cả ngày' : `${p.opens}–${p.closes}`)

/** Bảng 7 ngày; ngày không có khoảng nào là "Đóng cửa" (FR-006). */
export function OpeningHoursTable({ days }: { days: OpeningDay[] }) {
  return (
    <table aria-label="Giờ mở cửa" className="mt-2 w-full text-sm">
      <tbody>
        {days.map((day) => (
          <tr key={day.dayOfWeek} className="border-b border-line last:border-0">
            <th scope="row" className="py-1.5 pr-4 text-left font-medium">
              {WEEKDAYS[day.dayOfWeek - 1]}
            </th>
            <td className="py-1.5 text-right">
              {day.periods.length === 0 ? (
                <span className="text-ink-2">Đóng cửa</span>
              ) : (
                day.periods.map(period).join(', ')
              )}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
