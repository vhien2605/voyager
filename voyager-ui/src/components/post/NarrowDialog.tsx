import { useState } from 'react'
import { Dialog } from '@/components/common/Dialog'
import { DialogButtons } from '@/components/common/DialogButtons'
import { DialogProblem } from '@/components/common/DialogProblem'
import { VISIBILITIES } from '@/constants/post'
import { postService } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post, PostVisibility } from '@/types/post'

/** Từ rộng tới hẹp. */
const LEVELS: PostVisibility[] = ['PUBLIC', 'FRIENDS', 'ONLY_ME']

/** Thu hẹp người xem trong lúc bản sửa còn đang chờ: chỉ có các mức hẹp hơn mức đang hiện. */
export function NarrowDialog({
  post,
  onClose,
  onSaved,
  onGone,
}: {
  post: Post
  onClose: () => void
  onSaved: (post: Post) => void
  onGone: () => void
}) {
  const [picked, setPicked] = useState<PostVisibility>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()

  const save = async () => {
    if (busy || !picked) return
    setBusy(true)
    setError(undefined)
    try {
      onSaved(await postService.narrow(post.id, picked))
      onClose()
    } catch (failure) {
      const { status, code } = failure as ApiError
      if (status === 404) return onGone()
      setError(
        code === 'POST_PUBLISHING'
          ? 'Bài đang được đăng nên chưa đổi được người xem. Đợi xong rồi thử lại.'
          : 'Chưa thu hẹp được. Vui lòng thử lại.',
      )
      setBusy(false)
    }
  }

  return (
    <Dialog title="Thu hẹp người xem" busy={busy} onClose={onClose}>
      <p className="mt-2 text-sm text-ink-2">Có hiệu lực ngay, kể cả khi bản sửa chưa lưu xong.</p>
      <fieldset className="mt-2">
        <legend className="sr-only">Ai xem được bài này</legend>
        {LEVELS.slice(LEVELS.indexOf(post.visibility) + 1).map((level) => {
          const { icon, label } = VISIBILITIES[level]
          return (
            <label
              key={level}
              className="flex cursor-pointer items-center gap-3 rounded-2xl p-2 has-checked:bg-pc"
            >
              <span aria-hidden className="material-symbols-outlined">
                {icon}
              </span>
              <span className="min-w-0 flex-1 text-sm font-semibold">{label}</span>
              <input
                type="radio"
                name="narrower"
                checked={picked === level}
                onChange={() => setPicked(level)}
              />
            </label>
          )
        })}
      </fieldset>
      <DialogProblem>{error}</DialogProblem>
      <DialogButtons
        safe
        busy={busy}
        off={!picked}
        label="Thu hẹp"
        onClose={onClose}
        onConfirm={() => void save()}
      />
    </Dialog>
  )
}
