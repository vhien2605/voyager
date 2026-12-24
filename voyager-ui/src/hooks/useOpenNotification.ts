import { useNotifications } from '@/hooks/useNotifications'
import { notificationService } from '@/services/notificationService'
import type { NotificationItem } from '@/types/api'

/** Đánh dấu đã đọc khi mở một thông báo; điều hướng do thẻ Link lo. */
export function useOpenNotification() {
  const { refresh, markOpened } = useNotifications()
  return (item: NotificationItem) => {
    markOpened()
    // Không chờ, và lỗi cũng không chặn việc mở trang; tải lại sẽ cho trạng thái đúng.
    if (!item.read)
      void notificationService
        .read(item.id)
        .catch(() => {})
        .then(refresh)
  }
}
