import { useState } from 'react'
import { userService } from '@/services/userService'
import type { UserProfile, Visibility } from '@/types/api'

const LEVELS: Record<Visibility, string> = {
  MEMBERS: 'Người đã đăng nhập',
  FRIENDS: 'Bạn bè',
  ONLY_ME: 'Chỉ mình tôi',
}

/** Đổi là có hiệu lực ngay, không chờ nút Lưu hồ sơ. */
export function VisibilityPicker({
  profile,
  onChange,
}: {
  profile: UserProfile
  onChange: (profile: UserProfile) => void
}) {
  const [state, setState] = useState<'saving' | 'saved' | 'failed'>()

  const change = async (visibility: Visibility) => {
    setState('saving')
    try {
      onChange(await userService.changeVisibility(visibility))
      setState('saved')
    } catch {
      setState('failed')
    }
  }

  return (
    <div className="flex flex-wrap items-center gap-2 text-sm">
      {state === 'saved' && (
        <span role="status" className="text-xs text-primary">
          Đã đổi.
        </span>
      )}
      {state === 'failed' && (
        <span role="alert" className="text-xs text-danger">
          Chưa đổi được. Vui lòng thử lại.
        </span>
      )}
      <label className="flex flex-wrap items-center gap-2 text-xs font-semibold text-ink-2">
        Ai xem được hồ sơ
        <select
          value={profile.visibility}
          disabled={state === 'saving'}
          onChange={(event) => void change(event.target.value as Visibility)}
          className="rounded-2xl border border-line bg-white px-3 py-2 text-sm font-normal text-ink outline-none focus:border-primary focus:shadow-focus"
        >
          {Object.entries(LEVELS).map(([code, label]) => (
            <option key={code} value={code}>
              {label}
            </option>
          ))}
        </select>
      </label>
      <p className="text-xs text-ink-2">Bài viết đã đăng giữ nguyên mức xem của từng bài.</p>
      <p className="text-xs text-ink-2">Đánh giá địa điểm vẫn công khai, kể cả khi hồ sơ kín.</p>
    </div>
  )
}
