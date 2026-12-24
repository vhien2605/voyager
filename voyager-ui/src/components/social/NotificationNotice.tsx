import { Link } from 'react-router'
import { ShortNotice } from '@/components/common/ShortNotice'
import { NotificationPicture, NotificationSentence } from '@/components/social/NotificationContent'
import { useNotifications } from '@/hooks/useNotifications'
import { useOpenNotification } from '@/hooks/useOpenNotification'
import type { NotificationItem } from '@/types/api'
import { notificationTarget } from '@/utils/notificationTarget'

function Notice({
  contentKey,
  item,
  onDone,
}: {
  contentKey: string | number
  item: NotificationItem
  onDone: () => void
}) {
  const open = useOpenNotification()
  return (
    <ShortNotice contentKey={contentKey} closeLabel="Đóng thông báo" onDone={onDone}>
      <Link
        to={notificationTarget(item)}
        onClick={() => {
          open(item)
          onDone()
        }}
        className="flex min-w-0 flex-1 items-center gap-3 rounded-2xl p-1 hover:bg-canvas focus-visible:shadow-focus"
      >
        <NotificationPicture key={contentKey} item={item} />
        <span className="min-w-0 text-sm break-words">
          <NotificationSentence item={item} />
        </span>
      </Link>
    </ShortNotice>
  )
}

/** Thông báo ngắn khi có thông báo mới; vị trí trên màn hình do nơi dùng đặt. */
export function NotificationNotice() {
  const { notice, dismissNotice } = useNotifications()
  // Vùng aria-live luôn có sẵn để trình đọc màn hình đọc được nội dung chèn vào.
  return (
    <div aria-live="polite">
      {notice && <Notice contentKey={notice.key} item={notice.item} onDone={dismissNotice} />}
    </div>
  )
}
