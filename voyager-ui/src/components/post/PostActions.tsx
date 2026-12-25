import { ReactionButton } from '@/components/post/ReactionButton'
import { ShareButton } from '@/components/post/ShareButton'
import type { Post } from '@/types/post'

/** Hàng nút dưới bài, các ô bằng nhau. Không `overflow-hidden`: hàng cảm xúc nổi ra ngoài. */
export function PostActions({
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
  return (
    <div className="mt-2 grid auto-cols-fr grid-flow-col border-t border-line pt-1">
      <ReactionButton
        target={{ type: 'post', id: post.id }}
        reactions={post.reactions}
        onChange={(reactions) => onChange((it) => ({ ...it, reactions }))}
        onGone={onGone}
      />
      <button
        type="button"
        onClick={onComment}
        className="flex h-10 cursor-pointer items-center justify-center gap-2 rounded-full font-display text-sm font-semibold text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined">
          chat_bubble
        </span>
        Bình luận
      </button>
      <ShareButton post={post} onChange={onChange} onGone={onGone} />
    </div>
  )
}
