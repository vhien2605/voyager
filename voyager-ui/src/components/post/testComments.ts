import type { Post, PostComment, Reactions } from '@/types/post'

const none = (): Reactions => ({
  total: 0,
  counts: { LIKE: 0, LOVE: 0, HAHA: 0, WOW: 0, SAD: 0, ANGRY: 0 },
  mine: null,
})

export const someone = (userId: string, displayName: string) => ({
  userId,
  username: userId,
  displayName,
  avatar: { url512: null, url128: null },
})

export const comment = (id: string, more: Partial<PostComment> = {}): PostComment => ({
  id,
  postId: 'p1',
  rootId: null,
  author: someone('an', 'An'),
  text: `chữ ${id}`,
  createdAt: '2026-12-20T08:00:00Z',
  editedAt: null,
  version: 1,
  replyCount: 0,
  reactions: none(),
  attachment: null,
  mentions: [],
  ...more,
})

export const post = (more: Partial<Post> = {}): Post => ({
  id: 'p1',
  author: someone('chu', 'Chủ Bài'),
  text: 'Bài về Đà Lạt',
  visibility: 'PUBLIC',
  createdAt: '2026-12-20T07:00:00Z',
  editedAt: null,
  version: 1,
  commentsOpen: true,
  commentCount: 0,
  shareCount: 0,
  reactions: none(),
  attachments: [],
  mentions: [],
  sharedPost: null,
  readOnly: false,
  ...more,
})
