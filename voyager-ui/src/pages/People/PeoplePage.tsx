import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { EmptyState } from '@/components/social/EmptyState'
import { FriendActions } from '@/components/social/FriendActions'
import { SearchBox } from '@/components/social/SearchBox'
import { publicProfilePath } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'
import { searchable } from '@/utils/searchable'
import type { PeoplePage as Found, Relationship } from '@/types/api'

export function PeoplePage() {
  useDocumentTitle('Tìm người quen')
  const [params] = useSearchParams()
  const asked = params.get('q') ?? ''
  // Kết quả đi kèm từ khoá đã hỏi, trả lời đến muộn của từ khoá cũ bị bỏ qua.
  const [answer, setAnswer] = useState<Found & { q: string; page: number }>()
  const [failed, setFailed] = useState<string>()
  const current = answer?.q === asked ? answer : undefined

  useEffect(() => {
    if (!searchable(asked)) return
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
        shown?.q === current.q && shown.page === current.page
          ? { ...next, q: shown.q, page: shown.page + 1, items: [...shown.items, ...next.items] }
          : shown,
      )
    } catch {
      setFailed(current.q)
    }
  }

  const update = (userId: string, relationship: Relationship) =>
    setAnswer(
      (shown) =>
        shown && {
          ...shown,
          items: shown.items.map((it) => (it.userId === userId ? { ...it, relationship } : it)),
        },
    )

  return (
    <div className="mx-auto max-w-2xl">
      {/* Từ md trở lên ô tìm nằm trên thanh đầu trang. */}
      <SearchBox autoFocus className="mb-4 flex bg-white shadow-soft md:hidden" />
      <h1 className="font-display text-xl font-bold">
        {asked ? `Kết quả cho “${asked}”` : 'Tìm người quen'}
      </h1>

      {failed === asked && asked && (
        <p role="alert" className="mt-3 rounded-2xl bg-danger-c p-3 text-sm text-danger">
          Chưa tìm được. Vui lòng thử lại.
        </p>
      )}

      {current && current.items.length > 0 && (
        <ul
          aria-label="Kết quả"
          className="mt-4 divide-y divide-line rounded-3xl bg-white px-4 shadow-card"
        >
          {current.items.map((person) => (
            <li
              key={person.userId}
              className="flex flex-wrap items-center justify-between gap-3 py-4"
            >
              <Link
                to={publicProfilePath(person.username)}
                className="group flex min-w-0 flex-1 items-center gap-3"
              >
                <OnlineBadge userId={person.userId}>
                  <PersonAvatar person={person} size={15} className="text-xl" />
                </OnlineBadge>
                <span className="min-w-0">
                  <span className="block truncate font-display font-bold group-hover:underline">
                    {person.displayName}
                  </span>
                  <span className="block truncate text-sm text-ink-2">@{person.username}</span>
                </span>
              </Link>
              <FriendActions
                person={person}
                onChange={(relationship) => update(person.userId, relationship)}
              />
            </li>
          ))}
        </ul>
      )}
      {current?.hasNext && (
        <Button variant="outline" className="mt-3 w-full" onClick={() => void more()}>
          Xem thêm
        </Button>
      )}

      {current && current.items.length === 0 && (
        <div role="status" className="mt-6">
          <EmptyState icon="search_off" title="Không tìm thấy ai">
            Kiểm tra lại chính tả, hoặc gõ vài ký tự đầu của @username.
          </EmptyState>
        </div>
      )}
      {!asked && (
        <div className="mt-6">
          <EmptyState icon="person_search" title="Bạn muốn tìm ai?">
            Gõ một phần tên, không cần dấu, hoặc vài ký tự đầu của @username. Không tìm được bằng
            email vì email luôn được giữ kín.
          </EmptyState>
        </div>
      )}
    </div>
  )
}
