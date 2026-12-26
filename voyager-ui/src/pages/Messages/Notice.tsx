import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { EmptyState } from '@/components/social/EmptyState'
import { PATHS } from '@/constants/paths'

/** Trang không có khung chat: chưa chọn cuộc, hoặc cuộc không tồn tại. */
export function Notice({
  title,
  text,
  action,
  children,
}: {
  title: string
  text: string
  /** Việc làm tiếp theo khác, đứng cạnh liên kết. */
  action?: ReactNode
  /** Câu báo nếu có. */
  children?: ReactNode
}) {
  return (
    <div className="grid flex-1 place-items-center overflow-y-auto bg-white p-6 shadow-card *:shadow-none md:rounded-3xl">
      <EmptyState icon="forum" title={title}>
        <p>{text}</p>
        <div className="mt-4 flex flex-wrap items-center justify-center gap-3">
          <Link
            to={PATHS.allFriends}
            className="inline-flex min-h-10 items-center rounded-full px-4 font-semibold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
          >
            Đến danh sách bạn bè
          </Link>
          {action}
        </div>
        {children}
      </EmptyState>
    </div>
  )
}
