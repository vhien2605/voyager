import { useEffect, useRef, useState, type FormEvent } from 'react'
import { DropZone } from '@/components/chat/DropZone'
import { PictureTray } from '@/components/chat/PictureTray'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { VisibilityMenu } from '@/components/post/VisibilityMenu'
import { usePostFiles } from '@/hooks/usePostFiles'
import { postService } from '@/services/postService'
import { userService } from '@/services/userService'
import type { ApiError, UserProfile } from '@/types/api'
import type { Post, PostVisibility } from '@/types/post'
import { checkText, messageTime } from '@/utils/chat'
import { cn } from '@/utils/cn'
import { PICTURE_TYPES } from '@/utils/pictures'
import { VIDEO_TYPES } from '@/utils/video'

const MAX_POST = 5000
/** Từ mức này thì báo còn gõ được bao nhiêu. */
const NEAR = MAX_POST - 200
const FROM_PROFILE = { MEMBERS: 'PUBLIC', FRIENDS: 'FRIENDS', ONLY_ME: 'ONLY_ME' } as const

/** Hộp soạn: viết bài mới, hoặc sửa khi có `post`. */
export function PostComposer({
  post,
  onClose,
  onSaved,
}: {
  post?: Post
  onClose: () => void
  onSaved: (post: Post) => void
}) {
  // Một mã cho cả lần mở: gửi lại sau lỗi không ra hai bài.
  const [clientPostId] = useState(() => crypto.randomUUID())
  const [me, setMe] = useState<UserProfile>()
  /** Bản đang sửa; đổi khi máy chủ báo đã có bản mới hơn. */
  const [base, setBase] = useState(post)
  const [newer, setNewer] = useState<Post>()
  const [text, setText] = useState(post?.text ?? '')
  const [picked, setPicked] = useState<PostVisibility | undefined>(post?.visibility)
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()
  const sending = useRef(false)
  const files = usePostFiles(base?.attachments ?? [])
  const picker = useRef<HTMLInputElement>(null)
  const textBox = useRef<HTMLTextAreaElement>(null)
  // Bài chia sẻ không nhận file; đang gửi thì không thêm nữa.
  const takesFiles = !base?.sharedPost
  const addFiles = takesFiles && !busy ? files.add : undefined

  // Chưa biết mức hồ sơ thì chưa có mức để sẵn: không đoán, để không đăng rộng hơn ý người viết.
  const visibility = picked ?? (me && FROM_PROFILE[me.visibility])
  const { length, visible, valid } = checkText(text, MAX_POST)
  const hasOther = Boolean(files.total || base?.sharedPost)
  const ready =
    Boolean(visibility) &&
    !files.checking &&
    (valid || (hasOther && !visible && length <= MAX_POST))
  const changed =
    files.changed || (base ? text !== base.text || visibility !== base.visibility : text !== '')
  const note =
    (length > MAX_POST && `Vượt quá ${length - MAX_POST} ký tự`) ||
    (length >= NEAR && `Còn ${MAX_POST - length} ký tự`)

  useEffect(() => {
    let active = true
    // Không lấy được thì chỉ thiếu tên, ảnh và mức để sẵn: người viết tự chọn mức.
    userService.getMe().then(
      (found) => active && setMe(found),
      () => {},
    )
    return () => {
      active = false
    }
  }, [])

  const close = () => {
    // Đang tải file thì đóng là huỷ lượt tải; đang gửi bài thì chờ.
    if (files.cancel()) {
      sending.current = false
      setBusy(false)
    } else if (busy) return
    if (changed) setAsking(true)
    else onClose()
  }

  const send = async (event: FormEvent) => {
    event.preventDefault()
    // ref chứ không phải state: bấm đúp tới trước khi vẽ lại.
    if (sending.current || !ready || !visibility) return
    sending.current = true
    setBusy(true)
    setError(undefined)
    // Sửa đè được chặn bằng `version`: bản đã đổi thì máy chủ trả 409.
    const update = (from: Post, attachmentIds: string[]) =>
      postService.update(from.id, { version: from.version, text, visibility, attachmentIds })
    const save = async () => {
      // Không có file thì gửi ngay, trong cùng lượt bấm.
      const added = files.tray.pictures.length ? await files.upload() : []
      if (base) return update(base, [...files.kept.map((it) => it.id), ...added])
      const saved = await postService.create({
        clientPostId,
        text,
        visibility,
        ...(added.length && { attachmentIds: added }),
      })
      // Lần gửi trước đã lưu bản cũ: đưa bài về đúng chữ, mức và file đang chọn.
      const same =
        saved.text === text &&
        saved.visibility === visibility &&
        saved.attachments.map((it) => it.id).join() === added.join()
      return same ? saved : update(saved, added)
    }
    try {
      const saved = await save().catch((failure: ApiError) => {
        if (failure.code !== 'UPLOAD_MISSING') throw failure
        // Tải lại các file thiếu một lần.
        files.forget(failure.attachmentIds)
        return save()
      })
      onSaved(saved)
      onClose()
      return
    } catch (failure) {
      // Người viết đã huỷ lượt tải.
      if ((failure as Error).name === 'AbortError') return
      const { status, code, field, retryAt } = failure as ApiError
      if (field === 'attachmentIds') files.forget()
      const found =
        base && code === 'VERSION_CONFLICT'
          ? await postService.get(base.id).catch(() => undefined)
          : undefined
      if (base && found) {
        setNewer(found)
        setBase(found)
        // Mức xem chưa đụng tới thì theo bản mới, để không mở rộng lại bài vừa được thu hẹp.
        if (visibility === base.visibility) setPicked(found.visibility)
        onSaved(found)
        setError(
          'Bài này vừa được sửa trên thiết bị khác. Xem bản mới bên dưới, rồi bấm Lưu nếu vẫn muốn ghi đè.',
        )
      } else if (code === 'POST_LIMIT') {
        const when = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
        setError(`Bạn đã đăng 50 bài trong 24 giờ. Đăng tiếp được ${when}.`)
      } else if (code === 'VIDEO_LIMIT') {
        const when = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
        setError(`Bạn đã gửi 20 video trong 24 giờ. Đăng tiếp được ${when}.`)
      } else if (status === 404) setError('Bài viết không còn xem được.')
      else if (status === 400) setError('Bài viết chưa hợp lệ. Xem lại nội dung rồi thử lại.')
      else {
        const action = base ? 'Lưu' : 'Đăng'
        setError(`Chưa ${action.toLowerCase()} được. Kiểm tra kết nối rồi bấm ${action} lại.`)
      }
    }
    sending.current = false
    setBusy(false)
  }

  // Chỉ một hộp tại một thời điểm; chữ đang viết nằm ở đây nên không mất.
  if (asking) {
    return (
      <Dialog title={post ? 'Bỏ thay đổi?' : 'Bỏ bài đang viết?'} onClose={() => setAsking(false)}>
        <p className="mt-2 text-sm text-ink-2">Những gì bạn vừa viết sẽ mất.</p>
        <div className="mt-4 flex justify-end gap-2">
          <Button data-safe variant="ghost" onClick={() => setAsking(false)}>
            Viết tiếp
          </Button>
          <Button onClick={onClose}>{post ? 'Bỏ thay đổi' : 'Bỏ bài'}</Button>
        </div>
      </Dialog>
    )
  }

  const author = post?.author ?? me
  const name = author?.displayName ?? 'Bạn'
  return (
    <Dialog title={post ? 'Sửa bài viết' : 'Tạo bài viết'} busy={busy} onClose={close}>
      <button
        type="button"
        aria-label="Đóng"
        onClick={close}
        className="absolute top-3 right-3 grid size-10 cursor-pointer place-items-center rounded-full bg-canvas text-ink-2 hover:bg-line focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined">
          close
        </span>
      </button>
      <DropZone onFiles={addFiles}>
        <form onSubmit={(event) => void send(event)}>
          <div className="mt-4 flex items-center gap-3">
            <PersonAvatar
              person={{
                displayName: name,
                avatar: author?.avatar ?? { url128: null, url512: null },
              }}
              size={10}
            />
            <p className="min-w-0 font-display font-bold wrap-anywhere">{name}</p>
          </div>
          <textarea
            ref={textBox}
            data-safe
            dir="auto"
            aria-label="Nội dung bài viết"
            aria-invalid={length > MAX_POST}
            placeholder={`${name} ơi, chuyến đi của bạn thế nào?`}
            value={text}
            readOnly={busy}
            onChange={(event) => setText(event.target.value)}
            // Dán chữ để nguyên, kể cả khi bảng nhớ tạm kèm một ảnh chụp của chính chữ đó.
            onPaste={(event) => {
              const pasted = [...event.clipboardData.files]
              if (!pasted.length || event.clipboardData.getData('text/plain') || !addFiles) return
              event.preventDefault()
              addFiles(pasted)
            }}
            className="mt-3 field-sizing-content max-h-[40dvh] min-h-32 w-full resize-none rounded-2xl border border-line px-4 py-3 wrap-anywhere focus-visible:shadow-focus focus-visible:outline-none"
          />
          {note && (
            <p
              className={cn('text-right text-xs', length > MAX_POST ? 'text-danger' : 'text-ink-2')}
            >
              {note}
            </p>
          )}
          {/* Hộp tự cuộn, để câu từ chối file không bị giấu trong khung cuộn con của khay. */}
          <div className="-mx-3 mt-2 empty:hidden *:max-h-none!">
            <PictureTray
              tray={files.tray}
              stored={files.kept.map((it) => ({
                id: it.id,
                url: it.small,
                video: it.kind === 'VIDEO',
              }))}
              onRemove={files.remove}
              onRemoveStored={files.removeStored}
              onEmpty={() => textBox.current?.focus()}
              label="Ảnh và video trong bài"
              fullText="Mỗi bài tối đa 10 mục; các mục sau không được thêm."
              progress={files.progress}
              locked={busy}
            />
          </div>
          {error && (
            <p role="alert" className="mt-2 text-sm text-danger">
              {error}
            </p>
          )}
          {newer && (
            <div className="mt-2 max-h-[20dvh] overflow-y-auto rounded-2xl bg-canvas p-3 text-sm">
              <p className="font-semibold">Bản mới trên máy chủ</p>
              <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
                {newer.text}
              </p>
            </div>
          )}
          <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
            {/* Đang gửi thì mức xem đã chốt: không cho đổi mà không có tác dụng. */}
            <fieldset disabled={busy} className="flex flex-wrap items-center gap-2">
              <VisibilityMenu value={visibility} onChange={setPicked} />
              {takesFiles && (
                <>
                  <Button variant="ghost" onClick={() => picker.current?.click()}>
                    <span aria-hidden className="material-symbols-outlined mr-1">
                      add_photo_alternate
                    </span>
                    Ảnh/video
                  </Button>
                  <input
                    ref={picker}
                    type="file"
                    hidden
                    multiple
                    accept={[...PICTURE_TYPES, ...VIDEO_TYPES].join(',')}
                    onChange={(event) => {
                      addFiles?.([...(event.target.files ?? [])])
                      // Cho phép chọn lại đúng file đó.
                      event.target.value = ''
                    }}
                  />
                </>
              )}
            </fieldset>
            <Button type="submit" aria-disabled={busy || !ready} className="min-w-28">
              {post ? 'Lưu' : 'Đăng'}
            </Button>
          </div>
        </form>
      </DropZone>
    </Dialog>
  )
}
