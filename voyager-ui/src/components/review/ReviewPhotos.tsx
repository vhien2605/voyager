import { useRef, useState } from 'react'
import { PictureViewer } from '@/components/chat/PictureViewer'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { PHOTO_ERRORS } from '@/components/review/labels'
import type { Review, ReviewPhoto } from '@/types/review'

const viewable = (photo: ReviewPhoto) => ({
  id: photo.id,
  kind: 'IMAGE' as const,
  width: photo.width,
  height: photo.height,
  durationMs: null,
  small: photo.url480,
  large: photo.url2048,
})

/** Ảnh của một đánh giá, bấm thì xem lớn. */
export function ReviewPhotos({
  photos,
  renew,
}: {
  photos: ReviewPhoto[]
  /** Đọc lại đánh giá để có link mới; rỗng khi không lấy được. */
  renew?: () => Promise<Review | undefined>
}) {
  const [view, setView] = useState<{ id: string; opener: HTMLElement }>()
  const box = useRef<HTMLUListElement>(null)
  const ready = photos.filter((it) => it.status === 'READY')
  if (view && !ready.some((it) => it.id === view.id)) setView(undefined)
  if (!photos.length) return null

  const fresh = async () => {
    const found = await renew?.()
    return found && { attachments: found.photos.map(viewable) }
  }

  return (
    <>
      <ul ref={box} className="mt-3 grid grid-cols-[repeat(auto-fill,minmax(6rem,1fr))] gap-2">
        {photos.map((photo, i) => (
          <li
            key={photo.id}
            className="relative aspect-square overflow-hidden rounded-2xl bg-canvas"
          >
            {photo.status === 'READY' ? (
              <>
                <RemoteImage
                  url={photo.url480!}
                  renew={fresh}
                  alt=""
                  loading="lazy"
                  className="absolute inset-0 size-full object-cover"
                />
                <button
                  type="button"
                  aria-label={`Xem ảnh ${i + 1} trên ${photos.length}`}
                  onClick={(event) => setView({ id: photo.id, opener: event.currentTarget })}
                  className="absolute inset-0 cursor-pointer focus-visible:shadow-[inset_0_0_0_3px_var(--color-primary),inset_0_0_0_5px_white] focus-visible:outline-none"
                />
              </>
            ) : (
              <span className="absolute inset-0 grid place-items-center p-2 text-center text-xs font-semibold text-ink-2">
                {photo.status === 'PROCESSING'
                  ? 'Đang xử lý ảnh'
                  : `Ảnh hỏng: ${PHOTO_ERRORS[photo.error ?? 'PROCESSING_FAILED']}`}
              </span>
            )}
          </li>
        ))}
      </ul>
      {view && (
        <PictureViewer
          swipe
          items={ready.map(viewable)}
          id={view.id}
          renew={fresh}
          onShow={(id) => setView({ ...view, id })}
          onClose={() => setView(undefined)}
          opener={view.opener}
          fallback={() => box.current?.querySelector('button')}
        />
      )}
    </>
  )
}
