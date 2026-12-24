import { Link } from 'react-router'
import { AvatarImage } from '@/components/common/PersonAvatar'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { publicProfilePath } from '@/constants/paths'
import type { PeopleList } from '@/types/api'

/** Thẻ Bạn bè ở cột trái hồ sơ: lưới 3 cột, tối đa 9 người. */
export function FriendsPreview({ username, friends }: { username: string; friends?: PeopleList }) {
  if (!friends) return null
  return (
    <section className="rounded-3xl bg-white p-5 shadow-card">
      <div className="flex items-baseline justify-between gap-3">
        <h2 className="font-display text-lg font-bold">Bạn bè</h2>
        {friends.total > 0 && (
          <Link
            to={`${publicProfilePath(username)}/friends`}
            className="text-sm font-semibold text-primary hover:underline"
          >
            Xem tất cả bạn bè
          </Link>
        )}
      </div>
      <p className="text-ink-2">
        {friends.total > 0 ? `${friends.total} người bạn` : 'Chưa có bạn bè nào để hiện.'}
      </p>
      <ul className="mt-3 grid grid-cols-3 gap-2 empty:hidden">
        {friends.items.slice(0, 9).map((person) => (
          <li key={person.userId} className="min-w-0">
            <Link to={publicProfilePath(person.username)} className="group block">
              <OnlineBadge userId={person.userId} shape="square">
                <span className="grid aspect-square place-items-center overflow-hidden rounded-xl bg-pc font-display text-2xl font-bold text-primary">
                  {person.avatar.url128 || person.avatar.url512 ? (
                    <AvatarImage files={person.avatar} rem={7} alt="" />
                  ) : (
                    <span aria-hidden>{person.displayName.trim().charAt(0).toUpperCase()}</span>
                  )}
                </span>
              </OnlineBadge>
              <span className="mt-1 block truncate text-sm font-semibold group-hover:underline">
                {person.displayName}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
