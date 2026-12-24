import { useParams } from 'react-router'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { Chat } from '@/pages/Messages/Chat'
import { Notice } from '@/pages/Messages/Notice'

function Welcome() {
  useDocumentTitle('Tin nhắn')
  return (
    <Notice title="Tin nhắn" text="Chọn một người bạn rồi bấm Nhắn tin để bắt đầu trò chuyện." />
  )
}

export function MessagesPage() {
  const { conversationId } = useParams()
  return conversationId ? <Chat key={conversationId} id={conversationId} /> : <Welcome />
}
