import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { Comments } from '@/components/post/Comments'
import { PostCard } from '@/components/post/PostCard'
import { PostSkeleton } from '@/components/post/PostSkeleton'
import { EmptyState } from '@/components/social/EmptyState'
import { PATHS } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { changeKeptPost } from '@/hooks/usePostList'
import { postService } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post } from '@/types/post'

/** Trang riêng của một bài, để thông báo và link mở tới. */
export function PostPage() {
  const { postId = '' } = useParams()
  useDocumentTitle('Bài viết')
  // Kết quả đi kèm mã đã hỏi, để không hiện nhầm bài khi chuyển trang.
  const [answer, setAnswer] = useState<{
    asked: string
    post?: Post
    failure?: 'gone' | 'removed' | 'failed'
  }>()
  const [attempt, setAttempt] = useState(0)
  const current = answer?.asked === postId ? answer : undefined
  const post = current?.post
  const focusId = useSearchParams()[0].get('comment') ?? undefined
  const thread = useRef<HTMLDivElement>(null)

  // Tới từ bảng tin thì bắt đầu ở đầu trang; có `?comment=` thì bình luận đó tự cuộn tới.
  // Chỉ xét lúc đổi bài: mở bình luận khác của cùng bài không được kéo về đầu.
  useLayoutEffect(() => {
    if (!focusId) window.scrollTo(0, 0)
  }, [postId]) // eslint-disable-line react-hooks/exhaustive-deps

  // Câu trả lời muộn của bài trước không được ghi vào bài đang mở.
  const change = (id: string, update: (post: Post) => Post) => {
    changeKeptPost(id, update)
    setAnswer((it) => (it?.asked === id && it.post ? { ...it, post: update(it.post) } : it))
  }
  const drop = (id: string, why?: 'moderated') => {
    changeKeptPost(id)
    const failure = why ? 'removed' : 'gone'
    setAnswer((it) => (it?.asked === id ? { asked: id, failure } : it))
  }

  useEffect(() => {
    let active = true
    postService.get(postId).then(
      (post) => active && setAnswer({ asked: postId, post }),
      ({ status }: ApiError) => {
        // 400: mã trong địa chỉ không phải mã bài.
        const gone = status === 404 || status === 400
        if (gone) changeKeptPost(postId)
        if (active) setAnswer({ asked: postId, failure: gone ? 'gone' : 'failed' })
      },
    )
    return () => {
      active = false
    }
  }, [postId, attempt])

  return (
    <div className="mx-auto max-w-2xl">
      <h1 className="sr-only">Bài viết</h1>
      {!current && <PostSkeleton count={1} />}
      {post && (
        <div key={post.id} ref={thread} className="flex flex-col gap-4">
          <PostCard
            post={post}
            onChange={(update) => change(post.id, update)}
            onRemove={(why) => drop(post.id, why)}
            onComment={() =>
              thread.current?.querySelector<HTMLElement>('[data-comment-field]')?.focus()
            }
          />
          {/* Bài chưa hiện thì chưa bình luận được. */}
          {post.publishing?.state !== 'PUBLISHING' && post.publishing?.state !== 'CANCELLED' && (
            <div className="flex flex-col rounded-3xl bg-white px-4 py-3 shadow-card">
              <Comments
                post={post}
                focusId={focusId}
                onChange={(update) => change(post.id, update)}
                onGone={() => drop(post.id)}
              />
            </div>
          )}
        </div>
      )}
      {current?.failure === 'gone' && (
        <EmptyState icon="visibility_off" title="Bài viết không còn xem được">
          <p>Bài đã bị xoá hoặc bạn không thuộc nhóm được xem.</p>
          <Link to={PATHS.home} className="mt-3 inline-block font-semibold text-primary">
            Về trang chủ
          </Link>
        </EmptyState>
      )}
      {current?.failure === 'removed' && (
        <EmptyState icon="gavel" title="Đã gỡ bài viết">
          <Link to={PATHS.home} className="mt-3 inline-block font-semibold text-primary">
            Về trang chủ
          </Link>
        </EmptyState>
      )}
      {current?.failure === 'failed' && (
        <EmptyState icon="cloud_off" title="Không tải được bài viết">
          <p role="alert">Kiểm tra kết nối rồi thử lại.</p>
          <Button
            className="mt-3"
            onClick={() => {
              setAnswer(undefined)
              setAttempt((it) => it + 1)
            }}
          >
            Thử lại
          </Button>
        </EmptyState>
      )}
    </div>
  )
}
