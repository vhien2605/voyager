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
  stored = [],
  onRemoveStored,
  label,
  fullText = 'Mỗi tin tối đa 10 ảnh; các ảnh sau không được thêm.',
  progress,
  locked,
  unnumbered,
}: {
  tray: Tray
  onRemove: (key: number) => void
  /** Bỏ mục cuối cùng: tiêu điểm cần chỗ khác để đứng. */
  onEmpty: () => void
  /** Mục bài đã có từ trước, đứng trước các file mới. `url` trống khi chưa có ảnh để hiện. */
  stored?: { id: string; url: string | null; video: boolean }[]
  onRemoveStored?: (id: string) => void
  label?: string
  fullText?: string
  /** Phần trăm đã tải của từng file mới, theo thứ tự. */
  progress?: number[]
  /** Đang gửi: không bỏ được mục nào. */
  locked?: boolean
  /** Chỉ có một ảnh: nút bỏ không đánh số. */
  unnumbered?: boolean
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

  if (!stored.length && !pictures.length && !refused.length && !full) return null
  const video = pictures.some((it) => isVideo(it.file))
  const dropName = (i: number) => (unnumbered ? 'Bỏ ảnh' : `Bỏ ảnh ${i + 1}`)
  const removeButton = (name: string, onClick: () => void) =>
    !locked && (
      <button
        type="button"
        aria-label={name}
        title={name}
        onClick={onClick}
        className={`${REMOVE} absolute -top-1.5 -right-1.5 size-6 bg-white text-ink shadow-card`}
      >
        <span aria-hidden className="material-symbols-outlined scale-75">
          close
        </span>
      </button>
    )
  return (
    <div
      ref={box}
      role="group"
      aria-label={label ?? (video ? 'Video sắp gửi' : 'Ảnh sắp gửi')}
      className="max-h-[30dvh] overflow-y-auto border-t border-line px-3 pt-3"
    >
      {stored.length + pictures.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {stored.map((it, i) => (
            <li
              key={it.id}
              className={cn('relative rounded-2xl bg-canvas', it.video ? 'h-24 w-40' : 'size-16')}
            >
              {it.url ? (
                <img src={it.url} alt="" className="size-full rounded-2xl object-cover" />
              ) : (
                <span
                  aria-hidden
                  className="material-symbols-outlined grid size-full place-items-center text-ink-2"
                >
                  {it.video ? 'movie' : 'image'}
                </span>
              )}
              {it.video && it.url && (
                <span
                  aria-hidden
                  className="material-symbols-outlined pointer-events-none absolute inset-0 grid place-items-center text-white"
                >
                  play_circle
                </span>
              )}
              {removeButton(it.video ? 'Bỏ video' : dropName(i), () => {
                removed.current = i
                onRemoveStored!(it.id)
              })}
            </li>
          ))}
          {pictures.map((it, i) => {
            const clip = isVideo(it.file)
            const at = stored.length + i
            return (
              <li
                key={it.key}
                className={cn('relative rounded-2xl bg-canvas', clip ? 'h-24 w-40' : 'size-16')}
              >
                {clip ? (
                  <LocalVideo file={it.file} url={it.url} width={it.size?.width} />
                ) : (
                  <img src={it.url} alt={it.name} className="size-full rounded-2xl object-cover" />
                )}
                {progress && (
                  <span
                    role="progressbar"
                    aria-label={`Đang tải ${it.name}`}
                    aria-valuenow={progress[i]}
                    className="absolute inset-x-1 bottom-1 rounded-full bg-ink/70 text-center text-xs font-bold text-white"
                  >
                    {progress[i]}%
                  </span>
                )}
                {removeButton(clip ? 'Bỏ video' : dropName(at), () => remove(it.key, at))}
              </li>
            )
          })}
        </ul>
      )}
      {full && (
        <p role="status" className="mt-2 text-xs text-ink-2">
          {fullText}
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
                onClick={() => remove(it.key, stored.length + pictures.length + i)}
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
