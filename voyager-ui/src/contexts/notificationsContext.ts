import { createContext } from 'react'
import type { NotificationItem } from '@/types/api'

export interface NotificationsState {
  /** Số thông báo chưa đọc và số lời mời đang chờ, theo máy chủ. */
  unread: number
  invitations: number
  /** Tăng mỗi khi chuông có thể đã đổi, để danh sách đang mở tải lại. */
  revision: number
  refresh: () => void
  /** Tăng mỗi khi mở một thông báo: trang đích đang mở sẵn cũng phải tải lại. */
  opened: number
  markOpened: () => void
  /** Danh sách báo những dòng nó đang hiện; trả về hàm bỏ khi không hiện nữa. */
  showing: (ids: number[]) => () => void
  /** Thông báo vừa được đẩy tới; key đổi theo từng tin. */
  notice?: { key: string; item: NotificationItem }
  dismissNotice: () => void
}

export const NotificationsContext = createContext<NotificationsState>({
  unread: 0,
  invitations: 0,
  revision: 0,
  refresh: () => {},
  opened: 0,
  markOpened: () => {},
  showing: () => () => {},
  dismissNotice: () => {},
})
