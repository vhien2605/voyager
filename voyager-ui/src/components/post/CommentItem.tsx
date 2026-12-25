import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { CommentForm } from '@/components/post/CommentForm'
import { CommentText } from '@/components/post/CommentText'
import { PostMedia } from '@/components/post/PostMedia'
import { ReactionButton } from '@/components/post/ReactionButton'
import { ReactionSummary } from '@/components/post/ReactionSummary'
import { publicProfilePath } from '@/constants/paths'
import type { MentionRequest } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { PostComment, Reactions } from '@/types/post'
import { personName } from '@/utils/chat'
import { cn } from '@/utils/cn'
import { timeAgo } from '@/utils/timeAgo'

/** Bình luận mở từ chuông sáng lên chừng này. */
const LIT = 3_000

const LINK =
  'cursor-pointer rounded-full px-1 font-semibold hover:underline focus-visible:shadow-focus focus-visible:outline-none'
const ITEM =
  'flex w-full cursor-pointer items-center gap-3 rounded-2xl p-3 text-left font-semibold hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none'

export function CommentItem({
  comment,
  highlighted,
  canEdit,
  canDelete,
  takedown,
  canReact,
  onReply,
  onEdit,
  onDelete,
  onReactions,
  onReread,
  onGone,
}: {
  comment: PostComment
  highlighted: boolean
  canEdit: boolean
  canDelete: boolean
  /** Mục xoá là "Gỡ vì vi phạm" của kiểm duyệt viên. */
  takedown: boolean
  canReact: boolean
  /** Vắng mặt khi không ai được viết. */
  onReply?: () => void
  onEdit: (text: string, mentions?: MentionRequest[], attachmentId?: string) => Promise<void>
  onDelete: () => void
  onReactions: (reactions: Reactions) => void
  /** Đọc lại bình luận này từ máy chủ. */
  onReread: () => Promise<PostComment>
  onGone: () => void
}) {
  const { author, reactions } = comment
  const name = personName(author)
  const [menu, setMenu] = useState(false)
  const [editing, setEditing] = useState(false)
  const [lit, setLit] = useState(false)
  const box = useRef<HTMLElement>(null)
  const more = useRef<HTMLDivElement>(null)
  const field = useRef<HTMLTextAreaElement>(null)
  /** Sửa xong thì tiêu điểm về nút ba chấm. */
  const edited = useRef(false)
  const trigger = () => more.current?.querySelector('button')

  useEffect(() => {
    if (!highlighted) return
    setLit(true)
    box.current!.scrollIntoView?.({ block: 'center' })
    box.current!.focus({ preventScroll: true })
    const timer = setTimeout(() => setLit(false), LIT)
    return () => clearTimeout(timer)
  }, [highlighted])

  useEffect(() => {
    if (editing) {
      edited.current = true
      field.current?.focus()
    } else if (edited.current) {
      edited.current = false
      trigger()?.focus()
    }
  }, [editing])

  useEffect(() => {
    if (!menu) return
    const outside = (event: PointerEvent) => {
      if (!more.current?.contains(event.target as Node)) setMenu(false)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [menu])

  const choose = (action: () => void) => {
    setMenu(false)
    // Hộp hỏi lại trả tiêu điểm về đây khi đóng.
    trigger()?.focus()
    action()
  }

  const target = { type: 'comment' as const, id: comment.id }
  const picture = comment.attachment
  // Link ảnh hết hạn: đọc lại bình luận để có link mới.
  const renew = () =>
    onReread().then(
      ({ attachment }) => ({ attachments: attachment ? [attachment] : [] }),
      ({ status }: ApiError) => {
        if (status === 404) onGone()
        return undefined
      },
    )

  return (
    <article
      ref={box}
      data-comment={comment.id}
      data-highlighted={lit}
      aria-label={`Bình luận của ${name}`}
      tabIndex={-1}
      // Chừa chỗ cho ô viết dính ở đáy khi cuộn tới.
      className="flex scroll-mb-32 gap-2 rounded-3xl focus-visible:shadow-focus focus-visible:outline-none"
    >
      <ChatAvatar person={author} size={comment.rootId ? 6 : 8} />
      <div className="min-w-0 flex-1">
        {editing ? (
          <CommentForm
            label="Sửa bình luận"
            initial={comment.text}
            saved={comment.text}
            savedMentions={comment.mentions}
            attachment={picture}
            postId={comment.postId}
            inputRef={field}
            onCancel={() => setEditing(false)}
            onSubmit={async (text, _, mentions, attachmentId) => {
              if (text !== comment.text || attachmentId !== picture?.id) {
                await onEdit(text, mentions, attachmentId)
              }
              setEditing(false)
            }}
          />
        ) : (
          <>
            <div className="flex items-start gap-1">
              <div
                className={cn(
                  'min-w-0 rounded-3xl bg-canvas px-4 py-2 motion-safe:transition-shadow',
                  lit && 'bg-sky-soft ring-4 ring-primary/50',
                )}
              >
                <p className="font-display text-sm font-bold wrap-anywhere">
                  {author.username ? (
                    <Link to={publicProfilePath(author.username)} className="hover:underline">
                      <bdi>{name}</bdi>
                    </Link>
                  ) : (
                    <bdi>{name}</bdi>
                  )}
                </p>
                <CommentText text={comment.text} mentions={comment.mentions} />
                {/* Ảnh hỏng chỉ người viết nhận được; người khác thấy câu này. */}
                {!comment.text && !picture && (
                  <p className="text-sm text-ink-2">Ảnh không hiển thị được</p>
                )}
                {picture && (
                  <PostMedia
                    size="comment"
                    items={[picture]}
                    renew={renew}
                    // Bỏ mục hỏng là sửa bình luận mà không kèm ảnh.
                    onDrop={canEdit ? () => onEdit(comment.text) : undefined}
                  />
                )}
              </div>
              {(canEdit || canDelete) && (
                <div
                  ref={more}
                  className="relative shrink-0 self-center"
                  onKeyDown={(event) => {
                    if (event.key !== 'Escape' || !menu) return
                    event.preventDefault()
                    setMenu(false)
                    trigger()?.focus()
                  }}
                >
                  <button
                    type="button"
                    aria-label="Tuỳ chọn bình luận"
                    aria-expanded={menu}
                    onClick={() => setMenu(!menu)}
                    className="grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
                  >
                    <span aria-hidden className="material-symbols-outlined">
                      more_horiz
                    </span>
                  </button>
                  {menu && (
                    <div className="absolute top-full right-0 z-30 mt-1 w-52 rounded-3xl border border-line bg-white p-2 shadow-card">
                      {canEdit && (
                        <button
                          type="button"
                          autoFocus
                          onClick={() => choose(() => setEditing(true))}
                          className={ITEM}
                        >
                          <span aria-hidden className="material-symbols-outlined">
                            edit
                          </span>
                          Chỉnh sửa
                        </button>
                      )}
                      {canDelete && (
                        <button
                          type="button"
                          autoFocus={!canEdit}
                          onClick={() => choose(onDelete)}
                          className={ITEM}
                        >
                          <span aria-hidden className="material-symbols-outlined">
                            {takedown ? 'gavel' : 'delete'}
                          </span>
                          {takedown ? 'Gỡ vì vi phạm' : 'Xoá'}
                        </button>
                      )}
                    </div>
                  )}
                </div>
              )}
            </div>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 pt-1 text-xs text-ink-2">
              <time dateTime={comment.createdAt}>{timeAgo(comment.createdAt)}</time>
              {comment.editedAt && <span>Đã chỉnh sửa</span>}
              {canReact && (
                <ReactionButton
                  target={target}
                  reactions={reactions}
                  onChange={onReactions}
                  onGone={onGone}
                />
              )}
              {onReply && (
                <button type="button" onClick={onReply} className={LINK}>
                  Trả lời
                </button>
              )}
              <ReactionSummary
                target={target}
                reactions={reactions}
                onChange={onReactions}
                onGone={onGone}
              />
            </div>
          </>
        )}
      </div>
    </article>
  )
}
