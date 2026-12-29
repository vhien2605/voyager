import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { OpeningHoursTable } from '@/components/place/OpeningHoursTable'
import { hasOsm } from '@/components/place/osm'
import { OsmAttribution } from '@/components/place/OsmAttribution'
import { PhotoGallery } from '@/components/place/PhotoGallery'
import { ProviderPhotoGallery } from '@/components/place/ProviderPhotoGallery'
import { ReferenceDataNotice } from '@/components/place/ReferenceDataNotice'
import { score } from '@/components/review/labels'
import { ReviewSection } from '@/components/review/ReviewSection'
import { usePlaceRating } from '@/components/review/usePlaceRating'
import { PATHS } from '@/constants/paths'
import { PLACE_CATEGORIES } from '@/constants/places'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { placeService } from '@/services/placeService'
import type { ApiError } from '@/types/api'
import type { PlaceDetail, ProviderPhoto } from '@/types/place'

type State =
  | { kind: 'loading' }
  | { kind: 'ready'; place: PlaceDetail }
  | { kind: 'missing' }
  | { kind: 'failed' }

const vnd = new Intl.NumberFormat('vi-VN')

function price({ minVnd, maxVnd }: { minVnd: number; maxVnd: number }) {
  return minVnd === maxVnd
    ? `${vnd.format(minVnd)} ₫`
    : `${vnd.format(minVnd)} – ${vnd.format(maxVnd)} ₫`
}

/** Chỉ nhận http(s), dù API đã lọc (RULE-09). */
const isWebUrl = (url: string | null): url is string => url !== null && /^https?:\/\//i.test(url)

function duration(minutes: number) {
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) return `Khoảng ${rest} phút`
  return rest === 0 ? `Khoảng ${hours} giờ` : `Khoảng ${hours} giờ ${rest} phút`
}

