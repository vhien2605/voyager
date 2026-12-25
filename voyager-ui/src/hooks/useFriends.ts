import { useEffect, useState } from 'react'
import { useAuth } from '@/hooks/useAuth'
import { socialService } from '@/services/socialService'
import type { Person } from '@/types/api'

/** Cỡ trang lớn nhất API bạn bè cho, cũng là cỡ của socialService. */
const PAGE = 20

/** API bạn bè chỉ có phân trang, không tìm: lấy lần lượt hết các trang rồi lọc ở đây. */
export function useFriends() {
  const myId = useAuth().user?.profile.sub ?? ''
  const [friends, setFriends] = useState<Person[]>()
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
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
  }, [myId, attempt])

  const retry = () => {
    setFailed(false)
    setAttempt((it) => it + 1)
  }
  return { friends, failed, retry }
}
