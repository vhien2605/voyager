import { useState, type KeyboardEvent } from 'react'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { PhotoAttribution } from '@/components/place/PhotoAttribution'
import { cn } from '@/utils/cn'
import type { PlaceCategory, PlacePhoto } from '@/types/place'

interface Props {
  photos: PlacePhoto[]
  /** Danh mục đầu tiên của Place: chọn ảnh mặc định. */
  category: PlaceCategory
  placeName: string
}

/**
 * Ảnh lớn của ảnh đang chọn, kèm ghi công của chính ảnh đó (RULE-04); dải ảnh nhỏ là các nút
 * bấm, có nút "Ảnh trước" và "Ảnh sau" đi vòng (place-coverage FR-012, ADR-025). Ảnh tải lỗi bị
 * bỏ khỏi danh sách; không còn ảnh nào thì dùng hình minh hoạ theo danh mục (FR-010).
 */
export function PhotoGallery({ photos, category, placeName }: Props) {
  const [failed, setFailed] = useState<ReadonlySet<string>>(() => new Set())
  const [selected, setSelected] = useState(0)
  const shown = photos.filter((p) => !failed.has(p.displayUrl))
  const count = shown.length
  const index = count === 0 ? 0 : selected % count
  const photo = shown[index]

  const go = (to: number) => setSelected(((to % count) + count) % count)
  const onKey = (i: number) => (event: KeyboardEvent) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      go(i)
    }
  }
  const drop = () => {
    if (photo) {
      setFailed((current) => new Set(current).add(photo.displayUrl))
      // Giữ chỉ số: ảnh kế tiếp dồn lên đúng chỗ của ảnh vừa bỏ.
      setSelected(index)
    }
  }

  return (
    <figure>
      <div className="relative">
        <img
          key={photo?.displayUrl ?? 'default'}
          src={photo?.displayUrl ?? DEFAULT_PHOTOS[category]}
          alt={placeName}
          onError={drop}
          className="aspect-[4/3] w-full rounded-3xl bg-pc object-cover"
        />
        {count > 1 && (
          <>
            <ArrowButton
              label="Ảnh trước"
              icon="chevron_left"
              side="left"
              onClick={() => go(index - 1)}
            />
            <ArrowButton
              label="Ảnh sau"
              icon="chevron_right"
              side="right"
              onClick={() => go(index + 1)}
            />
          </>
        )}
      </div>
      {photo && (
        <figcaption>
          <PhotoAttribution photo={photo} />
        </figcaption>
      )}
      {count > 1 && (
        <ul className="mt-3 flex gap-2 overflow-x-auto pb-1">
          {shown.map((p, i) => (
            <li key={p.displayUrl} className="shrink-0">
              <button
                type="button"
                aria-label={`Ảnh ${i + 1} / ${count}`}
                aria-current={i === index ? 'true' : undefined}
                onClick={() => go(i)}
                onKeyDown={onKey(i)}
                className={cn(
                  'block overflow-hidden rounded-xl border-2',
                  i === index
                    ? 'border-primary'
                    : 'border-transparent opacity-80 hover:opacity-100',
                )}
              >
                <img
                  src={p.thumbnailUrl}
                  alt=""
                  loading="lazy"
                  className="h-16 w-20 bg-pc object-cover"
                />
              </button>
            </li>
          ))}
        </ul>
      )}
    </figure>
  )
}

function ArrowButton({
  label,
  icon,
  side,
  onClick,
}: {
  label: string
  icon: string
  side: 'left' | 'right'
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className={cn(
        'absolute top-1/2 grid size-10 -translate-y-1/2 place-items-center rounded-full bg-white/85 text-ink shadow hover:bg-white',
        side === 'left' ? 'left-3' : 'right-3',
      )}
    >
      <span aria-hidden className="material-symbols-outlined">
        {icon}
      </span>
    </button>
  )
}
