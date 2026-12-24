import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { usePeopleList } from '@/hooks/usePeopleList'
import { socialService } from '@/services/socialService'

/** Tên không dẫn tới hồ sơ: đang chặn thì hồ sơ của họ trả về không tìm thấy. */
export function BlockedPage() {
  useDocumentTitle('Đã chặn')
  const { list, failed, remove, hasMore, more } = usePeopleList(socialService.getBlocked)
  const [busy, setBusy] = useState<string>()
  const [stuck, setStuck] = useState(false)

  const unblock = async (userId: string) => {
    setBusy(userId)
    setStuck(false)
    try {
      await socialService.unblock(userId)
      remove(userId)
    } catch {
      setStuck(true)
    } finally {
      setBusy(undefined)
    }
  }

  return (
    <div className="mx-auto max-w-2xl">
      <h1 className="font-display text-xl font-bold">
        Đã chặn{list && list.total > 0 && ` (${list.total})`}
      </h1>
      {(failed || stuck) && (
        <p role="alert" className="mt-3 text-sm text-danger">
          {stuck
            ? 'Chưa bỏ chặn được. Vui lòng thử lại.'
            : 'Không tải được danh sách. Vui lòng thử lại.'}
        </p>
      )}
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
              <li key={person.userId} className="flex items-center gap-3 py-4">
                <PersonAvatar
                  person={{ displayName: person.displayName ?? '?', avatar: person.avatar }}
                  size={12}
                  className="text-lg"
                />
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-display font-bold">
                    {person.displayName ?? 'Người dùng không hiển thị'}
                  </span>
                  {person.username && (
                    <span className="block truncate text-sm text-ink-2">@{person.username}</span>
                  )}
                </span>
                <Button
                  variant="soft"
                  disabled={busy === person.userId}
                  onClick={() => void unblock(person.userId)}
                >
                  Bỏ chặn
                </Button>
              </li>
            ))}
          </ul>
        </>
      )}
      {hasMore && (
        <Button variant="outline" className="mt-4 w-full" onClick={more}>
          Xem thêm
        </Button>
      )}
    </div>
  )
}
