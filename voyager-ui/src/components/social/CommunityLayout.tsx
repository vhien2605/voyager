import { useEffect, useRef } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { PresenceToggle } from '@/components/social/PresenceToggle'
import { PATHS } from '@/constants/paths'
import { cn } from '@/utils/cn'

const SECTIONS = [
  { to: PATHS.friends, icon: 'person_add', label: 'Lời mời kết bạn' },
  { to: PATHS.sentRequests, icon: 'outgoing_mail', label: 'Lời mời đã gửi' },
  { to: PATHS.allFriends, icon: 'group', label: 'Tất cả bạn bè' },
  { to: PATHS.following, icon: 'rss_feed', label: 'Đang theo dõi' },
  { to: PATHS.followers, icon: 'groups', label: 'Người theo dõi' },
  { to: PATHS.people, icon: 'person_search', label: 'Tìm người quen' },
  { to: PATHS.blocked, icon: 'block', label: 'Đã chặn' },
]

/** Khung trang Bạn bè: menu bên trái, nội dung bên phải; màn hẹp thì menu là hàng chip vuốt ngang. */
export function CommunityLayout() {
  const { pathname } = useLocation()
  const menu = useRef<HTMLElement>(null)

  // Màn hẹp: mục đang mở có thể nằm ngoài phần nhìn thấy của hàng chip.
  useEffect(() => {
    const open = menu.current?.querySelector('[aria-current="page"]')
    open?.scrollIntoView({ block: 'nearest', inline: 'center' })
  }, [pathname])

  return (
    <div className="grid grid-cols-1 md:min-h-[calc(100svh-4rem)] md:grid-cols-[19rem_minmax(0,1fr)]">
      <aside className="min-w-0 bg-white p-3 shadow-soft">
        <p className="px-2 font-display text-2xl font-extrabold tracking-tight">Bạn bè</p>
        <nav
          ref={menu}
          aria-label="Bạn bè"
          className="mt-2 flex gap-2 overflow-x-auto md:flex-col md:gap-1"
        >
          {SECTIONS.map(({ to, icon, label }) => (
            <NavLink
              key={to}
              to={to}
              end
              className={({ isActive }) =>
                cn(
                  'flex shrink-0 items-center gap-3 rounded-full px-4 py-2 text-sm font-semibold md:rounded-2xl md:p-2 md:text-base md:text-ink md:hover:bg-canvas',
                  isActive ? 'bg-primary text-white md:bg-canvas' : 'bg-canvas md:bg-transparent',
                )
              }
            >
              {({ isActive }) => (
                <>
                  <span
                    aria-hidden
                    className={cn(
                      'hidden size-9 place-items-center rounded-full md:grid',
                      isActive ? 'bg-primary text-white' : 'bg-line text-ink',
                    )}
                  >
                    <span className="material-symbols-outlined">{icon}</span>
                  </span>
                  {label}
                </>
              )}
            </NavLink>
          ))}
        </nav>
        <PresenceToggle />
      </aside>
      <div className="p-4 md:p-6">
        <Outlet />
      </div>
    </div>
  )
}
