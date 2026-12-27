import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { ActivityDialog, type ActivityFormValues } from '@/components/trip/ActivityDialog'
import { MemberPanel } from '@/components/trip/MemberPanel'
import { ItineraryViews } from '@/components/trip/ItineraryViews'
import { StatusBar } from '@/components/trip/StatusBar'
import { TripFormDialog } from '@/components/trip/TripFormDialog'
import { VersionPanel } from '@/components/trip/VersionPanel'
import { PATHS, tripPath } from '@/constants/paths'
import { TRIP_GOALS } from '@/constants/trips'
import { useAuth } from '@/hooks/useAuth'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { useItinerary } from '@/hooks/useItinerary'
import { activityPatch } from '@/utils/itineraryFormat'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type {
  ActivityPatch,
  ActivityView,
  DestinationInput,
  ItineraryView,
  TripDetail,
  TripInput,
  TripStatus,
} from '@/types/trip'
import { cn } from '@/utils/cn'
import { destinationNames, formatTripDates, formatVnd } from '@/utils/tripFormat'

type Loaded = { id: string; trip?: TripDetail; notFound?: boolean; failed?: boolean }
type Tab = 'itinerary' | 'members'
type Open = 'edit' | 'cancel' | 'delete'
type ActivityOpen =
  { mode: 'add'; day: number | null } | { mode: 'edit' | 'remove'; activity: ActivityView }

const STALE = 'Chuyến đi vừa được người khác sửa. Đã tải lại bản mới nhất, hãy thử lại.'
const ITINERARY_STALE = 'Lịch trình vừa được người khác sửa. Đã tải lại bản mới nhất, hãy thử lại.'
const NEEDS = 'Cần đặt ngày và ít nhất một hoạt động đã xếp ngày để xác nhận chuyến đi.'

const sameDestinations = (a: DestinationInput[], b: DestinationInput[]) =>
  a.length === b.length && a.every((d, i) => d.kind === b[i].kind && d.code === b[i].code)

const isStale = (error: unknown) => (error as ApiError).status === 412

const loadedFrom = (id: string, error: ApiError): Loaded =>
  error.status === 404 ? { id, notFound: true } : { id, failed: true }

/**
 * Trang chi tiết Trip (FR-003): thông tin, trạng thái, sửa, huỷ, xoá (FR-004, FR-005). Người không
 * phải thành viên thấy "Không tìm thấy" (FR-008). Mọi lệnh ghi gửi Revision; 412 thì tải lại (FR-006).
 */
