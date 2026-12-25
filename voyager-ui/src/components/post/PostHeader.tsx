import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { VISIBILITIES } from '@/constants/post'
import { postPath, publicProfilePath } from '@/constants/paths'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'
import { timeAgo } from '@/utils/timeAgo'

const exact = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'long', timeStyle: 'short' })

/** Ảnh, tên, giờ đăng và mức xem; `children` là menu ở góc phải. */
export function PostHeader({ post, children }: { post: Post; children: ReactNode }) {
  const { author } = post
  const name = personName(author)
  const profile = author.username ? publicProfilePath(author.username) : undefined
  const avatar = (
    <PersonAvatar
      person={{ displayName: author.displayName ?? '?', avatar: author.avatar }}
      size={10}
    />
  )
  const { icon, label } = VISIBILITIES[post.visibility]

  return (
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
      {children}
    </header>
  )
}
