import { useLayoutEffect, useRef, type KeyboardEvent, type TouchEvent } from 'react'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { VideoPlayer, type Renew, type Viewable } from '@/components/chat/VideoPlayer'
import { messageTime } from '@/utils/chat'

/** Vuốt ngang xa chừng này (px của ngón tay) thì sang mục khác. */
const SWIPE = 50

const BUTTON =
  'grid size-10 shrink-0 cursor-pointer place-items-center rounded-full text-white hover:bg-white/15 focus-visible:shadow-focus focus-visible:outline-none aria-disabled:cursor-default aria-disabled:opacity-30'

/** Xem ảnh lớn, phủ cả trang. Có mặt là mở. */
export function PictureViewer({
  items,
  id,
  sender,
  sentAt,
  renew,
  onShow,
  onClose,
  onJump,
  opener,
  fallback,
  swipe,
}: {
  items: Viewable[]
  /** Ảnh đang xem, phải có trong `items`. */
  id: string
  sender?: string
  sentAt?: string
  renew: Renew
  onShow: (id: string) => void
  onClose: () => void
  onJump?: () => void
  /** Ảnh đã bấm: đóng thì tiêu điểm về đó. */
  opener: HTMLElement
  /** Khi ảnh đã bấm không còn. */
  fallback: () => HTMLElement | null | undefined
  /** Vuốt ngang để sang mục khác. */
  swipe?: boolean
}) {
  const box = useRef<HTMLDialogElement>(null)
  const at = items.findIndex((it) => it.id === id)
  const shown = items[at]
  const back = useRef({ opener, fallback })

  useLayoutEffect(() => {
    const dialog = box.current!
    const { opener, fallback } = back.current
    dialog.showModal()
    dialog.querySelector<HTMLElement>('[data-safe]')?.focus()
    return () => {
      dialog.close()
      opener.focus()
      // Tin vừa thu hồi: ảnh đã bấm bị gỡ cùng lượt vẽ, có khi sau hộp này.
      queueMicrotask(() => {
        if (document.activeElement === document.body) fallback()?.focus()
      })
    }
  }, [])

  const move = (step: number) => {
    const next = items[at + step]
    if (next) onShow(next.id)
  }
  const video = shown?.kind === 'VIDEO'
  const mixed = items.some((it) => it.kind === 'VIDEO')

  const key = (event: KeyboardEvent) => {
    // Video đang giữ tiêu điểm thì phím mũi tên là của nó.
    if ((event.target as Element).tagName === 'VIDEO') return
    if (event.key === 'ArrowLeft') move(-1)
    else if (event.key === 'ArrowRight') move(1)
    else return
    event.preventDefault()
  }

  const touched = useRef<{ x: number; y: number }>(undefined)
  const touchStart = (event: TouchEvent) => {
    const finger = event.touches[0]
    // Hai ngón là phóng to; trên video thì vuốt là tua.
    const free = event.touches.length === 1 && (event.target as Element).tagName !== 'VIDEO'
    touched.current = free ? { x: finger.clientX, y: finger.clientY } : undefined
  }
  const touchEnd = (event: TouchEvent) => {
    const from = touched.current
    if (!from) return
    const { clientX, clientY } = event.changedTouches[0]
    const across = clientX - from.x
    if (Math.abs(across) > SWIPE && Math.abs(across) > Math.abs(clientY - from.y)) {
      move(across < 0 ? 1 : -1)
    }
  }

  const arrow = (step: number, label: string, icon: string) =>
    items.length > 1 && (
      <button
        type="button"
        aria-label={label}
        title={label}
        aria-disabled={!items[at + step]}
        onClick={() => move(step)}
        className={BUTTON}
      >
        <span aria-hidden className="material-symbols-outlined">
          {icon}
        </span>
      </button>
    )

  return (
    <dialog
      ref={box}
      aria-label={video ? 'Xem video' : 'Xem ảnh'}
      onKeyDown={key}
      onTouchStart={swipe ? touchStart : undefined}
      onTouchEnd={swipe ? touchEnd : undefined}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      // Trình duyệt tự đóng (Esc lần hai). Sự kiện của lần đóng rồi mở lại thì bỏ qua.
      onClose={(event) => !event.currentTarget.open && onClose()}
      className="m-0 h-dvh max-h-none w-dvw max-w-none bg-ink p-0 text-white backdrop:bg-ink"
    >
      <div className="flex h-full flex-col gap-2 p-2 md:p-4">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <p className="min-w-0 flex-1 text-sm">
            <span className="font-bold">
              {at + 1} trên {items.length}
            </span>
            {sender && sentAt && (
              <span className="block truncate">
                <bdi>{sender}</bdi> · <time dateTime={sentAt}>{messageTime(sentAt)}</time>
              </span>
            )}
          </p>
          {onJump && (
            <button
              type="button"
              onClick={onJump}
              className="cursor-pointer rounded-full px-3 py-2 text-sm font-bold hover:bg-white/15 focus-visible:shadow-focus focus-visible:outline-none"
            >
              Tới tin nhắn
            </button>
          )}
          <button
            type="button"
            data-safe
            aria-label="Đóng"
            title="Đóng"
            onClick={onClose}
            className={BUTTON}
          >
            <span aria-hidden className="material-symbols-outlined">
              close
            </span>
          </button>
        </div>
        <div className="flex min-h-0 flex-1 items-center gap-1">
          {arrow(-1, mixed ? 'Trước' : 'Ảnh trước', 'chevron_left')}
          <div className="relative h-full min-w-0 flex-1">
            {video && <VideoPlayer key={shown.id} attachment={shown} renew={renew} />}
            {!video && shown?.large && (
              <RemoteImage
                key={shown.id}
                url={shown.large}
                renew={renew}
                alt={`Ảnh ${at + 1} trên ${items.length}`}
                className="size-full object-contain"
              />
            )}
          </div>
          {arrow(1, mixed ? 'Sau' : 'Ảnh sau', 'chevron_right')}
        </div>
      </div>
    </dialog>
  )
}
