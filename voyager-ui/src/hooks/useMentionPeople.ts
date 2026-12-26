import { useEffect, useState } from 'react'
import { useAuth } from '@/hooks/useAuth'
import { useFriends } from '@/hooks/useFriends'
import { postService } from '@/services/postService'
import type { ChatPerson } from '@/types/api'
import { fold, personName } from '@/utils/chat'

const SHOWN = 8

/**
 * Người nhắc được khớp `query` (undefined: không hỏi): người trong bài `postId` nếu có, rồi bạn bè.
 * Tìm theo tên và @username, không tính dấu.
 */
export function useMentionPeople(query: string | undefined, postId?: string): ChatPerson[] {
  const me = useAuth().user?.profile.sub
  const asking = query !== undefined
  const { friends } = useFriends(asking)
  const [inPost, setInPost] = useState<ChatPerson[]>([])

  useEffect(() => {
    if (query === undefined || !postId) return
    let active = true
    // Không hỏi được thì vẫn còn bạn bè.
    postService.people(postId, query).then(
      (found) => active && setInPost(found),
      () => {},
    )
    return () => {
      active = false
    }
  }, [query, postId])

  if (!asking) return []
  const wanted = fold(query)
  const all = new Map<string, ChatPerson>()
  for (const it of [...inPost, ...(friends ?? [])]) all.set(it.userId, it)
  return [...all.values()]
    .filter(
      (it) =>
        it.userId !== me &&
        (fold(personName(it)).includes(wanted) || fold(it.username ?? '').includes(wanted)),
    )
    .slice(0, SHOWN)
}
