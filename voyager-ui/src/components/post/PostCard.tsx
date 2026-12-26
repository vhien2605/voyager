import { useState, type ReactNode } from 'react'
import { GoneNotice } from '@/components/post/GoneNotice'
import { PostActions } from '@/components/post/PostActions'
import { PostCardMedia } from '@/components/post/PostCardMedia'
import { PostCounts } from '@/components/post/PostCounts'
import { PostDialog } from '@/components/post/PostDialog'
import { PostHeader } from '@/components/post/PostHeader'
import { PostMenu } from '@/components/post/PostMenu'
import { PostText } from '@/components/post/PostText'
import { CancelledNotice, PostingRow, SaveFailedNotice } from '@/components/post/PublishingNotice'
import { SharedPostBox } from '@/components/post/SharedPostBox'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'

export function PostCard({
  post,
  onChange,
  onRemove,
  onComment,
  follow,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  /** Bài đã xoá, bị gỡ (`moderated`) hay không còn xem được. */
  onRemove: (why?: 'moderated') => void
  /** Đưa con trỏ vào ô bình luận đang ở cạnh thẻ; vắng thì thẻ mở hộp nổi. */
  onComment?: () => void
  /** Nút Theo dõi cạnh tên, chỉ ở bảng tin. */
  follow?: ReactNode
}) {
  const [boxOpen, setBoxOpen] = useState(false)
  const [gone, setGone] = useState(false)
  const comment = onComment ?? (() => setBoxOpen(true))
  const lost = () => setGone(true)

  if (gone) return <GoneNotice onDone={onRemove} />
  const state = post.publishing?.state
  // Đang lưu thì người đăng thấy bản sửa; lưu hỏng thì thấy bản đang hiện.
  const shown =
    state === 'SAVING' && post.publishing?.draft ? { ...post, ...post.publishing.draft } : post
  const actions = { post, onChange, onRemove, onGone: lost }
  return (
    <article
      aria-label={`Bài viết của ${personName(post.author)}`}
      className="rounded-3xl bg-white p-4 shadow-card"
    >
      <PostHeader post={shown} follow={follow}>
        <PostMenu post={post} onChange={onChange} onRemove={onRemove} onGone={lost} />
      </PostHeader>
      {state === 'SAVE_FAILED' && <SaveFailedNotice {...actions} />}
      <PostText text={shown.text} mentions={shown.mentions} />
      <PostCardMedia post={post} onChange={onChange} onGone={lost} />
      {post.sharedPost && <SharedPostBox shared={post.sharedPost} />}
      {state === 'PUBLISHING' && <PostingRow />}
      {state === 'CANCELLED' && <CancelledNotice {...actions} />}
      {!post.readOnly && state !== 'PUBLISHING' && state !== 'CANCELLED' && (
        <>
          <PostCounts post={post} onChange={onChange} onGone={lost} onComment={comment} />
          <PostActions post={post} onChange={onChange} onGone={lost} onComment={comment} />
        </>
      )}
      {boxOpen && (
        <PostDialog
          post={post}
          onChange={onChange}
          onRemove={onRemove}
          onClose={() => setBoxOpen(false)}
        />
      )}
    </article>
  )
}
