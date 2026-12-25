import { useLayoutEffect, useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { forgetKeptLists } from '@/hooks/usePostList'
import { useNotifications } from '@/hooks/useNotifications'
import { socialService } from '@/services/socialService'
import type { ApiError, Person, Relationship } from '@/types/api'

const when = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'short', timeStyle: 'short' })

function explain({ code, status, retryAt }: ApiError) {
  if (code === 'FRIEND_REQUEST_LIMIT') {
    return `Bạn đã gửi quá nhiều lời mời. Gửi tiếp được từ ${retryAt ? when.format(new Date(retryAt)) : 'ngày mai'}.`
  }
  if (code === 'REQUEST_GONE') return 'Lời mời này không còn nữa.'
  return status === 404 ? 'Không tìm thấy người dùng này.' : 'Chưa làm được. Vui lòng thử lại.'
}

function Icon({ name }: { name: string }) {
  return (
    <span aria-hidden className="mr-2 flex">
      <span className="material-symbols-outlined">{name}</span>
    </span>
  )
}

/** Nút theo quan hệ hiện tại; nơi gọi giữ quan hệ và nhận giá trị mới. */
export function FriendActions({
  person,
  onChange,
  stacked = false,
  named = false,
}: {
  person: Pick<Person, 'userId' | 'displayName' | 'relationship'>
  onChange: (relationship: Relationship) => void
  /** Trong thẻ: nút rộng hết thẻ, xếp dọc. */
  stacked?: boolean
  /** Trong danh sách: nhãn nút kèm tên người, để phân biệt giữa các dòng. */
  named?: boolean
}) {
  const { refresh } = useNotifications()
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()
  const root = useRef<HTMLDivElement>(null)
  /** Người dùng đang đứng ở đây bằng tiêu điểm, nút đổi thì phải đưa tiêu điểm theo. */
  const holding = useRef(false)
  const hold = () => (holding.current = !!root.current?.contains(document.activeElement))
  const label = (action: string) => (named ? `${action} ${person.displayName}` : undefined)

  useLayoutEffect(() => {
    if (busy || !holding.current) return
    const at = document.activeElement
    if (at && at !== document.body && !root.current?.contains(at)) {
      holding.current = false
      return
    }
    const safe = root.current?.querySelector<HTMLElement>('[data-safe]')
    ;(safe ?? root.current?.querySelector('button'))?.focus()
  }, [busy, asking, person.relationship])

  const run = async (action: (userId: string) => Promise<Relationship>) => {
    hold()
    setBusy(true)
    setError(undefined)
    try {
      const relationship = await action(person.userId)
      forgetKeptLists()
      onChange(relationship)
      refresh()
    } catch (failure) {
      const problem = failure as ApiError
      setError(explain(problem))
      if (problem.code === 'REQUEST_GONE') onChange('NONE')
    } finally {
      setBusy(false)
      setAsking(false)
    }
  }

  if (person.relationship === 'SELF') return null
  return (
    <div
      ref={root}
      className={
        stacked ? 'flex flex-col gap-2 [&>button]:px-2' : 'flex flex-wrap items-center gap-2'
      }
    >
      {person.relationship === 'NONE' && (
        <Button
          aria-label={label('Kết bạn')}
          disabled={busy}
          onClick={() => void run(socialService.invite)}
        >
          <Icon name="person_add" />
          Kết bạn
        </Button>
      )}
      {person.relationship === 'OUTGOING' && (
        <Button
          variant="soft"
          aria-label={label('Huỷ lời mời')}
          disabled={busy}
          onClick={() => void run(socialService.removeRequest)}
        >
          Huỷ lời mời
        </Button>
      )}
      {person.relationship === 'INCOMING' && (
        <>
          <Button
            aria-label={label('Chấp nhận')}
            disabled={busy}
            onClick={() => void run(socialService.accept)}
          >
            Chấp nhận
          </Button>
          <Button
            variant="soft"
            aria-label={label('Từ chối')}
            disabled={busy}
            onClick={() => void run(socialService.removeRequest)}
          >
            Từ chối
          </Button>
        </>
      )}
      {person.relationship === 'FRIENDS' && !asking && (
        <Button
          variant="soft"
          aria-label={label('Bạn bè')}
          disabled={busy}
          onClick={() => {
            hold()
            setAsking(true)
          }}
        >
          <Icon name="how_to_reg" />
          Bạn bè
        </Button>
      )}
      {person.relationship === 'FRIENDS' && asking && (
        <>
          <span className="min-w-0 text-sm wrap-anywhere">
            Huỷ kết bạn với {person.displayName}?
          </span>
          <Button
            aria-label={label('Huỷ kết bạn')}
            disabled={busy}
            onClick={() => void run(socialService.unfriend)}
          >
            Huỷ kết bạn
          </Button>
          <Button
            data-safe
            variant="ghost"
            aria-label={label('Giữ lại')}
            disabled={busy}
            onClick={() => {
              hold()
              setAsking(false)
            }}
          >
            Giữ lại
          </Button>
        </>
      )}
      {error && (
        <p role="alert" className="w-full text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
