import { useEffect, useState } from 'react'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { VideoCell } from '@/components/chat/VideoCell'
import type { LocalPicture } from '@/contexts/chatStore'
import { useChatStore } from '@/hooks/useChatStore'
import type { Attachment } from '@/types/api'
import { cn } from '@/utils/cn'
import { isVideo } from '@/utils/video'

const REASONS = {
  INVALID_FILE: 'Không đọc được ảnh này',
  TOO_MANY_PIXELS: 'Ảnh có quá nhiều điểm ảnh',
  TOO_LONG: 'Chưa xử lý được ảnh',
  PROCESSING_FAILED: 'Chưa xử lý được ảnh',
}

const VIEW =
  'absolute inset-0 cursor-pointer rounded-2xl focus-visible:shadow-[inset_0_0_0_3px_var(--color-primary),inset_0_0_0_5px_white] focus-visible:outline-none'

interface CellProps {
  attachment?: Attachment
  /** Ảnh của tin chưa lưu xong. */
  sending?: LocalPicture
  single: boolean
  label: string
  tabIndex: number
  renew: () => Promise<unknown>
  onOpen?: (opener: HTMLElement) => void
}

/** Một ô ảnh. Ảnh trên máy đứng cho tới khi ảnh từ CDN tải xong đè lên nó. */
function Cell({ attachment, sending, single, label, tabIndex, renew, onOpen }: CellProps) {
  const store = useChatStore()
  // Ảnh trên máy được thả trong kho, không qua state của React: tăng để vẽ lại.
  const [, setSwapped] = useState(0)
  // Ảnh trên máy đứng thay cho tới khi ảnh từ CDN tải xong.
  const local = attachment ? store.local(attachment.id) : sending
  const failed = attachment?.status === 'FAILED'
  const url = attachment?.status === 'READY' ? attachment.small : null
  const shownLocal = failed ? undefined : local
  const width = attachment?.width ?? local?.width
  const height = attachment?.height ?? local?.height

  useEffect(() => {
    if (failed) store.release(attachment.id)
  }, [failed, attachment?.id, store])

  return (
    <div
      data-frame
      // Khung giữ sẵn đúng cỡ: ảnh tới không đẩy gì.
      style={single ? { aspectRatio: width && height ? `${width} / ${height}` : '4 / 3' } : {}}
      className={cn(
        'relative w-full overflow-hidden bg-canvas',
        single ? 'rounded-[1.125rem]' : 'aspect-square',
      )}
    >
      {shownLocal && (
        <img
          data-picture
          src={shownLocal.url}
          alt=""
          width={shownLocal.width}
          height={shownLocal.height}
          className="size-full object-cover"
        />
      )}
      {url && (
        <RemoteImage
          url={url}
          renew={renew}
          hidden={!!shownLocal}
          tabIndex={tabIndex}
          onLoaded={() => {
            store.release(attachment!.id)
            setSwapped((it) => it + 1)
          }}
          alt=""
          loading="lazy"
          width={width}
          height={height}
          className="size-full object-cover"
        />
      )}
      {url && onOpen && (
        <button
          type="button"
          aria-label={label}
          tabIndex={tabIndex}
          onClick={(event) => onOpen(event.currentTarget)}
          className={VIEW}
        />
      )}
      {failed && (
        <span className="absolute inset-0 grid place-items-center p-1 text-center text-xs text-ink-2">
          {REASONS[attachment.error ?? 'PROCESSING_FAILED']}
        </span>
      )}
      {!url && !failed && attachment && (
        <span
          className={cn('absolute inset-0 grid place-items-center', !shownLocal && 'text-ink-2')}
        >
          <span className="sr-only">Ảnh đang được xử lý</span>
          {!shownLocal && (
            <span aria-hidden className="material-symbols-outlined">
              image
            </span>
          )}
        </span>
      )}
    </div>
  )
}

/** Ảnh của một tin: một ảnh giữ tỉ lệ, từ hai ảnh là lưới ô vuông 2 hoặc 3 cột. */
export function MessagePictures({
  conversationId,
  seq,
  attachments,
  sending,
  tabIndex,
  onOpen,
}: {
  conversationId: string
  seq?: number
  /** Của tin đã lưu. */
  attachments?: Attachment[]
  /** Của tin chưa lưu xong. */
  sending?: LocalPicture[]
  tabIndex: number
  onOpen: (seq: number, id: string, opener: HTMLElement) => void
}) {
  const store = useChatStore()
  const count = attachments?.length || sending?.length || 0
  const single = count === 1
  const first = attachments?.[0] ?? sending?.[0]
  const ratio = first?.width && first.height ? first.width / first.height : 4 / 3
  const video = attachments?.length
    ? attachments[0].kind === 'VIDEO'
    : !!sending?.length && isVideo(sending[0].file)
  return (
    <div
      data-pictures={count}
      // Một ảnh: rộng tối đa 20rem, cao tối đa 24rem.
      style={{ width: single ? `min(20rem, ${24 * ratio}rem)` : '20rem' }}
      className={cn(
        // Cả lưới bo như một khối, ảnh hở nhau một khe mảnh.
        'order-[-1] grid max-w-full gap-0.5',
        !single && 'overflow-hidden rounded-[1.125rem] *:last:rounded-br-[1.125rem]',
        !single && (count === 2 || count === 4 ? 'grid-cols-2' : 'grid-cols-3'),
      )}
    >
      {video && (
        <VideoCell
          attachment={attachments?.[0]}
          sending={sending?.[0]}
          tabIndex={tabIndex}
          renew={() => store.freshen(conversationId, seq!)}
        />
      )}
      {Array.from({ length: video ? 0 : count }, (_, i) => {
        const attachment = attachments?.[i]
        return (
          <Cell
            key={i}
            attachment={attachment}
            sending={sending?.[i]}
            single={single}
            label={single ? 'Xem ảnh' : `Xem ảnh ${i + 1} trên ${count}`}
            tabIndex={tabIndex}
            renew={() => store.freshen(conversationId, seq!)}
            onOpen={attachment && ((opener) => onOpen(seq!, attachment.id, opener))}
          />
        )
      })}
    </div>
  )
}
