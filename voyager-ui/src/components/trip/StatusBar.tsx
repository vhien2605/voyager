import { TRIP_STATUS_LABELS } from '@/constants/trips'
import type { TripStatus } from '@/types/trip'
import { cn } from '@/utils/cn'

const TONES: Record<TripStatus, string> = {
  DRAFT: 'bg-canvas text-ink-2',
  PLANNING: 'bg-pc text-primary-dark',
  CONFIRMED: 'bg-primary text-white',
  IN_PROGRESS: 'bg-primary-dark text-white',
  COMPLETED: 'bg-line text-ink',
  CANCELLED: 'bg-danger-c text-danger',
}

/** Nhãn trạng thái của Trip; các nút chuyển trạng thái thêm ở STORY-002. */
export function StatusBadge({ status, className }: { status: TripStatus; className?: string }) {
  return (
    <span
      className={cn(
        'inline-flex h-6 items-center rounded-full px-2.5 text-xs font-semibold',
        TONES[status],
        className,
      )}
    >
      {TRIP_STATUS_LABELS[status]}
    </span>
  )
}

export function StatusBar({ status }: { status: TripStatus }) {
  return (
    <div role="status" aria-label="Trạng thái" className="flex items-center gap-2">
      <StatusBadge status={status} />
    </div>
  )
}
