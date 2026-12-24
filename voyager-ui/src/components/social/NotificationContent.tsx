import { PersonAvatar } from '@/components/common/PersonAvatar'
import type { NotificationItem, NotificationKind } from '@/types/api'

/* Phần hình và chữ của một thông báo, dùng chung cho chuông và thông báo ngắn. */

const KINDS: Record<NotificationKind, { icon: string; text: string }> = {
  FRIEND_REQUEST: { icon: 'person_add', text: 'đã gửi cho bạn lời mời kết bạn.' },
  FRIEND_ACCEPTED: { icon: 'how_to_reg', text: 'đã chấp nhận lời mời kết bạn của bạn.' },
  NEW_FOLLOWERS: { icon: 'rss_feed', text: 'đã bắt đầu theo dõi bạn.' },
}

/** Thiếu tên khi máy chủ không lấy được thông tin người đó. */
const UNKNOWN = 'Một người dùng'

export function NotificationPicture({ item }: { item: NotificationItem }) {
  return (
    <span className="relative shrink-0">
      <PersonAvatar
        person={{
          displayName: item.people[0].displayName ?? '?',
          avatar: item.people[0].avatar,
        }}
        size={14}
        className="text-xl"
      />
      <span
        aria-hidden
        className="absolute -right-1 -bottom-1 grid size-7 place-items-center rounded-full bg-primary text-white"
      >
        <span className="material-symbols-outlined text-[1.125rem]!">{KINDS[item.kind].icon}</span>
      </span>
    </span>
  )
}

export function NotificationSentence({ item }: { item: NotificationItem }) {
  const { people, peopleCount } = item
  const named = people.slice(0, peopleCount > 2 ? 1 : 2)
  const others = peopleCount - named.length
  return (
    <>
      {named.map((it, index) => (
        <span key={it.userId}>
          {index > 0 && ' và '}
          <strong>{it.displayName ?? UNKNOWN}</strong>
        </span>
      ))}
      {others > 0 && ` và ${others} người khác`} {KINDS[item.kind].text}
    </>
  )
}
