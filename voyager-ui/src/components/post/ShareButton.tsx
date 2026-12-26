import { useCallback, useContext, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { ShortNotice } from '@/components/common/ShortNotice'
import { PostComposer } from '@/components/post/PostComposer'
import { SendPostDialog } from '@/components/post/SendPostDialog'
import { postPath } from '@/constants/paths'
import { PublishedContext } from '@/contexts/publishedContext'
import { useAuth } from '@/hooks/useAuth'
import type { Post } from '@/types/post'
import { personName } from '@/utils/chat'

const GONE = 'Bài viết không còn xem được'

/** Ai xem được bài gốc: nhắc trước khi đưa bài đi. */
function audience({ visibility, author }: Post, myId: string | undefined) {
  if (visibility === 'PUBLIC') return 'Bài gốc: ai đã đăng nhập cũng xem được'
  if (visibility === 'ONLY_ME') return 'Chỉ mình bạn xem được bài gốc'
  const whose = author.userId === myId ? 'bạn' : personName(author)
  return `Chỉ bạn bè của ${whose} xem được bài gốc, người khác sẽ thấy câu ${GONE}`
}

const CHOICE =
  'flex w-full cursor-pointer items-center gap-3 rounded-2xl p-3 text-left font-display font-semibold hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none'

export function ShareButton({
  post,
  onChange,
  onGone,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onGone: () => void
}) {
  const myId = useAuth().user?.profile.sub
  const [step, setStep] = useState<'choose' | 'page' | 'chat'>()
  /** Bài vừa đăng lên trang. */
  const [done, setDone] = useState<{ id: string; waiting: boolean }>()
  const published = useContext(PublishedContext)
  // Chia sẻ một bài chia sẻ là chia sẻ bài gốc của nó.
  const original = post.sharedPost ? post.sharedPost.post : post
  const close = () => setStep(undefined)

  const gone = () => {
    close()
    // Bài chia sẻ vẫn còn, chỉ bài gốc mất.
    if (post.sharedPost) {
      onChange((it) => ({ ...it, sharedPost: { available: false, post: null } }))
    } else onGone()
  }
  const dismiss = useCallback(() => setDone(undefined), [])

  if (post.readOnly) return null
  return (
    <>
      <button
        type="button"
        onClick={() => setStep('choose')}
        className="flex h-10 cursor-pointer items-center justify-center gap-2 rounded-full font-display text-sm font-semibold text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined">
          share
        </span>
        Chia sẻ
      </button>

      {step === 'choose' && (
        <Dialog title="Chia sẻ" onClose={close}>
          {original ? (
            <>
              <p className="mt-2 text-sm text-ink-2">{audience(original, myId)}</p>
              <div className="mt-3">
                <button type="button" data-safe className={CHOICE} onClick={() => setStep('page')}>
                  <span aria-hidden className="material-symbols-outlined">
                    edit_square
                  </span>
                  Chia sẻ lên trang của bạn
                </button>
                <button type="button" className={CHOICE} onClick={() => setStep('chat')}>
                  <span aria-hidden className="material-symbols-outlined">
                    send
                  </span>
                  Gửi trong tin nhắn
                </button>
              </div>
            </>
          ) : (
            <p className="mt-2 text-sm text-ink-2">{GONE}</p>
          )}
          <div className="mt-4 flex justify-end">
            <Button data-safe={!original || undefined} variant="ghost" onClick={close}>
              Đóng
            </Button>
          </div>
        </Dialog>
      )}
      {step === 'page' && original && (
        <PostComposer
          shared={original}
          onGone={gone}
          onClose={close}
          onSaved={(saved) => {
            const waiting = saved.publishing?.state === 'PUBLISHING'
            setDone({ id: saved.id, waiting })
            published?.(saved)
            // Số trên thẻ đếm bài này được chia sẻ, chỉ tăng khi bài chia sẻ đã hiện; bài chia sẻ
            // thì lượt tính cho bài gốc.
            if (!waiting && !post.sharedPost) {
              onChange((it) => ({ ...it, shareCount: it.shareCount + 1 }))
            }
          }}
        />
      )}
      {step === 'chat' && original && (
        <SendPostDialog postId={original.id} onGone={gone} onClose={close} />
      )}
      {done && (
        <div className="fixed right-4 bottom-4 left-4 z-50 sm:right-auto sm:w-90">
          <ShortNotice contentKey={done.id} closeLabel="Đóng thông báo" onDone={dismiss}>
            <p className="grow self-center px-2 text-sm">
              {done.waiting ? 'Bài chia sẻ đang được đăng.' : 'Đã chia sẻ lên trang của bạn.'}{' '}
              <Link to={postPath(done.id)} className="font-semibold text-primary underline">
                Xem bài
              </Link>
            </p>
          </ShortNotice>
        </div>
      )}
    </>
  )
}
