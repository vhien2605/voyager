import { PATHS, postPath, publicProfilePath } from '@/constants/paths'
import type { NotificationItem, NotificationKind } from '@/types/api'

const KNOWN: Record<NotificationKind, true> = {
  FRIEND_REQUEST: true,
  FRIEND_ACCEPTED: true,
  NEW_FOLLOWERS: true,
  POST_REACTION: true,
  COMMENT_REACTION: true,
  POST_COMMENT: true,
  COMMENT_REPLY: true,
  MENTION: true,
  CONTENT_REMOVED: true,
  REVIEW_REMOVED: true,
}

/** Loại máy chủ mới hơn giao diện này thì bỏ qua, không làm hỏng danh sách. */
export const isKnownKind = ({ kind }: NotificationItem) => Object.hasOwn(KNOWN, kind)

/** Trang mở ra khi bấm một thông báo, dù ở chuông hay ở thông báo ngắn; null thì không mở gì. */
export function notificationTarget({
  kind,
  people,
  peopleCount,
  postId,
  commentId,
  placeId,
}: NotificationItem) {
  if (kind === 'CONTENT_REMOVED') return null
  if (kind === 'REVIEW_REMOVED') {
    return PATHS.placeDetail.replace(':placeId', encodeURIComponent(placeId!))
  }
  if (postId) {
    const comment = commentId ? `?comment=${encodeURIComponent(commentId)}` : ''
    return `${postPath(postId)}${comment}`
  }
  if (kind === 'FRIEND_REQUEST') return PATHS.friends
  const username = people[0]?.username
  if (peopleCount > 1 || !username) {
    return kind === 'NEW_FOLLOWERS' ? PATHS.followers : PATHS.allFriends
  }
  return publicProfilePath(username)
}
