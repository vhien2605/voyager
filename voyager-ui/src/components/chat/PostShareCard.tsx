import { Link } from 'react-router'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { RemoteImage } from '@/components/chat/RemoteImage'
import { postPath } from '@/constants/paths'
import type { CardState } from '@/hooks/usePostCards'
import { personName } from '@/utils/chat'
import { splitText } from '@/utils/richText'

// Mọi trạng thái cao bằng nhau: thẻ về không đẩy tin nào.
const FRAME = 'relative flex h-24 w-72 max-w-full items-center gap-3 rounded-3xl p-3 text-left'
const NOTE = `${FRAME} justify-center border border-line bg-white text-center text-sm text-ink-2`

/** Thẻ của một bài được chia sẻ trong chat. */
export function PostShareCard({
  card,
  tabIndex,
  onRetry,
  renew,
}: {
  card: CardState
  tabIndex: number
  onRetry: () => void
  renew: () => Promise<unknown>
}) {
  if (!card) return <div className={NOTE}>Đang tải bài viết…</div>
  if (card === 'failed') {
    return (
      <div className={`${NOTE} flex-col gap-1`}>
        <span>Chưa tải được bài viết.</span>
        <button
          type="button"
          tabIndex={tabIndex}
          onClick={onRetry}
          className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
        >
          Thử lại
        </button>
      </div>
    )
  }
  const { post } = card
  if (!post) return <div className={NOTE}>Bài viết không còn xem được</div>
  const picture = post.attachments.find((it) => it.status === 'READY' && it.small)?.small
  const text = splitText(post.text, post.mentions)
    .map((it) => (it.kind === 'mention' ? personName(it.person ?? undefined) : it.raw))
    .join('')
  return (
    <Link
      to={postPath(post.id)}
      tabIndex={tabIndex}
      className={`${FRAME} border border-line bg-white text-ink shadow-soft hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none`}
    >
      <span className="min-w-0 flex-1">
        <span className="flex items-center gap-2">
          <ChatAvatar person={post.author} size={6} />
          <bdi className="truncate text-sm font-bold">{personName(post.author)}</bdi>
        </span>
        <span dir="auto" className="mt-1 line-clamp-2 text-sm wrap-anywhere text-ink-2">
          {text}
        </span>
      </span>
      {picture && (
        <span className="relative size-16 shrink-0 overflow-hidden rounded-2xl bg-canvas">
          <RemoteImage url={picture} renew={renew} alt="" className="size-full object-cover" />
        </span>
      )}
    </Link>
  )
}
