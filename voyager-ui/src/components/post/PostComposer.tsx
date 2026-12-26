import { useEffect, useRef, useState, type FormEvent } from 'react'
import { DropZone } from '@/components/chat/DropZone'
import { PictureTray } from '@/components/chat/PictureTray'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { MentionField } from '@/components/post/MentionField'
import { SharedPostBox } from '@/components/post/SharedPostBox'
import { VisibilityMenu } from '@/components/post/VisibilityMenu'
import { usePostFiles } from '@/hooks/usePostFiles'
import { postService } from '@/services/postService'
import { userService } from '@/services/userService'
import type { ApiError, UserProfile } from '@/types/api'
import type { Post, PostVisibility } from '@/types/post'
import { checkText, messageTime } from '@/utils/chat'
import { cn } from '@/utils/cn'
import { countedText, draftOf, limitOf, toRequest, viewOf } from '@/utils/mentions'
import { PICTURE_TYPES } from '@/utils/pictures'
import { VIDEO_TYPES } from '@/utils/video'

const MAX_POST = 5000
/** Từ mức này thì báo còn gõ được bao nhiêu. */
const NEAR = MAX_POST - 200
const FROM_PROFILE = { MEMBERS: 'PUBLIC', FRIENDS: 'FRIENDS', ONLY_ME: 'ONLY_ME' } as const

