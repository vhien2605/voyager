import { useEffect, useRef, useState } from 'react'
import type { Person, Relationship } from '@/types/api'

/** Cỡ trang của socialService. */
const SIZE = 20

interface List<T> {
  items: T[]
  total: number
  hasMore: boolean
}

/** Danh sách người theo trang (offset), nối dần khi bấm Xem thêm. `load` phải giữ nguyên giữa
 *  các lần vẽ; `reloadKey` đổi thì tải lại từ đầu. */
export function usePeopleList<T extends Pick<Person, 'userId' | 'relationship'> = Person>(
  load: (page: number) => Promise<{ items: T[]; total: number }>,
  reloadKey?: number,
) {
  const [list, setList] = useState<List<T>>()
  const [failed, setFailed] = useState(false)
  const [loading, setLoading] = useState(false)
  // Người đã xử lý có thể đã rời danh sách trên máy chủ, làm các trang sau dồn lên.
  const handled = useRef(new Set<string>())
  const removed = useRef(new Set<string>())
  const busy = useRef(false)
  /** Tăng mỗi lần tải lại từ đầu, để bỏ câu trả lời của lượt cũ. */
  const round = useRef(0)

  useEffect(() => {
    const rounds = round
    const mine = ++rounds.current
    busy.current = false
    load(0).then(
      ({ items, total }) => {
        if (mine !== round.current) return
        handled.current.clear()
        removed.current.clear()
        setList({ items, total, hasMore: items.length < total })
        setFailed(false)
        setLoading(false)
      },
      () => {
        if (mine !== round.current) return
        setFailed(true)
        setLoading(false)
      },
    )
    return () => {
      rounds.current++
    }
  }, [load, reloadKey])

  const more = async () => {
    if (busy.current || !list) return
    busy.current = true
    setLoading(true)
    setFailed(false)
    const mine = round.current
    const seen = new Set(list.items.map((it) => it.userId))
    const start = Math.floor(
      list.items.filter((it) => !handled.current.has(it.userId)).length / SIZE,
    )
    let fresh: T[] = []
    let total = list.total
    let last = false
    const scan = async (from: number, to: number) => {
      let overlapped = false
      for (let page = from; page < to; page++) {
        const found = await load(page)
        total = found.total
        last = (page + 1) * SIZE >= total
        const news = found.items.filter(
          (it) => !seen.has(it.userId) && !removed.current.has(it.userId),
        )
        news.forEach((it) => seen.add(it.userId))
        fresh = [...fresh, ...news]
        if (found.items.length === 0) return
        // Trang lẫn người đã hiện thì lấy thêm một trang, để một lần bấm không chỉ ra vài người.
        if (fresh.length > 0 && (overlapped || news.length === found.items.length)) return
        overlapped = fresh.length > 0
        if (overlapped && last) return
      }
    }
    try {
      await scan(start, Infinity)
      // Không còn ai phía sau: người mới chen vào làm người cũ dồn xuống, còn họ nằm ở đầu.
      if (fresh.length === 0) await scan(0, start)
      if (mine !== round.current) return
      setList((shown) => {
        if (!shown) return shown
        const items = [...shown.items, ...fresh]
        const present = items.filter((it) => !handled.current.has(it.userId)).length
        const hasMore = fresh.length > 0 && present < total && !(last && items.length >= total)
        return { items, total, hasMore }
      })
    } catch {
      if (mine === round.current) setFailed(true)
    }
    if (mine === round.current) {
      busy.current = false
      setLoading(false)
    }
  }

  // Người vừa xử lý ở lại với trạng thái mới, để danh sách không nhảy dưới tay người bấm.
  const update = (userId: string, relationship: Relationship) => {
    handled.current.add(userId)
    setList(
      (shown) =>
        shown && {
          ...shown,
          items: shown.items.map((it) => (it.userId === userId ? { ...it, relationship } : it)),
        },
    )
  }

  const remove = (userId: string) => {
    removed.current.add(userId)
    setList((shown) => {
      if (!shown?.items.some((it) => it.userId === userId)) return shown
      const items = shown.items.filter((it) => it.userId !== userId)
      return { ...shown, items, total: shown.total - 1 }
    })
  }

  return { list, failed, loading, update, remove, hasMore: !!list?.hasMore, more }
}
