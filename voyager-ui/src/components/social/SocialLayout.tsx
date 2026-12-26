import { Outlet, useMatches } from 'react-router'
import { FeedContacts } from '@/components/social/FeedContacts'
import { FeedMenu } from '@/components/social/FeedMenu'
import { TrendingTags } from '@/components/social/TrendingTags'
import { useAuth } from '@/hooks/useAuth'
import { cn } from '@/utils/cn'

/** Đặt ở `handle` của route: trang có menu riêng tắt `left`, trang cần hết bề ngang tắt `right`. */
export interface Columns {
  left?: boolean
  right?: boolean
}

const SIDE = 'sticky top-16 hidden max-h-[calc(100svh-4rem)] min-w-0 self-start overflow-y-auto'

/**
 * Khung của mọi trang sau đăng nhập: menu trái (dải biểu tượng ở màn vừa), nội dung, thịnh hành và
 * bạn bè ở màn rộng. Trang mới không khai gì thì có đủ hai cột. Chuyển trang thì hai cột giữ nguyên.
 */
export function SocialLayout() {
  const { user } = useAuth()
  const matches = useMatches()
  if (!user) return <Outlet />

  const { left = true, right = true } = Object.assign(
    {},
    ...matches.map((it) => it.handle),
  ) as Columns

  return (
    <div
      className={cn(
        left || right ? 'grid grid-cols-1' : 'contents',
        left && 'md:grid-cols-[4.5rem_minmax(0,1fr)] lg:grid-cols-[17rem_minmax(0,1fr)]',
        left && right && 'xl:grid-cols-[17rem_minmax(0,1fr)_18rem]',
        !left && right && 'xl:grid-cols-[minmax(0,1fr)_18rem]',
      )}
    >
      {left && (
        <aside className={`${SIDE} p-2 md:block lg:p-3`}>
          <FeedMenu />
        </aside>
      )}
      {/* Trang có đủ hai cột được khung chừa lề; trang tự chia cột thì tự lo lề của nó. */}
      <div className={left || right ? cn('min-w-0', left && right && 'p-4') : 'contents'}>
        <Outlet />
      </div>
      {right && (
        <aside className={`${SIDE} space-y-4 p-3 xl:block`}>
          <TrendingTags />
          <FeedContacts />
        </aside>
      )}
    </div>
  )
}
