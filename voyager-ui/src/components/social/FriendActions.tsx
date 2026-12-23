import { useState } from 'react'
import { Button } from '@/components/common/Button'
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
}: {
  person: Pick<Person, 'userId' | 'displayName' | 'relationship'>
  onChange: (relationship: Relationship) => void
  /** Trong thẻ: nút rộng hết thẻ, xếp dọc. */
  stacked?: boolean
}) {
  const { refresh } = useNotifications()
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()

  const run = async (action: (userId: string) => Promise<Relationship>) => {
    setBusy(true)
    setError(undefined)
    try {
      onChange(await action(person.userId))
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
      className={
        stacked ? 'flex flex-col gap-2 [&>button]:px-2' : 'flex flex-wrap items-center gap-2'
      }
    >
      {person.relationship === 'NONE' && (
        <Button disabled={busy} onClick={() => void run(socialService.invite)}>
          <Icon name="person_add" />
          Kết bạn
        </Button>
      )}
      {person.relationship === 'OUTGOING' && (
        <Button
          variant="soft"
          disabled={busy}
          onClick={() => void run(socialService.removeRequest)}
        >
          Huỷ lời mời
        </Button>
      )}
      {person.relationship === 'INCOMING' && (
        <>
          <Button disabled={busy} onClick={() => void run(socialService.accept)}>
            Chấp nhận
          </Button>
          <Button
            variant="soft"
            disabled={busy}
            onClick={() => void run(socialService.removeRequest)}
          >
            Từ chối
          </Button>
        </>
      )}
      {person.relationship === 'FRIENDS' && !asking && (
        <Button variant="soft" disabled={busy} onClick={() => setAsking(true)}>
          <Icon name="how_to_reg" />
          Bạn bè
        </Button>
      )}
      {person.relationship === 'FRIENDS' && asking && (
        <>
          <span className="text-sm">Huỷ kết bạn với {person.displayName}?</span>
          <Button disabled={busy} onClick={() => void run(socialService.unfriend)}>
            Huỷ kết bạn
          </Button>
          <Button variant="ghost" disabled={busy} onClick={() => setAsking(false)}>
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
