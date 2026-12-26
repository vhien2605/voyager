import {
  useEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
  type RefObject,
} from 'react'
import { PictureTray } from '@/components/chat/PictureTray'
import { MentionField } from '@/components/post/MentionField'
import { usePostFiles } from '@/hooks/usePostFiles'
import type { MentionRequest } from '@/services/postService'
import type { ApiError, ChatPerson } from '@/types/api'
import type { Mention, PostFile } from '@/types/post'
import { checkText, MAX_TEXT } from '@/utils/chat'
import { cn } from '@/utils/cn'
import { countedText, draftOf, limitOf, mentionAt, toRequest, viewOf } from '@/utils/mentions'
import { PICTURE_TYPES } from '@/utils/pictures'
import { clockTime } from '@/utils/timeAgo'

/** Từ mức này thì báo còn gõ được bao nhiêu. */
const NEAR = MAX_TEXT - 200

function problemOf({ status, code, retryAt }: ApiError) {
  if (status === 0) return { words: 'Chưa gửi được vì mất kết nối.', retry: true }
  switch (code) {
    case 'COMMENT_LIMIT': {
      const from = retryAt ? `từ ${clockTime(retryAt)}` : 'sau ít phút'
      return { words: `Bạn bình luận quá nhanh. Viết tiếp được ${from}.` }
    }
    case 'COMMENTS_CLOSED':
      return { words: 'Người đăng đã tắt bình luận.' }
    case 'COMMENT_UNAVAILABLE':
      return { words: 'Bình luận này không còn.' }
    case 'VERSION_CONFLICT':
      return { words: 'Bình luận vừa được sửa ở nơi khác.' }
  }
  if (status === 400) return { words: 'Chưa gửi được vì nội dung không hợp lệ.' }
  return { words: 'Chưa gửi được.', retry: true }
}

const ROUND =
  'grid size-10 shrink-0 cursor-pointer place-items-center rounded-full focus-visible:shadow-focus focus-visible:outline-none'

