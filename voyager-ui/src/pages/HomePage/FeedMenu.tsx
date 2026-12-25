import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'

const LINKS = [
  { to: PATHS.friends, icon: 'group', label: 'Bạn bè' },
  { to: PATHS.messages, icon: 'chat', label: 'Tin nhắn' },
  { to: PATHS.notifications, icon: 'notifications', label: 'Thông báo' },
  { to: PATHS.people, icon: 'person_search', label: 'Tìm người' },
]

const ROW =
  'flex items-center gap-3 rounded-2xl p-2 font-semibold hover:bg-white focus-visible:shadow-focus focus-visible:outline-none'

export function FeedMenu() {
  const name = useAuth().user?.profile.name ?? ''
  const [me, setMe] = useState<UserProfile>()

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
  }, [])

  return (
    <nav aria-label="Lối tắt" className="flex flex-col gap-1">
      <Link to={me ? publicProfilePath(me.username) : PATHS.profile} className={ROW}>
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
        Trang cá nhân
      </Link>
      {LINKS.map(({ to, icon, label }) => (
        <Link key={to} to={to} className={ROW}>
          <span
            aria-hidden
            className="grid size-10 shrink-0 place-items-center rounded-full bg-white text-primary shadow-soft"
          >
            <span className="material-symbols-outlined">{icon}</span>
          </span>
          {label}
        </Link>
      ))}
    </nav>
  )
}
