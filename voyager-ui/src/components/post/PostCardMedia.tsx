import { useRef } from 'react'
import { PostMedia } from '@/components/post/PostMedia'
import { useAuth } from '@/hooks/useAuth'
import { usePostSignal } from '@/hooks/usePostSignal'
import { postService } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post } from '@/types/post'

/** Ảnh, video của một thẻ bài: lấy lại bài khi file xong hoặc link hết hạn, bỏ mục hỏng. */
export function PostCardMedia({
  post,
  onChange,
  onGone,
}: {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  /** Bài không còn xem được. */
  onGone: () => void
}) {
  const me = useAuth().user?.profile.sub
  const pending = useRef<Promise<Post | undefined>>(undefined)

  // Nhiều ảnh cùng hết hạn chỉ hỏi một lần, và ai chờ cũng thấy link mới.
  const renew = () =>
    (pending.current ??= postService
      .get(post.id)
      .then(
        (fresh) => {
          // Câu trả lời chậm không được đè bản sửa mới hơn.
          onChange((shown) => (fresh.version >= shown.version ? fresh : shown))
          return fresh
        },
        ({ status }: ApiError) => {
          if (status === 404) onGone()
          return undefined
        },
      )
      .finally(() => (pending.current = undefined)))

  // Câu trả lời đang bay có thể cũ hơn tín hiệu: chờ nó xong rồi hỏi lại.
  usePostSignal(post.id, (commentId) => {
    if (!commentId) void Promise.resolve(pending.current).then(renew)
  })

  const drop = async (id: string) => {
    try {
      // Sửa đè được chặn bằng `version`: bản đã đổi thì máy chủ trả 409.
      const saved = await postService.update(post.id, {
        version: post.version,
        text: post.text,
        visibility: post.visibility,
        attachmentIds: post.attachments.filter((it) => it.id !== id).map((it) => it.id),
        mentions: post.mentions.flatMap(({ number, person }) =>
          person ? [{ number, userId: person.userId }] : [],
        ),
      })
      onChange(() => saved)
    } catch (failure) {
      const { status } = failure as ApiError
      if (status === 404) return onGone()
      if (status === 409) await renew()
      throw failure
    }
  }

  return (
    <PostMedia
      items={post.attachments}
      renew={renew}
      onDrop={me === post.author.userId && !post.readOnly ? drop : undefined}
    />
  )
}
