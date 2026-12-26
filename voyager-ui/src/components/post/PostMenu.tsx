import { useCallback, useEffect, useRef, useState } from 'react'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { ShortNotice } from '@/components/common/ShortNotice'
import { PostComposer } from '@/components/post/PostComposer'
import { useAuth } from '@/hooks/useAuth'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { commentService } from '@/services/commentService'
import { moderationService } from '@/services/moderationService'
import { postService } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post } from '@/types/post'

const ITEM =
  'flex w-full cursor-pointer items-center gap-3 rounded-2xl p-3 text-left text-sm font-semibold hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none'

/** Menu ba chấm: bài mình thì sửa, tắt bình luận, xoá; bài người khác thì kiểm duyệt viên gỡ. */
export function PostMenu({
  post,
  onChange,
  onRemove,
  onGone,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onRemove: (why?: 'moderated') => void
  /** Máy chủ báo bài không còn. */
  onGone: () => void
}) {
  const { user } = useAuth()
  const moderates = useRoleLevel() !== 'USER'
  /** Gỡ mà máy chủ báo bài đã mất từ trước. */
  const missing = useRef(false)
  const [open, setOpen] = useState(false)
  const [action, setAction] = useState<'edit' | 'delete' | 'takedown'>()
  const [error, setError] = useState<string>()
  const dismiss = useCallback(() => setError(undefined), [])
  const switching = useRef(false)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])

  /** Tiêu điểm về nút ba chấm trước, để hộp thoại mở sau đó trả nó về đúng chỗ. */
  const close = () => {
    setOpen(false)
    root.current?.querySelector('button')?.focus()
  }
  // Đặt thẳng giá trị mong muốn, gọi lặp cũng ra một kết quả.
  const setCommenting = async (commentsOpen: boolean) => {
    if (switching.current) return
    switching.current = true
    dismiss()
    try {
      await commentService.setCommenting(post.id, commentsOpen)
      onChange((it) => ({ ...it, commentsOpen }))
    } catch (failure) {
      if ((failure as ApiError).status === 404) onGone()
      else {
        const verb = commentsOpen ? 'bật' : 'tắt'
        setError(`Chưa ${verb} được bình luận. Vui lòng thử lại.`)
      }
    }
    switching.current = false
  }

  const own = user?.profile.sub === post.author.userId
  if (own ? post.readOnly : !moderates) return null
  const items = own
    ? [
        { icon: 'edit', label: 'Sửa bài viết', run: () => setAction('edit') },
        post.commentsOpen
          ? {
              icon: 'comments_disabled',
              label: 'Tắt bình luận',
              run: () => void setCommenting(false),
            }
          : { icon: 'chat_bubble', label: 'Bật bình luận', run: () => void setCommenting(true) },
        { icon: 'delete', label: 'Xoá bài viết', run: () => setAction('delete') },
      ]
    : [{ icon: 'gavel', label: 'Gỡ vì vi phạm', run: () => setAction('takedown') }]

  return (
    <>
      <div
        ref={root}
        className="relative shrink-0"
        onKeyDown={({ key }) => key === 'Escape' && close()}
      >
        <button
          type="button"
          aria-label="Tuỳ chọn bài viết"
          aria-expanded={open}
          onClick={() => setOpen(!open)}
          className="grid size-10 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
        >
          <span aria-hidden className="material-symbols-outlined">
            more_horiz
          </span>
        </button>
        {open && (
          <div className="absolute top-full right-0 z-30 mt-1 w-56 rounded-3xl border border-line bg-white p-2 shadow-card">
            {items.map(({ icon, label, run }) => (
              <button
                key={label}
                type="button"
                onClick={() => {
                  close()
                  run()
                }}
                className={ITEM}
              >
                <span aria-hidden className="material-symbols-outlined">
                  {icon}
                </span>
                {label}
              </button>
            ))}
          </div>
        )}
        {error && (
          <div className="absolute top-full right-0 z-30 mt-1 w-[min(18rem,calc(100vw-2rem))] text-sm text-danger">
            <ShortNotice contentKey={error} closeLabel="Đóng thông báo" onDone={dismiss}>
              <p role="alert" className="grow self-center px-2">
                {error}
              </p>
            </ShortNotice>
          </div>
        )}
      </div>
      {action === 'edit' && (
        <PostComposer
          post={post}
          onClose={() => setAction(undefined)}
          onSaved={(saved) => onChange(() => saved)}
          onGone={onRemove}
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
      {action === 'takedown' && (
        <ConfirmDialog
          title="Gỡ bài viết này?"
          action="Gỡ"
          failed="Chưa gỡ được. Vui lòng thử lại."
          forbidden="Bạn không còn quyền gỡ nội dung"
          run={() =>
            moderationService.removePost(post.id).catch((failure: ApiError) => {
              if (failure.status !== 404) throw failure
              missing.current = true
            })
          }
          onClose={() => setAction(undefined)}
          onDone={() => {
            setAction(undefined)
            if (missing.current) onGone()
            else onRemove('moderated')
          }}
        >
          Bài cùng bình luận, cảm xúc, ảnh sẽ mất hẳn và người đăng được báo. Không lấy lại được.
        </ConfirmDialog>
      )}
    </>
  )
}
