import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { EmptyState } from '@/components/social/EmptyState'
import { FriendActions } from '@/components/social/FriendActions'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { socialService } from '@/services/socialService'
import type { FriendRequests, Person, Relationship } from '@/types/api'

const TEXT = {
  INCOMING: {
    title: 'Lời mời kết bạn',
    icon: 'person_add',
    empty: 'Chưa có lời mời nào',
    hint: 'Người quen tìm được bạn bằng tên hoặc @username.',
  },
  OUTGOING: {
    title: 'Lời mời đã gửi',
    icon: 'outgoing_mail',
    empty: 'Bạn chưa mời ai',
    hint: 'Tìm một người quen rồi bấm Kết bạn.',
  },
}

function RequestCard({
  person,
  onChange,
}: {
  person: Person
  onChange: (relationship: Relationship) => void
}) {
  return (
    <li className="flex flex-col overflow-hidden rounded-2xl bg-white shadow-card">
      <Link to={publicProfilePath(person.username)} className="group block">
        <span className="grid aspect-square place-items-center overflow-hidden bg-pc font-display text-6xl font-bold text-primary">
          {person.avatar.url512 ? (
            <img
              src={person.avatar.url512}
              alt={`Ảnh của ${person.displayName}`}
              className="size-full object-cover"
            />
          ) : (
            <span aria-hidden>{person.displayName.trim().charAt(0).toUpperCase()}</span>
          )}
        </span>
        <span className="block px-3 pt-3">
          <span className="block truncate font-display font-bold group-hover:underline">
            {person.displayName}
          </span>
          <span className="block truncate text-sm text-ink-2">@{person.username}</span>
        </span>
      </Link>
      <div className="mt-auto p-3">
        <FriendActions stacked person={person} onChange={onChange} />
      </div>
    </li>
  )
}

export function RequestsPage({ direction }: { direction: 'INCOMING' | 'OUTGOING' }) {
  const text = TEXT[direction]
  useDocumentTitle(text.title)
  const [page, setPage] = useState(0)
  const [list, setList] = useState<FriendRequests>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let active = true
    socialService.getRequests(direction, page).then(
      (found) =>
        active &&
        setList((shown) =>
          page === 0 || !shown ? found : { ...found, items: [...shown.items, ...found.items] },
        ),
      () => active && setFailed(true),
    )
    return () => {
      active = false
    }
  }, [direction, page])

  // Thẻ vừa xử lý ở lại với trạng thái mới, để lưới không nhảy dưới tay người bấm.
  const update = (userId: string, relationship: Relationship) =>
    setList(
      (shown) =>
        shown && {
          ...shown,
          items: shown.items.map((it) => (it.userId === userId ? { ...it, relationship } : it)),
        },
    )

  return (
    <>
      <h1 className="font-display text-xl font-bold">
        {text.title}
        {list && list.total > 0 && ` (${list.total})`}
      </h1>
      {failed && (
        <p role="alert" className="mt-3 text-sm text-danger">
          Không tải được danh sách. Vui lòng thử lại.
        </p>
      )}
      {list && list.items.length === 0 && (
        <div className="mt-6">
          <EmptyState icon={text.icon} title={text.empty}>
            <p>{text.hint}</p>
            <Link to={PATHS.people} className="mt-3 inline-block font-semibold text-primary">
              Tìm bạn bè
            </Link>
          </EmptyState>
        </div>
      )}
      {list && list.items.length > 0 && (
        <ul className="mt-4 grid grid-cols-[repeat(auto-fill,minmax(min(100%,11rem),1fr))] gap-3">
          {list.items.map((person) => (
            <RequestCard
              key={person.userId}
              person={person}
              onChange={(relationship) => update(person.userId, relationship)}
            />
          ))}
        </ul>
      )}
      {list && list.items.length < list.total && (
        <Button variant="outline" className="mt-4 w-full" onClick={() => setPage(page + 1)}>
          Xem thêm
        </Button>
      )}
    </>
  )
}
