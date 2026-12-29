import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { AiSwitch } from '@/components/review/AiSwitch'
import { AI_NOTICE_VERSION, TAGS } from '@/components/review/labels'
import { OwnReviewActions } from '@/components/review/OwnReviewActions'
import { RatingPanel } from '@/components/review/RatingPanel'
import { ReviewCard } from '@/components/review/ReviewCard'
import { ReviewForm } from '@/components/review/ReviewForm'
import type { usePlaceRating } from '@/components/review/usePlaceRating'
import { useAuth } from '@/hooks/useAuth'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { authService } from '@/services/authService'
import { moderationService } from '@/services/moderationService'
import { reviewService } from '@/services/reviewService'
import type { ApiError } from '@/types/api'
import type {
  MyReview,
  Review,
  ReviewFilter,
  ReviewLevel,
  ReviewSort,
  ReviewTag,
} from '@/types/review'
import { cn } from '@/utils/cn'

const SORTS: Record<ReviewSort, string> = {
  HELPFUL: 'Hữu ích nhất',
  NEWEST: 'Mới nhất',
  HIGHEST: 'Cao nhất',
  LOWEST: 'Thấp nhất',
}
const LEVELS: [ReviewLevel | undefined, string][] = [
  [undefined, 'Tất cả'],
  ['POSITIVE', 'Tích cực'],
  ['NEUTRAL', 'Trung bình'],
  ['NEGATIVE', 'Tiêu cực'],
]
const CHIP =
  'cursor-pointer rounded-full border border-line px-3 py-1.5 text-sm font-semibold hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none aria-pressed:border-primary aria-pressed:bg-primary aria-pressed:text-white'
const SELECT =
  'cursor-pointer rounded-full border border-line bg-white px-3 py-1.5 text-sm focus-visible:shadow-focus focus-visible:outline-none'
/** Ảnh đang xử lý thì hỏi lại mỗi 3 giây, tối đa một phút. */
const ASK_EVERY = 3000
const ASKS = 20

interface Listed {
  key: string
  items: Review[]
  next: string | null
  failed?: boolean
  more?: 'loading' | 'failed'
}

function add(items: Review[], more: Review[]) {
  const seen = new Set(items.map((it) => it.id))
  return [...items, ...more.filter((it) => !seen.has(it.id))]
}

/** Công tắc AI của đánh giá đã đăng: lưu ngay, lỗi thì trở lại như cũ. Lựa chọn do nơi dùng giữ,
 *  để form sửa mở ra đúng lựa chọn vừa bấm: lưu form là ghi lại cả lựa chọn này. */