export function TripDetailPage() {
  const { tripId = '' } = useParams()
  const navigate = useNavigate()
  const [loaded, setLoaded] = useState<Loaded>()
  const [tab, setTab] = useState<Tab>('itinerary')
  const [notice, setNotice] = useState<string>()
  const [busy, setBusy] = useState(false)
  const [open, setOpen] = useState<Open>()
  const [activityOpen, setActivityOpen] = useState<ActivityOpen>()
  const [versionsOpen, setVersionsOpen] = useState(false)
  const itinerary = useItinerary(tripId)
  const { user } = useAuth()

  useEffect(() => {
    let live = true
    tripService.getTrip(tripId).then(
      (trip) => live && setLoaded({ id: tripId, trip }),
      (error: ApiError) => live && setLoaded(loadedFrom(tripId, error)),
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

  const shown = trip
  const show = (next: TripDetail) => setLoaded({ id: tripId, trip: next })

  function reload() {
    tripService
      .getTrip(tripId)
      .then(show, (error: ApiError) => setLoaded(loadedFrom(tripId, error)))
  }

  /** 412: người khác đã sửa trước; tải bản mới và báo. */
  function reloadStale() {
    setNotice(STALE)
    itinerary.reload()
    reload()
  }

  /** FR-017: mọi thành viên sao chép được; mở bản sao vừa tạo. */
  async function copy() {
    if (busy) return
    setBusy(true)
    setNotice(undefined)
    try {
      const created = await tripService.copyTrip(tripId)
      navigate(tripPath(created.id))
    } catch {
      setNotice('Chưa sao chép được chuyến đi. Thử lại sau.')
    } finally {
      setBusy(false)
    }
  }

  async function move(target: TripStatus) {
    setBusy(true)
    setNotice(undefined)
    try {
      show(await tripService.changeStatus(shown.id, shown.revision, target))
    } catch (error) {
      if (isStale(error)) reloadStale()
      else if ((error as ApiError).code === 'CONFIRM_REQUIREMENTS') setNotice(NEEDS)
      else setNotice('Chưa đổi được trạng thái. Thử lại sau.')
    } finally {
      setBusy(false)
    }
  }

  /** Sửa thông tin rồi, nếu đổi, thay điểm đến với Revision mới. Lỗi khác 412 hiện trong form. */
  async function save(input: TripInput) {
    const { destinations, ...patch } = input
    try {
      let next = await tripService.updateTrip(shown.id, shown.revision, patch)
      show(next)
      if (!sameDestinations(destinations, shown.destinations))
        next = await tripService.replaceDestinations(next.id, next.revision, destinations)
      show(next)
      setNotice(undefined)
      setOpen(undefined)
      // Đổi ngày có thể dời Activity vào nhóm chưa xếp lịch (RULE-09).
      itinerary.reload()
    } catch (error) {
      if (!isStale(error)) throw error
      setOpen(undefined)
      reloadStale()
    }
  }

  /** Lệnh ghi lịch trình tăng Revision của Trip: giữ hai bên cùng một số. */
  function showItinerary(view: ItineraryView) {
    itinerary.show(view)
    show({ ...shown, revision: view.revision, activityCount: view.summary.activityCount })
  }

  async function saveActivity(target: ActivityOpen, values: ActivityFormValues) {
    try {
      if (target.mode === 'add')
        showItinerary(
          await tripService.addActivity(shown.id, shown.revision, {
            placeId: values.placeId,
            title: values.title,
            dayIndex: values.dayIndex,
            startTime: values.startTime ?? undefined,
            endTime: values.endTime ?? undefined,
            note: values.note,
          }),
        )
      else if (target.mode === 'edit')
        showItinerary(
          await tripService.updateActivity(
            shown.id,
            shown.revision,
            target.activity.id,
            activityPatch(target.activity, values),
          ),
        )
      setActivityOpen(undefined)
    } catch (error) {
      if (!isStale(error)) throw error
      setActivityOpen(undefined)
      reloadStale()
    }
  }

  /** Kéo thả hoặc nút chuyển (FR-010): một PATCH; 412 thì tải lại lịch trình và báo. */
  async function moveActivity(activity: ActivityView, patch: ActivityPatch) {
    setNotice(undefined)
    try {
      showItinerary(await tripService.updateActivity(shown.id, shown.revision, activity.id, patch))
    } catch (error) {
      if (isStale(error)) {
        reloadStale()
        setNotice(ITINERARY_STALE)
      } else setNotice('Chưa chuyển được hoạt động. Thử lại sau.')
    }
  }

  /** Khôi phục thay cả điểm đến (FR-014): hiện lịch trình mới rồi đọc lại Trip. */
  function restored(view: ItineraryView) {
    showItinerary(view)
    tripService.getTrip(tripId).then(show, () => undefined)
  }

  /** Việc trong hộp hỏi lại: 412 thì tải lại thay vì báo lỗi trong hộp. */
  const guarded = (work: () => Promise<void>) => async () => {
    try {
      await work()
    } catch (error) {
      if (!isStale(error)) throw error
      reloadStale()
    }
  }

  const editable = trip.status !== 'COMPLETED' && trip.status !== 'CANCELLED'
  const canEdit = trip.myRole !== 'VIEWER' && editable
  const owner = trip.myRole === 'OWNER'
  const deletable = owner && (trip.status === 'DRAFT' || trip.status === 'CANCELLED')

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
      <header className="space-y-3 overflow-hidden rounded-3xl bg-white p-5 shadow-soft">
        {trip.cover && (
          <figure aria-label={`Ảnh bìa của ${trip.name}`} className="-mx-5 -mt-5">
            <img src={trip.cover.displayUrl} alt="" className="h-48 w-full object-cover sm:h-64" />
            <figcaption className="px-5 pt-2 text-xs text-ink-2">
              Ảnh: {trip.cover.author},{' '}
              {trip.cover.licenseUrl ? (
                <a
                  href={trip.cover.licenseUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="underline"
                >
                  {trip.cover.license}
                </a>
              ) : (
                trip.cover.license
              )}{' '}
              ·{' '}
              <a href={trip.cover.sourceUrl} target="_blank" rel="noreferrer" className="underline">
                Nguồn ảnh
              </a>
            </figcaption>
          </figure>
        )}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h1 className="font-display text-2xl font-bold text-ink">{trip.name}</h1>
          <div className="flex gap-2">
            <Button
              variant="outline"
              className="h-8 px-3.5"
              aria-disabled={busy}
              onClick={() => void copy()}
            >
              Sao chép
            </Button>
            {canEdit && (
              <Button variant="outline" className="h-8 px-3.5" onClick={() => setOpen('edit')}>
                Sửa
              </Button>
            )}
            {deletable && (
              <Button
                variant="ghost"
                className="h-8 px-3.5 text-danger hover:bg-danger-c"
                onClick={() => setOpen('delete')}
              >
                Xoá
              </Button>
            )}
          </div>
        </div>
        <StatusBar
          status={trip.status}
          canChange={owner}
          busy={busy}
          onMove={(target) => void move(target)}
          onCancel={() => setOpen('cancel')}
        />
        {notice && (
          <p role="alert" className="rounded-2xl bg-danger-c px-4 py-2.5 text-sm text-danger">
            {notice}
          </p>
        )}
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
          {itinerary.view ? (
            <ItineraryViews
              view={itinerary.view}
              canEdit={canEdit}
              onAdd={(day) => setActivityOpen({ mode: 'add', day })}
              onEdit={(activity) => setActivityOpen({ mode: 'edit', activity })}
              onRemove={(activity) => setActivityOpen({ mode: 'remove', activity })}
              onMove={(activity, patch) => void moveActivity(activity, patch)}
            />
          ) : itinerary.failed ? (
            <p role="alert" className="text-sm text-danger">
              Không tải được lịch trình. Thử tải lại trang.
            </p>
          ) : (
            <p className="text-sm text-ink-2">Đang tải lịch trình…</p>
          )}
          <div className="mt-5 border-t border-line pt-4">
            <Button
              variant="ghost"
              className="h-8 px-3 text-sm"
              aria-expanded={versionsOpen}
              onClick={() => setVersionsOpen((value) => !value)}
            >
              <span aria-hidden className="material-symbols-outlined mr-1 text-base">
                history
              </span>
              Phiên bản
            </Button>
            {versionsOpen && (
              <div className="mt-3">
                <VersionPanel
                  tripId={trip.id}
                  revision={trip.revision}
                  canEdit={canEdit}
                  onSaved={(revision) => show({ ...shown, revision })}
                  onRestored={restored}
                  onStale={reloadStale}
                />
              </div>
            )}
          </div>
        </section>
      ) : (
        <section
          role="tabpanel"
          aria-label="Thành viên"
          className="rounded-3xl bg-white p-5 shadow-soft"
        >
          <MemberPanel
            trip={trip}
            me={user?.profile.sub}
            onMembers={(members) => show({ ...shown, members })}
            onReload={reload}
            onLeft={() => navigate(PATHS.trips)}
          />
        </section>
      )}

      {open === 'edit' && (
        <TripFormDialog
          title="Sửa chuyến đi"
          initial={trip}
          onSubmit={save}
          onClose={() => setOpen(undefined)}
        />
      )}
      {activityOpen && activityOpen.mode !== 'remove' && (
        <ActivityDialog
          days={itinerary.view?.days ?? []}
          initial={activityOpen.mode === 'edit' ? activityOpen.activity : undefined}
          defaultDay={activityOpen.mode === 'add' ? activityOpen.day : null}
          onSubmit={(values) => saveActivity(activityOpen, values)}
          onClose={() => setActivityOpen(undefined)}
        />
      )}
      {activityOpen?.mode === 'remove' && (
        <ConfirmDialog
          title="Xoá hoạt động?"
          action="Xoá"
          run={guarded(async () =>
            showItinerary(
              await tripService.removeActivity(shown.id, shown.revision, activityOpen.activity.id),
            ),
          )}
          onClose={() => setActivityOpen(undefined)}
          onDone={() => setActivityOpen(undefined)}
        >
          {`"${activityOpen.activity.title}" sẽ bị xoá khỏi lịch trình.`}
        </ConfirmDialog>
      )}
      {open === 'cancel' && (
        <ConfirmDialog
          title="Huỷ chuyến đi?"
          action="Huỷ chuyến đi"
          run={guarded(async () =>
            show(await tripService.changeStatus(shown.id, shown.revision, 'CANCELLED')),
          )}
          onClose={() => setOpen(undefined)}
          onDone={() => setOpen(undefined)}
        >
          Chuyến đi sẽ chỉ còn để xem. Các đặt chỗ (nếu có) không bị huỷ theo.
        </ConfirmDialog>
      )}
      {open === 'delete' && (
        <ConfirmDialog
          title="Xoá chuyến đi?"
          action="Xoá"
          run={guarded(async () => {
            await tripService.deleteTrip(shown.id, shown.revision)
            navigate(PATHS.trips)
          })}
          onClose={() => setOpen(undefined)}
          onDone={() => setOpen(undefined)}
        >
          Chuyến đi và lịch trình bị xoá hẳn, không khôi phục được.
        </ConfirmDialog>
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
