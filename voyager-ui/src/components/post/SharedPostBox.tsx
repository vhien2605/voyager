import { useState } from 'react'
import { Link } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PostMedia } from '@/components/post/PostMedia'
import { PostText } from '@/components/post/PostText'
import { VISIBILITIES } from '@/constants/post'
import { postPath, publicProfilePath } from '@/constants/paths'
import { postService } from '@/services/postService'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'
import { timeAgo } from '@/utils/timeAgo'

/** Bài gốc bên trong một bài chia sẻ; không xem được thì chỉ còn một câu. */
export function SharedPostBox({ shared }: { shared: NonNullable<Post['sharedPost']> }) {
  const { post } = shared
  /** Bản lấy lại khi link ảnh hết hạn. */
  const [fresh, setFresh] = useState<Post>()
  if (!post) {
    return (
      <p className="mt-3 rounded-2xl border border-line bg-canvas p-4 text-center text-sm text-ink-2">
        Bài viết không còn xem được
      </p>
    )
  }
  const { author } = post
  const name = personName(author)
  const { icon, label } = VISIBILITIES[post.visibility]
  const files = fresh?.id === post.id ? fresh.attachments : post.attachments
  const renew = () =>
    postService.get(post.id).then(
      (found) => {
        setFresh(found)
        return found
      },
      () => undefined,
    )
  return (
    <div className="mt-3 rounded-2xl border border-line p-3">
      <div className="flex items-start gap-3">
        <PersonAvatar
          person={{ displayName: author.displayName ?? '?', avatar: author.avatar }}
          size={8}
        />
        <div className="min-w-0 flex-1">
          <p className="font-display text-sm font-bold wrap-anywhere">
            {author.username ? (
              <Link to={publicProfilePath(author.username)} className="hover:underline">
                {name}
              </Link>
            ) : (
              name
            )}
          </p>
          <p className="flex flex-wrap items-center gap-x-2 text-xs text-ink-2">
            <Link to={postPath(post.id)} className="hover:underline">
              <time dateTime={post.createdAt}>{timeAgo(post.createdAt)}</time>
            </Link>
            <span className="flex items-center gap-1">
              <span aria-hidden className="material-symbols-outlined !text-base">
                {icon}
              </span>
              <span>{label}</span>
            </span>
          </p>
        </div>
      </div>
      <PostText text={post.text} mentions={post.mentions} />
      {files.length > 0 && (
        // Ở đây bấm ảnh là mở trang của bài gốc, không mở khung xem.
        <div className="relative mt-3">
          <div inert>
            <PostMedia items={files} renew={renew} />
          </div>
          <Link
            to={postPath(post.id)}
            aria-label="Xem bài gốc"
            className="absolute inset-0 rounded-2xl focus-visible:shadow-focus focus-visible:outline-none"
          />
        </div>
      )}
    </div>
  )
}
