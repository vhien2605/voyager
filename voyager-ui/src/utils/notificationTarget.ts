import { PATHS, publicProfilePath } from '@/constants/paths'
import type { NotificationItem } from '@/types/api'

/** Trang mở ra khi bấm một thông báo, dù ở chuông hay ở thông báo ngắn. */
export function notificationTarget({ kind, people, peopleCount }: NotificationItem) {
  if (kind === 'FRIEND_REQUEST') return PATHS.friends
  if (peopleCount > 1 || !people[0].username) {
    return kind === 'NEW_FOLLOWERS' ? PATHS.followers : PATHS.allFriends
  }
  return publicProfilePath(people[0].username)
}
