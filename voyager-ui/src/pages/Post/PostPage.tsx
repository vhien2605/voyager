import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { Button } from '@/components/common/Button'
import { PostCard } from '@/components/post/PostCard'
import { EmptyState } from '@/components/social/EmptyState'
import { PATHS } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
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
    failure?: 'gone' | 'failed'
  }>()
  const [attempt, setAttempt] = useState(0)
  const current = answer?.asked === postId ? answer : undefined

  useEffect(() => {
    let active = true
    postService.get(postId).then(
      (post) => active && setAnswer({ asked: postId, post }),
      // 400: mã trong địa chỉ không phải mã bài.
      ({ status }: ApiError) =>
        active &&
        setAnswer({ asked: postId, failure: status === 404 || status === 400 ? 'gone' : 'failed' }),
    )
    return () => {
      active = false
    }
  }, [postId, attempt])

  return (
    <>
      {/* Nền xám nhạt của các màn cộng đồng, phủ cả cửa sổ. */}
      <div aria-hidden className="fixed inset-0 -z-10 bg-canvas" />
      <div className="mx-auto max-w-2xl">
        <h1 className="sr-only">Bài viết</h1>
        {!current && (
          <div role="status" className="min-h-40 rounded-3xl bg-white p-4 shadow-card">
            <span className="sr-only">Đang tải bài viết…</span>
            <div aria-hidden className="flex items-center gap-3">
              <span className="size-10 rounded-full bg-canvas" />
              <span className="h-4 w-40 rounded-full bg-canvas" />
            </div>
            <div aria-hidden className="mt-4 h-4 rounded-full bg-canvas" />
            <div aria-hidden className="mt-2 h-4 w-2/3 rounded-full bg-canvas" />
          </div>
        )}
        {current?.post && (
          <PostCard
            key={current.post.id}
            post={current.post}
            onChange={(update) => setAnswer((it) => it?.post && { ...it, post: update(it.post) })}
            onRemove={() => setAnswer({ asked: postId, failure: 'gone' })}
          />
        )}
        {current?.failure === 'gone' && (
          <EmptyState icon="visibility_off" title="Bài viết không còn xem được">
            <p>Bài đã bị xoá hoặc bạn không thuộc nhóm được xem.</p>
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
    </>
  )
}