/** Ô viết một bình luận mới, hoặc sửa tại chỗ khi có `onCancel`. */
export function CommentForm({
  label,
  initial = '',
  savedMentions,
  attachment,
  postId,
  replyTo,
  onDropReply,
  onSubmit,
  onCancel,
  closed,
  saved,
  inputRef,
}: {
  label: string
  initial?: string
  /** Người đã lưu trong bình luận đang sửa. */
  savedMentions?: Mention[]
  /** Ảnh đã lưu của bình luận đang sửa. */
  attachment?: PostFile | null
  postId?: string
  /** Người đang được trả lời; `mention` thì tên đứng sẵn đầu ô. */
  replyTo?: { id: string; name: string; mention?: ChatPerson }
  onDropReply?: () => void
  /** `clientCommentId` giữ nguyên cho mọi lần gửi lại của cùng chữ và ảnh. */
  onSubmit: (
    text: string,
    clientCommentId: string,
    mentions?: MentionRequest[],
    attachmentId?: string,
  ) => Promise<void>
  onCancel?: () => void
  /** Có thì đứng thay ô viết; chữ đang gõ vẫn còn. */
  closed?: ReactNode
  /** Sửa: bản đang lưu ở máy chủ, hiện ra khi hai nơi cùng sửa. */
  saved?: string
  inputRef: RefObject<HTMLTextAreaElement | null>
}) {
  const [value, setValue] = useState(() => draftOf(initial, savedMentions))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ApiError>()
  const sending = useRef(false)
  const attempt = useRef({ of: '', id: '' })
  const files = usePostFiles(attachment ? [attachment] : [], true)
  const picker = useRef<HTMLInputElement>(null)
  const root = useRef<HTMLFormElement>(null)
  const counted = checkText(countedText(value))
  const { length } = counted
  const limit = limitOf(value, false)
  // Có ảnh thì chữ được để trống.
  const bare = files.total > 0 && !counted.visible && length <= MAX_TEXT
  const valid = (counted.valid || bare) && !files.checking && !limit
  const shown = viewOf(value).text
  const editing = !!onCancel
  const typed = value.text.trim()
  const onlyName =
    /^@\[\d+\]$/.test(typed) && value.mentions[0]?.userId === replyTo?.mention?.userId
  // Hộp nổi nhìn dấu này để hỏi trước khi đóng; tên đứng sẵn mà chưa viết gì thì chưa tính.
  const unsent = files.changed || (typed !== initial.trim() && !onlyName) || undefined
  // Ô mới đã tắt thì dòng báo nói thay.
  const problem =
    error && !(error.code === 'COMMENTS_CLOSED' && !editing) ? problemOf(error) : undefined
  const note =
    (length > MAX_TEXT && `Vượt quá ${length - MAX_TEXT} ký tự`) ||
    (length >= NEAR && `Còn ${MAX_TEXT - length} ký tự`)

  /** Tên đã nhắc sẵn: còn nguyên và chưa gõ gì sau nó thì bỏ theo khi đổi người được trả lời. */
  const prefilled = useRef('')
  useEffect(() => {
    const person = replyTo?.mention
    const untouched = prefilled.current !== '' && viewOf(value).text === prefilled.current
    let next = untouched ? draftOf('') : value
    prefilled.current = ''
    if (person && !next.mentions.some((it) => it.userId === person.userId)) {
      const empty = !next.text
      next = mentionAt(next, 0, 0, person)
      if (empty) prefilled.current = viewOf(next).text
    }
    if (next !== value) setValue(next)
    // Chỉ khi đổi người được trả lời.
  }, [replyTo?.id]) // eslint-disable-line react-hooks/exhaustive-deps

  // Hộp nổi sắp hỏi có bỏ không: ảnh đang tải không được gửi đi trong lúc hỏi.
  const cancel = useRef(files.cancel)
  useEffect(() => {
    cancel.current = files.cancel
  })
  useEffect(() => {
    const form = root.current
    const stop = () => void cancel.current()
    form?.addEventListener('close-asked', stop)
    return () => form?.removeEventListener('close-asked', stop)
  }, [closed])

  const submit = async () => {
    if (!valid || sending.current) return
    sending.current = true
    setBusy(true)
    setError(undefined)
    const { text, mentions } = toRequest(value, savedMentions)
    const picture = [files.kept[0]?.id, files.tray.pictures[0]?.key]
    const of = JSON.stringify([replyTo?.id, text, mentions, picture])
    if (attempt.current.of !== of) attempt.current = { of, id: crypto.randomUUID() }
    const send = async () => {
      // Không có file mới thì gửi ngay, trong cùng lượt bấm.
      const added = files.tray.pictures.length ? await files.upload() : []
      await onSubmit(text, attempt.current.id, mentions, files.kept[0]?.id ?? added[0])
    }
    try {
      await send().catch((failure: ApiError) => {
        if (failure.code !== 'UPLOAD_MISSING') throw failure
        // Tải lại ảnh một lần.
        files.forget(failure.attachmentIds)
        return send()
      })
      attempt.current = { of: '', id: '' }
      setValue(draftOf(''))
      files.clear()
    } catch (failure) {
      // AbortError: người viết đã huỷ lượt tải.
      if ((failure as Error).name !== 'AbortError') {
        if ((failure as ApiError).field?.startsWith('attachment')) files.forget()
        setError(failure as ApiError)
      }
    }
    sending.current = false
    setBusy(false)
  }

  const key = (event: KeyboardEvent) => {
    // Enter và Escape của bộ gõ (Telex) không phải của ô; Safari chỉ báo bằng keyCode 229.
    if (event.nativeEvent.isComposing || event.keyCode === 229) return
    if (event.key === 'Escape' && onCancel) {
      // Không để hộp nổi bên ngoài đóng theo.
      event.preventDefault()
      return onCancel()
    }
    // Bàn phím cảm ứng không có Shift+Enter: Enter xuống dòng, gửi bằng nút.
    if (event.key !== 'Enter' || event.shiftKey) return
    if (window.matchMedia?.('(pointer: coarse)').matches) return
    event.preventDefault()
    void submit()
  }

  if (closed) {
    return (
      <div data-unsent={unsent} className="flex flex-col gap-2">
        {closed}
        {shown && (
          <div className="rounded-2xl bg-canvas px-4 py-2 text-sm">
            <p className="font-semibold text-ink-2">Chữ bạn chưa gửi:</p>
            <p className="max-h-[20dvh] overflow-y-auto whitespace-pre-wrap wrap-anywhere">
              {shown}
            </p>
          </div>
        )}
      </div>
    )
  }

  const addFiles = busy ? undefined : files.add

  return (
    <form
      ref={root}
      data-unsent={unsent}
      className="flex min-w-0 flex-col gap-1"
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
    >
      {replyTo && (
        <p className="flex min-w-0 items-center gap-1 px-2 text-xs font-semibold text-ink-2">
          <span className="min-w-0 truncate">Đang trả lời {replyTo.name}</span>
          <button
            type="button"
            aria-label="Bỏ trả lời"
            title="Bỏ trả lời"
            disabled={busy}
            onClick={() => {
              onDropReply!()
              inputRef.current?.focus()
            }}
            className="grid size-6 shrink-0 cursor-pointer place-items-center rounded-full hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
          >
            <span aria-hidden className="material-symbols-outlined">
              close
            </span>
          </button>
        </p>
      )}
      <div className="-mx-3 empty:hidden *:max-h-none!">
        <PictureTray
          tray={files.tray}
          stored={files.kept.map((it) => ({ id: it.id, url: it.small, video: false }))}
          onRemove={files.remove}
          onRemoveStored={files.removeStored}
          onEmpty={() => inputRef.current?.focus()}
          label="Ảnh trong bình luận"
          progress={files.progress}
          locked={busy}
          unnumbered
        />
      </div>
      <div className="flex items-end gap-2">
        <button
          type="button"
          aria-label="Thêm ảnh"
          title="Thêm ảnh"
          disabled={busy}
          onClick={() => picker.current?.click()}
          className={cn(ROUND, 'text-primary hover:bg-pc disabled:opacity-40')}
        >
          <span aria-hidden className="material-symbols-outlined">
            add_photo_alternate
          </span>
        </button>
        <input
          ref={picker}
          type="file"
          hidden
          accept={PICTURE_TYPES.join(',')}
          onChange={(event) => {
            addFiles?.([...(event.target.files ?? [])])
            // Cho phép chọn lại đúng file đó.
            event.target.value = ''
          }}
        />
        {/* Ô tự cao theo chữ bằng CSS, như ô soạn tin nhắn. */}
        <MentionField
          wrapperClassName="grid min-w-0 flex-1 rounded-2xl bg-white after:invisible after:max-h-[min(7lh,25dvh)] after:overflow-hidden after:rounded-2xl after:border after:px-4 after:py-2 after:wrap-anywhere after:whitespace-pre-wrap after:content-[attr(data-value)_'_'] after:[grid-area:1/1]"
          boxClassName="rounded-2xl border px-4 py-2 wrap-anywhere"
          className="size-full max-h-[min(7lh,25dvh)] min-w-0 resize-none border-line focus-visible:shadow-focus focus-visible:outline-none [grid-area:1/1]"
          inputRef={inputRef}
          postId={postId}
          rows={1}
          dir="auto"
          data-comment-field={editing ? undefined : true}
          aria-label={label}
          aria-invalid={length > MAX_TEXT}
          placeholder={`${label}…`}
          readOnly={busy}
          value={value}
          onChange={setValue}
          onKeyDown={key}
          // Dán chữ để nguyên, kể cả khi bảng nhớ tạm kèm một ảnh chụp của chính chữ đó.
          onPaste={(event) => {
            const pasted = [...event.clipboardData.files]
            if (!pasted.length || event.clipboardData.getData('text/plain') || !addFiles) return
            event.preventDefault()
            addFiles(pasted)
          }}
        />
        <button
          type="submit"
          aria-label={editing ? 'Lưu' : 'Gửi bình luận'}
          title={editing ? 'Lưu' : 'Gửi bình luận'}
          aria-disabled={!valid || busy}
          className={cn(
            ROUND,
            'bg-primary text-white shadow-raised hover:bg-primary-dark aria-disabled:opacity-40',
          )}
        >
          <span aria-hidden className="material-symbols-outlined">
            {editing ? 'check' : 'send'}
          </span>
        </button>
        {onCancel && (
          <button
            type="button"
            aria-label="Huỷ sửa"
            title="Huỷ sửa"
            onClick={onCancel}
            className={cn(ROUND, 'text-ink-2 hover:bg-canvas')}
          >
            <span aria-hidden className="material-symbols-outlined">
              close
            </span>
          </button>
        )}
      </div>
      {limit && <p className="px-2 text-xs text-danger">{limit}</p>}
      {note && (
        <p className={cn('px-2 text-xs', length > MAX_TEXT ? 'text-danger' : 'text-ink-2')}>
          {note}
        </p>
      )}
      {problem && (
        <div role="alert" className="px-2 text-sm text-danger">
          <span>{problem.words}</span>
          {error?.code === 'COMMENT_UNAVAILABLE' && replyTo && (
            <span> Bỏ “Đang trả lời” để gửi thành bình luận mới.</span>
          )}
          {error?.code === 'VERSION_CONFLICT' && (
            <p className="whitespace-pre-wrap wrap-anywhere text-ink">
              Bản mới: “{viewOf(draftOf(saved ?? '', savedMentions)).text}”
            </p>
          )}
          {problem.retry && (
            <button
              type="button"
              onClick={() => void submit()}
              className="ml-2 cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
            >
              Thử lại
            </button>
          )}
        </div>
      )}
    </form>
  )
}
