import { useLayoutEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { publicProfilePath } from '@/constants/paths'
import { userService } from '@/services/userService'
import type { ApiError, UserProfile } from '@/types/api'

const day = new Intl.DateTimeFormat('vi-VN')
const RULE = 'Tên dài 3 đến 30 ký tự, bắt đầu bằng chữ; chỉ gồm chữ không dấu, số, dấu . và _.'

function explain(error: ApiError) {
  if (error.code === 'USERNAME_TAKEN') return 'Tên này đã có người dùng. Hãy chọn tên khác.'
  if (error.code === 'USERNAME_COOLDOWN' && error.availableAt) {
    return `Bạn đổi được tên lần nữa từ ngày ${day.format(new Date(error.availableAt))}.`
  }
  return error.field === 'username' ? RULE : 'Chưa đổi được tên. Vui lòng thử lại.'
}

export function UsernameEditor({
  profile,
  onChange,
}: {
  profile: UserProfile
  onChange: (profile: UserProfile) => void
}) {
  const [draft, setDraft] = useState<string>()
  const [error, setError] = useState<string>()
  const [busy, setBusy] = useState(false)

  const input = useRef<HTMLInputElement>(null)
  const line = useRef<HTMLParagraphElement>(null)
  const closed = useRef(false)

  // Form đóng thì trả tiêu điểm về nút đổi tên; đang trong thời gian chờ thì về @username.
  useLayoutEffect(() => {
    if (draft !== undefined || !closed.current) return
    closed.current = false
    ;(line.current?.querySelector('button') ?? line.current?.querySelector('a'))?.focus()
  }, [draft])

  const close = () => {
    closed.current = true
    setDraft(undefined)
    setError(undefined)
  }

  const save = async (event: FormEvent) => {
    event.preventDefault()
    setError(undefined)
    setBusy(true)
    try {
      onChange(await userService.changeUsername(draft ?? ''))
      close()
    } catch (reason) {
      setError(explain(reason as ApiError))
      input.current?.focus()
    } finally {
      setBusy(false)
    }
  }

  if (draft === undefined) {
    return (
      <p ref={line} className="flex flex-wrap items-baseline gap-x-2 text-sm">
        <Link
          to={publicProfilePath(profile.username)}
          title="Xem hồ sơ công khai của bạn"
          className="font-semibold break-all text-primary hover:underline"
        >
          @{profile.username}
        </Link>
        {profile.usernameChangeableAt ? (
          <span className="text-xs text-ink-2">
            Đổi được từ {day.format(new Date(profile.usernameChangeableAt))}
          </span>
        ) : (
          <button
            type="button"
            onClick={() => setDraft('')}
            className="cursor-pointer rounded-full px-2 text-xs font-semibold text-ink-2 underline hover:text-primary focus-visible:shadow-focus focus-visible:outline-none"
          >
            Đổi @username
          </button>
        )}
      </p>
    )
  }

  return (
    <form onSubmit={(event) => void save(event)} className="my-1">
      <div className="flex flex-wrap items-center gap-2">
        <input
          ref={input}
          autoFocus
          aria-label="@username mới"
          placeholder={profile.username}
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          maxLength={31}
          autoCapitalize="none"
          autoComplete="off"
          spellCheck={false}
          className="w-44 max-w-full rounded-2xl border border-line bg-white px-3 py-1 text-sm outline-none focus:border-primary focus:shadow-focus"
        />
        <button
          type="submit"
          disabled={busy}
          className="cursor-pointer rounded-full bg-primary px-3 py-1 text-xs font-semibold text-white hover:bg-primary-dark focus-visible:shadow-focus focus-visible:outline-none disabled:opacity-40"
        >
          Lưu tên
        </button>
        <button
          type="button"
          onClick={close}
          className="cursor-pointer rounded-full px-3 py-1 text-xs font-semibold text-ink-2 hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
        >
          Huỷ
        </button>
      </div>
      {error && (
        <p role="alert" className="mt-1 text-xs text-danger">
          {error}
        </p>
      )}
    </form>
  )
}
