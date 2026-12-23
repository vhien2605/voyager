import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { HeroScene } from '@/components/common/HeroScene'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'
import type { PeoplePage as Found } from '@/types/api'

const DELAY_MS = 300

const TIPS = [
  { icon: 'badge', title: 'Theo tên', text: 'Gõ một phần tên, không cần dấu: “anh” ra cả Ánh.' },
  { icon: 'alternate_email', title: 'Theo @username', text: 'Gõ vài ký tự đầu, ví dụ @minh.' },
  {
    icon: 'mail_lock',
    title: 'Không theo email',
    text: 'Email của mọi người luôn được giữ kín.',
  },
]

const usable = (text: string) => [...text.trim().replace(/^@/, '').trim()].length >= 2

export function PeoplePage() {
  useDocumentTitle('Tìm người')
  const [params, setParams] = useSearchParams()
  const asked = params.get('q') ?? ''
  const [text, setText] = useState(asked)
  // Kết quả đi kèm từ khoá đã hỏi, trả lời đến muộn của từ khoá cũ bị bỏ qua.
  const [answer, setAnswer] = useState<Found & { q: string; page: number }>()
  const [failed, setFailed] = useState<string>()
  const current = answer?.q === asked ? answer : undefined

  useEffect(() => {
    const timer = setTimeout(() => {
      const q = usable(text) ? text.trim() : ''
      if (q !== asked) setParams(q ? { q } : {}, { replace: true })
    }, DELAY_MS)
    return () => clearTimeout(timer)
  }, [text, asked, setParams])

  useEffect(() => {
    if (!usable(asked)) return
    let active = true
    userService.searchPeople(asked, 0).then(
      (found) => {
        if (!active) return
        setFailed(undefined)
        setAnswer({ ...found, q: asked, page: 0 })
      },
      () => active && setFailed(asked),
    )
    return () => {
      active = false
    }
  }, [asked])

  const more = async () => {
    if (!current) return
    try {
      const next = await userService.searchPeople(current.q, current.page + 1)
      setAnswer((shown) =>
        shown === current
          ? { ...next, q: shown.q, page: shown.page + 1, items: [...shown.items, ...next.items] }
          : shown,
      )
    } catch {
      setFailed(current.q)
    }
  }

  return (
    <div className="space-y-6">
      <section className="relative isolate overflow-hidden rounded-[32px] bg-primary-dark p-6 pb-10 text-white shadow-card sm:p-10">
        <HeroScene band />
        <div
          aria-hidden
          className="absolute inset-0 -z-10 bg-gradient-to-r from-primary-dark/85 via-primary-dark/55 to-transparent"
        />
        <h1 className="font-display text-3xl font-extrabold tracking-tight">Tìm người quen</h1>
        <p className="mt-2 text-pretty">Xem hồ sơ của những người đang dùng Voyager.</p>
        <label className="mt-5 flex h-14 max-w-xl items-center gap-3 rounded-full bg-white px-5 text-ink shadow-raised focus-within:shadow-focus">
          <span aria-hidden className="material-symbols-outlined text-primary">
            search
          </span>
          <input
            type="search"
            aria-label="Tên hoặc @username"
            placeholder="Tên hoặc @username"
            autoFocus
            value={text}
            onChange={(event) => setText(event.target.value)}
            className="min-w-0 flex-1 bg-transparent text-base outline-none"
          />
        </label>
      </section>

      {failed === asked && asked && (
        <p role="alert" className="rounded-2xl bg-danger-c p-3 text-sm text-danger">
          Chưa tìm được. Vui lòng thử lại.
        </p>
      )}

      {current && current.items.length > 0 && (
        <>
          <ul
            aria-label="Kết quả"
            className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,18rem),1fr))] gap-3"
          >
            {current.items.map((person) => (
              <li key={person.userId}>
                <Link
                  to={publicProfilePath(person.username)}
                  className="flex items-center gap-3 rounded-3xl bg-white p-4 shadow-card transition hover:bg-pc focus-visible:shadow-focus"
                >
                  <PersonAvatar person={person} className="size-12 text-lg" />
                  <span className="min-w-0">
                    <span className="block truncate font-display font-bold">
                      {person.displayName}
                    </span>
                    <span className="block truncate text-sm text-primary">@{person.username}</span>
                  </span>
                </Link>
              </li>
            ))}
          </ul>
          {current.hasNext && (
            <div className="text-center">
              <Button variant="outline" onClick={() => void more()}>
                Xem thêm
              </Button>
            </div>
          )}
        </>
      )}

      {current && current.items.length === 0 && (
        <p role="status" className="text-lg font-semibold">
          Không có ai khớp với “{asked}”.
        </p>
      )}

      {(!asked || current?.items.length === 0) && (
        <>
          <ul className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,14rem),1fr))] gap-3">
            {TIPS.map(({ icon, title, text: tip }) => (
              <li key={icon} className="rounded-3xl bg-pc p-5">
                <span aria-hidden className="material-symbols-outlined text-primary">
                  {icon}
                </span>
                <h2 className="mt-1 font-display font-bold">{title}</h2>
                <p className="text-sm text-ink-2">{tip}</p>
              </li>
            ))}
          </ul>
          <p className="text-sm text-ink-2">
            Muốn người khác dễ tìm ra bạn?{' '}
            <Link to={PATHS.profile} className="font-semibold text-primary hover:underline">
              Đặt @username dễ nhớ
            </Link>
          </p>
        </>
      )}
    </div>
  )
}
