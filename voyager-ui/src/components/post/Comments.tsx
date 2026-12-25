import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { Button } from '@/components/common/Button'
import { CommentForm } from '@/components/post/CommentForm'
import { CommentingNotice } from '@/components/post/CommentingNotice'
import { CommentItem } from '@/components/post/CommentItem'
import { DeleteCommentDialog } from '@/components/post/DeleteCommentDialog'
import { useAuth } from '@/hooks/useAuth'
import { useComments } from '@/hooks/useComments'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { commentService } from '@/services/commentService'
import { moderationService } from '@/services/moderationService'
import type { MentionRequest } from '@/services/postService'
import type { ApiError } from '@/types/api'
import type { Post, PostComment } from '@/types/post'
import { personName } from '@/utils/chat'

interface Props {
  post: Post
  onChange: (update: (post: Post) => Post) => void
  onGone: () => void
  /** Bình luận của địa chỉ `?comment=`. */
  focusId?: string
  /** Chỗ đặt ô viết ngoài vùng cuộn (hộp nổi); vắng thì ô viết dính ở đáy phần bình luận. */
  dock?: HTMLElement
}

const MORE =
  'cursor-pointer self-start rounded-full px-3 py-1 text-sm font-semibold text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none'

/** Mọi thứ dưới thẻ bài, ở trang của bài và trong hộp nổi. */
export function Comments(props: Props) {
  return <Thread key={props.post.id} {...props} />
}

