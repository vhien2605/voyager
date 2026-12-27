import type { ActivityView, ItineraryView } from '@/types/trip'
import { cn } from '@/utils/cn'
import { formatDayHeading } from '@/utils/itineraryFormat'

/** 48 px mỗi giờ. */
const PX_PER_MINUTE = 0.8

const minutesOf = (time: string) => {
  const [h, m] = time.split(':').map(Number)
  return h * 60 + m
}

/**
 * Màn Lịch (FR-011): mỗi ngày một cột, khối theo giờ bắt đầu và thời lượng. Lưới từ 08:00 đến
 * 20:00, mở rộng theo Activity sớm hoặc muộn hơn. Activity không giờ ở hàng "Chưa có giờ".
 */
export function ItineraryCalendar({
  view,
  canEdit,
  onEdit,
}: {
  view: ItineraryView
  canEdit: boolean
  onEdit: (activity: ActivityView) => void
}) {
  if (view.days.length === 0)
    return (
      <p className="rounded-2xl bg-pc px-4 py-2.5 text-sm text-ink">
        Đặt ngày cho chuyến đi để xếp lịch
      </p>
    )

  const timed = view.days.flatMap((d) => d.activities.filter((a) => a.startTime && a.endTime))
  const start = Math.min(8 * 60, ...timed.map((a) => Math.floor(minutesOf(a.startTime!) / 60) * 60))
  const end = Math.max(20 * 60, ...timed.map((a) => Math.ceil(minutesOf(a.endTime!) / 60) * 60))
  const hours = Array.from({ length: (end - start) / 60 }, (_, i) => start / 60 + i)
  const height = (end - start) * PX_PER_MINUTE
  const untimed = [
    ...view.days.flatMap((d) =>
      d.activities.filter((a) => !a.startTime).map((a) => ({ a, where: `Ngày ${d.index}` })),
    ),
    ...view.unscheduled.map((a) => ({ a, where: 'Chưa xếp lịch' })),
  ]

  const block = (a: ActivityView) => {
    const top = (minutesOf(a.startTime!) - start) * PX_PER_MINUTE
    const size = (minutesOf(a.endTime!) - minutesOf(a.startTime!)) * PX_PER_MINUTE
    const className = cn(
      'absolute inset-x-1 overflow-hidden rounded-xl px-2 py-1 text-left text-xs',
      a.kind === 'PLACE' ? 'bg-pc text-primary-dark' : 'bg-canvas text-ink',
      a.warnings.length > 0 && 'ring-2 ring-amber-400',
    )
    const content = (
      <>
        <span className="block font-semibold">{a.title}</span>
        <span>
          {a.startTime}–{a.endTime}
        </span>
      </>
    )
    const style = { top: `${top}px`, height: `${size}px` }
    return canEdit ? (
      <button
        key={a.id}
        type="button"
        aria-label={`${a.title} ${a.startTime}–${a.endTime}`}
        className={cn(className, 'cursor-pointer hover:brightness-95')}
        style={style}
        onClick={() => onEdit(a)}
      >
        {content}
      </button>
    ) : (
      <div key={a.id} className={className} style={style}>
        {content}
      </div>
    )
  }

  return (
    <div className="space-y-4">
      <div className="overflow-x-auto">
        <div role="table" aria-label="Lịch theo giờ" className="flex min-w-max">
          <div className="w-14 shrink-0">
            <div className="h-10" />
            <div className="relative" style={{ height: `${height}px` }}>
              {hours.map((h, i) => (
                <span
                  key={h}
                  data-testid="calendar-hour"
                  className="absolute right-2 -translate-y-1/2 text-xs text-ink-2"
                  style={{ top: `${i * 60 * PX_PER_MINUTE}px` }}
                >
                  {String(h).padStart(2, '0')}:00
                </span>
              ))}
            </div>
          </div>
          {view.days.map((d) => (
            <div key={d.index} className="w-44 shrink-0 border-l border-line">
              <div
                role="columnheader"
                aria-label={`Ngày ${d.index} · ${formatDayHeading(d.date)}`}
                className="h-10 px-2 text-xs font-semibold text-ink"
              >
                Ngày {d.index}
                <span className="block font-normal text-ink-2">{formatDayHeading(d.date)}</span>
              </div>
              <div
                className="relative bg-[repeating-linear-gradient(to_bottom,transparent_0,transparent_47px,var(--color-line)_47px,var(--color-line)_48px)]"
                style={{ height: `${height}px` }}
              >
                {d.activities.filter((a) => a.startTime && a.endTime).map(block)}
              </div>
            </div>
          ))}
        </div>
      </div>
      <section aria-label="Chưa có giờ" className="space-y-1.5">
        <h3 className="text-sm font-semibold text-ink">Chưa có giờ</h3>
        {untimed.length === 0 ? (
          <p className="text-sm text-ink-2">Mọi hoạt động đều đã có giờ.</p>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {untimed.map(({ a, where }) => (
              <li key={a.id} className="rounded-full bg-canvas px-3 py-1 text-xs text-ink">
                <span className="font-semibold">{a.title}</span>
                <span className="ml-1 text-ink-2">· {where}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}
