import { useCallback, useEffect, useRef } from 'react'
import { ShortNotice } from '@/components/common/ShortNotice'

/** Đứng thay thẻ bài vừa mất; hết thông báo thì nơi dùng gỡ thẻ. */
export function GoneNotice({ onDone }: { onDone: () => void }) {
  const done = useRef(onDone)
  useEffect(() => {
    done.current = onDone
  })
  // Giữ nguyên giữa các lần vẽ, để đồng hồ của thông báo không đếm lại.
  const finish = useCallback(() => done.current(), [])

  return (
    <ShortNotice contentKey="gone" closeLabel="Đóng thông báo" onDone={finish}>
      <p className="grow self-center px-2 font-semibold">Bài viết không còn xem được</p>
    </ShortNotice>
  )
}
