import { memo, useLayoutEffect, useRef } from 'react'
import { LocalVideo } from '@/components/chat/LocalVideo'
import type { Tray } from '@/hooks/useTray'
import { cn } from '@/utils/cn'
import { isVideo } from '@/utils/video'

const REMOVE =
  'grid cursor-pointer place-items-center rounded-full focus-visible:shadow-focus focus-visible:outline-none'

/** Khay ảnh sắp gửi ở trên ô soạn: ô vuông theo thứ tự gửi, dưới là các file không nhận. */
export const PictureTray = memo(function PictureTray({
  tray: { pictures, refused, full },
  onRemove,
  onEmpty,
}: {
  tray: Tray
  onRemove: (key: number) => void
  /** Bỏ mục cuối cùng: tiêu điểm cần chỗ khác để đứng. */
  onEmpty: () => void
}) {
  const box = useRef<HTMLDivElement>(null)
  const removed = useRef<number>(undefined)

  // Nút vừa bấm đã mất: đứng ở nút cùng chỗ, không còn thì nút trước, rồi tới ô soạn.
  useLayoutEffect(() => {
    const index = removed.current
    if (index === undefined) return
    removed.current = undefined
    const left = box.current?.querySelectorAll<HTMLElement>('button')
    const next = left?.[index] ?? left?.[index - 1]
    if (next) next.focus()
    else onEmpty()
  })

  const remove = (key: number, index: number) => {
    removed.current = index
    onRemove(key)
  }

  if (!pictures.length && !refused.length && !full) return null
  const video = pictures.some((it) => isVideo(it.file))
  return (
    <div
      ref={box}
      role="group"
      aria-label={video ? 'Video sắp gửi' : 'Ảnh sắp gửi'}
      className="max-h-[30dvh] overflow-y-auto border-t border-line px-3 pt-3"
    >
      {pictures.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {pictures.map((it, i) => (
            <li
              key={it.key}
              className={cn('relative rounded-2xl bg-canvas', video ? 'h-24 w-40' : 'size-16')}
            >
              {video ? (
                <LocalVideo file={it.file} url={it.url} width={it.size?.width} />
              ) : (
                <img src={it.url} alt={it.name} className="size-full rounded-2xl object-cover" />
              )}
              <button
                type="button"
                aria-label={video ? 'Bỏ video' : `Bỏ ảnh ${i + 1}`}
                title={video ? 'Bỏ video' : `Bỏ ảnh ${i + 1}`}
                onClick={() => remove(it.key, i)}
                className={`${REMOVE} absolute -top-1.5 -right-1.5 size-6 bg-white text-ink shadow-card`}
              >
                <span aria-hidden className="material-symbols-outlined scale-75">
                  close
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {full && (
        <p role="status" className="mt-2 text-xs text-ink-2">
          Mỗi tin tối đa 10 ảnh; các ảnh sau không được thêm.
        </p>
      )}
      {refused.length > 0 && (
        <ul role="alert" className="mt-2 text-xs text-danger">
          {refused.map((it, i) => (
            <li key={it.key} className="flex items-center gap-2">
              <span className="min-w-0 wrap-anywhere">
                <bdi>{it.name}</bdi>: {it.reason}
              </span>
              <button
                type="button"
                aria-label={`Bỏ tệp ${it.name}`}
                onClick={() => remove(it.key, pictures.length + i)}
                className={`${REMOVE} size-6 shrink-0 hover:bg-canvas`}
              >
                <span aria-hidden className="material-symbols-outlined scale-75">
                  close
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
})
