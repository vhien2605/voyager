import { createContext } from 'react'
import type { PresenceEvent } from '@/types/api'

/** Id những người bạn đang online; không biết thì rỗng. */
export const PresenceContext = createContext<ReadonlySet<string>>(new Set())

/** Nơi giữ kết nối đưa tin vào; không kèm tin nghĩa là không còn biết gì. */
export const PresenceFeedContext = createContext<(of: string, event?: PresenceEvent) => void>(
  () => {},
)
