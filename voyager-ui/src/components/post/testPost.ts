import type { Post } from '@/types/post'

/** Một bài mẫu cho test; chỉ ghi chỗ khác. */
export const testPost = (more: Partial<Post> = {}): Post => ({
  id: 'p1',
  author: {
    userId: 'me',
    username: 'minhanh',
    displayName: 'Minh Anh',
    avatar: { url512: null, url128: null },
  },
  text: 'Sáng nay lên Sơn Trà.',
  visibility: 'PUBLIC',
  createdAt: '2026-01-05T03:00:00Z',
  editedAt: null,
  version: 1,
  commentsOpen: true,
  commentCount: 0,
  shareCount: 0,
  reactions: {
    total: 0,
    counts: { LIKE: 0, LOVE: 0, HAHA: 0, WOW: 0, SAD: 0, ANGRY: 0 },
    mine: null,
  },
  attachments: [],
  mentions: [],
  sharedPost: null,
  readOnly: false,
  publishing: null,
  ...more,
})
