import { Link } from 'react-router'
import { StatusBadge } from '@/components/trip/StatusBar'
import { tripPath } from '@/constants/paths'
import { TRIP_ROLE_LABELS } from '@/constants/trips'
import type { TripCard as Card } from '@/types/trip'
import { destinationNames, formatTripDates, formatVnd } from '@/utils/tripFormat'

/** Thẻ một Trip trong danh sách (FR-003). */
export function TripCard({ trip }: { trip: Card }) {
  return (
    <Link
      to={tripPath(trip.id)}
      className="flex overflow-hidden rounded-3xl bg-white shadow-soft transition hover:shadow-raised focus-visible:shadow-focus focus-visible:outline-none"
    >
      <div className="grid w-28 shrink-0 place-items-center bg-pc sm:w-36">
        {trip.cover ? (
          <img src={trip.cover.thumbnailUrl} alt="" className="size-full object-cover" />
        ) : (
          <span aria-hidden className="material-symbols-outlined text-4xl text-primary">
            luggage
          </span>
        )}
      </div>
      <div className="min-w-0 flex-1 space-y-1 p-4">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="truncate font-display font-bold text-ink">{trip.name}</h3>
          <StatusBadge status={trip.status} />
        </div>
        <p className="text-sm text-ink-2">{formatTripDates(trip.startDate, trip.endDate)}</p>
        {trip.destinations.length > 0 && (
          <p className="truncate text-sm text-ink-2">{destinationNames(trip.destinations)}</p>
        )}
        <p className="flex flex-wrap gap-x-3 text-xs text-ink-2">
          <span>{trip.activityCount} hoạt động</span>
          {trip.budgetVnd !== null && <span>{formatVnd(trip.budgetVnd)}</span>}
          <span>{TRIP_ROLE_LABELS[trip.myRole]}</span>
        </p>
      </div>
    </Link>
  )
}
