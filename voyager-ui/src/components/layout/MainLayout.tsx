import { useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { Button } from '@/components/common/Button'
import { HeroScene } from '@/components/common/HeroScene'
import { ChatNotice } from '@/components/chat/ChatNotice'
import { CountBadge } from '@/components/social/CountBadge'
import { NotificationBell } from '@/components/social/NotificationBell'
import { NotificationNotice } from '@/components/social/NotificationNotice'
import { SearchBox } from '@/components/social/SearchBox'
import { PATHS } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector } from '@/hooks/useChatStore'
import { useNotifications } from '@/hooks/useNotifications'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { authService } from '@/services/authService'
import { cn } from '@/utils/cn'
import { unreadLabel } from '@/utils/unreadLabel'

const TABS = [
  { to: PATHS.home, label: 'Trang chủ', icon: 'home' },
  { to: PATHS.friends, label: 'Bạn bè', icon: 'group' },
]

const TAB =
  'grid flex-1 place-items-center border-b-3 hover:text-primary md:w-14 md:flex-none lg:w-24'
const tab = ({ isActive }: { isActive: boolean }) =>
  cn(TAB, isActive ? 'border-primary text-primary' : 'border-transparent text-ink-2')

/** Các màn cộng đồng trải hết bề ngang, nền xám nhạt, tự chia cột. */
const COMMUNITY =
  /^\/(friends|search|people|u|notifications|posts|hashtag|profile|preferences|activity|ai-consent|admin)(\/|$)/

/** Khung chat cao đúng bằng cửa sổ: tin cuộn bên trong, ô soạn luôn thấy được. */
const CHAT = /^\/messages(\/|$)/

/** Tách riêng để số đổi không vẽ lại cả thanh đầu trang và chuông. */
function MessagesTab() {
  const unread = useChatSelector((it) => it.count())
  return (
    <NavLink
      to={PATHS.messages}
      aria-label={unread ? `Tin nhắn, ${unread} cuộc chưa đọc` : 'Tin nhắn'}
      title="Tin nhắn"
      className={tab}
    >
      <span aria-hidden className="relative flex">
        <span className="material-symbols-outlined">chat</span>
        <CountBadge count={unread} />
      </span>
    </NavLink>
  )
}

/** Màn hẹp chỉ hiện biểu tượng; nơi gọi đặt aria-label nên tên nút không đổi. */
function Compact({ icon, text }: { icon: string; text: string }) {
  return (
    <>
      <span aria-hidden className="lg:hidden">
        <span className="material-symbols-outlined">{icon}</span>
      </span>
      <span className="max-lg:hidden">{text}</span>
    </>
  )
}

