import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { NotificationPicture, NotificationSentence } from '@/components/social/NotificationContent'
import { useNotifications } from '@/hooks/useNotifications'
import { useOpenNotification } from '@/hooks/useOpenNotification'
import { notificationService } from '@/services/notificationService'
import type { NotificationItem } from '@/types/api'
import { cn } from '@/utils/cn'
import { notificationTarget } from '@/utils/notificationTarget'
import { timeAgo } from '@/utils/timeAgo'

/** Danh sách trong chuông và ở trang Thông báo; tự tải lại khi chuông đổi. */
export function NotificationList({ onOpen }: { onOpen?: () => void }) {
  const { revision, refresh } = useNotifications()
  const [items, setItems] = useState<NotificationItem[]>()
  const [cursor, setCursor] = useState<number | null>(null)
  const [failed, setFailed] = useState(false)
  const markRead = useOpenNotification()

  useEffect(() => {
    let active = true
    notificationService.getPage().then(
      (page) => {
        if (!active) return
        setFailed(false)
        setItems(page.items)
        setCursor(page.nextCursor)
      },
      () => active && setFailed(true),
    )
    return () => {
      active = false
    }
  }, [revision])

  const more = async () => {
    try {
      const page = await notificationService.getPage(cursor ?? undefined)
      setItems((shown = []) => [
        ...shown,
        ...page.items.filter((it) => !shown.some((old) => old.id === it.id)),
      ])
      setCursor(page.nextCursor)
    } catch {
      setFailed(true)
    }
  }

  const open = (item: NotificationItem) => {
    onOpen?.()
    markRead(item)
  }

  const readAll = async () => {
    if (!items?.length) return
    try {
      await notificationService.readAll(items[0].id)
      refresh()
    } catch {
      setFailed(true)
    }
  }

  return (
    <>
      <div className="flex items-center justify-between gap-3 px-2">
        <h2 className="font-display text-2xl font-extrabold tracking-tight">Thông báo</h2>
        {items?.some((it) => !it.read) && (
          <button
            type="button"
            onClick={() => void readAll()}
            className="rounded-full px-3 py-2 text-sm font-semibold text-primary hover:bg-canvas"
          >
            Đọc tất cả
          </button>
        )}
      </div>
      {failed && (
        <p role="alert" className="m-2 text-sm text-danger">
          Chưa tải được thông báo. Vui lòng thử lại.
        </p>
      )}
      {items?.length === 0 && (
        <div className="px-4 py-8 text-center">
          <span
            aria-hidden
            className="mx-auto grid size-16 place-items-center rounded-full bg-pc text-primary"
          >
            <span className="material-symbols-outlined">notifications</span>
          </span>
          <p className="mt-3 font-display font-bold">Chưa có thông báo nào</p>
          <p className="text-sm text-ink-2">Lời mời kết bạn và người theo dõi mới sẽ hiện ở đây.</p>
        </div>
      )}
      {items && items.length > 0 && (
        <ul aria-label="Danh sách thông báo" className="mt-2">
          {items.map((item) => (
            <li key={item.id}>
              <Link
                to={notificationTarget(item)}
                onClick={() => open(item)}
                className="flex items-center gap-3 rounded-2xl p-2 hover:bg-canvas"
              >
                <NotificationPicture item={item} />
                <span className="min-w-0 flex-1">
                  <span className="block text-sm break-words">
                    <NotificationSentence item={item} />
                  </span>
                  <span
                    className={cn(
                      'text-xs',
                      item.read ? 'text-ink-2' : 'font-semibold text-primary',
                    )}
                  >
                    {timeAgo(item.createdAt)}
                  </span>
                </span>
                {!item.read && (
                  <span
                    role="img"
                    aria-label="Chưa đọc"
                    className="size-3 shrink-0 rounded-full bg-primary"
                  />
                )}
              </Link>
            </li>
          ))}
        </ul>
      )}
      {cursor !== null && (
        <Button variant="soft" className="mt-2 w-full" onClick={() => void more()}>
          Xem thêm
        </Button>
      )}
    </>
  )
}
