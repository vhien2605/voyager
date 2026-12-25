import { ReactionSummary } from '@/components/post/ReactionSummary'
import type { Post } from '@/types/post'

/** Cảm xúc bên trái, số bình luận và chia sẻ bên phải; số 0 thì không hiện. */
export function PostCounts({
  post,
  onChange,
  onGone,
  onComment,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onGone: () => void
  onComment: () => void
}) {
  const { reactions, commentCount, shareCount } = post
  if (!reactions.total && !commentCount && !shareCount) return null

  return (
    <div className="mt-3 flex flex-wrap items-center justify-between gap-x-3 text-sm text-ink-2">
      <ReactionSummary
        target={{ type: 'post', id: post.id }}
        reactions={reactions}
        onChange={(next) => onChange((it) => ({ ...it, reactions: next }))}
        onGone={onGone}
      />
      <span className="ml-auto flex flex-wrap items-center gap-x-3">
        {commentCount > 0 && (
          <button
            type="button"
            onClick={onComment}
            className="cursor-pointer rounded-full px-1 hover:underline focus-visible:shadow-focus focus-visible:outline-none"
          >
            {commentCount.toLocaleString('vi-VN')} bình luận
          </button>
        )}
        {shareCount > 0 && <span>{shareCount.toLocaleString('vi-VN')} lượt chia sẻ</span>}
      </span>
    </div>
  )
}
