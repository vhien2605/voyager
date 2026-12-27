import { useState, type FormEvent } from 'react'
import { Dialog } from '@/components/common/Dialog'
import { DialogButtons } from '@/components/common/DialogButtons'
import { DialogProblem } from '@/components/common/DialogProblem'
import { Field, inputClass } from '@/components/common/Field'
import { ACTIVITY_LIMITS } from '@/constants/trips'
import { placeService } from '@/services/placeService'
import type { ApiError } from '@/types/api'
import type { PlaceSummary } from '@/types/place'
import type { ActivityView, ItineraryDay } from '@/types/trip'
import { formatShortDay } from '@/utils/itineraryFormat'

/** Giá trị của hộp thoại; trang đổi thành `ActivityInput` hoặc `ActivityPatch`. */
export interface ActivityFormValues {
  placeId?: string
  title?: string
  dayIndex: number | null
  startTime: string | null
  endTime: string | null
  note: string | null
}

type Errors = Partial<Record<'place' | 'title' | 'time' | 'note', string>>

const PROBLEMS: Record<string, string> = {
  PLACE_NOT_FOUND: 'Địa điểm này không còn trong danh mục.',
  LIMIT_EXCEEDED: 'Lịch trình đã đủ 300 hoạt động.',
  DAY_OUT_OF_RANGE: 'Ngày này không còn trong chuyến đi.',
  DEPENDENCY_UNAVAILABLE: 'Chưa tra được địa điểm. Thử lại sau.',
  TRIP_READ_ONLY: 'Chuyến đi đã kết thúc hoặc bị huỷ nên không sửa được.',
}

/**
 * Thêm hoặc sửa một Activity (FR-009): Place từ danh mục hoặc việc tự do, ngày (hoặc chưa xếp
 * lịch), giờ và ghi chú. Ngày mà không có giờ thì máy chủ gợi ý giờ (RULE-20).
 */
