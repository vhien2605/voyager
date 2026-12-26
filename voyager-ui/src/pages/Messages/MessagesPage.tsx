import { useCallback, useLayoutEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { ConversationList } from '@/components/chat/ConversationList'
import { Farewell } from '@/components/chat/Farewell'
import { NewGroupDialog } from '@/components/chat/NewGroupDialog'
import { Button } from '@/components/common/Button'
import { EmptyState } from '@/components/social/EmptyState'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import type { SearchScope } from '@/hooks/useMessageSearch'
import { Chat } from '@/pages/Messages/Chat'
import { conversationPath } from '@/constants/paths'
import { Notice } from '@/pages/Messages/Notice'
import { cn } from '@/utils/cn'

/** Có cuộc trò chuyện nhưng chưa chọn. Không tự mở: mở là đánh dấu đã đọc. */
function Invite() {
  useDocumentTitle('Tin nhắn')
  return (
    <div className="grid flex-1 place-items-center overflow-y-auto bg-white p-6 shadow-card *:shadow-none md:rounded-3xl">
      <EmptyState icon="forum" title="Tin nhắn của bạn">
        <p>Chọn một cuộc trò chuyện để đọc và trả lời.</p>
      </EmptyState>
    </div>
  )
}

function Welcome({ gone, onCreate }: { gone?: string; onCreate: () => void }) {
  useDocumentTitle('Tin nhắn')
  return (
    <Notice
      title="Tin nhắn"
      text="Bạn chưa có cuộc trò chuyện nào. Chọn một người bạn rồi bấm Nhắn tin để bắt đầu."
      action={<Button onClick={onCreate}>Tạo nhóm</Button>}
    >
      {gone && <Farewell key={gone} text={gone} />}
    </Notice>
  )
}

export function MessagesPage() {
  const { conversationId } = useParams()
  const myId = useAuth().user?.profile.sub
  // Chỉ theo dõi "có trống không": theo cả danh sách thì mỗi dòng đổi lại vẽ lại khung tin.
  const empty = useChatSelector((it) => {
    const { status, rows } = it.list()
    return status === 'ready' && rows.length === 0
  })

  const store = useChatStore()
  const navigate = useNavigate()
  const location = useLocation()
  const gone: string | undefined = location.state?.gone
  const [scope, setScope] = useState<SearchScope>()
  // Màn hẹp: cột trái ra trước khi xin tìm trong cuộc, tới lúc đi nơi khác (`location.key` đổi).
  const [asked, setAsked] = useState<{ n: number; at: string }>()
  const front = asked?.at === location.key
  const search = useCallback(
    (next: SearchScope) => {
      setScope(next)
      setAsked((old) => ({ n: (old?.n ?? 0) + 1, at: location.key }))
    },
    [location.key],
  )
  const [creating, setCreating] = useState(false)
  const [made, setMade] = useState(0)
  // Hộp thoại đóng thì tiêu điểm về nút đã mở; vừa lập nhóm thì bỏ, để ô soạn của nhóm nhận lấy.
  useLayoutEffect(() => {
    if (made) (document.activeElement as HTMLElement | null)?.blur()
  }, [made])
  const dialog = creating && (
    <NewGroupDialog
      onClose={() => setCreating(false)}
      onCreated={(found) => {
        store.created(found)
        setCreating(false)
        setMade((it) => it + 1)
        void navigate(conversationPath(found.id), { state: { fromList: true } })
      }}
    />
  )

  /** Chưa có cuộc nào và chưa chọn cuộc: cột trái vẫn còn, bên phải là lời chào. */
  const welcome = !conversationId && empty
  const page = (
    <div className="grid min-h-0 flex-1 grid-cols-[minmax(0,1fr)] grid-rows-[minmax(0,1fr)] gap-3 md:grid-cols-[minmax(15rem,20rem)_minmax(0,1fr)] md:p-3">
      {/* Màn hẹp hiện từng phần một; ẩn bằng visibility để danh sách giữ chỗ đang cuộn. */}
      <ConversationList
        key={myId}
        scope={scope}
        focusSearch={asked?.n}
        onWiden={() => setScope(undefined)}
        onCloseSearch={() => setAsked(undefined)}
        activeId={conversationId}
        // Lời chào đã đọc câu báo, một lần là đủ.
        gone={welcome ? undefined : gone}
        onCreate={() => setCreating(true)}
        className={cn(
          'col-start-1 row-start-1',
          conversationId && !front && 'max-md:invisible',
          welcome && 'max-md:hidden',
        )}
      />
      <div
        className={cn(
          'col-start-1 row-start-1 flex min-h-0 min-w-0 flex-col md:col-start-2',
          !conversationId && !welcome && 'max-md:hidden',
          front && 'max-md:invisible',
        )}
      >
        {conversationId ? (
          <Chat key={`${myId} ${conversationId}`} id={conversationId} onSearch={search} />
        ) : welcome ? (
          <Welcome gone={gone} onCreate={() => setCreating(true)} />
        ) : (
          <Invite />
        )}
      </div>
    </div>
  )

  // Trang và hộp luôn ở hai chỗ cố định: danh sách về tới, trang đổi dạng, hộp đang mở vẫn còn.
  return (
    <>
      {page}
      {dialog}
    </>
  )
}
