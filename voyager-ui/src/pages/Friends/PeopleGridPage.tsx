import { useCallback } from 'react'
import { Link } from 'react-router'
import { MessageButton } from '@/components/chat/MessageButton'
import { Button } from '@/components/common/Button'
import { AvatarImage } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { FriendActions } from '@/components/social/FriendActions'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { useNotifications } from '@/hooks/useNotifications'
import { usePeopleList } from '@/hooks/usePeopleList'
import { socialService } from '@/services/socialService'
import type { Person, Relationship } from '@/types/api'

const TEXT = {
  INCOMING: {
    title: 'Lời mời kết bạn',
    icon: 'person_add',
    empty: 'Chưa có lời mời nào',
    hint: 'Người quen tìm được bạn bằng tên hoặc @username.',
  },
  friends: {
    title: 'Tất cả bạn bè',
    icon: 'group',
    empty: 'Chưa có bạn bè',
    hint: 'Mời một người quen để bắt đầu.',
  },
  following: {
    title: 'Đang theo dõi',
    icon: 'rss_feed',
    empty: 'Bạn chưa theo dõi ai',
    hint: 'Mở hồ sơ của một người rồi bấm Theo dõi.',
  },
  followers: {
    title: 'Người theo dõi bạn',
    icon: 'groups',
    empty: 'Chưa có ai theo dõi bạn',
    hint: 'Bạn bè tự động theo dõi nhau.',
  },
  OUTGOING: {
    title: 'Lời mời đã gửi',
    icon: 'outgoing_mail',
    empty: 'Bạn chưa mời ai',
    hint: 'Tìm một người quen rồi bấm Kết bạn.',
  },
}

function PersonCard({
  person,
  onChange,
  message,
}: {
  person: Person
  message: boolean
  onChange: (relationship: Relationship) => void
}) {
  return (
    <li className="flex flex-col overflow-hidden rounded-2xl bg-white shadow-card">
      <Link to={publicProfilePath(person.username)} className="group block">
        <OnlineBadge userId={person.userId} shape="square" size="size-4">
          <span className="grid aspect-square place-items-center overflow-hidden bg-pc font-display text-6xl font-bold text-primary">
            {person.avatar.url128 || person.avatar.url512 ? (
              <AvatarImage files={person.avatar} rem={11} alt={`Ảnh của ${person.displayName}`} />
            ) : (
              <span aria-hidden>{person.displayName.trim().charAt(0).toUpperCase()}</span>
            )}
          </span>
        </OnlineBadge>
        <span className="block px-3 pt-3">
          <span className="block truncate font-display font-bold group-hover:underline">
            {person.displayName}
          </span>
          <span className="block truncate text-sm text-ink-2">@{person.username}</span>
        </span>
      </Link>
      <div className="mt-auto flex flex-col gap-2 p-3">
        {message && person.relationship === 'FRIENDS' && (
          <MessageButton named userId={person.userId} name={person.displayName} />
        )}
        <FriendActions stacked named person={person} onChange={onChange} />
      </div>
    </li>
  )
}

/** Lưới người của chính mình: lời mời, bạn bè, theo dõi. Đổi `source` thì phải đổi `key`. */
export function PeopleGridPage({ source }: { source: keyof typeof TEXT }) {
  const text = TEXT[source]
  useDocumentTitle(text.title)
  const myId = useAuth().user?.profile.sub ?? ''
  const load = useCallback(
    (page: number) =>
      source === 'INCOMING' || source === 'OUTGOING'
        ? socialService.getRequests(source, page)
        : socialService.getConnections(myId, source, page),
    [source, myId],
  )
  const { opened } = useNotifications()
  const { list, failed, loading, update, hasMore, more } = usePeopleList(load, opened)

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
      {!list && !failed && <p className="mt-3 text-ink-2">Đang tải…</p>}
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
            <PersonCard
              key={person.userId}
              person={person}
              message={source === 'friends'}
              onChange={(relationship) => update(person.userId, relationship)}
            />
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
    </>
  )
}
