import { useRef, useState, type SyntheticEvent } from 'react'
import { flushSync } from 'react-dom'
import { RemoteImage } from '@/components/chat/RemoteImage'
import type { Attachment } from '@/types/api'
import { cn } from '@/utils/cn'
import { durationText, durationWords } from '@/utils/video'

const FILL = 'absolute inset-0 size-full object-contain'

/** Phần của một mục mà trình phát và hộp xem cần: tin nhắn, bài, bình luận đều có. */
export type Viewable = Pick<
  Attachment,
  'id' | 'kind' | 'width' | 'height' | 'durationMs' | 'small' | 'large'
>
/** Lấy lại chỗ chứa file để có link mới. */
export type Renew = () => Promise<{ attachments: Pick<Attachment, 'id' | 'large'>[] } | undefined>

export const PlaySign = ({ className }: { className?: string }) => (
  <span
    aria-hidden
    className={cn('grid place-items-center rounded-full bg-ink/70 text-white', className)}
  >
    <span className="material-symbols-outlined">play_arrow</span>
  </span>
)

export const DurationBadge = ({ ms }: { ms: number }) => (
  <span
    aria-hidden
    className="pointer-events-none absolute right-2 bottom-2 rounded-full bg-ink/70 px-2 text-xs font-bold text-white"
  >
    {durationText(ms)}
  </span>
)

/** Một video đã xử lý xong, lấp đầy khung chứa: ảnh bìa và nút phát, bấm rồi mới tạo `<video>`.
 *  Link hỏng khi đang xem thì lấy lại tin một lần rồi đi tiếp đúng giây đó. */
export function VideoPlayer({
  attachment,
  renew,
  tabIndex,
  hidePoster,
  onPoster,
}: {
  attachment: Viewable
  renew: Renew
  tabIndex?: number
  /** Ảnh bìa đang tải ngầm dưới ảnh trên máy. */
  hidePoster?: boolean
  onPoster?: () => void
}) {
  // Link của trình phát chỉ đổi khi hỏng: link mới đi theo tin không đụng video đang chạy.
  const [src, setSrc] = useState<string>()
  const [failed, setFailed] = useState(false)
  const player = useRef<HTMLVideoElement>(null)
  const memo = useRef({ at: 0, playing: false, restoring: false, tried: false })
  const duration = attachment.durationMs ?? 0

  const play = () => void player.current?.play()?.catch(() => {})

  // Safari chỉ cho phát có tiếng ngay trong lượt bấm: phải có `<video>` trước khi gọi `play`.
  const start = () => {
    flushSync(() => setSrc(attachment.large!))
    memo.current.playing = true
    player.current!.focus()
    play()
  }

  const recover = async () => {
    memo.current.tried = memo.current.restoring = true
    const found = await renew()
    const next = found?.attachments.find((it) => it.id === attachment.id)?.large
    if (!next || !player.current) return setFailed(true)
    flushSync(() => setSrc(next))
    player.current.load()
  }

  const error = () => {
    if (memo.current.tried) setFailed(true)
    else void recover()
  }

  const moved = (event: SyntheticEvent<HTMLVideoElement>) => {
    if (!memo.current.restoring) memo.current.at = event.currentTarget.currentTime
  }

  return (
    <>
      {src === undefined ? (
        <>
          <RemoteImage
            url={attachment.small!}
            renew={renew}
            hidden={hidePoster}
            tabIndex={tabIndex}
            onLoaded={onPoster}
            alt=""
            loading="lazy"
            width={attachment.width ?? undefined}
            height={attachment.height ?? undefined}
            className={FILL}
          />
          <button
            type="button"
            aria-label={`Phát video, ${durationWords(duration)}`}
            tabIndex={tabIndex}
            onClick={start}
            className="absolute inset-0 grid cursor-pointer place-items-center rounded-2xl focus-visible:shadow-[inset_0_0_0_3px_var(--color-primary),inset_0_0_0_5px_white] focus-visible:outline-none"
          >
            <PlaySign className="size-14" />
          </button>
          <DurationBadge ms={duration} />
        </>
      ) : (
        <video
          ref={player}
          data-player
          src={src}
          poster={attachment.small ?? undefined}
          controls
          playsInline
          tabIndex={tabIndex ?? 0}
          className={cn(FILL, 'bg-ink focus-visible:shadow-focus focus-visible:outline-none')}
          onPlay={(event) => {
            memo.current.playing = true
            // Mỗi lúc chỉ một video phát.
            document.querySelectorAll<HTMLVideoElement>('video[data-player]').forEach((other) => {
              if (other !== event.currentTarget) other.pause()
            })
          }}
          onPause={() => {
            if (!memo.current.restoring) memo.current.playing = false
          }}
          onTimeUpdate={moved}
          onSeeking={moved}
          onLoadedMetadata={(event) => {
            if (!memo.current.restoring) return
            memo.current.restoring = false
            event.currentTarget.currentTime = memo.current.at
            if (memo.current.playing) play()
          }}
          // Chạy được rồi thì lần hỏng sau lại được xin link mới một lần.
          onCanPlay={() => void (memo.current.tried = false)}
          onError={error}
        />
      )}
      {failed && (
        <span className="absolute inset-0 z-10 flex flex-col items-center justify-center gap-1 rounded-2xl bg-canvas p-1 text-center text-xs text-ink">
          <span>Chưa phát được video</span>
          <button
            type="button"
            tabIndex={tabIndex}
            onClick={() => {
              setFailed(false)
              player.current?.focus()
              void recover()
            }}
            className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
          >
            Thử lại
          </button>
        </span>
      )}
    </>
  )
}