function SavedAiSwitch({
  review,
  onChange,
}: {
  review: MyReview
  onChange: (allowed: boolean) => void
}) {
  const [error, setError] = useState<string>()
  const sending = useRef(false)

  const change = async (allowed: boolean) => {
    if (sending.current) return
    sending.current = true
    setError(undefined)
    onChange(allowed)
    try {
      await reviewService.setAiChoice(review.id, allowed, AI_NOTICE_VERSION)
      // Lượt hỏi lại ảnh trong lúc chờ có thể đã mang bản cũ về.
      onChange(allowed)
    } catch {
      onChange(!allowed)
      setError('Chưa lưu được. Vui lòng thử lại.')
    }
    sending.current = false
  }

  return (
    <div className="pb-3">
      <AiSwitch checked={review.aiAllowed} onChange={(allowed) => void change(allowed)} />
      {error && (
        <p role="alert" className="mt-1 text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}

/** Khối "Đánh giá cộng đồng Voyager" của trang địa điểm. */
export function ReviewSection({
  placeId,
  rating,
  className,
}: {
  placeId: string
  rating: ReturnType<typeof usePlaceRating>
  className?: string
}) {
  const { user, loading } = useAuth()
  const signedIn = !!user
  const moderates = useRoleLevel() !== 'USER'
  const [params, setParams] = useSearchParams()

  const [sort, setSort] = useState<ReviewSort>('HELPFUL')
  const [level, setLevel] = useState<ReviewLevel>()
  const [photos, setPhotos] = useState(false)
  const [tag, setTag] = useState<ReviewTag>()
  const filter: ReviewFilter = { sort, level, photos: photos || undefined, tag }
  const filtered = !!(level || photos || tag)

  /** Tăng sau mỗi lần ghi hay bấm Thử lại: đọc lại từ đầu. */
  const [round, setRound] = useState(0)
  const who = `${placeId} ${user?.profile.sub ?? ''} ${round}`
  const key = `${who} ${JSON.stringify(filter)}`
  const [listed, setListed] = useState<Listed>()
  const list = listed?.key === key ? listed : undefined
  const [own, setOwn] = useState<{ who: string; review: MyReview | null }>()
  const mine = signedIn && own?.who === who ? own.review : null
  const mineKnown = !signedIn || own?.who === who

  const [writing, setWriting] = useState<{ existing?: MyReview }>()
  const [removing, setRemoving] = useState<Review>()
  const refusal = useRef<404 | 409>(undefined)
  const [notice, setNotice] = useState<string>()

  useEffect(() => {
    if (loading) return
    let current = true
    reviewService.list(placeId, filter, signedIn).then(
      (page) => current && setListed({ key, items: page.items, next: page.nextCursor }),
      () => current && setListed({ key, items: [], next: null, failed: true }),
    )
    return () => {
      current = false
    }
    // `key` gói đủ placeId, người xem và bộ lọc.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, loading])

  useEffect(() => {
    if (loading || !signedIn) return
    let current = true
    reviewService.getMine(placeId).then(
      (review) => current && setOwn({ who, review }),
      // Không đọc được thì vẫn cho viết: đã có thì máy chủ trả REVIEW_EXISTS.
      () => current && setOwn({ who, review: null }),
    )
    return () => {
      current = false
    }
  }, [who, placeId, signedIn, loading])

  const processing = !!mine?.photos.some((it) => it.status === 'PROCESSING')
  useEffect(() => {
    if (!processing) return
    let current = true
    let left = ASKS
    const timer = setInterval(() => {
      if (--left === 0) clearInterval(timer)
      reviewService.getMine(placeId).then(
        (review) => current && setOwn((old) => old && { ...old, review }),
        () => {},
      )
    }, ASK_EVERY)
    return () => {
      current = false
      clearInterval(timer)
    }
  }, [processing, placeId, who])

  // Đăng nhập xong quay về kèm ?write=1 thì mở form.
  const wantsWrite = params.has('write') && signedIn && mineKnown && !!rating.data
  if (wantsWrite && !writing) setWriting({ existing: mine ?? undefined })
  useEffect(() => {
    if (!wantsWrite) return
    setParams(
      (old) => {
        old.delete('write')
        return old
      },
      { replace: true },
    )
  }, [wantsWrite, setParams])

  const changed = () => {
    setRound((n) => n + 1)
    rating.reload()
  }

  const readMore = async () => {
    if (!list?.next || list.more === 'loading') return
    const update = (change: (old: Listed) => Listed) =>
      setListed((old) => (old?.key === key ? change(old) : old))
    update((old) => ({ ...old, more: 'loading' }))
    try {
      const page = await reviewService.list(placeId, { ...filter, cursor: list.next }, signedIn)
      update((old) => ({ key, items: add(old.items, page.items), next: page.nextCursor }))
    } catch {
      update((old) => ({ ...old, more: 'failed' }))
    }
  }

  /** Link ảnh hết hạn: đọc lại từ đầu tới khi gặp đánh giá đó. */
  const renew = async (id: string) => {
    let cursor: string | undefined
    try {
      do {
        const page = await reviewService.list(placeId, { ...filter, cursor, size: 20 }, signedIn)
        const found = page.items.find((it) => it.id === id)
        if (found) {
          setListed(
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
  const renewMine = async () => {
    const review = await reviewService.getMine(placeId).catch(() => null)
    if (!review) return undefined
    setOwn({ who, review })
    return review
  }

  const write = () => {
    if (!signedIn) return void authService.login(`/places/${placeId}?write=1`)
    setNotice(undefined)
    setWriting({ existing: mine ?? undefined })
  }

  const clear = () => {
    setLevel(undefined)
    setPhotos(false)
    setTag(undefined)
  }

  const data = rating.data
  const none = data?.count === 0
  const others = list?.items.filter((it) => it.id !== mine?.id) ?? []
  const retry = (
    <div className="py-4">
      <p>Chưa tải được đánh giá</p>
      <Button className="mt-2" onClick={changed}>
        Thử lại
      </Button>
    </div>
  )

  return (
    <section
      id="danh-gia"
      aria-labelledby="danh-gia-title"
      className={cn('min-w-0 rounded-3xl bg-white p-5 shadow-card', className)}
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="danh-gia-title" className="font-display text-xl font-bold">
          Đánh giá cộng đồng Voyager
        </h2>
        {data && (
          <Button aria-disabled={!mineKnown} onClick={() => mineKnown && write()}>
            {mine ? 'Sửa đánh giá của bạn' : 'Viết đánh giá'}
          </Button>
        )}
      </div>
      {notice && (
        <p role="status" className="mt-3 rounded-2xl bg-pc p-3 text-sm">
          {notice}
        </p>
      )}
      {!data ? (
        rating.failed ? (
          retry
        ) : (
          <p className="py-4 text-ink-2">Đang tải đánh giá…</p>
        )
      ) : (
        <div className="mt-4 grid gap-6 md:grid-cols-[minmax(0,1fr)_minmax(0,2.5fr)]">
          <RatingPanel rating={data} />
          <div className="min-w-0 divide-y divide-line">
            {mine && (
              <div>
                <p className="text-sm font-bold text-primary">Đánh giá của bạn</p>
                <ReviewCard review={mine} own renew={renewMine}>
                  <OwnReviewActions placeId={placeId} reviewId={mine.id} onChanged={changed} />
                </ReviewCard>
                <SavedAiSwitch
                  key={`${mine.id} ${round}`}
                  review={mine}
                  onChange={(aiAllowed) =>
                    setOwn((old) =>
                      old?.review && old.who === who
                        ? { ...old, review: { ...old.review, aiAllowed } }
                        : old,
                    )
                  }
                />
              </div>
            )}
            {none ? (
              <div className="rounded-2xl bg-pc p-5 text-center">
                <p className="font-display text-lg font-bold">Chưa có đánh giá nào</p>
                <p className="mt-1 text-sm text-ink-2">
                  Bạn đã tới đây? Hãy là người đầu tiên chấm điểm để người đi sau dễ chọn.
                </p>
              </div>
            ) : (
              <div>
                <div className="flex flex-wrap items-center gap-2 py-3">
                  {LEVELS.map(([value, label]) => (
                    <button
                      key={label}
                      type="button"
                      aria-pressed={level === value}
                      onClick={() => setLevel(value)}
                      className={CHIP}
                    >
                      {label}
                    </button>
                  ))}
                  <button
                    type="button"
                    aria-pressed={photos}
                    onClick={() => setPhotos(!photos)}
                    className={CHIP}
                  >
                    Có ảnh
                  </button>
                  <select
                    aria-label="Thẻ"
                    value={tag ?? ''}
                    onChange={(event) =>
                      setTag((event.target.value || undefined) as ReviewTag | undefined)
                    }
                    className={SELECT}
                  >
                    <option value="">Mọi thẻ</option>
                    {Object.entries(TAGS).map(([code, label]) => (
                      <option key={code} value={code}>
                        {label}
                      </option>
                    ))}
                  </select>
                  <select
                    aria-label="Sắp xếp"
                    value={sort}
                    onChange={(event) => setSort(event.target.value as ReviewSort)}
                    className={cn(SELECT, 'ml-auto')}
                  >
                    {Object.entries(SORTS).map(([code, label]) => (
                      <option key={code} value={code}>
                        {label}
                      </option>
                    ))}
                  </select>
                </div>
                {!list ? (
                  <p className="py-4 text-ink-2">Đang tải đánh giá…</p>
                ) : list.failed ? (
                  retry
                ) : (
                  <>
                    {others.length === 0 && filtered && (
                      <div className="py-4 text-center">
                        <p>Không có đánh giá nào khớp bộ lọc</p>
                        <Button variant="ghost" onClick={clear}>
                          Bỏ lọc
                        </Button>
                      </div>
                    )}
                    {others.length === 0 && !filtered && !mine && (
                      <p className="py-4 text-ink-2">Chưa có đánh giá nào để hiện.</p>
                    )}
                    <ul className="divide-y divide-line">
                      {others.map((review) => (
                        <li key={review.id}>
                          <ReviewCard review={review} renew={() => renew(review.id)}>
                            {moderates && review.author?.userId !== user?.profile.sub && (
                              <Button
                                variant="ghost"
                                onClick={() => {
                                  setNotice(undefined)
                                  refusal.current = undefined
                                  setRemoving(review)
                                }}
                              >
                                Gỡ
                              </Button>
                            )}
                          </ReviewCard>
                        </li>
                      ))}
                    </ul>
                    {list.next && (
                      <div className="py-3 text-center">
                        {list.more === 'failed' && (
                          <p role="alert" className="mb-2 text-sm text-danger">
                            Chưa tải thêm được.
                          </p>
                        )}
                        <Button
                          variant="soft"
                          aria-disabled={list.more === 'loading'}
                          onClick={() => void readMore()}
                        >
                          Xem thêm
                        </Button>
                      </div>
                    )}
                  </>
                )}
              </div>
            )}
          </div>
        </div>
      )}
      {writing && data && (
        <ReviewForm
          placeId={placeId}
          criteria={data.criteria.map((it) => it.code)}
          existing={writing.existing}
          onClose={() => setWriting(undefined)}
          onSaved={() => {
            setWriting(undefined)
            changed()
          }}
          onStale={rating.reload}
        />
      )}
      {removing && (
        <ConfirmDialog
          title="Gỡ đánh giá này?"
          action="Gỡ"
          failed="Chưa gỡ được. Vui lòng thử lại."
          forbidden="Bạn không còn quyền gỡ nội dung"
          run={() =>
            moderationService
              .removeReview(removing.id, removing.version)
              .catch((failure: ApiError) => {
                if (failure.status !== 404 && failure.status !== 409) throw failure
                refusal.current = failure.status
              })
          }
          onClose={() => setRemoving(undefined)}
          onDone={() => {
            setRemoving(undefined)
            if (refusal.current === 404) setNotice('Đánh giá này đã được gỡ rồi.')
            if (refusal.current === 409) {
              setNotice('Người viết vừa sửa đánh giá. Hãy xem bản mới rồi quyết định lại.')
            }
            changed()
          }}
        >
          Đánh giá sẽ bị xoá hẳn và người viết được báo. Không lấy lại được.
        </ConfirmDialog>
      )}
    </section>
  )
}
