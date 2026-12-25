import { Link } from 'react-router'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { ShortNotice } from '@/components/common/ShortNotice'
import { conversationPath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'

/** Thông báo ngắn khi có tin nhắn mới ở cuộc trò chuyện không đang mở. */
export function ChatNotice() {
  const store = useChatStore()
  const notice = useChatSelector((it) => it.notice())
  const faces = useChatSelector((it) => notice && it.faces(notice.conversationId))
  const myId = useAuth().user?.profile.sub
  return (
    <div aria-live="polite">
      {notice && (
        <ShortNotice contentKey={notice.key} closeLabel="Đóng tin mới" onDone={store.dismissNotice}>
          <Link
            to={conversationPath(notice.conversationId)}
            aria-label={`Tin mới từ ${notice.name}: ${notice.text}`}
            onClick={store.dismissNotice}
            className="flex min-w-0 flex-1 items-center gap-3 rounded-2xl p-1 hover:bg-canvas focus-visible:shadow-focus"
          >
            {faces ? (
              <GroupAvatar key={notice.key} people={faces.filter((it) => it.userId !== myId)} />
            ) : (
              <ChatAvatar key={notice.key} person={notice.peer ?? undefined} size={10} />
            )}
            <span className="min-w-0 text-sm">
              <bdi className="block truncate font-bold">{notice.name}</bdi>
              <span dir="auto" className="block truncate">
                {notice.text}
              </span>
            </span>
          </Link>
        </ShortNotice>
      )}
    </div>
  )
}
