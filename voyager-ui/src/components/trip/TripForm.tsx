import { useState, type FormEvent } from 'react'
import { DialogButtons } from '@/components/common/DialogButtons'
import { DialogProblem } from '@/components/common/DialogProblem'
import { Field, inputClass } from '@/components/common/Field'
import { TRIP_GOALS, TRIP_LIMITS } from '@/constants/trips'
import type { ApiError } from '@/types/api'
import type { DestinationInput, Regions, TripDetail, TripGoal, TripInput } from '@/types/trip'
import { addDays } from '@/utils/tripFormat'

type Errors = Partial<Record<string, string>>

/** Lời báo cho mã lỗi theo trường của trip-service (FR-001). */
const FIELD_MESSAGES: Record<string, string> = {
  SIZE: `Tối đa ${TRIP_LIMITS.nameMax} ký tự`,
  REQUIRED: 'Bắt buộc',
  REQUIRED_TOGETHER: 'Chọn cả ngày bắt đầu và số ngày',
  BEFORE_START: 'Ngày kết thúc trước ngày bắt đầu',
  TOO_LONG: `Chuyến đi dài tối đa ${TRIP_LIMITS.maxDays} ngày`,
  RANGE: 'Ngoài giới hạn cho phép',
  CONTROL_CHAR: 'Có ký tự không hợp lệ',
}

/** Lời báo chung cho lỗi không gắn với một trường. */
function problemOf(error: ApiError) {
  if (error.code === 'REGION_NOT_FOUND')
    return 'Điểm đến không còn trong danh mục. Bỏ điểm đó rồi lưu lại.'
  if (error.code === 'DUPLICATE_DESTINATION') return 'Mỗi điểm đến chỉ chọn một lần.'
  if (error.code === 'LIMIT_EXCEEDED')
    return `Tối đa ${TRIP_LIMITS.destinationsMax} điểm đến cho một chuyến đi.`
  if (error.code === 'DEPENDENCY_UNAVAILABLE')
    return 'Chưa kiểm được điểm đến lúc này. Thử lại sau ít phút.'
  return 'Không lưu được chuyến đi. Thử lại sau.'
}

const key = (d: DestinationInput) => `${d.kind}:${d.code}`

/** Giá trị sẵn có khi sửa một Trip. */
export type TripFormInitial = Pick<
  TripDetail,
  | 'name'
  | 'description'
  | 'startDate'
  | 'endDate'
  | 'travelers'
  | 'budgetVnd'
  | 'goals'
  | 'goalNote'
  | 'destinations'
>

function daysOf(initial?: TripFormInitial) {
  if (!initial?.startDate || !initial.endDate) return '1'
  const ms =
    Date.parse(`${initial.endDate}T00:00:00Z`) - Date.parse(`${initial.startDate}T00:00:00Z`)
  return String(Math.round(ms / 86_400_000) + 1)
}
const blank = (value: string) => (value.trim() ? value.trim() : null)