export function MainLayout() {
  const { user, loading } = useAuth()
  const level = useRoleLevel()
  const { unread, invitations } = useNotifications()
  const { pathname } = useLocation()
  const atHome = pathname === PATHS.home
  // Lưới địa điểm cần rộng hơn cột đọc của các màn khác.
  const explore = pathname === PATHS.explore
  // Đã đăng nhập thì trang chủ là bảng tin, cùng kiểu với các màn cộng đồng.
  const community = COMMUNITY.test(pathname) || (atHome && !!user)
  const chat = CHAT.test(pathname)
  const [logoutFailed, setLogoutFailed] = useState(false)

  const logout = () => {
    setLogoutFailed(false)
    authService.logout().catch(() => setLogoutFailed(true))
  }

  return (
    <div
      className={cn(
        'relative isolate',
        chat ? 'flex h-dvh flex-col' : 'min-h-screen',
        (community || chat) && 'bg-canvas',
      )}
    >
      {/* Cảnh mờ ở đáy cửa sổ để trang ít nội dung không trống. */}
      {!atHome && !community && !chat && (
        <div
          aria-hidden
          className="pointer-events-none fixed inset-x-0 bottom-0 -z-10 h-[45vh] mask-t-from-40% opacity-40"
        >
          <HeroScene band />
        </div>
      )}
      <header className="sticky top-0 z-40 bg-white shadow-soft">
        {/* Màn hẹp: hàng tab xuống dòng riêng, vì hàng trên không đủ chỗ. */}
        <div className="flex flex-wrap items-center justify-between gap-x-3 px-4 md:h-16 md:flex-nowrap md:px-6">
          <Link to={PATHS.home} className="flex h-14 shrink-0 items-center gap-2">
            {/* CSS của Material Symbols đè display, nên khung canh giữa nằm ở span ngoài. */}
            <span className="flex h-9 w-9 items-center justify-center rounded-full bg-primary text-white shadow-raised">
              <span className="material-symbols-outlined">explore</span>
            </span>
            <span className="font-display text-xl font-extrabold">Voyager</span>
          </Link>
          {user && (
            <>
              {pathname === PATHS.search ? (
                // Trang tìm kiếm có ô lớn của nó; chỗ này giữ trống để các tab không xê dịch.
                <div className="w-48 max-md:hidden lg:w-64" />
              ) : (
                <SearchBox className="hidden w-48 bg-canvas md:flex lg:w-64" />
              )}
              <nav
                aria-label="Chính"
                className="order-last flex h-12 w-full items-stretch gap-1 md:order-none md:mx-auto md:h-full md:w-auto"
              >
                <NavLink
                  to={PATHS.search}
                  aria-label="Tìm kiếm"
                  className={(state) => cn(tab(state), 'md:hidden')}
                >
                  <span aria-hidden className="material-symbols-outlined">
                    search
                  </span>
                </NavLink>
                <NavLink
                  to={PATHS.notifications}
                  aria-label={unreadLabel(unread)}
                  className={(state) => cn(tab(state), 'order-last md:hidden')}
                >
                  <span aria-hidden className="relative flex">
                    <span className="material-symbols-outlined">notifications</span>
                    <CountBadge count={unread} />
                  </span>
                </NavLink>
                {TABS.map(({ to, label, icon }) => (
                  <NavLink
                    key={to}
                    to={to}
                    end={to === PATHS.home}
                    aria-label={
                      to === PATHS.friends && invitations
                        ? `${label}, ${invitations} lời mời đang chờ`
                        : label
                    }
                    title={label}
                    className={tab}
                  >
                    <span aria-hidden className="relative flex">
                      <span className="material-symbols-outlined">{icon}</span>
                      {to === PATHS.friends && <CountBadge count={invitations} />}
                    </span>
                  </NavLink>
                ))}
                <MessagesTab />
              </nav>
            </>
          )}
          {/* Khám phá là trang công khai nên có cả khi chưa đăng nhập (FR-013). */}
          <NavLink
            to={PATHS.explore}
            aria-label="Khám phá"
            className={({ isActive }) =>
              cn(
                'grid h-10 min-w-10 shrink-0 place-items-center rounded-full font-display text-sm font-semibold hover:bg-pc lg:px-4',
                isActive ? 'bg-pc text-primary' : 'text-ink-2',
              )
            }
          >
            <Compact icon="travel_explore" text="Khám phá" />
          </NavLink>
          {!loading && (
            <nav aria-label="Tài khoản" className="flex min-w-0 items-center gap-1 sm:gap-2">
              {user ? (
                <>
                  {(level === 'ADMIN' || level === 'SUPER_ADMIN') && (
                    <Link
                      to={PATHS.adminUsers}
                      aria-label="Quản trị"
                      className="grid h-10 min-w-10 shrink-0 place-items-center rounded-full font-display text-sm font-semibold text-primary hover:bg-pc lg:px-4"
                    >
                      <Compact icon="admin_panel_settings" text="Quản trị" />
                    </Link>
                  )}
                  <NotificationBell />
                  <Link
                    to={PATHS.profile}
                    className="min-w-0 truncate rounded-full bg-white px-4 py-2 font-display text-sm font-semibold text-ink shadow-soft hover:bg-pc max-w-40 lg:max-w-60"
                  >
                    {user.profile.name ?? 'Hồ sơ'}
                  </Link>
                  <Button
                    variant="ghost"
                    aria-label="Đăng xuất"
                    onClick={logout}
                    className="shrink-0 max-lg:w-10 max-lg:px-0"
                  >
                    <Compact icon="logout" text="Đăng xuất" />
                  </Button>
                </>
              ) : (
                <>
                  <Button variant="ghost" onClick={() => void authService.register()}>
                    Đăng ký
                  </Button>
                  <Button onClick={() => void authService.login()}>Đăng nhập</Button>
                </>
              )}
            </nav>
          )}
        </div>
      </header>
      {/* Trang chủ trải hết bề ngang, các màn khác giữ cột đọc. */}
      <main
        className={cn(
          atHome && !community && 'p-4',
          chat && 'flex min-h-0 flex-1 flex-col',
          !atHome && !community && !chat && 'mx-auto p-6',
          !atHome && !community && !chat && (explore ? 'max-w-[96rem]' : 'max-w-6xl'),
        )}
      >
        {logoutFailed && (
          <p role="alert" className="mb-4 rounded-2xl bg-danger-c p-3 text-sm text-danger">
            Chưa đăng xuất được. Vui lòng thử lại sau ít phút.
          </p>
        )}
        <Outlet />
      </main>
      {/* Hai loại thông báo ngắn xếp chồng ở góc dưới trái; ở trang tin nhắn thì nằm trên ô soạn. */}
      <div
        className={cn(
          'pointer-events-none fixed right-4 left-4 z-50 flex flex-col gap-2 sm:right-auto sm:w-90',
          chat ? 'bottom-24' : 'bottom-4',
        )}
      >
        <NotificationNotice />
        <ChatNotice />
      </div>
    </div>
  )
}
