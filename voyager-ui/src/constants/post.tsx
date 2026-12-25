import type { PostVisibility } from '@/types/post'

/** Mức xem của bài: biểu tượng, tên và một dòng giải thích. */
export const VISIBILITIES: Record<PostVisibility, { icon: string; label: string; hint: string }> = {
  PUBLIC: {
    icon: 'public',
    label: 'Công khai',
    hint: 'Mọi người đã đăng nhập Voyager đều xem được.',
  },
  FRIENDS: { icon: 'group', label: 'Bạn bè', hint: 'Chỉ bạn bè của bạn xem được.' },
  ONLY_ME: { icon: 'lock', label: 'Chỉ mình tôi', hint: 'Không ai khác ngoài bạn xem được.' },
}
