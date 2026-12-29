import { useRef, useState, type ReactNode } from 'react'
import { Link, useLocation } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { CRITERIA, day, TAGS } from '@/components/review/labels'
import { ReviewPhotos } from '@/components/review/ReviewPhotos'
import { publicProfilePath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { authService } from '@/services/authService'
import { reviewService } from '@/services/reviewService'
import type { ApiError } from '@/types/api'
import type { HelpfulChoice, Review, ReviewedPlace } from '@/types/review'
import { cn } from '@/utils/cn'
import { clockTime } from '@/utils/timeAgo'

const NAME =
  'cursor-pointer rounded text-left font-display font-bold wrap-anywhere hover:text-primary focus-visible:shadow-focus focus-visible:outline-none'
const CHOICE =
  'cursor-pointer rounded-full border border-line px-4 py-1 font-display text-sm font-semibold hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none aria-pressed:border-primary aria-pressed:bg-primary aria-pressed:text-white'

function Writer({ author, signedIn }: { author: Review['author']; signedIn: boolean }) {
  const name = author?.displayName ?? 'Người dùng Voyager'
  const username = author?.username
  return (
    <>
      <PersonAvatar
        person={{
          displayName: name,
          avatar: { url128: author?.avatarUrl128 ?? null, url512: null },
        }}
        size={10}
      />
      <span className="min-w-0">
        {!username ? (
          <span className="block font-display font-bold wrap-anywhere">{name}</span>
        ) : signedIn ? (
          <Link to={publicProfilePath(username)} className={cn('block', NAME)}>
            {name}
          </Link>
        ) : (
          <button
            type="button"
            onClick={() => void authService.login(publicProfilePath(username))}
            className={cn('block', NAME)}
          >
            {name}
          </button>
        )}
      </span>
    </>
  )
}

function Where({ place }: { place: ReviewedPlace }) {
  const [broken, setBroken] = useState(false)
  return (
    <>
      <img
        src={(!broken && place.thumbnailUrl) || DEFAULT_PHOTOS[place.categories[0]]}
        onError={() => setBroken(true)}
        alt=""
        className="size-14 shrink-0 rounded-2xl object-cover"
      />
      <span className="min-w-0">
        <Link to={`/places/${place.id}`} className={cn('block', NAME)}>
          {place.name}
        </Link>
        <span className="block text-xs text-ink-2">
          {[place.destination?.label, place.province.label].filter(Boolean).join(', ')}
        </span>
      </span>
    </>
  )
}

/** Một đánh giá, không có sao trung bình của riêng nó (D8). Dùng ở trang địa điểm và ở hồ sơ. */
export function ReviewCard({
  review,
  showPlace,
  own,
  renew,
  children,
}: {
  review: Review
  /** Hiện địa điểm (`review.place`) thay cho người viết. */
  showPlace?: boolean
  /** Đánh giá của chính mình; không truyền thì suy từ người viết. */
  own?: boolean
  renew?: () => Promise<Review | undefined>
  /** Nút Sửa, Xoá, Gỡ. */
  children?: ReactNode
}) {
  const { user } = useAuth()
  const location = useLocation()
  const mine = own || (!!user && review.author?.userId === user.profile.sub)

  /** Lựa chọn vừa bấm, đè lên bản đọc được cho tới khi đọc lại đánh giá. */
  const [voted, setVoted] = useState<{ on: Review; choice: HelpfulChoice | null; count: number }>()
  const [error, setError] = useState<string>()
  const sending = useRef(false)
  const choice = voted?.on === review ? voted.choice : (review.myVote ?? null)
  const count = voted?.on === review ? voted.count : review.helpfulCount

  const vote = async (pressed: HelpfulChoice) => {
    if (!user) return void authService.login(location.pathname + location.search)
    if (sending.current) return
    sending.current = true
    setError(undefined)
    const next = choice === pressed ? null : pressed
    setVoted({ on: review, choice: next, count })
    try {
      const answer = await reviewService.vote(review.id, next)
      setVoted({ on: review, choice: answer.myVote, count: answer.helpfulCount })
    } catch (failure) {
      const { status, code, retryAt } = failure as ApiError
      setVoted({ on: review, choice, count })
      setError(
        status === 404
          ? 'Đánh giá này không còn.'
          : code === 'VOTE_LIMIT' && retryAt
            ? `Bạn bấm nhanh quá. Thử lại sau ${clockTime(retryAt)}.`
            : 'Chưa lưu được. Vui lòng thử lại.',
      )
    }
    sending.current = false
  }

  return (
    <article className="py-4">
      <header className="flex items-center gap-3">
        {showPlace && review.place ? (
          <Where place={review.place} />
        ) : (
          <Writer author={review.author} signedIn={!!user} />
        )}
      </header>
      <p className="mt-2 flex flex-wrap gap-x-3 text-xs text-ink-2">
        <time dateTime={review.createdAt}>{day(review.createdAt)}</time>
        {review.editedAt && <span>Đã chỉnh sửa {day(review.editedAt)}</span>}
        {review.visitedMonth && (
          <span>
            Đi tháng {Number(review.visitedMonth.slice(5))}/{review.visitedMonth.slice(0, 4)}
          </span>
        )}
      </p>
      <ul className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-sm">
        {review.scores.map(({ code, stars }) => (
          <li key={code} className="flex items-center gap-1">
            <span className="text-ink-2">{CRITERIA[code]}</span>
            <span role="img" aria-label={`${CRITERIA[code]}: ${stars} trên 5 sao`}>
              <span aria-hidden className="text-primary">
                {'★'.repeat(stars)}
              </span>
              <span aria-hidden className="text-line">
                {'★'.repeat(5 - stars)}
              </span>
            </span>
          </li>
        ))}
      </ul>
      <p className="mt-2 text-sm wrap-anywhere whitespace-pre-line">{review.comment}</p>
      {review.tags.length > 0 && (
        <ul className="mt-2 flex flex-wrap gap-2">
          {review.tags.map((tag) => (
            <li key={tag} className="rounded-full bg-pc px-3 py-1 text-xs text-primary">
              {TAGS[tag]}
            </li>
          ))}
        </ul>
      )}
      <ReviewPhotos photos={review.photos} renew={renew} />
      <div className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-2 text-sm">
        {!mine && (
          <>
            <span className="text-ink-2">Đánh giá này có hữu ích không?</span>
            <span className="flex gap-2">
              {(['YES', 'NO'] as const).map((value) => (
                <button
                  key={value}
                  type="button"
                  aria-pressed={choice === value}
                  onClick={() => void vote(value)}
                  className={CHOICE}
                >
                  {value === 'YES' ? 'Có' : 'Không'}
                </button>
              ))}
            </span>
          </>
        )}
        {count > 0 && <span className="text-xs text-ink-2">{count} người thấy hữu ích</span>}
        {children && <span className="ml-auto flex flex-wrap gap-2">{children}</span>}
      </div>
      {error && (
        <p role="alert" className="mt-1 text-sm text-danger">
          {error}
        </p>
      )}
    </article>
  )
}
