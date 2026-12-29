import { PersonAvatar } from '@/components/common/PersonAvatar'
import type { NotificationItem, NotificationKind } from '@/types/api'

/* Phần hình và chữ của một thông báo, dùng chung cho chuông và thông báo ngắn. */

/** `twoNames`: nêu tối đa hai tên; ba loại của bạn bè chỉ nêu một tên khi có hơn hai người. */
const KINDS: Record<NotificationKind, { icon: string; text: string; twoNames?: boolean }> = {
  FRIEND_REQUEST: { icon: 'person_add', text: 'đã gửi cho bạn lời mời kết bạn.' },
  FRIEND_ACCEPTED: { icon: 'how_to_reg', text: 'đã chấp nhận lời mời kết bạn của bạn.' },
  NEW_FOLLOWERS: { icon: 'rss_feed', text: 'đã bắt đầu theo dõi bạn.' },
  POST_REACTION: {
    icon: 'favorite',
    text: 'đã bày tỏ cảm xúc về bài viết của bạn.',
    twoNames: true,
  },
  COMMENT_REACTION: {
    icon: 'add_reaction',
    text: 'đã bày tỏ cảm xúc về bình luận của bạn.',
    twoNames: true,
  },
  POST_COMMENT: { icon: 'chat_bubble', text: 'đã bình luận về bài viết của bạn.', twoNames: true },
  COMMENT_REPLY: {
    icon: 'reply',
    text: 'đã trả lời trong một cuộc bình luận bạn tham gia.',
    twoNames: true,
  },
  MENTION: { icon: 'alternate_email', text: 'đã nhắc đến bạn trong một bài viết.' },
  CONTENT_REMOVED: { icon: 'gavel', text: 'đã bị gỡ vì vi phạm quy định.' },
  REVIEW_REMOVED: { icon: 'gavel', text: 'đã bị gỡ vì vi phạm quy định cộng đồng.' },
}

/** Thiếu tên khi máy chủ không lấy được thông tin người đó. */
const UNKNOWN = 'Một người dùng'

/** "14:30 ngày 20/12/2026", theo giờ của máy đang xem. */
function writtenAt(iso: string) {
  const at = new Date(iso)
  const time = at.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
  const day = at.toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' })
  return `${time} ngày ${day}`
}

export function NotificationPicture({ item }: { item: NotificationItem }) {
  const person = item.people[0]
  // Nội dung bị gỡ không có người: chỉ có biểu tượng.
  if (!person) {
    return (
      <span
        aria-hidden
        className="grid size-14 shrink-0 place-items-center rounded-full bg-pc text-primary"
      >
        <span className="material-symbols-outlined">{KINDS[item.kind].icon}</span>
      </span>
    )
  }
  return (
    <span className="relative shrink-0">
      <PersonAvatar
        person={{ displayName: person.displayName ?? '?', avatar: person.avatar }}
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
  const { kind, people, peopleCount, commentId, contentKind, contentAt, placeName } = item
  if (kind === 'REVIEW_REMOVED') return `Đánh giá của bạn về ${placeName} ${KINDS[kind].text}`
  if (kind === 'CONTENT_REMOVED') {
    const what = contentKind === 'COMMENT' ? 'Bình luận bạn viết' : 'Bài viết bạn đăng'
    return `${what} lúc ${writtenAt(contentAt!)} ${KINDS[kind].text}`
  }
  const { text, twoNames } = KINDS[kind]
  const named = people.slice(0, !twoNames && peopleCount > 2 ? 1 : 2)
  const others = peopleCount - named.length
  return (
    <>
      {named.map((it, index) => (
        <span key={it.userId}>
          {index > 0 && (others > 0 ? ', ' : ' và ')}
          <strong>{it.displayName ?? UNKNOWN}</strong>
        </span>
      ))}
      {others > 0 && ` và ${others} người khác`}{' '}
      {kind === 'MENTION' && commentId ? 'đã nhắc đến bạn trong một bình luận.' : text}
    </>
  )
}
