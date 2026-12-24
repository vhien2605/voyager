import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { Button } from '@/components/common/Button'
import { conversationPath } from '@/constants/paths'
import { messageService } from '@/services/messageService'
import type { ApiError } from '@/types/api'

export function MessageButton({
  userId,
  name,
  named = false,
}: {
  userId: string
  name: string
  /** Trong danh sách: nhãn nút kèm tên người, để phân biệt giữa các thẻ. */
  named?: boolean
}) {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const opening = useRef(false)
  /** Đường dẫn đang mở; null khi nút đã bị gỡ khỏi trang. */
  const at = useRef<string | null>(pathname)
  useEffect(() => {
    at.current = pathname
    return () => {
      at.current = null
    }
  }, [pathname])

  // Bấm hai lần chỉ hỏi một lần; máy chủ vẫn trả cùng một cuộc nếu có hỏi lại.
  const open = async () => {
    if (opening.current) return
    opening.current = true
    setBusy(true)
    setError(undefined)
    const from = pathname
    try {
      const { id } = await messageService.openDirect(userId)
      // Người dùng đã sang trang khác trong lúc chờ thì không kéo họ về.
      if (at.current === from) void navigate(conversationPath(id))
    } catch (failure) {
      setError(
        (failure as ApiError).status === 403
          ? 'Bạn không nhắn tin được với người này.'
          : 'Chưa mở được cuộc trò chuyện. Vui lòng thử lại.',
      )
    }
    opening.current = false
    setBusy(false)
  }

  return (
    <div className="flex flex-col items-stretch gap-1">
      <Button
        aria-label={named ? `Nhắn tin ${name}` : undefined}
        aria-disabled={busy}
        onClick={() => void open()}
      >
        <span aria-hidden className="mr-2 flex">
          <span className="material-symbols-outlined">chat</span>
        </span>
        Nhắn tin
      </Button>
      {error && (
        <p role="alert" className="text-center text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
