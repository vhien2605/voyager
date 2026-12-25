import { useEffect, useId, useLayoutEffect, useRef, useState } from 'react'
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
  onRemove: () => void
  onClose: () => void
}) {
  const box = useRef<HTMLDialogElement>(null)
  const heading = useId()
  const [gone, setGone] = useState(false)
  const field = () => box.current!.querySelector<HTMLElement>('[data-comment-field]')
  const close = () => {
    if (gone) onRemove()
    onClose()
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
      onClose={(event) =>
        event.target === event.currentTarget && !event.currentTarget.open && close()
      }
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
        <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto overscroll-contain px-3 pt-3 sm:px-4">
          <PostCard
            post={post}
            onChange={onChange}
            onRemove={() => {
              onRemove()
              onClose()
            }}
            onComment={() => field()?.focus()}
          />
          <Comments post={post} onChange={onChange} onGone={() => setGone(true)} />
        </div>
      )}
    </dialog>
  )
}
