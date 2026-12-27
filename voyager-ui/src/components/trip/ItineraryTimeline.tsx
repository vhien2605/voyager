import { Button } from '@/components/common/Button'
import { Fragment } from 'react'
import type { ActivityView, ItineraryView, TravelLeg } from '@/types/trip'
import {
  activityCountLabel,
  formatDayHeading,
  formatDistance,
  formatDuration,
  formatTravelTime,
  legLabel,
  warningLabel,
} from '@/utils/itineraryFormat'

/**
 * Timeline của lịch trình (FR-009, FR-011): các ngày theo thứ tự, rồi nhóm "Chưa xếp lịch". Cảnh
 * báo chỉ để nhắc, không chặn lưu (RULE-11).
 */
export function ItineraryTimeline({
  view,
  canEdit,
  onAdd,
  onEdit,
  onRemove,
}: {
  view: ItineraryView
  canEdit: boolean
  /** `null` là thêm vào nhóm chưa xếp lịch. */
  onAdd: (dayIndex: number | null) => void
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
}) {
  const props = { canEdit, onEdit, onRemove }
  return (
    <div className="space-y-5">
      <p className="text-sm text-ink-2">
        {activityCountLabel(view.summary.activityCount)}
        {view.summary.travelSeconds > 0 &&
          ` · Di chuyển ${formatTravelTime(view.summary.travelSeconds)} · ${formatDistance(view.summary.travelMeters)}`}
      </p>
      {view.days.length === 0 && (
        <p className="rounded-2xl bg-pc px-4 py-2.5 text-sm text-ink">
          Đặt ngày cho chuyến đi để xếp lịch
        </p>
      )}
      {view.days.map((day) => (
        <Group
          key={day.index}
          label={`Ngày ${day.index} · ${formatDayHeading(day.date)}`}
          extra={day.warningCount > 0 ? `${day.warningCount} cảnh báo` : undefined}
          summary={daySummary(day.activities.length, day.legs)}
          activities={day.activities}
          legs={day.legs}
          onAdd={() => onAdd(day.index)}
          {...props}
        />
      ))}
      <Group
        label="Chưa xếp lịch"
        activities={view.unscheduled}
        onAdd={() => onAdd(null)}
        {...props}
      />
    </div>
  )
}

/** Tóm tắt một ngày (FR-011): "3 hoạt động · Di chuyển 0h37". */
function daySummary(count: number, legs: TravelLeg[]) {
  const seconds = legs.reduce((sum, l) => sum + l.durationSeconds, 0)
  return count === 0
    ? undefined
    : activityCountLabel(count) + (seconds > 0 ? ` · Di chuyển ${formatDuration(seconds)}` : '')
}

function Group({
  label,
  extra,
  summary,
  activities,
  legs = [],
  canEdit,
  onAdd,
  onEdit,
  onRemove,
}: {
  label: string
  extra?: string
  summary?: string
  activities: ActivityView[]
  /** Đoạn di chuyển, hiện ngay sau thẻ xuất phát (FR-011); đoạn bằng 0 thì không hiện. */
  legs?: TravelLeg[]
  canEdit: boolean
  onAdd: () => void
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
}) {
  return (
    <section aria-label={label} className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-display text-base font-bold text-ink">
          {label}
          {extra && (
            <span className="ml-2 rounded-full bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-800">
              {extra}
            </span>
          )}
        </h3>
        {summary && <p className="text-xs text-ink-2 sm:order-last sm:w-full">{summary}</p>}
        {canEdit && (
          <Button variant="ghost" className="h-8 px-3 text-sm" onClick={onAdd}>
            + Thêm hoạt động
          </Button>
        )}
      </div>
      {activities.length === 0 ? (
        <p className="text-sm text-ink-2">Chưa có hoạt động nào</p>
      ) : (
        <ol aria-label={`Hoạt động – ${label}`} className="space-y-2">
          {activities.map((a) => {
            const leg = legs.find((l) => l.fromActivityId === a.id && l.durationSeconds > 0)
            return (
              <Fragment key={a.id}>
                <li className="flex gap-3 rounded-2xl border border-line p-3">
                  <span className="w-24 shrink-0 text-sm font-semibold text-primary">
                    {a.startTime ? `${a.startTime}–${a.endTime}` : 'Chưa có giờ'}
                  </span>
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="font-semibold text-ink">
                      <span
                        aria-hidden
                        className="material-symbols-outlined mr-1 align-middle text-base text-ink-2"
                      >
                        {a.kind === 'PLACE' ? 'place' : 'edit_note'}
                      </span>
                      {a.title}
                      {a.place?.missing && (
                        <span className="ml-2 text-xs font-normal text-ink-2">
                          (không còn trong danh mục)
                        </span>
                      )}
                    </p>
                    {a.note && <p className="text-sm whitespace-pre-line text-ink-2">{a.note}</p>}
                    {a.warnings.length > 0 && (
                      <ul aria-label="Cảnh báo" className="flex flex-wrap gap-1.5">
                        {a.warnings.map((w) => (
                          <li
                            key={w.code}
                            className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-800"
                          >
                            {warningLabel(w)}
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                  {canEdit && (
                    <div className="flex shrink-0 items-start gap-1">
                      <IconButton icon="edit" label={`Sửa ${a.title}`} onClick={() => onEdit(a)} />
                      <IconButton
                        icon="delete"
                        label={`Xoá ${a.title}`}
                        onClick={() => onRemove(a)}
                      />
                    </div>
                  )}
                </li>
                {leg && (
                  <li className="flex items-center gap-2 pl-4 text-xs text-ink-2">
                    <span aria-hidden className="material-symbols-outlined text-base">
                      directions_car
                    </span>
                    {legLabel(leg)}
                  </li>
                )}
              </Fragment>
            )
          })}
        </ol>
      )}
    </section>
  )
}

function IconButton({
  icon,
  label,
  onClick,
}: {
  icon: string
  label: string
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      className="grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-pc"
      onClick={onClick}
    >
      <span aria-hidden className="material-symbols-outlined text-lg">
        {icon}
      </span>
    </button>
  )
}
