import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { NotificationPicture, NotificationSentence } from '@/components/social/NotificationContent'
import { useNotifications } from '@/hooks/useNotifications'
import { useOpenNotification } from '@/hooks/useOpenNotification'
import type { NotificationItem } from '@/types/api'
import { notificationTarget } from '@/utils/notificationTarget'

const LIFETIME = 5_000

function Notice({ item, onDone }: { item: NotificationItem; onDone: () => void }) {
  const open = useOpenNotification()
  // Đang trỏ chuột hay bàn phím vào thì chưa tắt.
  const [hovered, setHovered] = useState(false)
  const [focused, setFocused] = useState(false)
  const held = hovered || focused

  useEffect(() => {
    if (held) return
    const timer = setTimeout(onDone, LIFETIME)
    return () => clearTimeout(timer)
  }, [held, onDone])

  return (
    <div
      role="status"
      onPointerEnter={() => setHovered(true)}
      onPointerLeave={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={(event) =>
        setFocused(event.currentTarget.contains(event.relatedTarget as Node | null))
      }
      className="pointer-events-auto flex items-start gap-1 rounded-3xl border border-line bg-white p-2 shadow-card"
    >
      <Link
        to={notificationTarget(item)}
        onClick={() => {
          open(item)
          onDone()
        }}
        className="flex min-w-0 flex-1 items-center gap-3 rounded-2xl p-1 hover:bg-canvas focus-visible:shadow-focus"
      >
        <NotificationPicture item={item} />
        <span className="min-w-0 text-sm break-words">
          <NotificationSentence item={item} />
        </span>
      </Link>
      <button
        type="button"
        aria-label="Đóng thông báo"
        onClick={onDone}
        className="grid size-8 shrink-0 place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus"
      >
        <span aria-hidden className="material-symbols-outlined">
          close
        </span>
      </button>
    </div>
  )
}

/** Thông báo ngắn ở góc dưới trái khi có thông báo mới. */
export function NotificationNotice() {
  const { notice, dismissNotice } = useNotifications()
  // Vùng aria-live luôn có sẵn để trình đọc màn hình đọc được nội dung chèn vào.
  return (
    <div
      aria-live="polite"
      className="pointer-events-none fixed right-4 bottom-4 left-4 z-50 sm:right-auto sm:w-90"
    >
      {notice && <Notice key={notice.key} item={notice.item} onDone={dismissNotice} />}
    </div>
  )
}
