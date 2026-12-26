import { useState } from 'react'
import { PhotoGallery } from '@/components/place/PhotoGallery'
import type { PlaceCategory, ProviderPhoto } from '@/types/place'

interface Props {
  photos: ProviderPhoto[]
  category: PlaceCategory
  placeName: string
}

/**
 * Ảnh Google, mỗi ảnh kèm ghi công của Google (RULE-08). Ảnh nào lỗi thì bỏ; không còn ảnh nào
 * thì quay về ảnh mặc định (FR-010).
 */
export function ProviderPhotoGallery({ photos, category, placeName }: Props) {
  const [broken, setBroken] = useState<ReadonlySet<string>>(new Set())
  const visible = photos.filter((photo) => !broken.has(photo.url))
  if (visible.length === 0) {
    return <PhotoGallery photos={[]} category={category} placeName={placeName} />
  }
  return (
    <div className="space-y-3">
      {visible.map((photo) => (
        <figure key={photo.url}>
          <img
            src={photo.url}
            alt={placeName}
            onError={() => setBroken((prev) => new Set(prev).add(photo.url))}
            className="aspect-[4/3] w-full rounded-3xl bg-pc object-cover"
          />
          <figcaption className="mt-2 text-xs text-ink-2">
            Ảnh:{' '}
            {photo.attributions.map((a, i) => (
              <span key={`${a.displayName}-${i}`}>
                {i > 0 && ', '}
                {a.uri ? (
                  <a href={a.uri} target="_blank" rel="noreferrer" className="underline">
                    {a.displayName}
                  </a>
                ) : (
                  a.displayName
                )}
              </span>
            ))}
          </figcaption>
        </figure>
      ))}
    </div>
  )
}
