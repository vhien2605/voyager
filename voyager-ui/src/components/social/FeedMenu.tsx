import { useEffect, useState } from 'react'
import { NavLink, useLocation } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'
import { cn } from '@/utils/cn'

const LINKS = [
  { to: PATHS.friends, icon: 'group', label: 'Bạn bè' },
  { to: PATHS.messages, icon: 'chat', label: 'Tin nhắn' },
  { to: PATHS.notifications, icon: 'notifications', label: 'Thông báo' },
  { to: PATHS.people, icon: 'person_search', label: 'Tìm người' },
  { to: PATHS.preferences, icon: 'tune', label: 'Sở thích' },
]

const row = ({ isActive }: { isActive: boolean }) =>
  cn(
    'flex items-center gap-3 rounded-2xl p-2 font-semibold hover:bg-white focus-visible:shadow-focus focus-visible:outline-none md:max-lg:justify-center md:max-lg:gap-0',
    isActive && 'bg-white shadow-soft',
  )
/** Dải hẹp chỉ còn biểu tượng; chữ vẫn là tên của liên kết. */
const LABEL = 'min-w-0 md:max-lg:sr-only'

export function FeedMenu() {
  const name = useAuth().user?.profile.name ?? ''
  const [me, setMe] = useState<UserProfile>()
  // Khung giữ menu qua các trang; @username và ảnh chỉ đổi ở trang hồ sơ, nên vào ra trang đó thì hỏi lại.
  const editing = useLocation().pathname === PATHS.profile

  useEffect(() => {
    let active = true
    // Lỗi thì mục đầu dẫn tới trang sửa hồ sơ, vẫn dùng được.
    userService.getMe().then(
      (found) => active && setMe(found),
      () => {},
    )
    return () => {
      active = false
    }
  }, [editing])

  return (
    <nav aria-label="Lối tắt" className="flex flex-col gap-1">
      <NavLink
        to={me ? publicProfilePath(me.username) : PATHS.profile}
        title="Trang cá nhân"
        className={row}
      >
        {/* Tên đã có ở thanh trên, nên ảnh không đọc thành tên lần nữa. */}
        <span aria-hidden className="flex">
          <PersonAvatar
            person={{
              displayName: me?.displayName || name || 'V',
              avatar: me?.avatar ?? { url128: null, url512: null },
            }}
            size={10}
          />
        </span>
        <span className={LABEL}>Trang cá nhân</span>
      </NavLink>
      {LINKS.map(({ to, icon, label }) => (
        <NavLink key={to} to={to} title={label} className={row}>
          <span
            aria-hidden
            className="grid size-10 shrink-0 place-items-center rounded-full bg-white text-primary shadow-soft"
          >
            <span className="material-symbols-outlined">{icon}</span>
          </span>
          <span className={LABEL}>{label}</span>
        </NavLink>
      ))}
    </nav>
  )
}
