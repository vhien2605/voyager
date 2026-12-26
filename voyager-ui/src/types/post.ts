import type { ChatPerson } from '@/types/api'

export type PostVisibility = 'PUBLIC' | 'FRIENDS' | 'ONLY_ME'
export type ReactionKind = 'LIKE' | 'LOVE' | 'HAHA' | 'WOW' | 'SAD' | 'ANGRY'

/** Số đếm là tổng thật; `mine` là cảm xúc của người đang xem. */
export interface Reactions {
  total: number
  counts: Record<ReactionKind, number>
  mine: ReactionKind | null
}

/** Thứ được bày tỏ cảm xúc. */
export interface ReactionTarget {
  type: 'post' | 'comment'
  id: string
}

export interface PostFile {
  id: string
  kind: 'IMAGE' | 'VIDEO'
  status: 'PROCESSING' | 'READY' | 'FAILED'
  width: number | null
  height: number | null
  durationMs: number | null
  /** Mục hỏng chỉ có ở bài của chính mình, kèm mã lý do. */
  error: string | null
  /** Link ký, chỉ khi READY. Ảnh: cỡ 480, 1080, 2048; video: ảnh bìa, trống, file MP4. */
  small: string | null
  medium: string | null
  large: string | null
}

/** Người ứng với `@[number]` trong chữ; trống thì hiện "Người dùng Voyager", không bấm được. */
export interface Mention {
  number: number
  person: ChatPerson | null
}

/** Bản sửa đang chờ hoặc đã hỏng; các trường khác của bài vẫn là bản đang hiện. */
export interface PostDraft {
  text: string
  visibility: PostVisibility
  attachments: PostFile[]
  mentions: Mention[]
}

/** Chỉ người đăng nhận được, khi bài hay bản sửa chưa hiện với người khác. */
export interface Publishing {
  state: 'PUBLISHING' | 'CANCELLED' | 'SAVING' | 'SAVE_FAILED'
  draft: PostDraft | null
}

export interface Post {
  publishing: Publishing | null
  id: string
  author: ChatPerson
  text: string
  visibility: PostVisibility
  createdAt: string
  editedAt: string | null
  version: number
  commentsOpen: boolean
  commentCount: number
  shareCount: number
  reactions: Reactions
  attachments: PostFile[]
  mentions: Mention[]
  /** Chỉ bài chia sẻ mới có; bài gốc bên trong không bao giờ lại là bài chia sẻ. */
  sharedPost: { available: boolean; post: Post | null } | null
  /** Kiểm duyệt viên đang chặn nhau với người đăng: chỉ đọc và gỡ. */
  readOnly: boolean
}

export interface PostPage {
  items: Post[]
  nextCursor: string | null
}

export interface FeedPage {
  /** `followable`: người đăng chưa phải người quen. */
  items: { post: Post; followable: boolean }[]
  nextCursor: string | null
  /** Chưa có bạn và chưa theo dõi ai. */
  emptyCircle: boolean
}

export interface PostComment {
  id: string
  postId: string
  rootId: string | null
  author: ChatPerson
  text: string
  createdAt: string
  editedAt: string | null
  version: number
  replyCount: number
  reactions: Reactions
  attachment: PostFile | null
  mentions: Mention[]
}
