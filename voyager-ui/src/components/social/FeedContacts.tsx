import { useContext, useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { conversationPath, PATHS } from '@/constants/paths'
import { PresenceContext } from '@/contexts/presenceContext'
import { useAuth } from '@/hooks/useAuth'
import { messageService } from '@/services/messageService'
import { socialService } from '@/services/socialService'
import type { ApiError, PeopleList } from '@/types/api'

/** Bạn bè kèm chấm online, người đang online đứng trước; bấm thì mở cuộc nhắn tin. */
export function FeedContacts() {
  const myId = useAuth().user?.profile.sub ?? ''
  const online = useContext(PresenceContext)
  const navigate = useNavigate()
  const [friends, setFriends] = useState<PeopleList>()
  const [failed, setFailed] = useState(false)
  // Lời báo đi kèm trang lúc bấm, sang trang khác thì không còn.
  const [error, setError] = useState<{ at: string; text: string }>()
  const opening = useRef(false)
  const shown = useRef(true)
  // Khung giữ cột này qua các trang, nên nhớ trang đang mở để biết người dùng đã đi chỗ khác chưa.
  const { key } = useLocation()
  const page = useRef(key)

  useEffect(() => {
    shown.current = true
    socialService.getConnections(myId, 'friends', 0).then(
      (found) => shown.current && setFriends(found),
      () => shown.current && setFailed(true),
    )
    return () => {
      shown.current = false
    }
  }, [myId])

  useEffect(() => {
    page.current = key
  }, [key])

  const open = async (userId: string) => {
    if (opening.current) return
    opening.current = true
    setError(undefined)
    const asked = page.current
    try {
      const { id } = await messageService.openDirect(userId)
      // Người dùng đã sang trang khác trong lúc chờ thì không kéo họ đi.
      if (shown.current && page.current === asked) void navigate(conversationPath(id))
    } catch (failure) {
      setError({
        at: asked,
        text:
          (failure as ApiError).status === 403
            ? 'Bạn không nhắn tin được với người này.'
            : 'Chưa mở được cuộc trò chuyện. Vui lòng thử lại.',
      })
    }
    opening.current = false
  }

  const people = [...(friends?.items ?? [])].sort(
    (a, b) => Number(online.has(b.userId)) - Number(online.has(a.userId)),
  )
  return (
    <nav aria-label="Người liên hệ">
      <h2 className="px-2 font-display font-bold text-ink-2">Người liên hệ</h2>
      {failed && <p className="px-2 py-2 text-sm text-ink-2">Chưa tải được danh sách bạn bè.</p>}
      {!friends && !failed && <p className="px-2 py-2 text-sm text-ink-2">Đang tải…</p>}
      {error?.at === key && (
        <p role="alert" className="px-2 py-2 text-sm text-danger">
          {error.text}
        </p>
      )}
      {friends && people.length === 0 && (
        <div className="mt-2 rounded-3xl bg-white p-4 text-sm shadow-card">
          <p className="text-ink-2">Bạn bè của bạn sẽ hiện ở đây.</p>
          <Link to={PATHS.people} className="mt-2 inline-block font-semibold text-primary">
            Tìm người quen
          </Link>
        </div>
      )}
      <ul className="mt-2 flex flex-col gap-1">
        {people.map((person) => (
          <li key={person.userId}>
            <button
              type="button"
              title={`Nhắn tin ${person.displayName}`}
              onClick={() => void open(person.userId)}
              className="flex w-full cursor-pointer items-center gap-3 rounded-2xl p-2 text-left font-semibold hover:bg-white focus-visible:shadow-focus focus-visible:outline-none"
            >
              <OnlineBadge userId={person.userId}>
                <PersonAvatar person={person} size={10} />
              </OnlineBadge>
              <span className="min-w-0 truncate">{person.displayName}</span>
            </button>
          </li>
        ))}
      </ul>
      {friends && friends.total > people.length && (
        <Link to={PATHS.allFriends} className="block px-2 py-2 text-sm font-semibold text-primary">
          Xem tất cả bạn bè
        </Link>
      )}
    </nav>
  )
}
