import { NavLink, Outlet } from 'react-router'
import { PATHS } from '@/constants/paths'
import { cn } from '@/utils/cn'

const SECTIONS = [
  { to: PATHS.friends, icon: 'person_add', label: 'Lời mời kết bạn' },
  { to: PATHS.sentRequests, icon: 'outgoing_mail', label: 'Lời mời đã gửi' },
  { to: PATHS.allFriends, icon: 'group', label: 'Tất cả bạn bè' },
  { to: PATHS.following, icon: 'rss_feed', label: 'Đang theo dõi' },
  { to: PATHS.followers, icon: 'groups', label: 'Người theo dõi' },
  { to: PATHS.people, icon: 'person_search', label: 'Tìm người quen' },
]

/** Khung trang Bạn bè: menu bên trái, nội dung bên phải; màn hẹp thì menu nằm ngang ở trên. */
export function CommunityLayout() {
  return (
    <div className="grid md:min-h-[calc(100svh-4rem)] md:grid-cols-[19rem_minmax(0,1fr)]">
      <aside className="bg-white p-3 shadow-soft">
        <p className="px-2 font-display text-2xl font-extrabold tracking-tight">Bạn bè</p>
        <nav aria-label="Bạn bè" className="mt-2 flex flex-wrap gap-1 md:flex-col">
          {SECTIONS.map(({ to, icon, label }) => (
            <NavLink
              key={to}
              to={to}
              end
              className={({ isActive }) =>
                cn(
                  'flex items-center gap-3 rounded-2xl p-2 text-sm font-semibold hover:bg-canvas md:text-base',
                  isActive && 'bg-canvas',
                )
              }
            >
              {({ isActive }) => (
                <>
                  <span
                    aria-hidden
                    className={cn(
                      'grid size-9 place-items-center rounded-full',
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
      </aside>
      <div className="p-4 md:p-6">
        <Outlet />
      </div>
    </div>
  )
}
