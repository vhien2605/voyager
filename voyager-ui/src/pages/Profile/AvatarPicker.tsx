import { useEffect, useState, type ChangeEvent, type ReactNode } from 'react'
import { AvatarImage } from '@/components/common/PersonAvatar'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'

const TYPES = ['image/jpeg', 'image/png', 'image/webp']
const MAX_BYTES = 5_242_880
/** Số lần hỏi lại trước khi thôi đợi; với nhịp mặc định là một phút. */
const MAX_POLLS = 40

export function AvatarPicker({
  profile,
  onChange,
  pollMs = 1500,
  children,
}: {
  profile: UserProfile
  onChange: (profile: UserProfile) => void
  pollMs?: number
  children?: ReactNode
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [polls, setPolls] = useState(0)

  const { status, url128, url512, error: failure } = profile.avatar
  const processing = status === 'PROCESSING'
  const gaveUp = processing && polls >= MAX_POLLS

  useEffect(() => {
    if (!processing || gaveUp) return
    const timer = setTimeout(() => {
      userService
        .getMe()
        .then(onChange)
        // Lỗi tạm thời: lần sau hỏi lại.
        .catch(() => undefined)
        .finally(() => setPolls((count) => count + 1))
    }, pollMs)
    return () => clearTimeout(timer)
  }, [processing, gaveUp, polls, pollMs, onChange])

  const upload = async (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0]
    // Cho phép chọn lại đúng file đó.
    event.target.value = ''
    if (!file) return
    if (!TYPES.includes(file.type)) return setError('Chỉ nhận ảnh JPG, PNG hoặc WebP.')
    if (file.size > MAX_BYTES) return setError('Ảnh tối đa 5 MB.')
    setError(undefined)
    setPolls(0)
    setBusy(true)
    try {
      const avatar = await userService.uploadAvatar(file)
      onChange({ ...profile, avatar })
    } catch {
      setError('Chưa tải được ảnh. Vui lòng thử lại.')
    } finally {
      setBusy(false)
    }
  }

  const rejected =
    failure === 'PROCESSING_FAILED'
      ? 'Chưa xử lý được ảnh do lỗi tạm thời. Vui lòng tải ảnh lên lại.'
      : 'Ảnh vừa chọn không dùng được. Hãy chọn ảnh khác.'
  const problem = error ?? (status === 'FAILED' ? rejected : undefined)
  const waiting = busy
    ? 'Đang tải ảnh lên…'
    : gaveUp
      ? 'Ảnh đang được xử lý lâu hơn thường lệ. Tải lại trang sau ít phút.'
      : processing
        ? 'Đang xử lý ảnh…'
        : undefined

  return (
    <div className="flex min-w-0 items-center gap-3">
      <label
        title="Đổi ảnh đại diện"
        className="group relative grid size-16 shrink-0 cursor-pointer place-items-center overflow-hidden rounded-full bg-pc font-display text-xl font-bold text-primary shadow-soft focus-within:shadow-focus"
      >
        {url128 || url512 ? (
          <AvatarImage files={profile.avatar} rem={4} alt="Ảnh đại diện" />
        ) : (
          <span aria-hidden>{profile.displayName.trim().charAt(0).toUpperCase()}</span>
        )}
        <span
          aria-hidden
          className="absolute inset-x-0 bottom-0 bg-ink/60 text-center text-xs font-semibold text-white"
        >
          Đổi
        </span>
        <input
          type="file"
          accept={TYPES.join(',')}
          aria-label="Đổi ảnh đại diện"
          className="sr-only"
          disabled={busy}
          onChange={(event) => void upload(event)}
        />
      </label>
      <div className="min-w-0">
        {children}
        {waiting && (
          <p role="status" className="text-sm text-primary">
            {waiting}
          </p>
        )}
        {problem && !waiting && (
          <p role="alert" className="text-sm text-danger">
            {problem}
          </p>
        )}
      </div>
    </div>
  )
}
