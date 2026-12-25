import { type FormEvent, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { PlaceCard } from '@/components/place/PlaceCard'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { placeService } from '@/services/placeService'
import type { PlacePage } from '@/types/place'

type State = { kind: 'loading' } | { kind: 'ready'; result: PlacePage } | { kind: 'failed' }

const BUTTON = 'rounded-full px-4 py-2 font-semibold'

/** Đọc trang từ URL; giá trị lạ coi như trang đầu. */
function pageFrom(raw: string | null) {
  const page = Number(raw)
  return Number.isInteger(page) && page > 0 ? page : 0
}

/** Khám phá Place công khai, không cần đăng nhập (FR-001, FR-004, FR-013). */
export function ExplorePage() {
  useDocumentTitle('Khám phá địa điểm')
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const page = pageFrom(params.get('page'))
  const [draft, setDraft] = useState(q)
  const [state, setState] = useState<State>({ kind: 'loading' })
  // Mỗi lần bấm "Thử lại" tăng attempt để effect tải lại.
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let current = true
    placeService.searchPlaces({ q: q || undefined, page }).then(
      (result) => current && setState({ kind: 'ready', result }),
      () => current && setState({ kind: 'failed' }),
    )
    return () => {
      current = false
    }
  }, [q, page, attempt])

  const go = (next: { q?: string; page?: number }) => {
    const search = new URLSearchParams()
    if (next.q) search.set('q', next.q)
    if (next.page) search.set('page', String(next.page))
    // URL không đổi thì effect không chạy lại; giữ nguyên kết quả đang hiện.
    if (search.toString() === params.toString()) return
    setState({ kind: 'loading' })
    setParams(search)
  }

  const submit = (event: FormEvent) => {
    event.preventDefault()
    go({ q: draft.trim() })
  }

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
      <Results state={state} onRetry={retry} onClear={clear} onPage={(p) => go({ q, page: p })} />
    </div>
  )
}

function Results({
  state,
  onRetry,
  onClear,
  onPage,
}: {
  state: State
  onRetry: () => void
  onClear: () => void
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
        <p>Không tìm thấy địa điểm phù hợp</p>
        <button type="button" onClick={onClear} className={`${BUTTON} mt-3 bg-pc text-primary`}>
          Bỏ bộ lọc
        </button>
      </div>
    )
  }
  const pages = Math.ceil(total / size)
  return (
    <section className="space-y-4">
      <p className="text-sm text-ink-2">{total} địa điểm</p>
      <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {items.map((place) => (
          <li key={place.id}>
            <PlaceCard place={place} />
          </li>
        ))}
      </ul>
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
