import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { EmptyState } from '@/components/social/EmptyState'
import { PATHS } from '@/constants/paths'

/** Trang không có khung chat: chưa chọn cuộc, hoặc cuộc không tồn tại. */
export function Notice({
  title,
  text,
  children,
}: {
  title: string
  text: string
  /** Việc làm tiếp theo khác, và câu báo nếu có. */
  children?: ReactNode
}) {
  return (
    <div className="grid flex-1 place-items-center overflow-y-auto p-6">
      <EmptyState icon="forum" title={title}>
        <p>{text}</p>
        <Link to={PATHS.allFriends} className="mt-3 inline-block font-semibold text-primary">
          Đến danh sách bạn bè
        </Link>
        {children}
      </EmptyState>
    </div>
  )
}
