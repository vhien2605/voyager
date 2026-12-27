import {
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type CollisionDetection,
  type DragEndEvent,
  type KeyboardCoordinateGetter,
} from '@dnd-kit/core'
import type { ReactNode } from 'react'
import { DND_ACCESSIBILITY, translate } from '@/components/trip/dnd'
import type { ActivityPatch, ActivityView, ItineraryView } from '@/types/trip'
import { cn } from '@/utils/cn'
import { formatDayHeading } from '@/utils/itineraryFormat'

/** 48 px mỗi giờ. */
const PX_PER_MINUTE = 0.8
/** Bề rộng một cột ngày (bằng `w-44`). */
const DAY_WIDTH = 176
/** Thả bằng chuột làm tròn tới 15 phút; mỗi lần bấm mũi tên lên, xuống dời 30 phút. */
const SNAP_MINUTES = 15
const KEY_MINUTES = 30
const LAST_MINUTE = 24 * 60 - 1

const minutesOf = (time: string) => {
  const [h, m] = time.split(':').map(Number)
  return h * 60 + m
}

const timeOf = (minutes: number) =>
  `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`

/** Mũi tên trái, phải đổi ngày; lên, xuống dời 30 phút. */
const calendarKeys: KeyboardCoordinateGetter = (event, { currentCoordinates }) => {
  const step = {
    ArrowRight: [DAY_WIDTH, 0],
    ArrowLeft: [-DAY_WIDTH, 0],
    ArrowDown: [0, KEY_MINUTES * PX_PER_MINUTE],
    ArrowUp: [0, -KEY_MINUTES * PX_PER_MINUTE],
  }[event.code]
  if (!step) return undefined
  event.preventDefault()
  return { x: currentCoordinates.x + step[0], y: currentCoordinates.y + step[1] }
}

/** Cột ngày nằm dưới tâm ngang của khối đang kéo. */
const columnUnder: CollisionDetection = ({
  collisionRect,
  droppableRects,
  droppableContainers,
}) => {
  const x = collisionRect.left + collisionRect.width / 2
  return droppableContainers
    .filter((c) => {
      const rect = droppableRects.get(c.id)
      return rect !== undefined && x >= rect.left && x < rect.left + rect.width
    })
    .map((c) => ({ id: c.id }))
}

/**
 * Màn Lịch (FR-011): mỗi ngày một cột, khối theo giờ bắt đầu và thời lượng. Lưới từ 08:00 đến
 * 20:00, mở rộng theo Activity sớm hoặc muộn hơn. Activity không giờ ở hàng "Chưa có giờ". Kéo
 * khối sang ô giờ khác (cả ngày khác) giữ nguyên thời lượng (FR-010); nút thay thế là hộp Sửa.
 */
export function ItineraryCalendar({
  view,
  canEdit,
  onEdit,
  onMove,
}: {
  view: ItineraryView
  canEdit: boolean
  onEdit: (activity: ActivityView) => void
  onMove: (activity: ActivityView, patch: ActivityPatch) => void
}) {
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 4 } }),
    useSensor(KeyboardSensor, { coordinateGetter: calendarKeys }),
  )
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

  /** Thả: ngày của cột, giờ theo mép trên của khối, giữ thời lượng; không đổi gì thì không gọi. */
  function dragEnd({ active, over }: DragEndEvent) {
    const rect = active.rect.current.translated
    if (!over || !rect) return
    const a = (active.data.current as { activity: ActivityView }).activity
    const day = (over.data.current as { day: number }).day
    const length = minutesOf(a.endTime!) - minutesOf(a.startTime!)
    const offset =
      Math.round((rect.top - over.rect.top) / PX_PER_MINUTE / SNAP_MINUTES) * SNAP_MINUTES
    const from = Math.max(0, Math.min(start + offset, LAST_MINUTE - length))
    if (day === a.dayIndex && from === minutesOf(a.startTime!)) return
    const times = { startTime: timeOf(from), endTime: timeOf(from + length) }
    onMove(a, day === a.dayIndex ? times : { dayIndex: day, ...times })
  }

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={columnUnder}
      accessibility={DND_ACCESSIBILITY}
      onDragEnd={dragEnd}
    >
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
                <Column day={d.index} height={height} canEdit={canEdit}>
                  {d.activities
                    .filter((a) => a.startTime && a.endTime)
                    .map((a) => (
                      <Block
                        key={a.id}
                        activity={a}
                        top={(minutesOf(a.startTime!) - start) * PX_PER_MINUTE}
                        canEdit={canEdit}
                        onEdit={onEdit}
                      />
                    ))}
                </Column>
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
    </DndContext>
  )
}

function Column({
  day,
  height,
  canEdit,
  children,
}: {
  day: number
  height: number
  canEdit: boolean
  children: ReactNode
}) {
  const { setNodeRef, isOver } = useDroppable({
    id: `day:${day}`,
    data: { day, label: `Ngày ${day}` },
    disabled: !canEdit,
  })
  return (
    <div
      ref={setNodeRef}
      data-calendar-day={day}
      className={cn(
        'relative bg-[repeating-linear-gradient(to_bottom,transparent_0,transparent_47px,var(--color-line)_47px,var(--color-line)_48px)]',
        isOver && 'bg-pc/40',
      )}
      style={{ height: `${height}px` }}
    >
      {children}
    </div>
  )
}

function Block({
  activity: a,
  top,
  canEdit,
  onEdit,
}: {
  activity: ActivityView
  top: number
  canEdit: boolean
  onEdit: (activity: ActivityView) => void
}) {
  const drag = useDraggable({ id: a.id, data: { activity: a }, disabled: !canEdit })
  const label = `${a.title} ${a.startTime}–${a.endTime}`
  const className = cn(
    'absolute inset-x-1 overflow-hidden rounded-xl text-xs',
    a.kind === 'PLACE' ? 'bg-pc text-primary-dark' : 'bg-canvas text-ink',
    a.warnings.length > 0 && 'ring-2 ring-amber-400',
    drag.isDragging && 'z-10 opacity-90 shadow-soft',
  )
  const content = (
    <>
      <span className="block font-semibold">{a.title}</span>
      <span>
        {a.startTime}–{a.endTime}
      </span>
    </>
  )
  const style = {
    top: `${top}px`,
    height: `${(minutesOf(a.endTime!) - minutesOf(a.startTime!)) * PX_PER_MINUTE}px`,
    transform: translate(drag.transform),
  }
  if (!canEdit)
    return (
      <div className={cn(className, 'px-2 py-1')} style={style} data-calendar-block>
        {content}
      </div>
    )
  return (
    <div ref={drag.setNodeRef} className={className} style={style} data-calendar-block>
      <button
        type="button"
        aria-label={label}
        className="size-full cursor-pointer px-2 py-1 pr-7 text-left hover:brightness-95"
        onClick={() => onEdit(a)}
      >
        {content}
      </button>
      <button
        type="button"
        ref={drag.setActivatorNodeRef}
        aria-label={`Kéo ${label}`}
        title="Kéo để đổi giờ hoặc ngày"
        className="absolute top-0.5 right-0.5 grid size-6 cursor-grab touch-none place-items-center rounded-full hover:bg-white/60"
        {...drag.attributes}
        {...drag.listeners}
      >
        <span aria-hidden className="material-symbols-outlined text-base">
          drag_indicator
        </span>
      </button>
    </div>
  )
}
