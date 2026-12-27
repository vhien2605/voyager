import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { StatusBar } from '@/components/trip/StatusBar'
import { PATHS } from '@/constants/paths'
import { TRIP_GOALS, TRIP_ROLE_LABELS } from '@/constants/trips'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type { TripDetail } from '@/types/trip'
import { cn } from '@/utils/cn'
import { destinationNames, formatTripDates, formatVnd } from '@/utils/tripFormat'

type Loaded = { id: string; trip?: TripDetail; notFound?: boolean; failed?: boolean }
type Tab = 'itinerary' | 'members'

/** Trang chi tiết Trip (FR-003). Người không phải thành viên thấy "Không tìm thấy" (FR-008). */
export function TripDetailPage() {
  const { tripId = '' } = useParams()
  const [loaded, setLoaded] = useState<Loaded>()
  const [tab, setTab] = useState<Tab>('itinerary')

  useEffect(() => {
    let live = true
    tripService.getTrip(tripId).then(
      (trip) => live && setLoaded({ id: tripId, trip }),
      (error: ApiError) =>
        live &&
        setLoaded(
          error.status === 404 ? { id: tripId, notFound: true } : { id: tripId, failed: true },
        ),
    )
    return () => {
      live = false
    }
  }, [tripId])

  const current = loaded?.id === tripId ? loaded : undefined
  const trip = current?.trip
  useDocumentTitle(trip?.name ?? 'Chuyến đi')

  if (current?.notFound)
    return (
      <div className="grid place-items-center gap-3 py-16 text-center">
        <h1 className="font-display text-2xl font-bold">Không tìm thấy chuyến đi</h1>
        <p className="text-sm text-ink-2">
          Chuyến đi không tồn tại hoặc bạn không phải thành viên.
        </p>
        <Link to={PATHS.trips} className="font-semibold text-primary hover:underline">
          Về danh sách chuyến đi
        </Link>
      </div>
    )
  if (current?.failed)
    return (
      <p role="alert" className="rounded-2xl bg-danger-c p-4 text-sm text-danger">
        Không tải được chuyến đi. Thử tải lại trang.
      </p>
    )
  if (!trip) return <p className="text-sm text-ink-2">Đang tải…</p>

  const goalLabels = TRIP_GOALS.filter((g) => trip.goals.includes(g.goal)).map((g) => g.label)
  const goals = goalLabels.length
    ? [goalLabels.join(', '), trip.goalNote].filter(Boolean).join(' · ')
    : 'Chưa chọn mục tiêu'
  const dates = trip.startDate
    ? `${formatTripDates(trip.startDate, trip.endDate)} · ${trip.dayCount} ngày`
    : formatTripDates(null, null)

  return (
    <div className="space-y-5">
      <Link to={PATHS.trips} className="text-sm font-semibold text-primary hover:underline">
        ← Chuyến đi của tôi
      </Link>
      <header className="space-y-3 rounded-3xl bg-white p-5 shadow-soft">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h1 className="font-display text-2xl font-bold text-ink">{trip.name}</h1>
          <StatusBar status={trip.status} />
        </div>
        <dl className="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-2">
          <Fact icon="calendar_month" label="Thời gian" value={dates} />
          <Fact icon="group" label="Số người" value={`${trip.travelers} người`} />
          <Fact
            icon="place"
            label="Điểm đến"
            value={
              trip.destinations.length ? destinationNames(trip.destinations) : 'Chưa chọn điểm đến'
            }
          />
          <Fact
            icon="payments"
            label="Ngân sách"
            value={trip.budgetVnd !== null ? formatVnd(trip.budgetVnd) : 'Chưa đặt ngân sách'}
          />
          <Fact icon="flag" label="Mục tiêu" value={goals} />
        </dl>
        {trip.description && (
          <p className="text-sm whitespace-pre-line text-ink">{trip.description}</p>
        )}
      </header>

      <div role="tablist" aria-label="Nội dung chuyến đi" className="flex gap-1">
        {(
          [
            ['itinerary', 'Lịch trình'],
            ['members', 'Thành viên'],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={tab === value}
            className={cn(
              'h-9 cursor-pointer rounded-full px-4 text-sm font-semibold transition',
              tab === value ? 'bg-primary text-white' : 'text-ink-2 hover:bg-pc',
            )}
            onClick={() => setTab(value)}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'itinerary' ? (
        <section
          role="tabpanel"
          aria-label="Lịch trình"
          className="rounded-3xl bg-white p-5 shadow-soft"
        >
          <p className="text-sm text-ink-2">Chưa có hoạt động nào</p>
        </section>
      ) : (
        <section
          role="tabpanel"
          aria-label="Thành viên"
          className="rounded-3xl bg-white p-5 shadow-soft"
        >
          <ul aria-label="Thành viên" className="divide-y divide-line">
            {trip.members.map((m) => (
              <li key={m.userId} className="flex items-center justify-between gap-3 py-2.5">
                <span className="font-semibold text-ink">
                  {m.displayName ?? 'Thành viên Voyager'}
                  {m.username && (
                    <span className="ml-1.5 font-normal text-ink-2">@{m.username}</span>
                  )}
                </span>
                <span className="text-sm text-ink-2">{TRIP_ROLE_LABELS[m.role]}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  )
}

function Fact({ icon, label, value }: { icon: string; label: string; value: string }) {
  return (
    <div className="flex items-start gap-2">
      <span aria-hidden className="material-symbols-outlined text-lg text-primary">
        {icon}
      </span>
      <div>
        <dt className="sr-only">{label}</dt>
        <dd className="text-ink">{value}</dd>
      </div>
    </div>
  )
}
