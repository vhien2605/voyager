import { useRef, useState } from 'react'
import { PictureViewer } from '@/components/chat/PictureViewer'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { DurationBadge, PlaySign, VideoPlayer } from '@/components/chat/VideoPlayer'
import type { ApiError } from '@/types/api'
import type { PostFile } from '@/types/post'
import { cn } from '@/utils/cn'
import { durationWords } from '@/utils/video'

const REASONS: Record<string, string> = {
  INVALID_FILE: 'Không đọc được file này',
  TOO_MANY_PIXELS: 'Quá 52 triệu điểm ảnh',
  TOO_LONG: 'Video dài hơn 3 phút',
}
/** Số ô nhiều nhất; phần còn lại nằm sau "+N" ở ô cuối. */
const CELLS = 5
/** Câu báo khi bỏ mục hỏng không được, theo mã trả về. */
const DROP_FAILED = {
  post: {
    400: 'Bỏ mục này thì bài không còn gì. Hãy sửa bài để thêm chữ, hoặc xoá bài.',
    409: 'Bài vừa được sửa ở nơi khác. Xem lại rồi bỏ mục này.',
  },
  comment: {
    400: 'Bỏ ảnh này thì không còn gì. Hãy viết thêm chữ hoặc xoá bình luận.',
    409: 'Bình luận vừa được sửa ở nơi khác. Xem lại rồi bỏ mục này.',
  },
}
/** Một mục giữ hình của nó, trong khoảng từ 4:5 tới 1,91:1. */
const shape = ({ width, height }: PostFile) =>
  width && height ? Math.min(1.91, Math.max(0.8, width / height)) : 4 / 3

/** Bề rộng của ô thứ `i` trong `n` ô, trên lưới 6 cột: 6 là cả hàng. */
function span(i: number, n: number) {
  if (n === 1 || (i === 0 && (n === 3 || n === 4))) return 6
  if (n < 4 || (n === 5 && i < 2)) return 3
  return 2
}
const SPANS: Record<number, string> = { 6: 'col-span-6', 3: 'col-span-3', 2: 'col-span-2' }

/** Ảnh, video của một bài hay một bình luận, đúng thứ tự người viết chọn. */
export function PostMedia({
  items,
  size = 'post',
  renew,
  onDrop,
}: {
  items: PostFile[]
  size?: 'post' | 'comment'
  /** Lấy lại bài hay bình luận để có link mới; rỗng khi không lấy được. */
  renew: () => Promise<{ attachments: PostFile[] } | undefined>
  /** Chỉ người viết bỏ được mục hỏng. */
  onDrop?: (id: string) => Promise<void>
}) {
  const shown = items.filter((it) => it.status !== 'FAILED')
  const failed = items.filter((it) => it.status === 'FAILED')
  const ready = shown.filter((it) => it.status === 'READY')
  const cells = shown.slice(0, CELLS)
  const more = shown.length - cells.length

  const [view, setView] = useState<{ id: string; opener: HTMLElement }>()
  if (view && !ready.some((it) => it.id === view.id)) setView(undefined)
  const [dropping, setDropping] = useState(false)
  const [error, setError] = useState<string>()
  const box = useRef<HTMLDivElement>(null)

  if (!items.length) return null

  const drop = async (id: string) => {
    setDropping(true)
    setError(undefined)
    try {
      await onDrop!(id)
    } catch (failure) {
      const { status } = failure as ApiError
      const known: Record<number, string> = DROP_FAILED[size]
      setError(known[status] ?? 'Chưa bỏ được mục này. Vui lòng thử lại.')
    }
    setDropping(false)
  }

  const cell = (file: PostFile, i: number) => {
    const video = file.kind === 'VIDEO'
    const noun = video ? 'video' : 'ảnh'
    const width = span(i, cells.length)
    const hidden = i === CELLS - 1 ? more : 0
    const single = shown.length === 1
    const name = [
      `Xem ${noun}${single ? '' : ` ${i + 1} trên ${shown.length}`}`,
      video && durationWords(file.durationMs ?? 0),
      hidden && `còn ${hidden} mục nữa`,
    ]
      .filter(Boolean)
      .join(', ')
    // Ô từ nửa hàng trở lên dùng cỡ 1080, ô nhỏ và ảnh của bình luận dùng 480.
    const picture = video || size === 'comment' || width === 2 ? file.small : file.medium
    return (
      <div
        key={file.id}
        data-cell
        // Hình của ô biết trước khi ảnh tải xong, nên trang không nhảy.
        style={{ aspectRatio: single ? `${shape(file)} / 1` : width === 6 ? '16 / 9' : '1 / 1' }}
        className={cn('relative overflow-hidden bg-canvas', SPANS[width])}
      >
        {file.status === 'PROCESSING' ? (
          <span className="absolute inset-0 grid place-items-center p-2 text-center">
            <span className="rounded-full bg-white/90 px-3 py-1 text-xs font-semibold text-ink-2 shadow-soft">
              Đang xử lý {noun}
            </span>
          </span>
        ) : video && single ? (
          <VideoPlayer attachment={file} renew={renew} />
        ) : (
          <>
            <RemoteImage
              url={(picture ?? file.small)!}
              renew={renew}
              alt=""
              loading="lazy"
              width={file.width ?? undefined}
              height={file.height ?? undefined}
              className="absolute inset-0 size-full object-cover"
            />
            {video && (
              <>
                <PlaySign className="pointer-events-none absolute inset-0 m-auto size-12" />
                <DurationBadge ms={file.durationMs ?? 0} />
              </>
            )}
            {hidden > 0 && (
              <span
                aria-hidden
                className="pointer-events-none absolute inset-0 grid place-items-center bg-ink/55 font-display text-2xl font-bold text-white"
              >
                +{hidden}
              </span>
            )}
            <button
              type="button"
              aria-label={name}
              onClick={(event) => setView({ id: file.id, opener: event.currentTarget })}
              className="absolute inset-0 cursor-pointer focus-visible:shadow-[inset_0_0_0_3px_var(--color-primary),inset_0_0_0_5px_white] focus-visible:outline-none"
            />
          </>
        )}
      </div>
    )
  }

  return (
    <div ref={box} className={cn(size === 'post' ? 'mt-3' : 'mt-2 w-60 max-w-full')}>
      {cells.length > 0 && (
        <div className="grid grid-cols-6 gap-1 overflow-hidden rounded-2xl">{cells.map(cell)}</div>
      )}
      {failed.length > 0 && (
        <ul className="mt-2 flex flex-col gap-1">
          {failed.map((it) => (
            <li
              key={it.id}
              className="flex flex-wrap items-center justify-between gap-2 rounded-2xl bg-canvas px-3 py-2 text-sm"
            >
              <span className="text-danger">
                {it.kind === 'VIDEO' ? 'Một video' : 'Một ảnh'} không đăng được:{' '}
                {REASONS[it.error ?? ''] ?? 'Chưa xử lý được'}
              </span>
              {onDrop && (
                <button
                  type="button"
                  aria-disabled={dropping}
                  onClick={() => !dropping && void drop(it.id)}
                  className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none aria-disabled:opacity-40"
                >
                  Bỏ mục này
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {error && (
        <p role="alert" className="mt-1 text-sm text-danger">
          {error}
        </p>
      )}
      {view && (
        <PictureViewer
          swipe
          items={ready}
          id={view.id}
          renew={renew}
          onShow={(id) => setView({ ...view, id })}
          onClose={() => setView(undefined)}
          opener={view.opener}
          fallback={() => box.current?.querySelector('button')}
        />
      )}
    </div>
  )
}
