import { useParams } from 'react-router'
import { ConversationList } from '@/components/chat/ConversationList'
import { EmptyState } from '@/components/social/EmptyState'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector } from '@/hooks/useChatStore'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { Chat } from '@/pages/Messages/Chat'
import { Notice } from '@/pages/Messages/Notice'
import { cn } from '@/utils/cn'

/** Có cuộc trò chuyện nhưng chưa chọn. Không tự mở: mở là đánh dấu đã đọc. */
function Invite() {
  useDocumentTitle('Tin nhắn')
  return (
    <div className="grid flex-1 place-items-center p-6">
      <EmptyState icon="forum" title="Tin nhắn của bạn">
        <p>Chọn một cuộc trò chuyện để đọc và trả lời.</p>
      </EmptyState>
    </div>
  )
}

function Welcome() {
  useDocumentTitle('Tin nhắn')
  return (
    <Notice
      title="Tin nhắn"
      text="Bạn chưa có cuộc trò chuyện nào. Chọn một người bạn rồi bấm Nhắn tin để bắt đầu."
    />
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

  if (!conversationId && empty) return <Welcome />

  return (
    <div className="grid min-h-0 flex-1 grid-cols-[minmax(0,1fr)] grid-rows-[minmax(0,1fr)] gap-3 md:grid-cols-[minmax(15rem,20rem)_minmax(0,1fr)] md:p-3">
      {/* Màn hẹp hiện từng phần một; ẩn bằng visibility để danh sách giữ chỗ đang cuộn. */}
      <ConversationList
        activeId={conversationId}
        className={cn('col-start-1 row-start-1', conversationId && 'max-md:invisible')}
      />
      <div
        className={cn(
          'col-start-1 row-start-1 flex min-h-0 min-w-0 flex-col md:col-start-2',
          !conversationId && 'max-md:hidden',
        )}
      >
        {conversationId ? (
          <Chat key={`${myId} ${conversationId}`} id={conversationId} />
        ) : (
          <Invite />
        )}
      </div>
    </div>
  )
}
