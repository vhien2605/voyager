import type { PostFile } from '@/types/post'

/** Một mục đã xử lý xong cho test; chỉ ghi chỗ khác. */
export const testFile = (id: string, more: Partial<PostFile> = {}): PostFile => ({
  id,
  kind: 'IMAGE',
  status: 'READY',
  width: 1200,
  height: 800,
  durationMs: null,
  error: null,
  small: `https://cdn/${id}/480.jpg?s=1`,
  medium: `https://cdn/${id}/1080.jpg?s=1`,
  large: `https://cdn/${id}/2048.jpg?s=1`,
  ...more,
})

export const testVideo = (id: string, more: Partial<PostFile> = {}): PostFile =>
  testFile(id, {
    kind: 'VIDEO',
    durationMs: 65_000,
    small: `https://cdn/${id}/poster.jpg?s=1`,
    medium: null,
    large: `https://cdn/${id}/720.mp4?s=1`,
    ...more,
  })
