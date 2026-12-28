import { useState } from 'react'
import { Link } from 'react-router'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { score } from '@/components/review/labels'
import { PATHS } from '@/constants/paths'
import { PLACE_CATEGORIES } from '@/constants/places'
import type { PlaceSummary } from '@/types/place'

/** Thẻ của một Place trong danh sách; cả thẻ là link tới trang chi tiết. */
export function PlaceCard({ place }: { place: PlaceSummary }) {
  // Ảnh trong bucket lỗi thì dùng ảnh mặc định của danh mục đầu (FR-010).
  const [failed, setFailed] = useState(false)
  const fallback = DEFAULT_PHOTOS[place.categories[0]]
  return (
    <Link
      to={PATHS.placeDetail.replace(':placeId', place.id)}
      className="block overflow-hidden rounded-3xl bg-white shadow-card transition hover:shadow-raised"
    >
      <img
        src={failed ? fallback : (place.thumbnailUrl ?? fallback)}
        onError={() => setFailed(true)}
        alt=""
        loading="lazy"
        className="aspect-video w-full object-cover"
      />
      <div className="space-y-2 p-4">
        <h2 className="font-display text-lg font-bold">{place.name}</h2>
        <p className="text-sm text-ink-2">{(place.destination ?? place.province).label}</p>
        {place.rating ? (
          <p className="flex flex-wrap items-center gap-x-1.5 text-sm">
            <span aria-hidden className="material-symbols-outlined text-[1.125rem]! text-primary">
              star
            </span>
            <strong>{score(place.rating.average)}</strong>
            <span className="text-ink-2">
              {place.rating.count.toLocaleString('vi-VN')} đánh giá
            </span>
          </p>
        ) : (
          <p className="text-sm text-ink-2">Chưa có đánh giá</p>
        )}
        <ul className="flex flex-wrap gap-1">
          {place.categories.map((code) => (
            <li key={code} className="rounded-full bg-pc px-2 py-0.5 text-xs text-primary">
              {PLACE_CATEGORIES[code]}
            </li>
          ))}
        </ul>
      </div>
    </Link>
  )
}
