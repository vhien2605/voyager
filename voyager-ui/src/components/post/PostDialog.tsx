import { useEffect, useId, useLayoutEffect, useRef, useState } from 'react'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { Comments } from '@/components/post/Comments'
import { PostCard } from '@/components/post/PostCard'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'

/** Hộp nổi có bài và bình luận; trang phía sau đứng yên. Màn hẹp thì phủ kín. */
export function PostDialog({
  post,
  onChange,
  onRemove,
  onClose,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onRemove: (why?: 'moderated') => void
  onClose: () => void
}) {
  const box = useRef<HTMLDialogElement>(null)
  const heading = useId()
  const [gone, setGone] = useState(false)
  const field = () => box.current!.querySelector<HTMLElement>('[data-comment-field]')
  // Chỗ của ô viết, dưới vùng cuộn. Có sẵn từ lần vẽ đầu nên mở hộp là đặt được con trỏ.
  const [dock] = useState(() => document.createElement('div'))
  // Số của lần hỏi (0: không hỏi). Hỏi lại là một hộp mới, mở sau nên nằm trên cùng.
  const [asking, setAsking] = useState(0)
  const asks = useRef(0)
  const unsent = () => !gone && !!box.current!.querySelector('[data-unsent]')
  const leave = () => {
    if (gone) onRemove()
    onClose()
  }
  const close = () => {
    if (!unsent()) return leave()
    box.current!.querySelectorAll('[data-unsent]').forEach((it) => {
      it.dispatchEvent(new Event('close-asked'))
    })
    setAsking(++asks.current)
  }

  useLayoutEffect(() => {
    const dialog = box.current!
    const opener = document.activeElement as HTMLElement | null
    const page = document.documentElement.style
    const overflow = page.overflow
    page.overflow = 'hidden'
    dialog.showModal()
    ;(field() ?? dialog.querySelector<HTMLElement>('[data-close]'))?.focus()
    return () => {
      page.overflow = overflow
      // Hộp hỏi lại nằm trong còn mở thì cả trang bị khoá, không trả được tiêu điểm.
      dialog.querySelectorAll('dialog').forEach((it) => it.close())
      dialog.close()
      if (opener?.isConnected) opener.focus()
    }
  }, [])

  useEffect(() => {
    if (gone) box.current!.querySelector<HTMLElement>('[data-close]')?.focus()
  }, [gone])

  return (
    <dialog
      ref={box}
      aria-labelledby={heading}
      // Sự kiện của hộp nằm bên trong (hỏi lại, soạn bài) cũng nổi lên tới đây: bỏ qua.
      onCancel={(event) => {
        if (event.target !== event.currentTarget) return
        event.preventDefault()
        close()
      }}
      onClose={(event) => {
        if (event.target !== event.currentTarget || event.currentTarget.open) return
        // Trình duyệt tự đóng (Esc lần hai) khi còn chữ: mở lại rồi mới hỏi.
        if (unsent()) event.currentTarget.showModal()
        close()
      }}
      className="m-auto w-[min(44rem,calc(100%-2rem))] max-h-[calc(100dvh-3rem)] flex-col overflow-hidden rounded-3xl bg-white p-0 text-ink shadow-card backdrop:bg-ink/40 open:flex max-md:m-0 max-md:h-dvh max-md:max-h-none max-md:w-dvw max-md:max-w-none max-md:rounded-none"
    >
      <div className="flex shrink-0 items-center gap-2 border-b border-line p-3">
        <h2
          id={heading}
          className="min-w-0 flex-1 truncate pl-10 text-center font-display text-lg font-bold"
        >
          Bài viết của {personName(post.author)}
        </h2>
        <button
          type="button"
          data-close
          aria-label="Đóng"
          onClick={close}
          className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full bg-canvas text-ink-2 hover:bg-line focus-visible:shadow-focus focus-visible:outline-none"
        >
          <span aria-hidden className="material-symbols-outlined">
            close
          </span>
        </button>
      </div>
      {gone ? (
        <div className="flex flex-col items-center gap-3 p-8">
          <p role="status" className="font-display text-lg font-bold">
            Bài viết không còn xem được
          </p>
        </div>
      ) : (
        <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto overscroll-contain px-3 py-3 sm:px-4">
          <PostCard
            post={post}
            onChange={onChange}
            onRemove={(why) => {
              onRemove(why)
              onClose()
            }}
            onComment={() => field()?.focus()}
          />
          <Comments post={post} onChange={onChange} onGone={() => setGone(true)} dock={dock} />
        </div>
      )}
      {!gone && <div ref={(it) => void it?.append(dock)} className="shrink-0 px-3 sm:px-4" />}
      {asking > 0 && (
        <Dialog key={asking} title="Bỏ bình luận đang viết?" onClose={() => setAsking(0)}>
          <p className="mt-2 text-sm text-ink-2">Những gì bạn vừa viết sẽ mất.</p>
          <div className="mt-4 flex justify-end gap-2">
            <Button data-safe variant="ghost" onClick={() => setAsking(0)}>
              Viết tiếp
            </Button>
            <Button onClick={leave}>Bỏ bình luận</Button>
          </div>
        </Dialog>
      )}
    </dialog>
  )
}
