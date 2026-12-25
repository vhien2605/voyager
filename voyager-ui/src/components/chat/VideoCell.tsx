import { useEffect, useState } from 'react'
import { LocalVideo } from '@/components/chat/LocalVideo'
import { VideoPlayer } from '@/components/chat/VideoPlayer'
import type { LocalPicture } from '@/contexts/chatStore'
import { useChatStore } from '@/hooks/useChatStore'
import type { Attachment, ChatMessage } from '@/types/api'

const REASONS: Record<string, string> = {
  INVALID_FILE: 'Không đọc được video này',
  TOO_LONG: 'Video dài hơn 3 phút',
}

/** Video của một tin. File trên máy đứng cho tới khi ảnh bìa từ CDN tải xong. */
export function VideoCell({
  attachment,
  sending,
  tabIndex,
  renew,
}: {
  attachment?: Attachment
  /** Video của tin chưa lưu xong. */
  sending?: LocalPicture
  tabIndex: number
  renew: () => Promise<ChatMessage | undefined>
}) {
  const store = useChatStore()
  // File trên máy được thả trong kho, không qua state của React: tăng để vẽ lại.
  const [, setSwapped] = useState(0)
  const local = attachment ? store.local(attachment.id) : sending
  const failed = attachment?.status === 'FAILED'
  const ready = attachment?.status === 'READY'
  const shownLocal = failed ? undefined : local
  const width = attachment?.width ?? local?.width
  const height = attachment?.height ?? local?.height

  useEffect(() => {
    if (failed) store.release(attachment.id)
  }, [failed, attachment?.id, store])

  return (
    <div
      data-frame
      style={{ aspectRatio: width && height ? `${width} / ${height}` : '16 / 9' }}
      className="relative w-full overflow-hidden rounded-2xl bg-canvas"
    >
      {shownLocal && (
        <LocalVideo file={shownLocal.file} url={shownLocal.url} width={shownLocal.width} />
      )}
      {ready && (
        <VideoPlayer
          attachment={attachment}
          renew={renew}
          tabIndex={tabIndex}
          hidePoster={!!shownLocal}
          onPoster={() => {
            store.release(attachment.id)
            setSwapped((it) => it + 1)
          }}
        />
      )}
      {failed && (
        <span className="absolute inset-0 grid place-items-center p-1 text-center text-xs text-ink-2">
          {REASONS[attachment.error ?? ''] ?? 'Chưa xử lý được video'}
        </span>
      )}
      {attachment?.status === 'PROCESSING' && (
        <span className="absolute inset-0 grid place-items-center p-2">
          <span className="rounded-full bg-white/90 px-3 py-1 text-xs font-semibold text-ink-2 shadow-soft">
            Đang xử lý video
          </span>
        </span>
      )}
    </div>
  )
}
