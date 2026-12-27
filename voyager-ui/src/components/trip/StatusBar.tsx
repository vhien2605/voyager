import { Button } from '@/components/common/Button'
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

/** Chuyển thủ công theo bảng của mục 6 (FR-005); huỷ đi riêng vì cần hỏi lại. */
const MOVES: Record<TripStatus, { target: TripStatus; label: string }[]> = {
  DRAFT: [{ target: 'PLANNING', label: 'Lên kế hoạch' }],
  PLANNING: [
    { target: 'DRAFT', label: 'Về nháp' },
    { target: 'CONFIRMED', label: 'Xác nhận' },
  ],
  CONFIRMED: [{ target: 'PLANNING', label: 'Lên kế hoạch lại' }],
  IN_PROGRESS: [],
  COMPLETED: [],
  CANCELLED: [],
}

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

/** Nhãn trạng thái và, với OWNER, các nút chuyển trạng thái. */
export function StatusBar({
  status,
  canChange,
  busy,
  onMove,
  onCancel,
}: {
  status: TripStatus
  /** Chỉ OWNER đổi được trạng thái (RULE-02). */
  canChange: boolean
  busy?: boolean
  onMove: (target: TripStatus) => void
  onCancel: () => void
}) {
  const cancellable = status !== 'COMPLETED' && status !== 'CANCELLED'
  return (
    <div className="flex flex-wrap items-center gap-2">
      <span role="status" aria-label="Trạng thái">
        <StatusBadge status={status} />
      </span>
      {canChange &&
        MOVES[status].map(({ target, label }) => (
          <Button
            key={target}
            variant={target === 'CONFIRMED' ? 'primary' : 'outline'}
            className="h-8 px-3.5"
            disabled={busy}
            onClick={() => onMove(target)}
          >
            {label}
          </Button>
        ))}
      {canChange && cancellable && (
        <Button
          variant="ghost"
          className="h-8 px-3.5 text-danger hover:bg-danger-c"
          disabled={busy}
          onClick={onCancel}
        >
          Huỷ chuyến đi
        </Button>
      )}
    </div>
  )
}
