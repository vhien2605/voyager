import { useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { socialService } from '@/services/socialService'
import type { ApiError } from '@/types/api'

export function FollowButton({
  userId,
  following,
  onChange,
}: {
  userId: string
  following: boolean
  onChange: (following: boolean) => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  // Không dùng `disabled`: nút đang có tiêu điểm mà bị khoá thì bàn phím mất chỗ.
  const sending = useRef(false)

  const toggle = async () => {
    if (sending.current) return
    sending.current = true
    setBusy(true)
    setError(undefined)
    try {
      await (following ? socialService.unfollow(userId) : socialService.follow(userId))
      onChange(!following)
    } catch (failure) {
      setError(
        (failure as ApiError).code === 'NOT_FOLLOWABLE'
          ? 'Người này không cho theo dõi.'
          : 'Chưa làm được. Vui lòng thử lại.',
      )
    } finally {
      sending.current = false
      setBusy(false)
    }
  }

  return (
    <div>
      <Button
        variant="soft"
        aria-pressed={following}
        aria-disabled={busy}
        onClick={() => void toggle()}
      >
        <span aria-hidden className="mr-2 flex">
          <span className="material-symbols-outlined">{following ? 'check' : 'rss_feed'}</span>
        </span>
        {following ? 'Đang theo dõi' : 'Theo dõi'}
      </Button>
      {error && (
        <p role="alert" className="mt-1 text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
