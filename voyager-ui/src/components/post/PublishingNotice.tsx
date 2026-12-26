import { useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { postService } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post } from '@/types/post'
import { messageTime } from '@/utils/chat'

interface Actions {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onRemove: () => void
  /** Máy chủ báo bài không còn. */
  onGone: () => void
}

/** Cao bằng hàng nút cảm xúc, để thẻ không nhảy khi bài vừa đăng xong. */
export function PostingRow() {
  return (
    <div className="mt-2 border-t border-line pt-1">
      <p className="flex min-h-10 items-center justify-center text-center text-sm text-ink-2">
        Mọi người thấy bài sau khi đăng xong.
      </p>
    </div>
  )
}

/** Hai nút của bài bị huỷ và của bản sửa hỏng: làm lại, hoặc bỏ sau khi hỏi. */
function RetryOrDiscard({
  post,
  onChange,
  onGone,
  retryLabel,
  discardLabel,
  title,
  warning,
  onDiscarded,
}: Omit<Actions, 'onRemove'> & {
  retryLabel: string
  discardLabel: string
  title: string
  warning: string
  onDiscarded: () => void
}) {
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()
  const sending = useRef(false)
  /** Máy chủ từ chối bỏ vì bản sửa đang được lưu ở nơi khác. */
  const busy = useRef(false)

  /** Lấy lại bài khi nó đã đổi ở nơi khác. */
  const refresh = () =>
    postService.get(post.id).then(
      (fresh) => onChange(() => fresh),
      ({ status }: ApiError) => {
        if (status === 404) onGone()
      },
    )
  const retry = async () => {
    if (sending.current) return
    sending.current = true
    setError(undefined)
    try {
      const saved = await postService.retryPublishing(post.id)
      onChange(() => saved)
    } catch (failure) {
      const { status, code, retryAt } = failure as ApiError
      if (status === 404) onGone()
      else if (code === 'NOTHING_TO_RETRY') await refresh()
      else if (code === 'POST_LIMIT') {
        const when = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
        setError(`Bạn đã đăng 50 bài trong 24 giờ. Đăng tiếp được ${when}.`)
      } else setError('Chưa làm được. Vui lòng thử lại.')
    }
    sending.current = false
  }

  return (
    <>
      <div className="mt-2 flex flex-wrap justify-end gap-2">
        <Button variant="soft" onClick={() => setAsking(true)}>
          Bỏ
        </Button>
        <Button onClick={() => void retry()}>{retryLabel}</Button>
      </div>
      {error && (
        <p role="alert" className="mt-2 text-sm text-danger">
          {error}
        </p>
      )}
      {asking && (
        <ConfirmDialog
          title={title}
          action={discardLabel}
          run={() =>
            postService.discardPublishing(post.id).catch((failure: ApiError) => {
              if (failure.code !== 'POST_PUBLISHING') throw failure
              busy.current = true
            })
          }
          onClose={() => setAsking(false)}
          onDone={() => {
            setAsking(false)
            if (!busy.current) return onDiscarded()
            busy.current = false
            setError('Bản sửa này đang được lưu ở nơi khác, nên chưa bỏ được.')
            void refresh()
          }}
        >
          {warning}
        </ConfirmDialog>
      )}
    </>
  )
}

export function CancelledNotice({ post, onChange, onRemove, onGone }: Actions) {
  return (
    <div className="mt-3 rounded-2xl bg-canvas p-3">
      <p className="text-sm">Bài này chưa đăng được, chưa ai khác thấy. Nội dung vẫn còn nguyên.</p>
      <RetryOrDiscard
        post={post}
        onChange={onChange}
        onGone={onGone}
        retryLabel="Đăng lại"
        discardLabel="Bỏ bài"
        title="Bỏ bài chưa đăng được?"
        warning="Chữ, ảnh và video của bài sẽ mất hẳn."
        onDiscarded={onRemove}
      />
    </div>
  )
}

export function SaveFailedNotice({ post, onChange, onGone }: Actions) {
  return (
    <div className="mt-3 rounded-2xl bg-canvas p-3">
      <p className="text-sm">
        Chưa lưu được bản sửa. Mọi người vẫn thấy bản dưới đây; bản sửa còn trong phần Sửa bài viết.
      </p>
      <RetryOrDiscard
        post={post}
        onChange={onChange}
        onGone={onGone}
        retryLabel="Thử lại"
        discardLabel="Bỏ bản sửa"
        title="Bỏ bản sửa chưa lưu được?"
        warning="Bản sửa sẽ mất hẳn, bài giữ nguyên như đang hiện."
        onDiscarded={() => onChange((it) => ({ ...it, publishing: null }))}
      />
    </div>
  )
}