export function ActivityDialog({
  days,
  initial,
  defaultDay,
  onSubmit,
  onClose,
}: {
  days: Pick<ItineraryDay, 'index' | 'date'>[]
  initial?: ActivityView
  defaultDay: number | null
  onSubmit: (values: ActivityFormValues) => Promise<void>
  onClose: () => void
}) {
  const [kind, setKind] = useState<'PLACE' | 'CUSTOM'>(initial?.kind ?? 'PLACE')
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<PlaceSummary[]>()
  const [searching, setSearching] = useState(false)
  const [searchFailed, setSearchFailed] = useState(false)
  const [place, setPlace] = useState<PlaceSummary>()
  const [title, setTitle] = useState(initial?.kind === 'CUSTOM' ? initial.title : '')
  const [day, setDay] = useState(String(initial ? (initial.dayIndex ?? '') : (defaultDay ?? '')))
  const [startTime, setStartTime] = useState(initial?.startTime ?? '')
  const [endTime, setEndTime] = useState(initial?.endTime ?? '')
  const [note, setNote] = useState(initial?.note ?? '')
  const [errors, setErrors] = useState<Errors>({})
  const [problem, setProblem] = useState<string>()
  const [busy, setBusy] = useState(false)

  const editing = Boolean(initial)
  const scheduled = day !== ''

  async function search() {
    if (!query.trim() || searching) return
    setSearching(true)
    setSearchFailed(false)
    try {
      setResults((await placeService.searchPlaces({ q: query.trim() })).items.slice(0, 8))
    } catch {
      setSearchFailed(true)
    } finally {
      setSearching(false)
    }
  }

  function check(): Errors {
    const found: Errors = {}
    if (!editing && kind === 'PLACE' && !place) found.place = 'Chọn một địa điểm'
    if (kind === 'CUSTOM') {
      const trimmed = title.trim()
      if (!trimmed) found.title = 'Nhập tên hoạt động'
      else if (trimmed.length > ACTIVITY_LIMITS.titleMax)
        found.title = `Tối đa ${ACTIVITY_LIMITS.titleMax} ký tự`
    }
    if (scheduled && (startTime || endTime)) {
      if (!startTime || !endTime) found.time = 'Nhập cả giờ bắt đầu và giờ kết thúc'
      else if (endTime <= startTime) found.time = 'Giờ kết thúc phải sau giờ bắt đầu'
    }
    if (note.trim().length > ACTIVITY_LIMITS.noteMax)
      found.note = `Tối đa ${ACTIVITY_LIMITS.noteMax} ký tự`
    return found
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    const found = check()
    setErrors(found)
    setProblem(undefined)
    if (Object.keys(found).length) return
    const timed = scheduled && startTime && endTime
    setBusy(true)
    try {
      await onSubmit({
        placeId: !editing && kind === 'PLACE' ? place!.id : undefined,
        title: kind === 'CUSTOM' ? title.trim() : undefined,
        dayIndex: scheduled ? Number(day) : null,
        startTime: timed ? startTime : null,
        endTime: timed ? endTime : null,
        note: note.trim() || null,
      })
    } catch (error) {
      const apiError = error as ApiError
      setProblem(
        PROBLEMS[apiError.code ?? ''] ??
          (apiError.status === 403
            ? 'Bạn chỉ có quyền xem chuyến đi này.'
            : 'Chưa lưu được hoạt động. Thử lại sau.'),
      )
      setBusy(false)
    }
  }

  const hint = (field: keyof Errors) =>
    errors[field] && <span className="mt-1 block text-xs text-danger">{errors[field]}</span>

  return (
    <Dialog
      title={editing ? 'Sửa hoạt động' : 'Thêm hoạt động'}
      busy={busy}
      onClose={onClose}
      className="w-[min(32rem,calc(100%-2rem))]"
    >
      <form noValidate onSubmit={submit} className="mt-4 space-y-3">
        {!editing && (
          <fieldset className="flex gap-4 text-sm">
            <legend className="sr-only">Loại hoạt động</legend>
            {(
              [
                ['PLACE', 'Địa điểm'],
                ['CUSTOM', 'Việc tự do'],
              ] as const
            ).map(([value, label]) => (
              <label key={value} className="flex cursor-pointer items-center gap-1.5">
                <input
                  type="radio"
                  name="kind"
                  value={value}
                  checked={kind === value}
                  onChange={() => setKind(value)}
                />
                {label}
              </label>
            ))}
          </fieldset>
        )}

        {editing && kind === 'PLACE' && (
          <p className="text-sm font-semibold text-ink">{initial!.title}</p>
        )}

        {!editing && kind === 'PLACE' && (
          <div>
            <div className="flex items-end gap-2">
              <div className="flex-1">
                <Field label="Tìm địa điểm">
                  <input
                    className={inputClass}
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter') {
                        e.preventDefault()
                        void search()
                      }
                    }}
                  />
                </Field>
              </div>
              <button
                type="button"
                className="h-10 cursor-pointer rounded-2xl bg-pc px-4 text-sm font-semibold text-primary"
                onClick={() => void search()}
              >
                Tìm
              </button>
            </div>
            {searchFailed && (
              <p className="mt-1 text-xs text-danger">Chưa tìm được. Thử lại sau.</p>
            )}
            {results && results.length === 0 && (
              <p className="mt-1 text-xs text-ink-2">Không có địa điểm phù hợp.</p>
            )}
            {results && results.length > 0 && (
              <ul
                aria-label="Kết quả tìm địa điểm"
                className="mt-2 max-h-48 space-y-1 overflow-auto"
              >
                {results.map((p) => (
                  <li key={p.id}>
                    <button
                      type="button"
                      aria-pressed={place?.id === p.id}
                      className="w-full cursor-pointer rounded-xl px-3 py-1.5 text-left text-sm hover:bg-pc aria-pressed:bg-pc aria-pressed:font-semibold"
                      onClick={() => setPlace(p)}
                    >
                      {p.name}
                      <span className="ml-1.5 text-xs text-ink-2">{p.area}</span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
            {place && <p className="mt-1 text-xs text-ink-2">Đã chọn: {place.name}</p>}
            {hint('place')}
          </div>
        )}

        {kind === 'CUSTOM' && (
          <div>
            <Field label="Tên hoạt động">
              <input
                className={inputClass}
                value={title}
                aria-invalid={errors.title ? true : undefined}
                onChange={(e) => setTitle(e.target.value)}
              />
            </Field>
            {hint('title')}
          </div>
        )}

        <Field label="Ngày">
          <select className={inputClass} value={day} onChange={(e) => setDay(e.target.value)}>
            <option value="">Chưa xếp lịch</option>
            {days.map((d) => (
              <option key={d.index} value={d.index}>
                Ngày {d.index} ({formatShortDay(d.date)})
              </option>
            ))}
          </select>
        </Field>

        <div>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Bắt đầu">
              <input
                type="time"
                className={inputClass}
                value={startTime}
                disabled={!scheduled}
                onChange={(e) => setStartTime(e.target.value)}
              />
            </Field>
            <Field label="Kết thúc">
              <input
                type="time"
                className={inputClass}
                value={endTime}
                disabled={!scheduled}
                onChange={(e) => setEndTime(e.target.value)}
              />
            </Field>
          </div>
          {hint('time')}
          {scheduled && !startTime && !endTime && (
            <p className="mt-1 text-xs text-ink-2">
              Bỏ trống giờ để Voyager gợi ý theo lịch ngày đó.
            </p>
          )}
        </div>

        <div>
          <Field label="Ghi chú">
            <textarea
              className={inputClass}
              rows={2}
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </Field>
          {hint('note')}
        </div>

        <DialogProblem>{problem}</DialogProblem>
        <DialogButtons busy={busy} label={editing ? 'Lưu' : 'Thêm'} onClose={onClose} />
      </form>
    </Dialog>
  )
}
