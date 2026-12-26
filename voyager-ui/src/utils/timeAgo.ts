const words = new Intl.RelativeTimeFormat('vi', { numeric: 'auto' })
const STEPS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['week', 604_800],
  ['day', 86_400],
  ['hour', 3_600],
  ['minute', 60],
]

/** "5 phút trước", "hôm qua"; dưới một phút là "Vừa xong". */
export function timeAgo(iso: string, now = Date.now()) {
  const seconds = Math.round((now - new Date(iso).getTime()) / 1000)
  const step = STEPS.find(([, size]) => seconds >= size)
  return step ? words.format(-Math.floor(seconds / step[1]), step[0]) : 'Vừa xong'
}

const clock = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium', hour12: false })

/** Giờ tới từng giây, cho các giới hạn tính theo giây. */
export const clockTime = (iso: string) => clock.format(new Date(iso))