function Thread({ post, onChange, onGone, focusId, dock }: Props) {
  const me = useAuth().user?.profile.sub
  const moderates = useRoleLevel() !== 'USER'
  /** Bình luận của người khác: kiểm duyệt viên gỡ (người viết được báo), kể cả ở bài của mình. */
  const takesDown = (comment: PostComment) => moderates && comment.author.userId !== me
  const list = useComments(post.id, focusId, onGone)
  const [replyTo, setReplyTo] = useState<PostComment>()
  const [deleting, setDeleting] = useState<PostComment>()
  const [deleted, setDeleted] = useState(0)
  const section = useRef<HTMLElement>(null)
  const field = useRef<HTMLTextAreaElement>(null)
  const open = post.commentsOpen && !post.readOnly

  // Xoá xong thì nút vừa bấm không còn: tiêu điểm về ô viết.
  useEffect(() => {
    if (deleted) (field.current ?? section.current)?.focus()
  }, [deleted])

  const count = (by: number) =>
    onChange((it) => ({ ...it, commentCount: Math.max(0, it.commentCount + by) }))
  const close = () => onChange((it) => ({ ...it, commentsOpen: false }))

  const forget = (comment: PostComment) => {
    list.remove(comment)
    if (replyTo?.id === comment.id || replyTo?.rootId === comment.id) setReplyTo(undefined)
  }

  const send = async (
    text: string,
    clientCommentId: string,
    mentions?: MentionRequest[],
    attachmentId?: string,
  ) => {
    try {
      const saved = await commentService.create(post.id, {
        clientCommentId,
        replyToId: replyTo?.id,
        text,
        mentions,
        attachmentId,
      })
      list.add(saved)
      count(1)
      setReplyTo(undefined)
      field.current?.focus()
    } catch (error) {
      const { code } = error as ApiError
      if (code === 'POST_UNAVAILABLE') onGone()
      if (code === 'COMMENTS_CLOSED') close()
      // Giữ chip "Đang trả lời": bấm lại không lặng lẽ thành bình luận gốc.
      if (code === 'COMMENT_UNAVAILABLE' && replyTo) list.remove(replyTo)
      throw error
    }
  }

  const edit = async (
    comment: PostComment,
    text: string,
    mentions?: MentionRequest[],
    attachmentId?: string,
  ) => {
    try {
      const saved = await commentService.update(comment.id, {
        version: comment.version,
        text,
        attachmentId,
        mentions,
      })
      list.update(comment.id, saved)
    } catch (error) {
      const { code } = error as ApiError
      if (code === 'POST_UNAVAILABLE') onGone()
      if (code === 'COMMENTS_CLOSED') close()
      if (code === 'COMMENT_UNAVAILABLE') forget(comment)
      // Lấy bản mới để hiện cạnh chữ đang gõ; lần lưu sau dùng version của nó.
      if (code === 'VERSION_CONFLICT') {
        list.update(comment.id, (await commentService.get(comment.id)).comment)
      }
      throw error
    }
  }

  const remove = async (comment: PostComment) => {
    try {
      if (takesDown(comment)) await moderationService.removeComment(comment.id)
      else await commentService.remove(comment.id)
    } catch (error) {
      const { code } = error as ApiError
      if (code === 'POST_UNAVAILABLE') return onGone()
      // Người khác vừa xoá trước: với mình cũng là đã xoá.
      if (code !== 'COMMENT_UNAVAILABLE') throw error
    }
    forget(comment)
    count(-(1 + (comment.rootId ? 0 : comment.replyCount)))
    setDeleting(undefined)
    setDeleted((n) => n + 1)
  }

  const item = (comment: PostComment) => (
    <CommentItem
      comment={comment}
      highlighted={comment.id === focusId}
      canEdit={open && comment.author.userId === me}
      canDelete={comment.author.userId === me || post.author.userId === me || moderates}
      takedown={takesDown(comment)}
      canReact={!post.readOnly}
      onReply={
        open
          ? () => {
              setReplyTo(comment)
              field.current?.focus()
            }
          : undefined
      }
      onEdit={(text, mentions, attachmentId) => edit(comment, text, mentions, attachmentId)}
      onReread={() => list.reread(comment.id)}
      onDelete={() => setDeleting(comment)}
      onReactions={(reactions) => list.update(comment.id, { reactions })}
      onGone={() => forget(comment)}
    />
  )

  const row = !post.readOnly && (
    <div className="sticky bottom-0 z-10 mt-auto border-t border-line bg-white py-3">
      <CommentForm
        label={replyTo ? 'Viết câu trả lời' : 'Viết bình luận'}
        replyTo={
          replyTo && {
            id: replyTo.id,
            name: personName(replyTo.author),
            // Trả lời một câu trả lời: nhắc sẵn tên người đó.
            mention: replyTo.rootId && replyTo.author.userId !== me ? replyTo.author : undefined,
          }
        }
        postId={post.id}
        onDropReply={() => setReplyTo(undefined)}
        onSubmit={send}
        inputRef={field}
        closed={
          post.commentsOpen ? undefined : (
            <CommentingNotice
              onReopen={
                post.author.userId === me
                  ? async () => {
                      await commentService.setCommenting(post.id, true)
                      onChange((it) => ({ ...it, commentsOpen: true }))
                    }
                  : undefined
              }
            />
          )
        }
      />
    </div>
  )

  return (
    <section
      ref={section}
      aria-label="Bình luận"
      tabIndex={-1}
      className="flex flex-1 flex-col gap-3 focus-visible:outline-none"
    >
      {list.missing && (
        <p role="status" className="rounded-2xl bg-canvas px-4 py-2 text-sm text-ink-2">
          Bình luận này không còn xem được
        </p>
      )}
      <ul aria-label="Danh sách bình luận" className="flex flex-col gap-3">
        {list.roots.map((root) => {
          const branch = list.branches[root.id]
          const shown = branch?.items ?? []
          const unopened = !branch?.loaded && root.replyCount > shown.length
          const rest = !!branch?.loaded && !!branch.cursor
          return (
            <li key={root.id} className="flex flex-col gap-2">
              {item(root)}
              {shown.length > 0 && (
                <ul
                  aria-label={`Câu trả lời cho ${personName(root.author)}`}
                  className="flex flex-col gap-2 pl-10"
                >
                  {shown.map((reply) => (
                    <li key={reply.id}>{item(reply)}</li>
                  ))}
                </ul>
              )}
              {branch?.failed && (
                <p role="alert" className="pl-10 text-sm text-danger">
                  Chưa tải được câu trả lời.
                </p>
              )}
              {(unopened || rest) && (
                <button
                  type="button"
                  aria-disabled={branch?.loading}
                  onClick={() => void list.loadReplies(root.id, branch?.cursor ?? undefined)}
                  className={`ml-10 ${MORE}`}
                >
                  {branch?.loading
                    ? 'Đang tải câu trả lời…'
                    : rest || shown.length
                      ? 'Xem thêm câu trả lời'
                      : `Xem ${root.replyCount} câu trả lời`}
                </button>
              )}
            </li>
          )
        })}
      </ul>
      {list.status === 'loading' && (
        <p role="status" className="py-4 text-center text-sm text-ink-2">
          Đang tải bình luận…
        </p>
      )}
      {list.status === 'failed' && (
        <div className="flex flex-col items-center gap-2 py-4 text-sm">
          <p role="alert" className="text-danger">
            Chưa tải được bình luận.
          </p>
          <Button variant="soft" onClick={() => void list.load()}>
            Thử lại
          </Button>
        </div>
      )}
      {list.status === 'ready' && !list.roots.length && (
        <p className="py-4 text-center text-sm text-ink-2">
          {open ? 'Chưa có bình luận nào. Hãy là người đầu tiên.' : 'Chưa có bình luận nào.'}
        </p>
      )}
      {list.more === 'failed' && (
        <p role="alert" className="text-sm text-danger">
          Chưa tải thêm được.
        </p>
      )}
      {list.status === 'ready' && list.cursor && (
        <button
          type="button"
          aria-disabled={list.more === 'loading'}
          onClick={() => void list.load(list.cursor!)}
          className={MORE}
        >
          {list.more === 'loading' ? 'Đang tải…' : 'Xem thêm bình luận'}
        </button>
      )}
      {dock && row ? createPortal(row, dock) : row}
      {deleting && (
        <DeleteCommentDialog
          replies={deleting.rootId ? 0 : deleting.replyCount}
          takedown={takesDown(deleting)}
          onDelete={() => remove(deleting)}
          onClose={() => setDeleting(undefined)}
        />
      )}
    </section>
  )
}
