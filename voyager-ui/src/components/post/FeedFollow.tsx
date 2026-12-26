import { useRef, useState } from 'react'
import { socialService } from '@/services/socialService'
import type { ApiError } from '@/types/api'

/** Nút Theo dõi cạnh tên trên bảng tin: đổi ngay, lỗi thì trở lại và báo. */
export function FeedFollow({
  userId,
  following,
  onChange,
}: {
  userId: string
  following: boolean
  onChange: (following: boolean) => void
}) {
  const [error, setError] = useState<string>()
  const sending = useRef(false)

  const toggle = async () => {
    if (sending.current) return
    sending.current = true
    setError(undefined)
    onChange(!following)
    try {
      await (following ? socialService.unfollow(userId) : socialService.follow(userId))
    } catch (failure) {
      onChange(following)
      setError(
        (failure as ApiError).code === 'NOT_FOLLOWABLE'
          ? 'Người này không cho theo dõi.'
          : 'Chưa làm được. Vui lòng thử lại.',
      )
    }
    sending.current = false
  }

  return (
    <>
      <span aria-hidden className="mx-1 text-ink-2">
        ·
      </span>
      <button
        type="button"
        aria-pressed={following}
        onClick={() => void toggle()}
        className="cursor-pointer rounded-full px-1 text-sm font-semibold text-primary hover:underline focus-visible:shadow-focus focus-visible:outline-none"
      >
        {following ? 'Đang theo dõi' : 'Theo dõi'}
      </button>
      {error && (
        <span role="alert" className="block text-sm font-normal text-danger">
          {error}
        </span>
      )}
    </>
  )
}
