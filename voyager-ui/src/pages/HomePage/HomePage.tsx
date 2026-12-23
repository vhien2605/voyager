import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { PATHS } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { HeroScene } from '@/components/common/HeroScene'
import { authService } from '@/services/authService'

/** Chỉ gồm chức năng đã dùng được. */
const FEATURES = [
  {
    to: PATHS.people,
    icon: 'group',
    title: 'Tìm người quen',
    text: 'Theo tên hoặc @username.',
  },
  {
    to: PATHS.profile,
    icon: 'account_circle',
    title: 'Hồ sơ và @username',
    text: 'Tên riêng của bạn, và ai được xem hồ sơ.',
  },
  {
    to: PATHS.preferences,
    icon: 'favorite',
    title: 'Sở thích và ngân sách',
    text: 'Phong cách đi, điều bạn thích, mức chi.',
  },
  {
    to: PATHS.aiConsent,
    icon: 'shield_person',
    title: 'Quyền dữ liệu cho AI',
    text: 'Bật tắt từng nhóm dữ liệu AI được đọc.',
  },
  {
    to: PATHS.activity,
    icon: 'history',
    title: 'Lịch sử hoạt động',
    text: 'Mọi thay đổi trên tài khoản của bạn.',
  },
]

export function HomePage() {
  useDocumentTitle('Trang chủ')
  const { user, loading } = useAuth()

  return (
    <section className="relative isolate flex min-h-[calc(100svh-6rem)] flex-col justify-between gap-10 overflow-hidden rounded-[32px] bg-primary-dark p-5 text-white shadow-card sm:p-10">
      <HeroScene />
      {/* Làm tối phía sau chữ để đọc rõ ở mọi bề rộng. */}
      <div
        aria-hidden
        className="absolute inset-0 -z-10 bg-gradient-to-r from-primary-dark/75 via-primary-dark/45 to-transparent sm:via-primary-dark/25 sm:to-60%"
      />
      <div>
        {user?.profile.name && (
          <p className="mb-2 text-lg font-semibold">Chào {user.profile.name},</p>
        )}
        <h1 className="font-display text-[clamp(2.25rem,4.2vw,4rem)] leading-[1.1] font-extrabold tracking-tight">
          <span className="block text-balance">Khám phá, lên kế hoạch</span>
          <span className="block">và đi cùng nhau.</span>
        </h1>
        <p className="mt-4 max-w-xl text-lg text-pretty">
          Cho Voyager biết gu du lịch và ngân sách của bạn. Bạn quyết định ai xem được hồ sơ và AI
          được dùng dữ liệu nào.
        </p>
        {/* Giữ chỗ khi chưa biết đã đăng nhập hay chưa, để trang không nhảy. */}
        <div className="mt-6 flex min-h-12 flex-wrap gap-3">
          {!loading &&
            (user ? (
              <Link
                to={PATHS.preferences}
                className="inline-flex h-12 items-center rounded-full bg-white px-7 font-display font-bold text-primary-dark shadow-raised transition hover:bg-pc"
              >
                Chọn sở thích của bạn
              </Link>
            ) : (
              <>
                <Button
                  variant="light"
                  onClick={() => void authService.register()}
                  className="min-h-12 px-7"
                >
                  Tạo tài khoản
                </Button>
                <Button
                  variant="glass"
                  onClick={() => void authService.login()}
                  className="min-h-12 px-7"
                >
                  Tôi đã có tài khoản
                </Button>
              </>
            ))}
        </div>
      </div>

      <nav aria-label="Chức năng">
        <ul className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,9.5rem),1fr))] gap-3 lg:grid-cols-5">
          {FEATURES.map(({ to, icon, title, text }) => (
            <li key={to}>
              <Link
                to={to}
                className="flex h-full flex-col gap-1 rounded-3xl bg-white p-4 text-ink shadow-raised transition hover:-translate-y-0.5 hover:bg-pc focus-visible:shadow-focus"
              >
                <span aria-hidden className="material-symbols-outlined text-primary">
                  {icon}
                </span>
                <span className="font-display text-sm font-bold">{title}</span>
                <span className="text-sm text-ink-2">{text}</span>
              </Link>
            </li>
          ))}
        </ul>
      </nav>
    </section>
  )
}
