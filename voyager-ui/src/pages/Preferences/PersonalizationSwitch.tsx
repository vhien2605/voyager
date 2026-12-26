import { useRef, useState } from 'react'
import { userService } from '@/services/userService'

/** Công tắc lưu ngay bằng API riêng, không đi cùng biểu mẫu sở thích. */
export function PersonalizationSwitch({ initial }: { initial: boolean }) {
  const [on, setOn] = useState(initial)
  const [error, setError] = useState<string>()
  const sending = useRef(false)

  const change = async (enabled: boolean) => {
    if (sending.current) return
    sending.current = true
    setError(undefined)
    setOn(enabled)
    try {
      await userService.setPersonalization(enabled)
    } catch {
      setOn(!enabled)
      setError('Chưa lưu được. Vui lòng thử lại.')
    }
    sending.current = false
  }

  return (
    <div className="mt-4">
      <label className="flex cursor-pointer items-center justify-between gap-4 rounded-2xl border border-line px-4 py-3 has-checked:border-primary has-checked:bg-pc">
        <span>
          <span className="block text-sm font-semibold">Cá nhân hoá bảng tin</span>
          <span className="block text-xs text-ink-2">
            Bật thì bảng tin chọn bài theo sở thích và những gì bạn, bạn bè đã tương tác; tắt thì
            chỉ theo độ mới và mức quan tâm chung, còn tương tác của bạn vẫn được tính vào số chung
            và đề xuất cho bạn bè.
          </span>
        </span>
        <input
          type="checkbox"
          role="switch"
          className="size-5 shrink-0 accent-primary"
          checked={on}
          onChange={(event) => void change(event.target.checked)}
        />
      </label>
      {error && (
        <p role="alert" className="mt-2 text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
