import { Component, lazy, Suspense, useState, type ReactNode } from 'react'
import { Button } from '@/components/common/Button'
import { ItineraryCalendar } from '@/components/trip/ItineraryCalendar'
import { ItineraryTimeline } from '@/components/trip/ItineraryTimeline'
import type { ActivityPatch, ActivityView, ItineraryView } from '@/types/trip'
import { cn } from '@/utils/cn'

type Screen = 'timeline' | 'calendar' | 'map'

const loadMap = () => import('@/components/trip/ItineraryMap')

/** Lỗi khi tải chunk Leaflet: báo và cho thử lại (FR-015). */
class MapBoundary extends Component<
  { onRetry: () => void; children: ReactNode },
  { failed: boolean }
> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div role="alert" className="space-y-2 text-sm text-danger">
        <p>Không tải được bản đồ.</p>
        <Button
          variant="outline"
          onClick={() => {
            this.setState({ failed: false })
            this.props.onRetry()
          }}
        >
          Thử lại
        </Button>
      </div>
    )
  }
}

/**
 * Ba màn của lịch trình (ADR-035) đọc cùng một payload: đổi màn không gọi API, màn đang chọn
 * giữ nguyên khi lịch trình tải lại.
 */
export function ItineraryViews({
  view,
  canEdit,
  onAdd,
  onEdit,
  onRemove,
  onMove,
}: {
  view: ItineraryView
  canEdit: boolean
  onAdd: (dayIndex: number | null) => void
  onEdit: (activity: ActivityView) => void
  onRemove: (activity: ActivityView) => void
  /** Kéo thả hoặc nút chuyển (FR-010): một lệnh sửa Activity. */
  onMove: (activity: ActivityView, patch: ActivityPatch) => void
}) {
  const [screen, setScreen] = useState<Screen>('timeline')
  const [day, setDay] = useState<number | 'ALL'>(1)
  const [attempt, setAttempt] = useState(0)
  const [ItineraryMap, setMap] = useState(() => lazy(loadMap))
  const mapDay = day === 'ALL' || view.days.some((d) => d.index === day) ? day : 'ALL'

  return (
    <div className="space-y-4">
      <div role="tablist" aria-label="Màn lịch trình" className="flex gap-1">
        {(
          [
            ['timeline', 'Timeline'],
            ['calendar', 'Lịch'],
            ['map', 'Bản đồ'],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={screen === value}
            className={cn(
              'h-8 cursor-pointer rounded-full px-3.5 text-sm font-semibold transition',
              screen === value ? 'bg-pc text-primary' : 'text-ink-2 hover:bg-canvas',
            )}
            onClick={() => setScreen(value)}
          >
            {label}
          </button>
        ))}
      </div>

      {screen === 'timeline' && (
        <ItineraryTimeline
          view={view}
          canEdit={canEdit}
          onAdd={onAdd}
          onEdit={onEdit}
          onRemove={onRemove}
          onMove={onMove}
        />
      )}
      {screen === 'calendar' && (
        <ItineraryCalendar view={view} canEdit={canEdit} onEdit={onEdit} onMove={onMove} />
      )}
      {screen === 'map' &&
        (view.days.length === 0 ? (
          <p className="rounded-2xl bg-pc px-4 py-2.5 text-sm text-ink">
            Đặt ngày cho chuyến đi để xếp lịch
          </p>
        ) : (
          <div className="space-y-3">
            <div className="flex flex-wrap gap-1.5" aria-label="Ngày trên bản đồ">
              {(['ALL', ...view.days.map((d) => d.index)] as const).map((value) => (
                <button
                  key={value}
                  type="button"
                  aria-pressed={mapDay === value}
                  className={cn(
                    'h-8 cursor-pointer rounded-full border border-line px-3 text-xs font-semibold',
                    mapDay === value ? 'border-primary bg-pc text-primary' : 'text-ink-2',
                  )}
                  onClick={() => setDay(value)}
                >
                  {value === 'ALL' ? 'Cả chuyến' : `Ngày ${value}`}
                </button>
              ))}
            </div>
            <MapBoundary
              key={attempt}
              onRetry={() => {
                setMap(() => lazy(loadMap))
                setAttempt((n) => n + 1)
              }}
            >
              <Suspense fallback={<p className="text-sm text-ink-2">Đang tải bản đồ…</p>}>
                <ItineraryMap view={view} day={mapDay} />
              </Suspense>
            </MapBoundary>
          </div>
        ))}
    </div>
  )
}
