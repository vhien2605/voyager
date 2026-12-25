// TẠM: bản thật nằm ở nhánh khác
import type { PostFile } from '@/types/post'

export function PostMedia({
  items,
}: {
  items: PostFile[]
  renew: () => Promise<{ attachments: PostFile[] } | undefined>
}) {
  return items.length ? <p>{items.length} mục ảnh, video</p> : null
}
