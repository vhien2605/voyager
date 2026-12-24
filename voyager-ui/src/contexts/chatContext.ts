import { createContext } from 'react'
import { createChatStore } from '@/contexts/chatStore'

/** Kho của người đang đăng nhập; chỉ đổi khi đổi người, nên nhận context không làm vẽ lại.
 *  Mỗi nơi chỉ theo dõi phần mình cần bằng `useChatSelector`. */
export const ChatContext = createContext(createChatStore(undefined))
