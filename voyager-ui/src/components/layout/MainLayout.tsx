import { useState } from 'react'
import { Link, Outlet, useLocation } from 'react-router'
import { Button } from '@/components/common/Button'
import { HeroScene } from '@/components/common/HeroScene'
import { PATHS } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { authService } from '@/services/authService'

export function MainLayout() {
  const { user, loading } = useAuth()
  const level = useRoleLevel()
  const atHome = useLocation().pathname === PATHS.home
  const [logoutFailed, setLogoutFailed] = useState(false)

  const logout = () => {
    setLogoutFailed(false)
    authService.logout().catch(() => setLogoutFailed(true))
  }

  return (
    <div className="relative isolate min-h-screen">
      {/* Cảnh mờ ở đáy cửa sổ để trang ít nội dung không trống. */}
      {!atHome && (
        <div
          aria-hidden
          className="pointer-events-none fixed inset-x-0 bottom-0 -z-10 h-[45vh] mask-t-from-40% opacity-40"
        >
          <HeroScene band />
        </div>
      )}
      <header className="sticky top-0 z-40 bg-white/90 backdrop-blur">
        <div className="flex h-16 items-center justify-between px-6">
          <Link to={PATHS.home} className="flex items-center gap-2">
            {/* CSS của Material Symbols đè display, nên khung canh giữa nằm ở span ngoài. */}
            <span className="flex h-9 w-9 items-center justify-center rounded-full bg-primary text-white shadow-raised">
              <span className="material-symbols-outlined">explore</span>
            </span>
            <span className="font-display text-xl font-extrabold">Voyager</span>
          </Link>
          {!loading && (
            <nav className="flex items-center gap-2">
              {user ? (
                <>
                  <Link
                    to={PATHS.people}
                    aria-label="Tìm người"
                    title="Tìm người"
                    className="grid size-10 shrink-0 place-items-center rounded-full text-primary hover:bg-pc"
                  >
                    <span aria-hidden className="material-symbols-outlined">
                      search
                    </span>
                  </Link>
                  {(level === 'ADMIN' || level === 'SUPER_ADMIN') && (
                    <Link
                      to={PATHS.adminUsers}
                      className="rounded-full px-4 py-2 font-display text-sm font-semibold text-primary hover:bg-pc"
                    >
                      Quản trị
                    </Link>
                  )}
                  <Link
                    to={PATHS.profile}
                    className="rounded-full bg-white px-4 py-2 font-display text-sm font-semibold text-ink shadow-soft hover:bg-pc"
                  >
                    {user.profile.name ?? 'Hồ sơ'}
                  </Link>
                  <Button variant="ghost" onClick={logout}>
                    Đăng xuất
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
      <main className={atHome ? 'p-4' : 'mx-auto max-w-6xl p-6'}>
        {logoutFailed && (
          <p role="alert" className="mb-4 rounded-2xl bg-danger-c p-3 text-sm text-danger">
            Chưa đăng xuất được. Vui lòng thử lại sau ít phút.
          </p>
        )}
        <Outlet />
      </main>
    </div>
  )
}
