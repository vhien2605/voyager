import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { Button } from '@/components/common/Button'
import { inputClass } from '@/components/common/Field'
import { PATHS } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { socialService } from '@/services/socialService'
import type { Person } from '@/types/api'
import { fold } from '@/utils/chat'

/** Cỡ trang lớn nhất API bạn bè cho, cũng là cỡ của socialService. */
const PAGE = 20

/** API bạn bè chỉ có phân trang, không tìm: lấy lần lượt hết các trang rồi lọc ở đây. */
function useFriends() {
  const myId = useAuth().user?.profile.sub ?? ''
  const [friends, setFriends] = useState<Person[]>()
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let alive = true
    const load = async () => {
      const all = new Map<string, Person>()
      for (let page = 0; alive; page++) {
        const found = await socialService.getConnections(myId, 'friends', page)
        found.items.forEach((it) => all.set(it.userId, it))
        if (!found.items.length || (page + 1) * PAGE >= found.total) break
      }
      if (alive) setFriends([...all.values()])
    }
    load().catch(() => alive && setFailed(true))
    return () => {
      alive = false
    }
  }, [myId, attempt])

  const retry = () => {
    setFailed(false)
    setAttempt((it) => it + 1)
  }
  return { friends, failed, retry }
}

/** Chọn bạn bè: tìm theo tên hay @username, không tính dấu và hoa thường. */
export function PeoplePicker({
  exclude,
  selected,
  onChange,
  max,
}: {
  /** Những người đã ở trong nhóm. */
  exclude?: ReadonlySet<string>
  /** Đúng thứ tự đã chọn. */
  selected: Person[]
  onChange: (next: Person[]) => void
  max: number
}) {
  const { friends, failed, retry } = useFriends()
  const [query, setQuery] = useState('')
  const input = useRef<HTMLInputElement>(null)
  const wanted = fold(query.trim().replace(/^@/, ''))
  const candidates = friends?.filter((it) => !exclude?.has(it.userId))
  const shown = candidates?.filter(
    (it) => fold(it.displayName).includes(wanted) || fold(it.username).includes(wanted),
  )
  const chosen = new Set(selected.map((it) => it.userId))
  const remove = (userId: string) => onChange(selected.filter((it) => it.userId !== userId))

  return (
    <div className="mt-3">
      <input
        ref={input}
        type="search"
        aria-label="Tìm bạn bè"
        placeholder="Tìm bạn bè"
        value={query}
        onChange={(event) => setQuery(event.target.value)}
        // Enter trong ô tìm không được gửi cả biểu mẫu.
        onKeyDown={(event) => event.key === 'Enter' && event.preventDefault()}
        className={inputClass}
      />
      <p aria-live="polite" className="mt-2 text-xs font-semibold text-ink-2">
        Đã chọn {selected.length}/{max}
      </p>
      {selected.length > 0 && (
        <ul className="mt-1 flex max-h-24 flex-wrap gap-1 overflow-y-auto p-1">
          {selected.map((it) => (
            <li key={it.userId} className="max-w-full">
              <button
                type="button"
                aria-label={`Bỏ ${it.displayName}`}
                onClick={() => {
                  // Nút sắp biến mất: tiêu điểm về ô tìm.
                  input.current?.focus()
                  remove(it.userId)
                }}
                className="flex max-w-full cursor-pointer items-center gap-1 rounded-full bg-pc py-1 pr-2 pl-3 text-sm font-semibold text-primary-dark focus-visible:shadow-focus focus-visible:outline-none"
              >
                <bdi className="truncate">{it.displayName}</bdi>
                <span aria-hidden className="material-symbols-outlined">
                  close
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="mt-2 h-[30dvh] max-h-64 overflow-y-auto rounded-2xl border border-line p-1">
        {failed && (
          <div role="alert" className="p-2 text-sm text-danger">
            <p>Chưa tải được danh sách bạn bè.</p>
            <Button variant="outline" onClick={retry} className="mt-2">
              Thử lại
            </Button>
          </div>
        )}
        {!friends && !failed && <p className="p-2 text-sm text-ink-2">Đang tải…</p>}
        {friends && friends.length === 0 && (
          <p className="p-2 text-sm text-ink-2">
            Bạn chưa có người bạn nào.{' '}
            <Link to={PATHS.people} className="font-semibold text-primary underline">
              Tìm bạn bè
            </Link>
          </p>
        )}
        {!!friends?.length && candidates?.length === 0 && (
          <p className="p-2 text-sm text-ink-2">Mọi người bạn của bạn đã ở trong nhóm.</p>
        )}
        {!!candidates?.length && shown?.length === 0 && (
          <p className="p-2 text-sm text-ink-2">Không tìm thấy người bạn nào.</p>
        )}
        <ul>
          {shown?.map((it) => (
            <li key={it.userId}>
              <label className="flex cursor-pointer items-center gap-3 rounded-2xl p-2 hover:bg-canvas has-disabled:opacity-40">
                <input
                  type="checkbox"
                  aria-label={`${it.displayName} (@${it.username})`}
                  checked={chosen.has(it.userId)}
                  disabled={!chosen.has(it.userId) && selected.length >= max}
                  onChange={(event) =>
                    event.target.checked ? onChange([...selected, it]) : remove(it.userId)
                  }
                  className="size-4 shrink-0 accent-primary"
                />
                <span aria-hidden className="flex">
                  <ChatAvatar person={it} size={8} />
                </span>
                <span className="min-w-0 text-sm">
                  <bdi className="block truncate font-semibold">{it.displayName}</bdi>
                  <span className="block truncate text-ink-2">@{it.username}</span>
                </span>
              </label>
            </li>
          ))}
        </ul>
      </div>
    </div>
  )
}
