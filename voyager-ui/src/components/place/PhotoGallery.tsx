import { useState } from 'react'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { PhotoAttribution } from '@/components/place/PhotoAttribution'
import type { PlaceCategory, PlacePhoto } from '@/types/place'

interface Props {
  photos: PlacePhoto[]
  /** Danh mục đầu tiên của Place: chọn ảnh mặc định. */
  category: PlaceCategory
  placeName: string
}

/** Ảnh chính kèm ghi công; không có ảnh hoặc ảnh lỗi thì dùng ảnh mặc định (FR-010). */
export function PhotoGallery({ photos, category, placeName }: Props) {
  const [failed, setFailed] = useState(false)
  const photo = failed ? undefined : photos[0]
  return (
    <figure>
      <img
        src={photo?.displayUrl ?? DEFAULT_PHOTOS[category]}
        alt={placeName}
        onError={() => setFailed(true)}
        className="aspect-[4/3] w-full rounded-3xl bg-pc object-cover"
      />
      {photo && (
        <figcaption>
          <PhotoAttribution photo={photo} />
        </figcaption>
      )}
    </figure>
  )
}
