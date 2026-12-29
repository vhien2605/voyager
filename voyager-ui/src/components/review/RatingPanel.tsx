import { CRITERIA, score } from '@/components/review/labels'
import type { PlaceRating } from '@/types/review'

/** Điểm chung và điểm từng tiêu chí, đúng số API trả về. */
export function RatingPanel({ rating }: { rating: PlaceRating }) {
  return (
    <div>
      <p className="font-display text-5xl font-extrabold text-primary">
        {rating.average === null ? '–' : score(rating.average)}
        <span aria-hidden className="ml-1 text-3xl">
          ★
        </span>
      </p>
      <p className="text-sm text-ink-2">{rating.count} đánh giá</p>
      <ul aria-label="Điểm từng tiêu chí" className="mt-3 space-y-2 text-sm">
        {rating.criteria.map(({ code, average }) => (
          <li key={code}>
            <span className="flex justify-between gap-2">
              <span>{CRITERIA[code]}</span>
              <b>{average === null ? 'Chưa có' : score(average)}</b>
            </span>
            <span aria-hidden className="block h-1.5 overflow-hidden rounded-full bg-line">
              <span
                className="block h-full rounded-full bg-primary"
                style={{ width: `${(average ?? 0) * 20}%` }}
              />
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}
