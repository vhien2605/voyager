import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { NotificationPicture, NotificationSentence } from '@/components/social/NotificationContent'
import { NotificationOpener } from '@/components/social/NotificationOpener'
import { useNotifications } from '@/hooks/useNotifications'
import { useOpenNotification } from '@/hooks/useOpenNotification'
import { notificationService } from '@/services/notificationService'
import type { NotificationItem } from '@/types/api'
import { cn } from '@/utils/cn'
import { isKnownKind } from '@/utils/notificationTarget'
import { timeAgo } from '@/utils/timeAgo'

/** Danh sách trong chuông và ở trang Thông báo; tự tải lại khi chuông đổi. */
export function NotificationList({ onOpen }: { onOpen?: () => void }) {
  const { revision, refresh, showing } = useNotifications()
  const [shown, setShown] = useState<{ items: NotificationItem[]; cursor: number | null }>()
  const [failed, setFailed] = useState(false)
  const [loading, setLoading] = useState(false)
  const markRead = useOpenNotification()
  const heading = useRef<HTMLHeadingElement>(null)
  const loaded = useRef<{ items: NotificationItem[]; cursor: number | null; pages: number }>({
    items: [],
    cursor: null,
    pages: 1,
  })
  // Tải lại và Xem thêm xếp hàng, để câu trả lời của lượt này không trộn vào lượt kia.
  const queue = useRef(Promise.resolve())
  const latest = useRef(0)
  const adding = useRef(false)

  const enqueue = (job: () => Promise<void>) => {
    queue.current = queue.current.then(job).catch(() => setFailed(true))
    return queue.current
  }

  const keep = (items: NotificationItem[], cursor: number | null, pages: number) => {
    loaded.current = { items, cursor, pages }
    setShown({ items, cursor })
    setFailed(false)
  }

  const append = (items: NotificationItem[], next: NotificationItem[]) => [
    ...items,
    ...next.filter((it) => !items.some((old) => old.id === it.id)),
  ]

  // Tải lại đủ số trang đã mở: tin bị rút biến mất, trạng thái đã đọc được cập nhật.
  useEffect(() => {
    const mine = ++latest.current
    void enqueue(async () => {
      if (mine !== latest.current) return
      let page = await notificationService.getPage()
      let items = page.items
      let pages = 1
      while (pages < loaded.current.pages && page.nextCursor !== null) {
        page = await notificationService.getPage(page.nextCursor)
        items = append(items, page.items)
        pages++
      }
      keep(items, page.nextCursor, pages)
    })
  }, [revision])

  const more = async () => {
    if (adding.current) return
    adding.current = true
    setLoading(true)
    await enqueue(async () => {
      const { items, cursor, pages } = loaded.current
      if (cursor === null) return
      const page = await notificationService.getPage(cursor)
      keep(append(items, page.items), page.nextCursor, pages + 1)
    })
    adding.current = false
    setLoading(false)
  }

  const items = useMemo(() => shown?.items.filter(isKnownKind), [shown])
  const cursor = shown?.cursor ?? null

  // Dòng đang trên màn hình thì có ai gộp thêm cũng không báo ngắn nữa. Ghi ngay lúc vẽ: useEffect
  // chạy sau một nhịp, thông báo tới đúng khoảng đó vẫn bật lên.
  useLayoutEffect(() => showing(items?.map((it) => it.id) ?? []), [items, showing])

  const open = (item: NotificationItem, leaving: boolean) => {
    if (leaving) onOpen?.()
    markRead(item)
  }

  const readAll = async () => {
    if (!items?.length) return
    try {
      // Theo vị trí đang hiện: dòng vừa được gộp thêm mà chưa tải lại vẫn chưa đọc.
      await notificationService.readAll(Math.max(...items.map((it) => it.position)))
      // Nút này sắp biến mất, giữ tiêu điểm ở lại trong bảng.
      heading.current?.focus()
      refresh()
    } catch {
      setFailed(true)
    }
  }

  return (
    <>
      <div className="flex items-center justify-between gap-3 px-2">
        <h2
          ref={heading}
          tabIndex={-1}
          className="font-display text-2xl font-extrabold tracking-tight"
        >
          Thông báo
        </h2>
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
      {!shown && !failed && <p className="px-2 py-4 text-sm text-ink-2">Đang tải…</p>}
      {items?.length === 0 && (
        <div className="px-4 py-8 text-center">
          <span
            aria-hidden
            className="mx-auto grid size-16 place-items-center rounded-full bg-pc text-primary"
          >
            <span className="material-symbols-outlined">notifications</span>
          </span>
          <p className="mt-3 font-display font-bold">Chưa có thông báo nào</p>
          <p className="text-sm text-ink-2">
            Lời mời kết bạn, người theo dõi mới và phản hồi về bài viết sẽ hiện ở đây.
          </p>
        </div>
      )}
      {items && items.length > 0 && (
        <ul aria-label="Danh sách thông báo" className="mt-2">
          {items.map((item) => (
            <li key={item.id}>
              <NotificationOpener
                item={item}
                onOpen={(leaving) => open(item, leaving)}
                className="flex w-full items-center gap-3 rounded-2xl p-2 hover:bg-canvas"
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
              </NotificationOpener>
            </li>
          ))}
        </ul>
      )}
      {cursor !== null && (
        <Button
          variant="soft"
          className="mt-2 w-full"
          aria-disabled={loading}
          onClick={() => void more()}
        >
          Xem thêm
        </Button>
      )}
    </>
  )
}
