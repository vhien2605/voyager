import { useCallback } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { FriendActions } from '@/components/social/FriendActions'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { publicProfilePath } from '@/constants/paths'
import { usePeopleList } from '@/hooks/usePeopleList'
import { socialService } from '@/services/socialService'
import type { ConnectionKind } from '@/types/api'

const TEXT: Record<ConnectionKind, { title: string; empty: string }> = {
  friends: { title: 'Bạn bè', empty: 'Chưa có bạn bè nào để hiện.' },
  followers: { title: 'Người theo dõi', empty: 'Chưa có người theo dõi.' },
  following: { title: 'Đang theo dõi', empty: 'Chưa theo dõi ai.' },
}

/** Tab trong hồ sơ: hai cột người, như danh sách bạn bè ở trang cá nhân. */
export function ConnectionList({ userId, kind }: { userId: string; kind: ConnectionKind }) {
  const load = useCallback(
    (page: number) => socialService.getConnections(userId, kind, page),
    [userId, kind],
  )
  const { list, failed, loading, update, hasMore, more } = usePeopleList(load)

  return (
    <section className="rounded-3xl bg-white p-5 shadow-card">
      <h2 className="font-display text-lg font-bold">
        {TEXT[kind].title}
        {list && list.total > 0 && ` (${list.total})`}
      </h2>
      {failed && (
        <p role="alert" className="mt-2 text-sm text-danger">
          Không tải được danh sách. Vui lòng thử lại.
        </p>
      )}
      {!list && !failed && <p className="mt-2 text-ink-2">Đang tải…</p>}
      {list?.items.length === 0 && <p className="mt-2 text-ink-2">{TEXT[kind].empty}</p>}
      {list && list.items.length > 0 && (
        <ul className="mt-4 grid grid-cols-1 gap-3 md:grid-cols-2">
          {list.items.map((person) => (
            <li
              key={person.userId}
              className="flex min-w-0 flex-wrap items-center justify-between gap-3 rounded-2xl border border-line p-3"
            >
              <Link
                to={publicProfilePath(person.username)}
                className="group flex min-w-0 flex-[1_1_14rem] items-center gap-3"
              >
                <OnlineBadge userId={person.userId}>
                  <PersonAvatar person={person} size={16} className="text-2xl" />
                </OnlineBadge>
                <span className="min-w-0">
                  <span className="block truncate font-display font-bold group-hover:underline">
                    {person.displayName}
                  </span>
                  <span className="block truncate text-sm text-ink-2">@{person.username}</span>
                </span>
              </Link>
              <FriendActions
                named
                person={person}
                onChange={(relationship) => update(person.userId, relationship)}
              />
            </li>
          ))}
        </ul>
      )}
      {hasMore && (
        <Button
          variant="outline"
          className="mt-4 w-full"
          aria-disabled={loading}
          onClick={() => void more()}
        >
          Xem thêm
        </Button>
      )}
    </section>
  )
}