/** Form tạo và sửa Trip (FR-001, FR-004); điểm đến chọn từ danh mục của place-service (FR-002). */
export function TripForm({
  initial,
  regions,
  regionsFailed,
  onSubmit,
  onCancel,
}: {
  initial?: TripFormInitial
  /** `null` khi đang tải. */
  regions: Regions | null
  regionsFailed?: boolean
  onSubmit: (input: TripInput) => Promise<unknown>
  onCancel: () => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [startDate, setStartDate] = useState(initial?.startDate ?? '')
  const [days, setDays] = useState(() => daysOf(initial))
  const [travelers, setTravelers] = useState(String(initial?.travelers ?? 1))
  const [budget, setBudget] = useState(initial?.budgetVnd != null ? String(initial.budgetVnd) : '')
  const [goals, setGoals] = useState<TripGoal[]>(initial?.goals ?? [])
  const [goalNote, setGoalNote] = useState(initial?.goalNote ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [destinations, setDestinations] = useState<DestinationInput[]>(
    initial?.destinations.map(({ kind, code }) => ({ kind, code })) ?? [],
  )
  const [errors, setErrors] = useState<Errors>({})
  const [problem, setProblem] = useState<string>()
  const [busy, setBusy] = useState(false)

  const names = new Map<string, string>([
    ...(initial?.destinations ?? []).map((d) => [key(d), d.name] as const),
    ...(regions?.destinations ?? []).map((d) => [`DESTINATION:${d.code}`, d.name] as const),
    ...(regions?.provinces ?? []).map((p) => [`PROVINCE:${p.code}`, p.name] as const),
  ])
  const chosen = new Set(destinations.map(key))
  const full = destinations.length >= TRIP_LIMITS.destinationsMax

  function check(): Errors {
    const found: Errors = {}
    const trimmed = name.trim()
    if (!trimmed) found.name = 'Nhập tên chuyến đi'
    else if (trimmed.length > TRIP_LIMITS.nameMax) found.name = FIELD_MESSAGES.SIZE
    const dayNumber = Number(days)
    if (!Number.isInteger(dayNumber) || dayNumber < 1 || dayNumber > TRIP_LIMITS.maxDays)
      found.days = `Từ 1 đến ${TRIP_LIMITS.maxDays} ngày`
    const people = Number(travelers)
    if (!Number.isInteger(people) || people < 1 || people > TRIP_LIMITS.travelersMax)
      found.travelers = `Từ 1 đến ${TRIP_LIMITS.travelersMax} người`
    const money = Number(budget)
    if (budget.trim() && (!Number.isInteger(money) || money < 0 || money > TRIP_LIMITS.budgetMax))
      found.budgetVnd = 'Ngân sách không hợp lệ'
    return found
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (busy) return
    const found = check()
    setErrors(found)
    setProblem(undefined)
    if (Object.keys(found).length) return
    const start = startDate || null
    const input: TripInput = {
      name: name.trim(),
      description: blank(description),
      startDate: start,
      endDate: start && addDays(start, Number(days) - 1),
      travelers: Number(travelers),
      budgetVnd: budget.trim() ? Number(budget) : null,
      // Theo thứ tự cố định của danh sách mục tiêu, như trip-service trả về.
      goals: TRIP_GOALS.map((g) => g.goal).filter((g) => goals.includes(g)),
      goalNote: blank(goalNote),
      destinations,
    }
    setBusy(true)
    try {
      await onSubmit(input)
    } catch (error) {
      const apiError = error as ApiError
      if (apiError.errors?.length) {
        const fromServer: Errors = {}
        for (const { field, code } of apiError.errors)
          fromServer[field === 'endDate' ? 'days' : field] =
            FIELD_MESSAGES[code] ?? 'Giá trị không hợp lệ'
        setErrors(fromServer)
      } else setProblem(problemOf(apiError))
    } finally {
      setBusy(false)
    }
  }

  function pick(value: string) {
    if (!value || chosen.has(value) || full) return
    const [kind, code] = value.split(':') as [DestinationInput['kind'], string]
    setDestinations([...destinations, { kind, code }])
  }

  const invalid = (field: string) => (errors[field] ? true : undefined)
  const hint = (field: string) =>
    errors[field] && (
      <span className="mt-1 block text-xs font-normal text-danger">{errors[field]}</span>
    )

  return (
    <form noValidate onSubmit={submit} className="mt-4 space-y-3">
      <div>
        <Field label="Tên chuyến đi">
          <input
            data-safe
            className={inputClass}
            value={name}
            aria-invalid={invalid('name')}
            onChange={(e) => setName(e.target.value)}
          />
        </Field>
        {hint('name')}
      </div>
      <div className="grid grid-cols-2 gap-3">
        <div>
          <Field label="Ngày bắt đầu">
            <input
              type="date"
              className={inputClass}
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
            />
          </Field>
          <Field label="Số ngày">
            <input
              type="number"
              min={1}
              max={TRIP_LIMITS.maxDays}
              className={inputClass}
              value={days}
              aria-invalid={invalid('days')}
              onChange={(e) => setDays(e.target.value)}
            />
          </Field>
          {hint('days')}
        </div>
        <div>
          <Field label="Số người">
            <input
              type="number"
              min={1}
              max={TRIP_LIMITS.travelersMax}
              className={inputClass}
              value={travelers}
              aria-invalid={invalid('travelers')}
              onChange={(e) => setTravelers(e.target.value)}
            />
          </Field>
          {hint('travelers')}
        </div>
        <div>
          <Field label="Ngân sách (VND)">
            <input
              type="number"
              min={0}
              step={100000}
              className={inputClass}
              value={budget}
              aria-invalid={invalid('budgetVnd')}
              onChange={(e) => setBudget(e.target.value)}
            />
          </Field>
          {hint('budgetVnd')}
        </div>
      </div>

      <div>
        <Field label="Thêm điểm đến">
          <select
            className={inputClass}
            value=""
            disabled={!regions || full}
            onChange={(e) => pick(e.target.value)}
          >
            <option value="">
              {regions
                ? 'Chọn khu du lịch hoặc tỉnh, thành phố'
                : regionsFailed
                  ? 'Không có danh sách điểm đến'
                  : 'Đang tải danh sách điểm đến…'}
            </option>
            {regions && (
              <>
                <optgroup label="Khu du lịch">
                  {regions.destinations
                    .filter((d) => !chosen.has(`DESTINATION:${d.code}`))
                    .map((d) => (
                      <option key={d.code} value={`DESTINATION:${d.code}`}>
                        {d.name}
                      </option>
                    ))}
                </optgroup>
                <optgroup label="Tỉnh, thành phố">
                  {regions.provinces
                    .filter((p) => !chosen.has(`PROVINCE:${p.code}`))
                    .map((p) => (
                      <option key={p.code} value={`PROVINCE:${p.code}`}>
                        {p.name}
                      </option>
                    ))}
                </optgroup>
              </>
            )}
          </select>
        </Field>
        {regionsFailed && (
          <p className="mt-1 text-xs text-ink-2">
            Chưa tải được danh sách điểm đến. Bạn vẫn lưu được chuyến đi.
          </p>
        )}
        {full && (
          <p className="mt-1 text-xs text-ink-2">Tối đa {TRIP_LIMITS.destinationsMax} điểm đến</p>
        )}
        {destinations.length > 0 && (
          <ol aria-label="Điểm đến đã chọn" className="mt-2 flex flex-wrap gap-2">
            {destinations.map((d) => {
              const label = names.get(key(d)) ?? d.code
              return (
                <li
                  key={key(d)}
                  className="flex items-center gap-1 rounded-full bg-pc py-1 pr-1 pl-3 text-sm"
                >
                  {label}
                  <button
                    type="button"
                    aria-label={`Bỏ ${label}`}
                    className="grid size-6 cursor-pointer place-items-center rounded-full hover:bg-white"
                    onClick={() => setDestinations(destinations.filter((x) => key(x) !== key(d)))}
                  >
                    <span aria-hidden className="material-symbols-outlined text-base">
                      close
                    </span>
                  </button>
                </li>
              )
            })}
          </ol>
        )}
      </div>

      <fieldset>
        <legend className="text-xs font-semibold text-ink-2">Mục tiêu</legend>
        <div className="mt-1.5 flex flex-wrap gap-2">
          {TRIP_GOALS.map(({ goal, label }) => (
            <label
              key={goal}
              className="flex cursor-pointer items-center gap-1.5 rounded-full border border-line px-3 py-1 text-sm has-checked:border-primary has-checked:bg-pc"
            >
              <input
                type="checkbox"
                checked={goals.includes(goal)}
                onChange={(e) =>
                  setGoals(e.target.checked ? [...goals, goal] : goals.filter((g) => g !== goal))
                }
              />
              {label}
            </label>
          ))}
        </div>
        {hint('goals')}
      </fieldset>
      <div>
        <Field label="Ghi chú mục tiêu">
          <input
            className={inputClass}
            maxLength={TRIP_LIMITS.goalNoteMax}
            value={goalNote}
            onChange={(e) => setGoalNote(e.target.value)}
          />
        </Field>
        {hint('goalNote')}
      </div>
      <div>
        <Field label="Mô tả">
          <textarea
            rows={3}
            className={inputClass}
            maxLength={TRIP_LIMITS.descriptionMax}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </Field>
        {hint('description')}
      </div>
      <DialogProblem>{problem}</DialogProblem>
      <DialogButtons busy={busy} label="Lưu" onClose={onCancel} />
    </form>
  )
}
