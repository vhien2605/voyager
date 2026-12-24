import { useEffect, useState } from 'react'
import type { Person, Relationship } from '@/types/api'

/** Danh sách người theo trang, nối dần khi bấm Xem thêm. `load` phải giữ nguyên giữa các lần vẽ. */
export function usePeopleList<T extends Pick<Person, 'userId' | 'relationship'> = Person>(
  load: (page: number) => Promise<{ items: T[]; total: number }>,
) {
  const [page, setPage] = useState(0)
  const [list, setList] = useState<{ items: T[]; total: number }>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let active = true
    load(page).then(
      (found) =>
        active &&
        setList((shown) =>
          page === 0 || !shown ? found : { ...found, items: [...shown.items, ...found.items] },
        ),
      () => active && setFailed(true),
    )
    return () => {
      active = false
    }
  }, [load, page])

  // Người vừa xử lý ở lại với trạng thái mới, để danh sách không nhảy dưới tay người bấm.
  const update = (userId: string, relationship: Relationship) =>
    setList(
      (shown) =>
        shown && {
          ...shown,
          items: shown.items.map((it) => (it.userId === userId ? { ...it, relationship } : it)),
        },
    )

  const remove = (userId: string) =>
    setList(
      (shown) =>
        shown && {
          items: shown.items.filter((it) => it.userId !== userId),
          total: shown.total - 1,
        },
    )

  const hasMore = !!list && list.items.length < list.total
  return { list, failed, update, remove, hasMore, more: () => setPage(page + 1) }
}
