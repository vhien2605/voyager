import { useEffect, useState } from 'react'
import { useAuth } from '@/hooks/useAuth'
import { socialService } from '@/services/socialService'
import type { Person } from '@/types/api'

/** Cỡ trang lớn nhất API bạn bè cho, cũng là cỡ của socialService. */
const PAGE = 20

/**
 * Mọi bạn bè. API chỉ có phân trang, không tìm: lấy lần lượt hết các trang, nơi dùng tự lọc.
 * `enabled` tắt thì chưa tải; đã tải rồi thì không tải lại.
 */
export function useFriends(enabled = true) {
  const myId = useAuth().user?.profile.sub ?? ''
  const [friends, setFriends] = useState<Person[]>()
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  const [wanted, setWanted] = useState(enabled)
  if (enabled && !wanted) setWanted(true)

  useEffect(() => {
    if (!wanted) return
    let alive = true
    const load = async () => {
      const all = new Map<string, Person>()
      for (let page = 0; alive; page++) {
        const found = await socialService.getConnections(myId, 'friends', page)
        found.items.forEach((it) => all.set(it.userId, it))
        if (!found.items.length || (page + 1) * PAGE >= found.total) break
      }
      if (alive) setFriends([...all.values()])
    }
    load().catch(() => alive && setFailed(true))
    return () => {
      alive = false
    }
  }, [myId, attempt, wanted])

  const retry = () => {
    setFailed(false)
    setAttempt((it) => it + 1)
  }
  return { friends, failed, retry }
}
