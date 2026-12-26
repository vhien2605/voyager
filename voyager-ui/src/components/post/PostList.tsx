import { useEffect, useRef, type ReactNode } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { ComposerBox } from '@/components/post/ComposerBox'
import { FeedFollow } from '@/components/post/FeedFollow'
import { PostCard } from '@/components/post/PostCard'
import { PostSkeleton } from '@/components/post/PostSkeleton'
import { PATHS } from '@/constants/paths'
import { PublishedContext } from '@/contexts/publishedContext'
import { usePostList, type ListedPage } from '@/hooks/usePostList'

/** Tải tiếp khi còn cách cuối danh sách chừng này. */
const AHEAD = '0px 0px 800px 0px'

/** Danh sách bài cuộn mãi, dùng cho bảng tin, hồ sơ và trang hashtag. Đổi `name` thì đổi `key`. */
export function PostList({
  name,
  load,
  composer,
  empty,
  onMissing,
  notice,
}: {
  name: string
  /** Giữ nguyên giữa các lần vẽ. */
  load: (cursor?: string) => Promise<ListedPage>
  composer?: boolean
  /** Hiện khi không có bài nào. */
  empty: ReactNode
  /** Máy chủ trả 404: người này không đọc được. */
  onMissing?: () => void
  /** Nằm ngay dưới ô đăng; `reload` tải danh sách lại từ đầu. */
  notice?: (reload: () => void) => ReactNode
}) {
  const list = usePostList(name, load)
  const { entries, next, emptyCircle, failure, loading, more, add, change, remove } = list
  const expired = failure?.code === 'FEED_EXPIRED'
  const end = useRef<HTMLDivElement>(null)
  const missing = failure?.status === 404 && !!onMissing

  useEffect(() => {
    if (missing) onMissing?.()
  }, [missing, onMissing])

  // Tạo lại sau mỗi trang: trang ngắn hay rỗng mà cuối vẫn trong tầm thì tải tiếp ngay.
  useEffect(() => {
    if (!next || failure || !end.current) return
    const observer = new IntersectionObserver(
      (seen) => {
        if (seen.some((it) => it.isIntersecting)) void more()
      },
      { rootMargin: AHEAD },
    )
    observer.observe(end.current)
    return () => observer.disconnect()
  }, [next, failure, more])

  if (missing) return null

  return (
    <div className="flex flex-col gap-4">
      {composer && <ComposerBox onPosted={add} />}
      {notice?.(list.reload)}
      {emptyCircle && (
        <section className="flex flex-wrap items-center gap-3 rounded-3xl bg-pc p-5 shadow-card">
          <span
            aria-hidden
            className="grid size-12 shrink-0 place-items-center rounded-full bg-white text-primary"
          >
            <span className="material-symbols-outlined">group_add</span>
          </span>
          <p className="min-w-0 flex-[1_1_12rem]">
            <strong className="block font-display">Bạn chưa có bạn bè</strong>
            Kết bạn hoặc theo dõi để thấy chuyến đi của người quen ở đây.
          </p>
          <Link
            to={PATHS.people}
            className="inline-flex h-10 items-center rounded-full bg-primary px-5 font-display text-sm font-semibold text-white shadow-raised hover:bg-primary-dark"
          >
            Tìm bạn bè
          </Link>
        </section>
      )}
      <PublishedContext value={composer ? add : undefined}>
        {entries.map(({ post, follow }) => (
          <PostCard
            key={post.id}
            post={post}
            onChange={(update) => change(post.id, update)}
            onRemove={() => remove(post.id)}
            follow={
              follow && (
                <FeedFollow
                  userId={post.author.userId}
                  following={follow === 'done'}
                  onChange={(following) => list.setFollowing(post.author.userId, following)}
                />
              )
            }
          />
        ))}
      </PublishedContext>
      {!failure && (loading || next === undefined) && (
        <PostSkeleton count={entries.length ? 1 : 2} />
      )}
      {failure && (
        <div className="rounded-3xl bg-white p-5 text-center shadow-card">
          <p role="alert" className={expired ? 'text-ink' : 'text-danger'}>
            {expired
              ? 'Bảng tin đã mở quá lâu nên không tải tiếp được. Tải lại để xem từ đầu.'
              : 'Không tải được bài viết. Vui lòng thử lại.'}
          </p>
          <Button
            variant="outline"
            className="mt-3"
            onClick={() => {
              if (!expired) return void more()
              window.scrollTo(0, 0)
              list.reload()
            }}
          >
            {expired ? 'Tải lại' : 'Thử lại'}
          </Button>
        </div>
      )}
      {next === null &&
        !failure &&
        (entries.length === 0 ? (
          empty
        ) : (
          <p className="py-4 text-center text-ink-2">Bạn đã xem hết</p>
        ))}
      <div ref={end} />
    </div>
  )
}
