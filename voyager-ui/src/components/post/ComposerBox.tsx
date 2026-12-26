import { useEffect, useState } from 'react'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PostComposer } from '@/components/post/PostComposer'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'
import type { Post } from '@/types/post'

/** Ô mời viết bài; bấm vào thì mở hộp soạn. */
export function ComposerBox({ onPosted }: { onPosted: (post: Post) => void }) {
  const [me, setMe] = useState<UserProfile>()
  const [open, setOpen] = useState(false)

  useEffect(() => {
    let active = true
    // Lỗi ở đây chỉ làm thiếu tên và ảnh, vẫn viết bài được.
    userService.getMe().then(
      (found) => active && setMe(found),
      () => {},
    )
    return () => {
      active = false
    }
  }, [])

  const name = me?.displayName ?? 'Bạn'
  return (
    <div className="flex items-center gap-3 rounded-3xl bg-white p-4 shadow-card">
      <PersonAvatar
        person={{ displayName: name, avatar: me?.avatar ?? { url128: null, url512: null } }}
        size={10}
      />
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="min-h-10 min-w-0 flex-1 cursor-pointer rounded-3xl bg-canvas px-4 py-2 text-left wrap-anywhere text-ink-2 hover:bg-line focus-visible:shadow-focus focus-visible:outline-none"
      >
        {name} ơi, chuyến đi của bạn thế nào?
      </button>
      {open && <PostComposer onClose={() => setOpen(false)} onSaved={onPosted} />}
    </div>
  )
}
