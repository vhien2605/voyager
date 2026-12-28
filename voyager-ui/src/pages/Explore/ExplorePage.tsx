import { type FormEvent, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { hasOsm } from '@/components/place/osm'
import { OsmAttribution } from '@/components/place/OsmAttribution'
import { PlaceCard } from '@/components/place/PlaceCard'
import { type FilterValue, PlaceFilters } from '@/components/place/PlaceFilters'
import { PLACE_CATEGORIES } from '@/constants/places'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { placeService } from '@/services/placeService'
import type { ApiError } from '@/types/api'
import type { PlaceCategory, PlaceFilterOptions, PlacePage, PlaceSearch } from '@/types/place'
import { cn } from '@/utils/cn'

type State = { kind: 'loading' } | { kind: 'ready'; result: PlacePage } | { kind: 'failed' }

const BUTTON = 'rounded-full px-4 py-2 font-semibold'

/**
 * Dùng khi chưa tải được `/places/filters`: danh mục cố định của FR-005; vùng chỉ còn "Tất cả" vì
 * FE không giữ bảng nhãn vùng (ADR-009).
 */
const FALLBACK_OPTIONS: PlaceFilterOptions = {
  categories: Object.entries(PLACE_CATEGORIES).map(([code, label]) => ({
    code: code as PlaceCategory,
    label,
  })),
  provinces: [],
  destinations: [],
}

/** Link cũ `?area=` (place-explore) được đổi sang tham số mới (place-ingest FR-016 bước 3). */
const LEGACY_AREA: Record<string, [string, string]> = {
  HOI_AN: ['destination', 'HOI_AN'],
  DA_NANG: ['province', 'DA_NANG'],
}

/** URL đã đổi `area` sang tham số mới, hoặc `null` khi URL không có `area`. */
function withoutLegacyArea(params: URLSearchParams) {
  const area = params.get('area')
  if (area === null) return null
  const next = new URLSearchParams(params)
  next.delete('area')
  const mapped = LEGACY_AREA[area]
  if (mapped && !next.has('province') && !next.has('destination')) next.set(...mapped)
  return next
}

/** Tham số bị API từ chối thì bỏ khỏi URL rồi tải lại (FR-013). */
const DROP_ON: Record<string, string[]> = {
  INVALID_FILTER: [
    'category',
    'province',
    'destination',
    'area',
    'openNow',
    'minRating',
    'sort',
    'page',
  ],
  INVALID_PAGE: ['page'],
  INVALID_QUERY: ['q', 'page'],
}

/** Đọc trang từ URL; giá trị lạ coi như trang đầu. */
function pageFrom(raw: string | null) {
  const page = Number(raw)
  return Number.isInteger(page) && page > 0 ? page : 0
}

/**
 * Đọc tiêu chí từ URL. Mã khu vực, danh mục lạ vẫn gửi đi để API trả 400 và trang bỏ chúng đi;
 * giá trị lạ của `minRating`, `sort` thì bỏ qua luôn.
 */
function searchFrom(params: URLSearchParams) {
  return {
    q: params.get('q') || undefined,
    categories: params.getAll('category') as PlaceCategory[],
    province: params.get('province') || undefined,
    destination: params.get('destination') || undefined,
    openNow: params.get('openNow') === 'true',
    minRating: params.get('minRating') === '4' ? (4 as const) : undefined,
    sort: params.get('sort') === 'RATING' ? ('RATING' as const) : undefined,
    page: pageFrom(params.get('page')),
  }
}

/** Ghi tiêu chí vào URL theo thứ tự cố định, bỏ giá trị mặc định. */
function paramsFrom(search: PlaceSearch) {
  const { q, categories = [], province, destination, openNow, minRating, sort, page } = search
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  for (const code of categories) params.append('category', code)
  if (province) params.set('province', province)
  if (destination) params.set('destination', destination)
  if (openNow) params.set('openNow', 'true')
  if (minRating) params.set('minRating', String(minRating))
  if (sort) params.set('sort', sort)
  if (page) params.set('page', String(page))
  return params
}

/** Khám phá Place công khai, không cần đăng nhập (FR-001…FR-005, FR-013). */
export function ExplorePage() {
  useDocumentTitle('Khám phá địa điểm')
  const [params, setParams] = useSearchParams()
  const current = params.toString()
  const search = searchFrom(params)
  const [draft, setDraft] = useState(search.q ?? '')
  const [options, setOptions] = useState(FALLBACK_OPTIONS)
  const [state, setState] = useState<State>({ kind: 'loading' })
  // Mỗi lần bấm "Thử lại" tăng attempt để effect tải lại.
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let alive = true
    // Không tải được thì giữ danh sách cố định: bộ lọc vẫn dùng được.
    placeService.getPlaceFilters().then(
      (loaded) => alive && setOptions(loaded),
      () => {},
    )
    return () => {
      alive = false
    }
  }, [])

  useEffect(() => {
    let alive = true
    const legacy = withoutLegacyArea(new URLSearchParams(current))
    if (legacy) {
      setParams(legacy, { replace: true })
      return
    }
    const asked = new URLSearchParams(current)
    placeService.searchPlaces(searchFrom(asked)).then(
      (result) => alive && setState({ kind: 'ready', result }),
      (error: ApiError) => {
        if (!alive) return
        const drop = error.status === 400 && error.code ? DROP_ON[error.code] : undefined
        if (drop) {
          drop.forEach((name) => asked.delete(name))
          if (asked.toString() !== current) {
            setParams(asked, { replace: true })
            return
          }
        }
        setState({ kind: 'failed' })
      },
    )
    return () => {
      alive = false
    }
  }, [current, attempt, setParams])

  const go = (next: PlaceSearch) => {
    const target = paramsFrom(next)
    // URL không đổi thì effect không chạy lại; giữ nguyên kết quả đang hiện.
    if (target.toString() === current) return
    setState({ kind: 'loading' })
    // Ô chọn bộ lọc là controlled theo URL: cập nhật đồng bộ, không qua transition, để React
    // không trả ô về trạng thái cũ trước khi URL kịp đổi (lỗi do TC-039 tìm ra).
    setParams(target, { flushSync: true })
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    go({ ...search, q: draft.trim(), page: 0 })
  }

  const filter = (next: FilterValue | Pick<PlaceSearch, 'minRating' | 'sort'>) =>
    go({ ...search, ...next, page: 0 })

  const clear = () => {
    setDraft('')
    go({})
  }

  const retry = () => {
    setState({ kind: 'loading' })
    setAttempt((n) => n + 1)
  }

  return (
    <div className="space-y-6">
      <header className="space-y-3">
        <h1 className="font-display text-3xl font-bold">Khám phá địa điểm</h1>
        <form role="search" onSubmit={submit} className="flex max-w-xl gap-2">
          <input
            type="search"
            aria-label="Tìm địa điểm"
            placeholder="Tên địa điểm, ví dụ: hoi an"
            maxLength={100}
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            className="min-w-0 flex-1 rounded-full bg-white px-4 py-2 shadow-soft outline-primary"
          />
          <button type="submit" className={`${BUTTON} bg-primary text-white`}>
            Tìm
          </button>
        </form>
      </header>
      <div className="grid gap-6 md:grid-cols-[14rem_minmax(0,1fr)]">
        <aside>
          <PlaceFilters
            options={options}
            value={{
              categories: search.categories,
              province: search.province,
              destination: search.destination,
              openNow: search.openNow,
            }}
            onChange={filter}
          />
        </aside>
        <div className="min-w-0 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <button
              type="button"
              aria-pressed={!!search.minRating}
              onClick={() => filter({ minRating: search.minRating ? undefined : 4 })}
              className={cn(
                BUTTON,
                'inline-flex items-center gap-1 text-sm shadow-soft',
                search.minRating ? 'bg-primary text-white' : 'bg-white',
              )}
            >
              <span aria-hidden className="material-symbols-outlined text-[1.125rem]!">
                star
              </span>
              Từ 4 sao
            </button>
            <label className="flex items-center gap-2 text-sm font-semibold text-ink-2">
              Sắp xếp
              <select
                value={search.sort ?? 'NAME'}
                onChange={(event) =>
                  filter({ sort: event.target.value === 'RATING' ? 'RATING' : undefined })
                }
                className="rounded-2xl border border-line bg-white px-3 py-2 font-normal text-ink outline-none focus:border-primary focus:shadow-focus"
              >
                <option value="NAME">Tên</option>
                <option value="RATING">Đánh giá cao</option>
              </select>
            </label>
          </div>
          <Results
            state={state}
            onRetry={retry}
            onClear={clear}
            onDropRating={search.minRating ? () => filter({ minRating: undefined }) : undefined}
            onPage={(page) => go({ ...search, page })}
          />
        </div>
      </div>
    </div>
  )
}

