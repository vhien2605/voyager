import { useEffect, useMemo, type ReactNode } from 'react'
import { ChatContext } from '@/contexts/chatContext'
import { createChatStore } from '@/contexts/chatStore'
import { useAuth } from '@/hooks/useAuth'

export function ChatProvider({ children }: { children: ReactNode }) {
  const myId = useAuth().user?.profile.sub
  const store = useMemo(() => createChatStore(myId), [myId])
  useEffect(() => {
    if (!myId) return
    store.start()
    return store.stop
  }, [store, myId])
  return <ChatContext value={store}>{children}</ChatContext>
}
