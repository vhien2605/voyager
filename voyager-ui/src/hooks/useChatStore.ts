import { useContext, useSyncExternalStore } from 'react'
import { ChatContext } from '@/contexts/chatContext'
import type { ChatStore } from '@/contexts/chatStore'

export const useChatStore = () => useContext(ChatContext)

/** `select` phải trả đúng tham chiếu cũ khi phần đó không đổi. */
export function useChatSelector<T>(select: (store: ChatStore) => T) {
  const store = useChatStore()
  return useSyncExternalStore(store.subscribe, () => select(store))
}