/** Hộp soạn: viết bài mới, hoặc sửa khi có `post`. */
export function PostComposer({
  post,
  shared,
  onClose,
  onSaved,
  onGone,
}: {
  post?: Post
  /** Bài gốc đang được chia sẻ lên trang; không kèm file. */
  shared?: Post
  onClose: () => void
  onSaved: (post: Post) => void
  /** Bài đã mất: đang chia sẻ thì gọi ngay, đang sửa thì gọi lúc đóng hộp để chữ còn đọc được. */
  onGone?: () => void
}) {
  // Một mã cho cả lần mở: gửi lại sau lỗi không ra hai bài.
  const [clientPostId] = useState(() => crypto.randomUUID())
  const [me, setMe] = useState<UserProfile>()
  /** Bản đang sửa; đổi khi máy chủ báo đã có bản mới hơn. */
  const [base, setBase] = useState(post)
  /** Bài lúc mở hộp; prop có thể đổi khi thẻ hỏi lại bài. */
  const [first] = useState(post)
  const [newer, setNewer] = useState<Post>()
  /** Lưu hỏng thì hộp mở sẵn bằng bản sửa đó, không phải bản đang hiện. */
  const [start] = useState(
    () =>
      post && {
        ...post,
        ...(post.publishing?.state === 'SAVE_FAILED' ? post.publishing.draft : undefined),
      },
  )
  const [draft, setDraft] = useState(() => draftOf(start?.text ?? '', start?.mentions))
  const text = draft.text
  /** Các nội dung đã gửi tạo bài trong lần mở này. */
  const tried = useRef(new Set<string>())
  const [picked, setPicked] = useState<PostVisibility | undefined>(start?.visibility)
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()
  const sending = useRef(false)
  const gone = useRef(false)
  /** Cái đang so để biết người viết đã đổi gì. */
  const compared = base === first ? start : base
  const files = usePostFiles(compared?.attachments ?? [])
  const picker = useRef<HTMLInputElement>(null)
  const textBox = useRef<HTMLTextAreaElement>(null)
  // Bài chia sẻ không nhận file; đang gửi thì không thêm nữa.
  const inside = shared ? { available: true, post: shared } : base?.sharedPost
  const takesFiles = !inside
  const addFiles = takesFiles && !busy ? files.add : undefined

  // Chưa biết mức hồ sơ thì chưa có mức để sẵn: không đoán, để không đăng rộng hơn ý người viết.
  const visibility = picked ?? (me && FROM_PROFILE[me.visibility])
  const { length, visible, valid } = checkText(countedText(draft), MAX_POST)
  const limit = limitOf(draft, true)
  const hasOther = Boolean(files.total || inside)
  const ready =
    Boolean(visibility) &&
    !limit &&
    !files.checking &&
    (valid || (hasOther && !visible && length <= MAX_POST))
  const changed =
    files.changed ||
    (compared ? text !== compared.text || visibility !== compared.visibility : text !== '')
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

  const leave = () => {
    if (gone.current) onGone?.()
    onClose()
  }
  const close = () => {
    // Đang tải file thì đóng là huỷ lượt tải; đang gửi bài thì chờ.
    if (files.cancel()) {
      sending.current = false
      setBusy(false)
    } else if (busy) return
    if (changed) setAsking(true)
    else leave()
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
      postService.update(from.id, {
        version: from.version,
        ...toRequest(draft, from.mentions),
        visibility,
        attachmentIds,
      })
    const save = async () => {
      // Không có file thì gửi ngay, trong cùng lượt bấm.
      const added = files.tray.pictures.length ? await files.upload() : []
      if (base) return update(base, [...files.kept.map((it) => it.id), ...added])
      const request = toRequest(draft)
      tried.current.add(JSON.stringify(request))
      const saved = await postService.create({
        clientPostId,
        ...request,
        visibility,
        ...(added.length && { attachmentIds: added }),
        ...(shared && { sharedPostId: shared.id }),
      })
      // Lần gửi trước đã lưu bản cũ: đưa bài về đúng chữ, mức và file đang chọn. Mới gửi một nội
      // dung mà chữ về khác là do máy chủ đổi chỗ nhắc không hợp lệ thành chữ thường: không sửa.
      const stale = tried.current.size > 1 && saved.text !== toRequest(draft, saved.mentions).text
      const same =
        !stale &&
        saved.visibility === visibility &&
        saved.attachments.map((it) => it.id).join() === added.join()
      if (same) return saved
      // Bài của lần gửi trước còn đang chờ thì chưa sửa được: đưa nó lên rồi báo.
      if (saved.publishing) {
        onSaved(saved)
        return Promise.reject<Post>({ status: 409, code: 'POST_PUBLISHING' })
      }
      return update(saved, added)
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
        if (visibility === compared?.visibility) setPicked(found.visibility)
        onSaved(found)
        setError(
          'Bài này vừa được sửa trên thiết bị khác. Xem bản mới bên dưới, rồi bấm Lưu nếu vẫn muốn ghi đè.',
        )
      } else if (code === 'POST_PUBLISHING') {
        if (base) await postService.get(base.id).then(onSaved, () => {})
        setError(
          'Bài này đang được đăng hoặc đang lưu bản sửa trước, nên chưa nhận thay đổi mới. Đợi xong rồi bấm lại.',
        )
      } else if (code === 'POST_LIMIT') {
        const when = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
        setError(`Bạn đã đăng 50 bài trong 24 giờ. Đăng tiếp được ${when}.`)
      } else if (code === 'VIDEO_LIMIT') {
        const when = retryAt ? `lúc ${messageTime(retryAt)}` : 'sau'
        setError(`Bạn đã gửi 20 video trong 24 giờ. Đăng tiếp được ${when}.`)
      } else if (status === 404) {
        if (shared && onGone) return onGone()
        gone.current = Boolean(base)
        setError('Bài viết không còn xem được.')
      } else if (status === 400) setError('Bài viết chưa hợp lệ. Xem lại nội dung rồi thử lại.')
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
          <Button onClick={leave}>{post ? 'Bỏ thay đổi' : 'Bỏ bài'}</Button>
        </div>
      </Dialog>
    )
  }

  const author = post?.author ?? me
  const name = author?.displayName ?? 'Bạn'
  return (
    <Dialog
      title={post ? 'Sửa bài viết' : shared ? 'Chia sẻ bài viết' : 'Tạo bài viết'}
      busy={busy}
      onClose={close}
      // Tiêu đề và hàng nút đăng luôn thấy; chỉ khúc giữa cuộn.
      className="max-h-[calc(100dvh-2rem)] flex-col overflow-hidden open:flex"
    >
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
        <form onSubmit={(event) => void send(event)} className="flex min-h-0 flex-1 flex-col">
          {/* Lề âm bằng lề của hộp: vòng tiêu điểm và khay ảnh không bị khung cuộn cắt. */}
          <div className="-mx-5 min-h-0 flex-1 overflow-y-auto overscroll-contain px-5">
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
            <MentionField
              inputRef={textBox}
              data-safe
              dir="auto"
              aria-label="Nội dung bài viết"
              aria-invalid={length > MAX_POST}
              placeholder={`${name} ơi, chuyến đi của bạn thế nào?`}
              value={draft}
              readOnly={busy}
              onChange={setDraft}
              postId={post?.id}
              // Dán chữ để nguyên, kể cả khi bảng nhớ tạm kèm một ảnh chụp của chính chữ đó.
              onPaste={(event) => {
                const pasted = [...event.clipboardData.files]
                if (!pasted.length || event.clipboardData.getData('text/plain') || !addFiles) return
                event.preventDefault()
                addFiles(pasted)
              }}
              wrapperClassName="mt-3"
              boxClassName="rounded-2xl border px-4 py-3 wrap-anywhere"
              className="block field-sizing-content max-h-[40dvh] min-h-32 w-full resize-none border-line focus-visible:shadow-focus focus-visible:outline-none"
            />
            {limit && (
              <p role="status" className="mt-1 text-xs text-danger">
                {limit}
              </p>
            )}
            {inside && (
              // Chỉ để nhìn: bấm link ở đây là rời trang, mất chữ đang viết.
              <div inert className="max-h-[25dvh] overflow-hidden">
                <SharedPostBox shared={inside} />
              </div>
            )}
            {/* Khúc giữa tự cuộn, để câu từ chối file không bị giấu trong khung cuộn con của khay. */}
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
            {newer && (
              <div className="mt-2 max-h-[20dvh] overflow-y-auto rounded-2xl bg-canvas p-3 text-sm">
                <p className="font-semibold">Bản mới trên máy chủ</p>
                <p dir="auto" className="whitespace-pre-wrap wrap-anywhere">
                  {viewOf(draftOf(newer.text, newer.mentions)).text}
                </p>
              </div>
            )}
          </div>
          <div className="max-h-[60dvh] shrink-0 overflow-y-auto">
            {note && (
              <p
                className={cn(
                  'text-right text-xs',
                  length > MAX_POST ? 'text-danger' : 'text-ink-2',
                )}
              >
                {note}
              </p>
            )}
            {error && (
              <p role="alert" className="mt-2 text-sm text-danger">
                {error}
              </p>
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
              <Button type="submit" aria-disabled={busy || !ready} className="min-w-28 grow">
                {post ? 'Lưu' : 'Đăng'}
              </Button>
            </div>
          </div>
        </form>
      </DropZone>
    </Dialog>
  )
}
