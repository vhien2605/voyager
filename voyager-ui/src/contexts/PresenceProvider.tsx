import { useCallback, useState } from 'react'
import type { ReactNode } from 'react'
import { PresenceContext, PresenceFeedContext } from '@/contexts/presenceContext'
import { useAuth } from '@/hooks/useAuth'
import type { PresenceEvent } from '@/types/api'

/** online vắng mặt khi không biết; of là người đang đăng nhập lúc nhận tin. */
type Known = { of: string; online: ReadonlySet<string> } | undefined

const NOBODY: ReadonlySet<string> = new Set()

function apply(known: Known, of: string, event?: PresenceEvent): Known {
  if (!event) return undefined
  if (event.type === 'presence.snapshot') {
    return event.data.known ? { of, online: new Set(event.data.online) } : undefined
  }
  // Chưa có ảnh chụp thì một thay đổi lẻ không đủ để biết gì.
  if (known?.of !== of) return known
  const { userId, online } = event.data
  if (known.online.has(userId) === online) return known
  const next = new Set(known.online)
  if (online) next.add(userId)
  else next.delete(userId)
  return { of, online: next }
}

/** Trạng thái online tách khỏi các con số của chuông, để bạn bè ra vào không vẽ lại chuông. */
export function PresenceProvider({ children }: { children: ReactNode }) {
  const myId = useAuth().user?.profile.sub
  const [known, setKnown] = useState<Known>()
  const feed = useCallback(
    (of: string, event?: PresenceEvent) => setKnown((it) => apply(it, of, event)),
    [],
  )
  return (
    <PresenceFeedContext value={feed}>
      <PresenceContext value={known && known.of === myId ? known.online : NOBODY}>
        {children}
      </PresenceContext>
    </PresenceFeedContext>
  )
}
