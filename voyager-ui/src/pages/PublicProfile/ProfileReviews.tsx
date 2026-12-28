import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { OwnReviewActions } from '@/components/review/OwnReviewActions'
import { ReviewCard } from '@/components/review/ReviewCard'
import { PATHS } from '@/constants/paths'
import { reviewService } from '@/services/reviewService'
import type { ApiError } from '@/types/api'
import type { Review } from '@/types/review'

type Sort = 'NEWEST' | 'HIGHEST'

/** Một thứ tự của danh sách; nơi dùng đổi `key` khi đổi thứ tự để tải lại từ đầu. */
function ReviewList({
  userId,
  sort,
  name,
  own,
  onHidden,
}: {
  userId: string
  sort: Sort
  name: string
  own: boolean
  onHidden: () => void
}) {
  const [shown, setShown] = useState<{ items: Review[]; cursor: string | null }>()
  const [failed, setFailed] = useState(false)
  const [loading, setLoading] = useState(false)

  const load = useCallback(
    async (cursor?: string) => {
      try {
        const page = await reviewService.listByAuthor(userId, sort, cursor)
        setShown((before) => {
          const items = cursor ? (before?.items ?? []) : []
          const fresh = page.items.filter((it) => !items.some((old) => old.id === it.id))
          return { items: [...items, ...fresh], cursor: page.nextCursor }
        })
      } catch (error) {
        if ((error as ApiError).status === 404) onHidden()
        else setFailed(true)
      }
    },
    [userId, sort, onHidden],
  )

  useEffect(() => {
    void load()
  }, [load])

  /** Đọc lại một đánh giá khi link ảnh hết hạn. */
  const renew = async (id: string) => {
    let cursor: string | undefined
    try {
      do {
        const page = await reviewService.listByAuthor(userId, sort, cursor)
        const found = page.items.find((it) => it.id === id)
        if (found) {
          setShown(
            (old) => old && { ...old, items: old.items.map((it) => (it.id === id ? found : it)) },
          )
          return found
        }
        cursor = page.nextCursor ?? undefined
      } while (cursor)
    } catch {
      return undefined
    }
  }

  const next = async () => {
    setFailed(false)
    setLoading(true)
    await load(shown?.cursor ?? undefined)
    setLoading(false)
  }

  const problem = failed && (
    <div className="rounded-3xl bg-white p-5 text-center shadow-card">
      <p role="alert">Không tải được đánh giá.</p>
      <Button variant="soft" className="mt-3" onClick={() => void next()}>
        Thử lại
      </Button>
    </div>
  )
  if (!shown) return problem || <p className="text-ink-2">Đang tải đánh giá…</p>
  if (shown.items.length === 0 && !shown.cursor) {
    return (
      <div className="rounded-3xl bg-white p-8 text-center shadow-card">
        <span
          aria-hidden
          className="mx-auto grid size-16 place-items-center rounded-full bg-pc text-primary"
        >
          <span className="material-symbols-outlined">reviews</span>
        </span>
        <p className="mt-3 font-display font-bold">
          {own ? 'Bạn chưa đánh giá địa điểm nào.' : `${name} chưa đánh giá địa điểm nào.`}
        </p>
        {own && (
          <>
            <p className="text-ink-2">Đã đến nơi nào rồi thì kể lại cho mọi người nhé.</p>
            <Link to={PATHS.explore} className="mt-3 inline-block font-semibold text-primary">
              Khám phá địa điểm
            </Link>
          </>
        )}
      </div>
    )
  }
  return (
    <>
      <ul className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,24rem),1fr))] items-start gap-4">
        {shown.items.map((review) => (
          <li key={review.id} className="min-w-0 rounded-3xl bg-white px-5 shadow-card">
            <ReviewCard review={review} showPlace own={own} renew={() => renew(review.id)}>
              {own && review.place && (
                <OwnReviewActions
                  placeId={review.place.id}
                  reviewId={review.id}
                  onChanged={() => void load()}
                />
              )}
            </ReviewCard>
          </li>
        ))}
      </ul>
      {problem}
      {!failed && shown.cursor && (
        <Button
          variant="soft"
          className="mx-auto flex"
          aria-disabled={loading}
          onClick={() => !loading && void next()}
        >
          Xem thêm
        </Button>
      )}
    </>
  )
}

/** Tab Đánh giá ở hồ sơ (place-review FR-015). */
export function ProfileReviews({
  userId,
  name,
  own,
  onHidden,
}: {
  userId: string
  name: string
  own: boolean
  /** Máy chủ trả 404: trang hiện như hồ sơ kín. */
  onHidden: () => void
}) {
  const [sort, setSort] = useState<Sort>('NEWEST')
  return (
    <section className="min-w-0 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-lg font-bold">Đánh giá</h2>
        <label className="flex items-center gap-2 text-sm font-semibold text-ink-2">
          Sắp xếp
          <select
            value={sort}
            onChange={(event) => setSort(event.target.value as Sort)}
            className="rounded-2xl border border-line bg-white px-3 py-2 font-normal text-ink outline-none focus:border-primary focus:shadow-focus"
          >
            <option value="NEWEST">Gần nhất</option>
            <option value="HIGHEST">Cao nhất</option>
          </select>
        </label>
      </div>
      <ReviewList
        key={sort}
        userId={userId}
        sort={sort}
        name={name}
        own={own}
        onHidden={onHidden}
      />
    </section>
  )
}