/** Trang chi tiết công khai, không cần đăng nhập (FR-006, FR-013). */
export function PlaceDetailPage() {
  const { placeId = '' } = useParams()
  const [state, setState] = useState<State>({ kind: 'loading' })
  // Mỗi lần bấm "Thử lại" tăng attempt để effect tải lại.
  const [attempt, setAttempt] = useState(0)
  // Ảnh Google tải sau khi trang đã hiện; lỗi thì giữ ảnh mặc định, không báo gì (ADR-006).
  const [providerPhotos, setProviderPhotos] = useState<ProviderPhoto[]>([])
  const rating = usePlaceRating(placeId)
  useDocumentTitle(state.kind === 'ready' ? state.place.name : 'Địa điểm')

  useEffect(() => {
    let current = true
    placeService.getPlace(placeId).then(
      (place) => current && setState({ kind: 'ready', place }),
      (error: ApiError) => {
        if (!current) return
        setState({ kind: error.status === 400 || error.status === 404 ? 'missing' : 'failed' })
      },
    )
    return () => {
      current = false
    }
  }, [placeId, attempt])

  const wantsProviderPhotos =
    state.kind === 'ready' && state.place.providerPhotosAvailable && state.place.photos.length === 0
  useEffect(() => {
    if (!wantsProviderPhotos) return
    let current = true
    placeService.getProviderPhotos(placeId).then(
      (photos) => current && setProviderPhotos(photos),
      () => {},
    )
    return () => {
      current = false
      setProviderPhotos([])
    }
  }, [placeId, wantsProviderPhotos])

  const retry = () => {
    setState({ kind: 'loading' })
    setAttempt((n) => n + 1)
  }

  if (state.kind === 'loading') return <p className="p-6 text-ink-2">Đang tải địa điểm…</p>
  if (state.kind === 'missing') {
    return (
      <div className="p-6">
        <h1 className="font-display text-2xl font-bold">Không tìm thấy địa điểm</h1>
        <p className="mt-2 text-ink-2">Địa điểm này không có hoặc đường dẫn bị sai.</p>
        <Link to={PATHS.explore} className="mt-3 inline-block font-semibold text-primary">
          Khám phá địa điểm khác
        </Link>
      </div>
    )
  }
  if (state.kind === 'failed') {
    return (
      <div className="p-6">
        <p>Không tải được dữ liệu</p>
        <button
          type="button"
          onClick={retry}
          className="mt-3 rounded-full bg-primary px-4 py-2 font-semibold text-white"
        >
          Thử lại
        </button>
      </div>
    )
  }

  const { place } = state
  const { data } = rating
  return (
    <article className="mx-auto grid max-w-5xl gap-6 p-4 md:grid-cols-[minmax(0,3fr)_minmax(0,2fr)] md:p-6">
      <div className="space-y-4">
        {providerPhotos.length > 0 ? (
          <ProviderPhotoGallery
            photos={providerPhotos}
            category={place.categories[0]}
            placeName={place.name}
          />
        ) : (
          <PhotoGallery
            photos={place.photos}
            category={place.categories[0]}
            placeName={place.name}
          />
        )}
        <header>
          <h1 className="font-display text-3xl font-bold">{place.name}</h1>
          {data && (
            <a href="#danh-gia" className="mt-1 inline-block font-semibold text-primary">
              {data.average === null
                ? 'Chưa có đánh giá'
                : `${score(data.average)} ★ · ${data.count} đánh giá`}
            </a>
          )}
          <ul className="mt-2 flex flex-wrap gap-2">
            {place.categories.map((code) => (
              <li key={code} className="rounded-full bg-pc px-3 py-1 text-sm text-primary">
                {PLACE_CATEGORIES[code]}
              </li>
            ))}
          </ul>
        </header>
        {place.description ? (
          <p className="whitespace-pre-line">{place.description}</p>
        ) : (
          <p className="text-ink-2">Chưa có mô tả</p>
        )}
      </div>
      <aside className="space-y-4">
        <section className="rounded-3xl bg-white p-5 shadow-card">
          <dl className="space-y-3 text-sm">
            <div>
              <dt className="font-semibold text-ink-2">Khu vực</dt>
              {place.destination && <dd>{place.destination.label}</dd>}
              <dd className={place.destination ? 'text-ink-2' : undefined}>
                {place.province.label}
              </dd>
            </div>
            <div>
              <dt className="font-semibold text-ink-2">Địa chỉ</dt>
              {place.address ? (
                <dd>{place.address}</dd>
              ) : (
                <dd className="text-ink-2">Chưa có địa chỉ</dd>
              )}
            </div>
            {isWebUrl(place.website) && (
              <div>
                <dt className="font-semibold text-ink-2">Website</dt>
                <dd className="break-all">
                  <a
                    href={place.website}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-primary underline"
                  >
                    {place.website}
                  </a>
                </dd>
              </div>
            )}
            {place.ticketPrice && (
              <div>
                <dt className="font-semibold text-ink-2">Giá vé tham khảo</dt>
                <dd>{price(place.ticketPrice)}</dd>
                {place.ticketPrice.note && <dd className="text-ink-2">{place.ticketPrice.note}</dd>}
              </div>
            )}
            {place.suggestedDurationMinutes && (
              <div>
                <dt className="font-semibold text-ink-2">Thời gian gợi ý</dt>
                <dd>{duration(place.suggestedDurationMinutes)}</dd>
              </div>
            )}
          </dl>
        </section>
        <section className="rounded-3xl bg-white p-5 shadow-card">
          <h2 className="font-display text-lg font-bold">Giờ mở cửa</h2>
          {place.openingHours.known ? (
            <OpeningHoursTable days={place.openingHours.days} />
          ) : (
            <p className="mt-2 text-ink-2">Chưa có thông tin giờ mở cửa</p>
          )}
        </section>
        <ReferenceDataNotice updatedOn={place.dataUpdatedOn} />
        {hasOsm(place.dataSources) && <OsmAttribution className="px-1" />}
      </aside>
      <ReviewSection key={placeId} placeId={placeId} rating={rating} className="md:col-span-2" />
    </article>
  )
}
