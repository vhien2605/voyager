import { useState } from 'react'
import { Link } from 'react-router'
import { ConfirmDialog } from '@/components/chat/GroupDialogs'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PostCardMedia } from '@/components/post/PostCardMedia'
import { PostComposer } from '@/components/post/PostComposer'
import { PostMenu } from '@/components/post/PostMenu'
import { PostText } from '@/components/post/PostText'
import { ShareButton } from '@/components/post/ShareButton'
import { SharedPostBox } from '@/components/post/SharedPostBox'
import { VISIBILITIES } from '@/constants/post'
import { postPath, publicProfilePath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { postService } from '@/services/postService'
import type { Post } from '@/types/post'
import { timeAgo } from '@/utils/timeAgo'

const exact = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'long', timeStyle: 'short' })

export function PostCard({
  post,
  onChange,
  onRemove,
  onComment,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  /** Bài đã xoá hay không còn xem được. */
  onRemove: () => void
  /** Đưa con trỏ vào ô bình luận đang ở cạnh thẻ. */
  onComment?: () => void
}) {
  const { user } = useAuth()
  const [action, setAction] = useState<'edit' | 'delete'>()
  const { author } = post
  const name = author.displayName ?? 'Người dùng Voyager'
  const profile = author.username ? publicProfilePath(author.username) : undefined
  const avatar = (
    <PersonAvatar
      person={{ displayName: author.displayName ?? '?', avatar: author.avatar }}
      size={10}
    />
  )
  const { icon, label } = VISIBILITIES[post.visibility]

  return (
    <article aria-label={`Bài viết của ${name}`} className="rounded-3xl bg-white p-4 shadow-card">
      <header className="flex items-start gap-3">
        {/* Tên ngay bên cạnh đã là link tới hồ sơ. */}
        {profile ? (
          <Link to={profile} tabIndex={-1} aria-hidden className="shrink-0">
            {avatar}
          </Link>
        ) : (
          avatar
        )}
        <div className="min-w-0 flex-1">
          <p className="font-display font-bold wrap-anywhere">
            {profile ? (
              <Link to={profile} className="hover:underline">
                {name}
              </Link>
            ) : (
              name
            )}
          </p>
          <p className="flex flex-wrap items-center gap-x-2 text-xs text-ink-2">
            <Link
              to={postPath(post.id)}
              title={exact.format(new Date(post.createdAt))}
              className="hover:underline"
            >
              <time dateTime={post.createdAt}>{timeAgo(post.createdAt)}</time>
            </Link>
            <span className="flex items-center gap-1">
              <span aria-hidden className="material-symbols-outlined !text-base">
                {icon}
              </span>
              <span>{label}</span>
            </span>
            {post.editedAt && <span>Đã chỉnh sửa</span>}
          </p>
        </div>
        {user?.profile.sub === author.userId && !post.readOnly && (
          <PostMenu onEdit={() => setAction('edit')} onDelete={() => setAction('delete')} />
        )}
      </header>
      <PostText text={post.text} mentions={post.mentions} />
      <PostCardMedia post={post} onChange={onChange} onGone={onRemove} />
      {post.sharedPost && <SharedPostBox shared={post.sharedPost} />}
      {/* Chỗ của dòng số cảm xúc, bình luận, chia sẻ. */}
      <ShareButton post={post} onChange={onChange} onRemove={onRemove} />
      {onComment && !post.readOnly && (
        <button
          type="button"
          onClick={onComment}
          className="mt-2 flex h-10 w-full cursor-pointer items-center justify-center gap-2 rounded-full font-display text-sm font-semibold text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
        >
          <span aria-hidden className="material-symbols-outlined">
            chat_bubble
          </span>
          Bình luận
        </button>
      )}

      {action === 'edit' && (
        <PostComposer
          post={post}
          onClose={() => setAction(undefined)}
          onSaved={(saved) => onChange(() => saved)}
        />
      )}
      {action === 'delete' && (
        <ConfirmDialog
          title="Xoá bài viết?"
          action="Xoá"
          run={() => postService.remove(post.id)}
          onClose={() => setAction(undefined)}
          onDone={() => {
            setAction(undefined)
            onRemove()
          }}
        >
          Bài viết sẽ bị xoá hẳn và không thể hoàn tác.
        </ConfirmDialog>
      )}
    </article>
  )
}
