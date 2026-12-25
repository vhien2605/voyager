import { useState } from 'react'
import { GoneNotice } from '@/components/post/GoneNotice'
import { PostActions } from '@/components/post/PostActions'
import { PostCardMedia } from '@/components/post/PostCardMedia'
import { PostCounts } from '@/components/post/PostCounts'
import { PostDialog } from '@/components/post/PostDialog'
import { PostHeader } from '@/components/post/PostHeader'
import { PostMenu } from '@/components/post/PostMenu'
import { PostText } from '@/components/post/PostText'
import { SharedPostBox } from '@/components/post/SharedPostBox'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'

export function PostCard({
  post,
  onChange,
  onRemove,
  onComment,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  /** Bài đã xoá, bị gỡ (`moderated`) hay không còn xem được. */
  onRemove: (why?: 'moderated') => void
  /** Đưa con trỏ vào ô bình luận đang ở cạnh thẻ; vắng thì thẻ mở hộp nổi. */
  onComment?: () => void
}) {
  const [boxOpen, setBoxOpen] = useState(false)
  const [gone, setGone] = useState(false)
  const comment = onComment ?? (() => setBoxOpen(true))
  const lost = () => setGone(true)

  if (gone) return <GoneNotice onDone={onRemove} />
  return (
    <article
      aria-label={`Bài viết của ${personName(post.author)}`}
      className="rounded-3xl bg-white p-4 shadow-card"
    >
      <PostHeader post={post}>
        <PostMenu post={post} onChange={onChange} onRemove={onRemove} onGone={lost} />
      </PostHeader>
      <PostText text={post.text} mentions={post.mentions} />
      <PostCardMedia post={post} onChange={onChange} onGone={lost} />
      {post.sharedPost && <SharedPostBox shared={post.sharedPost} />}
      {!post.readOnly && (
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
