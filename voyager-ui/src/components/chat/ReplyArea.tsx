import {
  memo,
  useCallback,
  useEffect,
  useImperativeHandle,
  useRef,
  useState,
  type RefObject,
} from 'react'
import { Link } from 'react-router'
import { Composer } from '@/components/chat/Composer'
import { PictureTray } from '@/components/chat/PictureTray'
import { PATHS } from '@/constants/paths'
import type { LocalPicture } from '@/contexts/chatStore'
import { useTray } from '@/hooks/useTray'

/** Ô soạn hoặc câu báo đang khoá. Chữ đang gõ và khay ảnh nằm ở đây: khoá rồi mở không làm mất,
 *  và gõ phím không vẽ lại danh sách tin. */
export const ReplyArea = memo(function ReplyArea({
  canSend,
  blockedByMe,
  onSend,
  inputRef,
  replyName,
  replyText,
  onCancelReply,
  filesRef,
}: {
  canSend: boolean
  blockedByMe: boolean
  onSend: (text: string, pictures?: LocalPicture[]) => void
  /** Chỗ để khung chat đưa file kéo vào tới khay. */
  filesRef: RefObject<((files: File[]) => void) | null>
  inputRef: RefObject<HTMLTextAreaElement | null>
  /** Đang trả lời ai ("chính mình" với tin của mình); không có là tin thường. */
  replyName?: string
  replyText?: string
  onCancelReply: () => void
}) {
  const [draft, setDraft] = useState('')
  const { tray, checking, add, remove, take } = useTray()
  useImperativeHandle(filesRef, () => add, [add])
  const focusInput = useCallback(() => inputRef.current?.focus(), [inputRef])
  const send = (text: string) => {
    if (tray.pictures.length) onSend(text, take())
    else {
      // File không nhận đã báo xong thì đi cùng tin vừa gửi.
      if (tray.refused.length || tray.full) take()
      onSend(text)
    }
  }
  const opened = useRef(false)
  useEffect(() => {
    if (canSend) opened.current = true
  }, [canSend])
  // Ô soạn đang giữ tiêu điểm mà bị thay bằng câu báo khoá thì tiêu điểm chuyển sang câu đó.
  // Cuộc đã khoá từ lúc mở thì không giành tiêu điểm.
  const lockNotice = useCallback((node: HTMLDivElement | null) => {
    if (node && opened.current && document.activeElement === document.body) node.focus()
  }, [])

  if (canSend) {
    return (
      <>
        {replyName && (
          <div
            role="group"
            aria-label={`Đang trả lời ${replyName}`}
            className="flex items-center gap-2 border-t border-line px-3 pt-2"
          >
            <div className="min-w-0 flex-1 border-l-4 border-primary pl-3 text-sm">
              <p className="truncate font-bold">
                Đang trả lời <bdi>{replyName}</bdi>
              </p>
              <p dir="auto" className="truncate text-ink-2">
                {replyText}
              </p>
            </div>
            <button
              type="button"
              aria-label="Bỏ trả lời"
              onClick={onCancelReply}
              className="grid size-8 shrink-0 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
            >
              <span aria-hidden className="material-symbols-outlined">
                close
              </span>
            </button>
          </div>
        )}
        <PictureTray tray={tray} onRemove={remove} onEmpty={focusInput} />
        <Composer
          pictures={tray.pictures.length}
          checking={checking}
          onFiles={add}
          value={draft}
          onChange={setDraft}
          onSend={send}
          onEscape={replyName ? onCancelReply : undefined}
          inputRef={inputRef}
        />
      </>
    )
  }
  return (
    <div
      ref={lockNotice}
      tabIndex={-1}
      className="border-t border-line bg-canvas p-4 text-center text-sm focus-visible:shadow-[inset_0_0_0_2px_var(--color-primary)] focus-visible:outline-none"
    >
      <p className="font-semibold">Bạn không thể gửi tin nhắn trong cuộc trò chuyện này.</p>
      {blockedByMe && (
        <p className="mt-1 text-ink-2">
          Bạn đang chặn người này.{' '}
          <Link to={PATHS.blocked} className="font-semibold text-primary underline">
            Danh sách đã chặn
          </Link>
        </p>
      )}
    </div>
  )
})
