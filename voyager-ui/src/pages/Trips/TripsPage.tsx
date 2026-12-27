import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { TripCard } from '@/components/trip/TripCard'
import { TripForm } from '@/components/trip/TripForm'
import { tripPath } from '@/constants/paths'
import { TRIP_TABS } from '@/constants/trips'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { tripService } from '@/services/tripService'
import type { Regions, TripInput, TripPage, TripTab } from '@/types/trip'
import { cn } from '@/utils/cn'

type Loaded = { key: string; page?: TripPage; failed?: boolean }

/** Trang "Chuyến đi": các tab theo trạng thái, phân trang, tạo Trip (FR-001, FR-003). */
export function TripsPage() {
  useDocumentTitle('Chuyến đi')
  const navigate = useNavigate()
  const [tab, setTab] = useState<TripTab>('ALL')
  const [page, setPage] = useState(0)
  const [loaded, setLoaded] = useState<Loaded>()
  const [creating, setCreating] = useState(false)
  const key = `${tab}:${page}`

  useEffect(() => {
    let live = true
    tripService.listTrips(tab, page).then(
      (result) => live && setLoaded({ key, page: result }),
      () => live && setLoaded({ key, failed: true }),
    )
    return () => {
      live = false
    }
  }, [tab, page, key])

  const current = loaded?.key === key ? loaded : undefined
  const result = current?.page
  const pages = result ? Math.max(1, Math.ceil(result.total / result.size)) : 1

  async function create(input: TripInput) {
    const trip = await tripService.createTrip(input)
    navigate(tripPath(trip.id))
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="font-display text-2xl font-bold text-ink">Chuyến đi của tôi</h1>
        <Button onClick={() => setCreating(true)}>
          <span aria-hidden className="material-symbols-outlined mr-1.5 text-lg">
            add
          </span>
          Tạo chuyến đi
        </Button>
      </div>

      <div role="tablist" aria-label="Lọc theo trạng thái" className="flex gap-1 overflow-x-auto">
        {TRIP_TABS.map((t) => (
          <button
            key={t.tab}
            type="button"
            role="tab"
            aria-selected={tab === t.tab}
            className={cn(
              'h-9 shrink-0 cursor-pointer rounded-full px-4 text-sm font-semibold transition',
              tab === t.tab ? 'bg-primary text-white' : 'text-ink-2 hover:bg-pc',
            )}
            onClick={() => {
              setTab(t.tab)
              setPage(0)
            }}
          >
            {t.label}
          </button>
        ))}
      </div>

      {current?.failed && (
        <p role="alert" className="rounded-2xl bg-danger-c p-4 text-sm text-danger">
          Không tải được danh sách chuyến đi. Thử tải lại trang.
        </p>
      )}
      {!current && <p className="text-sm text-ink-2">Đang tải…</p>}
      {result && result.items.length === 0 && (
        <div className="grid place-items-center gap-3 rounded-3xl bg-white p-10 text-center shadow-soft">
          <span aria-hidden className="material-symbols-outlined text-5xl text-primary">
            luggage
          </span>
          <p className="font-display text-lg font-bold">Chưa có chuyến đi nào</p>
          <p className="text-sm text-ink-2">Lập chuyến đi đầu tiên rồi xếp lịch trình theo ngày.</p>
          <Button variant="outline" onClick={() => setCreating(true)}>
            Tạo chuyến đi
          </Button>
        </div>
      )}
      {result && result.items.length > 0 && (
        <ul className="grid gap-3 md:grid-cols-2">
          {result.items.map((trip) => (
            <li key={trip.id}>
              <TripCard trip={trip} />
            </li>
          ))}
        </ul>
      )}
      {result && pages > 1 && (
        <nav aria-label="Phân trang" className="flex items-center justify-center gap-3 text-sm">
          <Button variant="ghost" disabled={page === 0} onClick={() => setPage(page - 1)}>
            Trang trước
          </Button>
          <span>
            {page + 1} / {pages}
          </span>
          <Button variant="ghost" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            Trang sau
          </Button>
        </nav>
      )}

      {creating && <CreateTripDialog onClose={() => setCreating(false)} onSubmit={create} />}
    </div>
  )
}

function CreateTripDialog({
  onClose,
  onSubmit,
}: {
  onClose: () => void
  onSubmit: (input: TripInput) => Promise<void>
}) {
  const [regions, setRegions] = useState<Regions | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let live = true
    tripService.getRegions().then(
      (result) => live && setRegions(result),
      () => live && setFailed(true),
    )
    return () => {
      live = false
    }
  }, [])

  return (
    <Dialog title="Tạo chuyến đi" onClose={onClose} className="w-[min(36rem,calc(100%-2rem))]">
      <TripForm regions={regions} regionsFailed={failed} onSubmit={onSubmit} onCancel={onClose} />
    </Dialog>
  )
}
