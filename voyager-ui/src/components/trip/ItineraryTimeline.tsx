import {
  closestCorners,
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
} from '@dnd-kit/core'
import {
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from '@dnd-kit/sortable'
import { Fragment } from 'react'
import { Button } from '@/components/common/Button'
import { DND_ACCESSIBILITY, translate } from '@/components/trip/dnd'
import type { ActivityPatch, ActivityView, ItineraryView, TravelLeg } from '@/types/trip'
import { cn } from '@/utils/cn'
import {
  activityCountLabel,
  formatDayHeading,
  formatDistance,
  formatDuration,
  formatTravelTime,
  legLabel,
  warningLabel,
} from '@/utils/itineraryFormat'

/** Khoá nhóm: số ngày, hoặc `none` cho nhóm chưa xếp lịch. */
type GroupKey = number | 'none'

const dayOf = (key: GroupKey) => (key === 'none' ? null : key)
const keyOf = (dayIndex: number | null): GroupKey => dayIndex ?? 'none'

/** Một nhóm có thể chuyển tới và số Activity đang có. */
type Target = { key: GroupKey; size: number }

/** Lệnh chuyển tới vị trí `index` của nhóm `key`. */
const movePatch = (key: GroupKey, index: number): ActivityPatch => ({
  dayIndex: dayOf(key),
  position: index,
})

/** Lệnh chuyển xuống cuối nhóm; nhóm chưa xếp lịch thì chỉ cần `dayIndex: null` (FR-010). */
const toEnd = ({ key, size }: Target): ActivityPatch =>
  key === 'none' ? { dayIndex: null } : movePatch(key, size)

/**
 * Timeline của lịch trình (FR-009, FR-011): các ngày theo thứ tự, rồi nhóm "Chưa xếp lịch". Cảnh
 * báo chỉ để nhắc, không chặn lưu (RULE-11). Kéo thả bằng chuột hoặc bàn phím, kèm nút Lên, Xuống
 * và "Chuyển sang ngày…" thay cho kéo (FR-010, NFR-005); mỗi lần thả gọi đúng một `onMove`.
 */
export function ItineraryTimeline({
  view,
  canEdit,
  onAdd,
  onEdit,
  onRemove,
  onMove,
}: {
  view: ItineraryView
  canEdit: boolean
  /** `null` là thêm vào nhóm chưa xếp lịch. */
  onAdd: (dayIndex: number | null) => void
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
  onMove: (activity: ActivityView, patch: ActivityPatch) => void
}) {
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 4 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )
  const groups = new Map<GroupKey, ActivityView[]>([
    ...view.days.map((d) => [d.index, d.activities] as const),
    ['none', view.unscheduled] as const,
  ])
  const targets: Target[] = [...groups].map(([key, items]) => ({ key, size: items.length }))

  function dragEnd({ active, over }: DragEndEvent) {
    const activity = (active.data.current as { activity: ActivityView }).activity
    const target = over?.data.current as { group: GroupKey; activity?: ActivityView } | undefined
    if (!target) return
    const from = keyOf(activity.dayIndex)
    const items = groups.get(target.group) ?? []
    const current = (groups.get(from) ?? []).findIndex((a) => a.id === activity.id)
    if (!target.activity && target.group !== from)
      return onMove(activity, toEnd({ key: target.group, size: items.length }))
    const index = target.activity
      ? items.findIndex((a) => a.id === target.activity!.id)
      : items.length - 1
    if (target.group === from && index === current) return
    onMove(activity, movePatch(target.group, index))
  }

  const props = { canEdit, targets, onEdit, onRemove, onMove }
  return (
    <DndContext
      sensors={sensors}
      collisionDetection={closestCorners}
      accessibility={DND_ACCESSIBILITY}
      onDragEnd={dragEnd}
    >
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
            group={day.index}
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
          group="none"
          label="Chưa xếp lịch"
          activities={view.unscheduled}
          onAdd={() => onAdd(null)}
          {...props}
        />
      </div>
    </DndContext>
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
  group,
  label,
  extra,
  summary,
  activities,
  legs = [],
  canEdit,
  targets,
  onAdd,
  onEdit,
  onRemove,
  onMove,
}: {
  group: GroupKey
  label: string
  extra?: string
  summary?: string
  activities: ActivityView[]
  /** Đoạn di chuyển, hiện ngay sau thẻ xuất phát (FR-011); đoạn bằng 0 thì không hiện. */
  legs?: TravelLeg[]
  canEdit: boolean
  /** Các nhóm có thể chuyển tới, theo thứ tự hiển thị. */
  targets: Target[]
  onAdd: () => void
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
  onMove: (activity: ActivityView, patch: ActivityPatch) => void
}) {
  const name = group === 'none' ? 'Chưa xếp lịch' : `Ngày ${group}`
  const { setNodeRef, isOver } = useDroppable({
    id: `group:${group}`,
    data: { group, label: `cuối ${name}` },
    disabled: !canEdit,
  })
  return (
    <section
      ref={setNodeRef}
      aria-label={label}
      data-dnd-group={group}
      className={cn('space-y-2 rounded-2xl', isOver && 'bg-pc/40')}
    >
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
        <SortableContext items={activities.map((a) => a.id)} strategy={verticalListSortingStrategy}>
          <ol aria-label={`Hoạt động – ${label}`} className="space-y-2">
            {activities.map((a, i) => {
              const leg = legs.find((l) => l.fromActivityId === a.id && l.durationSeconds > 0)
              return (
                <Fragment key={a.id}>
                  <Card
                    activity={a}
                    group={group}
                    canEdit={canEdit}
                    first={i === 0}
                    last={i === activities.length - 1}
                    targets={targets.filter((t) => t.key !== group)}
                    onEdit={onEdit}
                    onRemove={onRemove}
                    onMove={onMove}
                    index={i}
                  />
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
        </SortableContext>
      )}
    </section>
  )
}

function Card({
  activity: a,
  group,
  index,
  first,
  last,
  targets,
  canEdit,
  onEdit,
  onRemove,
  onMove,
}: {
  activity: ActivityView
  group: GroupKey
  index: number
  first: boolean
  last: boolean
  targets: Target[]
  canEdit: boolean
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
  onMove: (activity: ActivityView, patch: ActivityPatch) => void
}) {
  const sortable = useSortable({
    id: a.id,
    data: { group, activity: a, label: `chỗ của ${a.title}` },
    disabled: !canEdit,
  })
  return (
    <li
      ref={sortable.setNodeRef}
      data-activity-id={a.id}
      style={{ transform: translate(sortable.transform), transition: sortable.transition }}
      className={cn(
        'flex gap-3 rounded-2xl border border-line bg-white p-3',
        sortable.isDragging && 'relative z-10 shadow-soft',
      )}
    >
      {canEdit && (
        <button
          type="button"
          ref={sortable.setActivatorNodeRef}
          aria-label={`Kéo ${a.title}`}
          title="Kéo để đổi chỗ"
          className="grid size-8 shrink-0 cursor-grab touch-none place-items-center rounded-full text-ink-2 hover:bg-pc"
          {...sortable.attributes}
          {...sortable.listeners}
        >
          <span aria-hidden className="material-symbols-outlined text-lg">
            drag_indicator
          </span>
        </button>
      )}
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
            <span className="ml-2 text-xs font-normal text-ink-2">(không còn trong danh mục)</span>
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
        {canEdit && (
          <select
            aria-label={`Chuyển ${a.title} sang ngày…`}
            value=""
            className="h-8 cursor-pointer rounded-full border border-line bg-white px-2 text-xs text-ink-2"
            onChange={(e) => {
              const target = targets.find((t) => String(t.key) === e.target.value)
              if (target) onMove(a, toEnd(target))
            }}
          >
            <option value="" disabled>
              Chuyển sang ngày…
            </option>
            {targets.map(({ key }) => (
              <option key={key} value={key}>
                {key === 'none' ? 'Chưa xếp lịch' : `Ngày ${key}`}
              </option>
            ))}
          </select>
        )}
      </div>
      {canEdit && (
        <div className="flex shrink-0 flex-wrap items-start justify-end gap-1">
          <IconButton
            icon="arrow_upward"
            label={`Lên: ${a.title}`}
            disabled={first}
            onClick={() => onMove(a, movePatch(group, index - 1))}
          />
          <IconButton
            icon="arrow_downward"
            label={`Xuống: ${a.title}`}
            disabled={last}
            onClick={() => onMove(a, movePatch(group, index + 1))}
          />
          <IconButton icon="edit" label={`Sửa ${a.title}`} onClick={() => onEdit(a)} />
          <IconButton icon="delete" label={`Xoá ${a.title}`} onClick={() => onRemove(a)} />
        </div>
      )}
    </li>
  )
}

function IconButton({
  icon,
  label,
  disabled,
  onClick,
}: {
  icon: string
  label: string
  disabled?: boolean
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      disabled={disabled}
      className="grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-pc disabled:cursor-default disabled:opacity-40 disabled:hover:bg-transparent"
      onClick={onClick}
    >
      <span aria-hidden className="material-symbols-outlined text-lg">
        {icon}
      </span>
    </button>
  )
}
