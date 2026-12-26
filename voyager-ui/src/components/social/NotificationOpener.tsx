import type { ReactNode } from 'react'
import { Link } from 'react-router'
import type { NotificationItem } from '@/types/api'
import { cn } from '@/utils/cn'
import { notificationTarget } from '@/utils/notificationTarget'

/** Bấm vào một thông báo: là liên kết khi có trang để mở, không thì là nút. */
export function NotificationOpener({
  item,
  onOpen,
  className,
  children,
}: {
  item: NotificationItem
  /** `leaving`: trang sắp đổi. */
  onOpen: (leaving: boolean) => void
  className: string
  children: ReactNode
}) {
  const target = notificationTarget(item)
  return target ? (
    <Link to={target} onClick={() => onOpen(true)} className={className}>
      {children}
    </Link>
  ) : (
    <button type="button" onClick={() => onOpen(false)} className={cn('text-left', className)}>
      {children}
    </button>
  )
}