function Results({
  state,
  onRetry,
  onClear,
  onDropRating,
  onPage,
}: {
  state: State
  onRetry: () => void
  onClear: () => void
  /** Có khi đang lọc Từ 4 sao. */
  onDropRating?: () => void
  onPage: (page: number) => void
}) {
  if (state.kind === 'loading') return <p className="text-ink-2">Đang tải địa điểm…</p>
  if (state.kind === 'failed') {
    return (
      <div>
        <p>Không tải được dữ liệu</p>
        <button type="button" onClick={onRetry} className={`${BUTTON} mt-3 bg-primary text-white`}>
          Thử lại
        </button>
      </div>
    )
  }
  const { items, page, size, total } = state.result
  if (total === 0) {
    return (
      <div>
        <p>
          {onDropRating
            ? 'Không có địa điểm nào từ 4 sao phù hợp'
            : 'Không tìm thấy địa điểm phù hợp'}
        </p>
        <div className="mt-3 flex flex-wrap gap-2">
          {onDropRating && (
            <button
              type="button"
              onClick={onDropRating}
              className={`${BUTTON} bg-primary text-white`}
            >
              Bỏ lọc Từ 4 sao
            </button>
          )}
          <button type="button" onClick={onClear} className={`${BUTTON} bg-pc text-primary`}>
            Bỏ bộ lọc
          </button>
        </div>
      </div>
    )
  }
  const pages = Math.ceil(total / size)
  return (
    <section className="space-y-4">
      <p className="text-sm text-ink-2">{total} địa điểm</p>
      <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        {items.map((place) => (
          <li key={place.id}>
            <PlaceCard place={place} />
          </li>
        ))}
      </ul>
      {items.some((place) => hasOsm(place.dataSources)) && <OsmAttribution />}
      {pages > 1 && (
        <nav aria-label="Phân trang" className="flex items-center justify-center gap-3">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => onPage(page - 1)}
            className={`${BUTTON} bg-white shadow-soft disabled:opacity-40`}
          >
            Trang trước
          </button>
          <span className="text-sm">
            Trang {page + 1} / {pages}
          </span>
          <button
            type="button"
            disabled={page + 1 >= pages}
            onClick={() => onPage(page + 1)}
            className={`${BUTTON} bg-white shadow-soft disabled:opacity-40`}
          >
            Trang sau
          </button>
        </nav>
      )}
    </section>
  )
}
