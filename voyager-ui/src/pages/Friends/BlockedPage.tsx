import { useLayoutEffect, useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { forgetKeptLists } from '@/hooks/usePostList'
import { usePeopleList } from '@/hooks/usePeopleList'
import { socialService } from '@/services/socialService'

/** Tên không dẫn tới hồ sơ: đang chặn thì hồ sơ của họ trả về không tìm thấy. */
export function BlockedPage() {
  useDocumentTitle('Đã chặn')
  const { list, failed, loading, remove, hasMore, more } = usePeopleList(socialService.getBlocked)
  const [busy, setBusy] = useState<ReadonlySet<string>>(new Set())
  const [stuck, setStuck] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  /** Nút cần lấy lại tiêu điểm: nút vừa khoá lúc chờ, hoặc nút cạnh dòng vừa mất. */
  const focusTo = useRef<string>(undefined)

  useLayoutEffect(() => {
    const id = focusTo.current
    if (id === undefined || busy.has(id)) return
    focusTo.current = undefined
    if (document.activeElement && document.activeElement !== document.body) return
    const next = root.current?.querySelector<HTMLElement>(`[data-unblock="${id}"]`)
    ;(next ?? root.current?.querySelector('h1'))?.focus()
  }, [list, busy])

  const unblock = async (userId: string, button: HTMLElement) => {
    const focused = document.activeElement === button
    setBusy((ids) => new Set(ids).add(userId))
    setStuck(false)
    try {
      await socialService.unblock(userId)
      forgetKeptLists()
      const items = list?.items ?? []
      const at = items.findIndex((it) => it.userId === userId)
      if (focused) focusTo.current = (items[at + 1] ?? items[at - 1])?.userId ?? ''
      remove(userId)
    } catch {
      if (focused) focusTo.current = userId
      setStuck(true)
    } finally {
      setBusy((ids) => new Set([...ids].filter((it) => it !== userId)))
    }
  }

  return (
    <div ref={root} className="mx-auto max-w-2xl">
      <h1 tabIndex={-1} className="font-display text-xl font-bold">
        Đã chặn{list && list.total > 0 && ` (${list.total})`}
      </h1>
      {(failed || stuck) && (
        <p role="alert" className="mt-3 text-sm text-danger">
          {stuck
            ? 'Chưa bỏ chặn được. Vui lòng thử lại.'
            : 'Không tải được danh sách. Vui lòng thử lại.'}
        </p>
      )}
      {!list && !failed && <p className="mt-3 text-ink-2">Đang tải…</p>}
      {list?.total === 0 && (
        <div className="mt-6">
          <EmptyState icon="block" title="Bạn chưa chặn ai">
            Muốn chặn một người, mở hồ sơ của họ rồi bấm nút ba chấm.
          </EmptyState>
        </div>
      )}
      {list && list.items.length > 0 && (
        <>
          <p className="mt-1 text-ink-2">
            Bỏ chặn không khôi phục bạn bè hay theo dõi; hai bên phải kết nối lại.
          </p>
          <ul className="mt-4 divide-y divide-line rounded-3xl bg-white px-4 shadow-card">
            {list.items.map((person) => (
              <li key={person.userId} className="flex flex-wrap items-center gap-3 py-4">
                <PersonAvatar
                  person={{ displayName: person.displayName ?? '?', avatar: person.avatar }}
                  size={12}
                  className="text-lg"
                />
                <span className="min-w-0 flex-[1_1_10rem]">
                  <span className="block truncate font-display font-bold">
                    {person.displayName ?? 'Người dùng không hiển thị'}
                  </span>
                  {person.username && (
                    <span className="block truncate text-sm text-ink-2">@{person.username}</span>
                  )}
                </span>
                <Button
                  variant="soft"
                  data-unblock={person.userId}
                  aria-label={`Bỏ chặn ${person.displayName ?? 'Người dùng không hiển thị'}`}
                  disabled={busy.has(person.userId)}
                  onClick={(event) => void unblock(person.userId, event.currentTarget)}
                >
                  Bỏ chặn
                </Button>
              </li>
            ))}
          </ul>
        </>
      )}
      {hasMore && (
        <Button
          variant="outline"
          className="mt-4 w-full"
          aria-disabled={loading}
          onClick={() => void more()}
        >
          Xem thêm
        </Button>
      )}
    </div>
  )
}
