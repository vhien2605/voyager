import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Dialog } from '@/components/common/Dialog'
import { DialogButtons } from '@/components/common/DialogButtons'
import { DialogProblem } from '@/components/common/DialogProblem'
import { inputClass } from '@/components/common/Field'
import { AiSwitch } from '@/components/review/AiSwitch'
import { AI_NOTICE_VERSION, CRITERIA, day, TAGS } from '@/components/review/labels'
import { ReviewCard } from '@/components/review/ReviewCard'
import { reviewService } from '@/services/reviewService'
import { uploadService } from '@/services/uploadService'
import type { ApiError } from '@/types/api'
import type { CriterionCode, MyReview, ReviewContent, ReviewTag } from '@/types/review'
import { PICTURE_TYPES, refuseByFile } from '@/utils/pictures'
import { clockTime } from '@/utils/timeAgo'

const MAX_PHOTOS = 5
const MAX_TAGS = 5

const FIELD_PROBLEMS = {
  scores: 'Chấm sao cho đủ mọi tiêu chí.',
  comment: 'Nhận xét cần từ 10 đến 2.000 ký tự.',
  tags: 'Chọn tối đa 5 thẻ.',
  visitedMonth: 'Tháng đi không được ở tương lai hay quá 10 năm trước.',
  photoIds: 'Ảnh không hợp lệ.',
}
type FieldName = keyof typeof FIELD_PROBLEMS
type Problems = Partial<Record<FieldName | 'form', string>>

/** Ảnh đã có (`id`) hoặc file mới (`file`). */
interface Item {
  key: string
  id?: string
  file?: File
  url: string | null
}

const fieldsOf = (review?: MyReview) => ({
  scores: Object.fromEntries(
    review?.scores.map(({ code, stars }) => [code, stars]) ?? [],
  ) as ReviewContent['scores'],
  comment: review?.comment ?? '',
  tags: review?.tags ?? [],
  year: review?.visitedMonth?.slice(0, 4) ?? '',
  month: review?.visitedMonth ? String(Number(review.visitedMonth.slice(5))) : '',
  photos: (review?.photos.map(({ id, url480 }) => ({ key: id, id, url: url480 })) ?? []) as Item[],
  aiAllowed: review?.aiAllowed ?? true,
})

const CHIP =
  'cursor-pointer rounded-full border border-line px-3 py-1 text-sm has-checked:border-primary has-checked:bg-pc has-checked:text-primary has-disabled:cursor-default has-disabled:opacity-40 has-focus-visible:shadow-focus'
const SMALL =
  'cursor-pointer rounded-full bg-white/90 px-2 text-sm shadow-soft focus-visible:shadow-focus focus-visible:outline-none'

/** Hộp viết hoặc sửa đánh giá. Mọi lỗi giữ nguyên phần đã nhập. */
export function ReviewForm({
  placeId,
  criteria,
  existing,
  onClose,
  onSaved,
  onStale,
}: {
  placeId: string
  /** Bộ tiêu chí hiện tại của địa điểm, theo thứ tự hiện ra. */
  criteria: CriterionCode[]
  existing?: MyReview
  onClose: () => void
  onSaved: () => void
  /** Máy chủ không nhận bộ tiêu chí đang hiện: đọc lại. */
  onStale?: () => void
}) {
  const [reviewId] = useState(() => crypto.randomUUID())
  /** Bản đang sửa; `version` của nó đi cùng lần lưu kế tiếp. */
  const [base, setBase] = useState(existing)
  const [fields, setFields] = useState(() => fieldsOf(existing))
  const [newer, setNewer] = useState<MyReview>()
  const [problems, setProblems] = useState<Problems>({})
  const [notice, setNotice] = useState<string>()
  const [refused, setRefused] = useState<string[]>([])
  const [progress, setProgress] = useState<Record<string, number>>({})
  const [busy, setBusy] = useState(false)
  const sending = useRef(false)
  /** File đã tải xong: gửi lại sau lỗi không tải lần nữa. */
  const uploaded = useRef(new Map<File, string>())
  const abort = useRef(new AbortController())
  const urls = useRef(new Set<string>())

  useEffect(() => {
    // StrictMode gắn hai lần: lần sau cần bộ huỷ mới.
    if (abort.current.signal.aborted) abort.current = new AbortController()
    const made = urls.current
    return () => {
      abort.current.abort()
      made.forEach((url) => URL.revokeObjectURL(url))
    }
  }, [])

  const set = (changes: Partial<typeof fields>) => setFields((old) => ({ ...old, ...changes }))
  const comment = fields.comment.trim()
  const [thisYear] = useState(() => new Date().getFullYear())

  const addPhotos = (files: File[]) => {
    const added: Item[] = []
    const rejected: string[] = []
    for (const file of files) {
      const reason =
        refuseByFile(file) ??
        (fields.photos.length + added.length >= MAX_PHOTOS ? 'Chỉ thêm được 5 ảnh' : undefined)
      if (reason) {
        rejected.push(`${file.name}: ${reason}`)
        continue
      }
      const url = URL.createObjectURL(file)
      urls.current.add(url)
      added.push({ key: crypto.randomUUID(), file, url })
    }
    setRefused(rejected)
    set({ photos: [...fields.photos, ...added] })
  }

  const upload = async () => {
    const missing = fields.photos.filter((it) => it.file && !uploaded.current.has(it.file))
    if (missing.length) {
      const slots = await reviewService.requestPhotos(
        missing.map(({ file }) => ({ contentType: file!.type, size: file!.size })),
      )
      for (const [i, { key, file }] of missing.entries()) {
        await uploadService.put(
          slots[i].uploadUrl,
          file!,
          (bytes) =>
            setProgress((old) => ({
              ...old,
              [key]: Math.min(100, Math.floor((bytes * 100) / file!.size)),
            })),
          abort.current.signal,
        )
        uploaded.current.set(file!, slots[i].photoId)
      }
    }
    return fields.photos.map((it) => it.id ?? uploaded.current.get(it.file!)!)
  }

  const failed = async (failure: ApiError) => {
    const { status, code, field, retryAt } = failure
    const name = field?.split(/[.[]/)[0]
    if (status === 400 && name && name in FIELD_PROBLEMS) {
      if (name === 'scores') onStale?.()
      return setProblems({ [name]: FIELD_PROBLEMS[name as FieldName] })
    }
    if (code === 'REVIEW_EXISTS' || code === 'VERSION_CONFLICT') {
      const found = await reviewService.getMine(placeId).catch(() => undefined)
      if (found) {
        setBase(found)
        setNewer(found)
        // Ảnh đã bị bỏ ở bản mới thì không gửi lại được nữa.
        setFields((old) => ({
          ...old,
          photos: old.photos.filter((it) => it.file || found.photos.some((p) => p.id === it.id)),
        }))
        return setNotice(
          `${code === 'REVIEW_EXISTS' ? 'Bạn đã có đánh giá ở nơi này.' : 'Đánh giá vừa được sửa ở nơi khác.'} Xem bản đã lưu bên dưới; bấm Lưu để thay bằng nội dung bạn đang viết.`,
        )
      }
    }
    if (code === 'UPLOAD_MISSING') uploaded.current.clear()
    setProblems({
      form:
        code === 'REVIEW_LIMIT' && retryAt
          ? `Bạn đã viết đủ số đánh giá trong 24 giờ. Viết tiếp được lúc ${clockTime(retryAt)} ngày ${day(retryAt)}.`
          : code === 'UPLOAD_MISSING'
            ? 'Ảnh chưa tải lên đủ. Bấm lại để tải lại.'
            : code === 'REVIEW_UNAVAILABLE'
              ? 'Đánh giá này không còn: đã được xoá hoặc gỡ.'
              : code === 'PLACE_NOT_FOUND'
                ? 'Địa điểm này không còn.'
                : status === 401
                  ? 'Phiên đăng nhập đã hết. Hãy đăng nhập lại.'
                  : 'Chưa gửi được. Vui lòng thử lại.',
    })
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (sending.current) return
    const halfMonth = !fields.year !== !fields.month
    const found: Problems = {
      ...(criteria.some((code) => !fields.scores[code]) && { scores: FIELD_PROBLEMS.scores }),
      ...((comment.length < 10 || comment.length > 2000) && { comment: FIELD_PROBLEMS.comment }),
      ...(halfMonth && { visitedMonth: 'Chọn cả tháng và năm, hoặc để trống cả hai.' }),
    }
    setProblems(found)
    setNotice(undefined)
    if (Object.keys(found).length) return
    sending.current = true
    setBusy(true)
    try {
      const content: ReviewContent = {
        scores: Object.fromEntries(criteria.map((code) => [code, fields.scores[code]])),
        comment,
        tags: fields.tags,
        visitedMonth: fields.year ? `${fields.year}-${fields.month.padStart(2, '0')}` : null,
        photoIds: await upload(),
        aiAllowed: fields.aiAllowed,
        aiNoticeVersion: AI_NOTICE_VERSION,
      }
      if (base) await reviewService.update(base.id, { ...content, version: base.version })
      else await reviewService.create({ ...content, reviewId, placeId })
      onSaved()
    } catch (failure) {
      await failed(failure as ApiError)
    }
    sending.current = false
    setBusy(false)
    setProgress({})
  }

  const toggleTag = (tag: ReviewTag, on: boolean) =>
    set({ tags: on ? [...fields.tags, tag] : fields.tags.filter((it) => it !== tag) })

  return (
    <Dialog
      title={base ? 'Sửa đánh giá' : 'Viết đánh giá'}
      busy={busy}
      onClose={onClose}
      // Hàng cuối luôn thấy, chỉ khúc giữa cuộn; màn hẹp thì kín màn hình.
      className="max-h-[calc(100dvh-2rem)] w-[min(40rem,calc(100%-2rem))]! flex-col overflow-hidden open:flex max-sm:m-0 max-sm:h-dvh max-sm:max-h-none max-sm:w-full! max-sm:max-w-none max-sm:rounded-none"
    >
      <form onSubmit={(event) => void submit(event)} className="flex min-h-0 flex-1 flex-col">
        <div className="-mx-5 mt-3 min-h-0 flex-1 space-y-4 overflow-y-auto overscroll-contain px-5 pb-3">
          <div>
            <div className="grid grid-cols-[repeat(auto-fit,minmax(13rem,1fr))] gap-3">
              {criteria.map((code) => (
                <fieldset key={code}>
                  <legend className="text-sm font-semibold">{CRITERIA[code]}</legend>
                  <div className="flex">
                    {[1, 2, 3, 4, 5].map((stars) => (
                      <label
                        key={stars}
                        className="cursor-pointer rounded-full px-1 text-2xl has-focus-visible:shadow-focus"
                      >
                        <input
                          type="radio"
                          name={code}
                          aria-label={`${stars} sao`}
                          checked={fields.scores[code] === stars}
                          onChange={() => set({ scores: { ...fields.scores, [code]: stars } })}
                          className="sr-only"
                        />
                        <span
                          aria-hidden
                          className={
                            (fields.scores[code] ?? 0) >= stars ? 'text-primary' : 'text-line'
                          }
                        >
                          ★
                        </span>
                      </label>
                    ))}
                  </div>
                </fieldset>
              ))}
            </div>
            <DialogProblem>{problems.scores}</DialogProblem>
          </div>
          <div>
            <label className="block text-sm font-semibold">
              Nhận xét
              <textarea
                rows={5}
                value={fields.comment}
                onChange={(event) => set({ comment: event.target.value })}
                placeholder="Bạn thấy nơi này thế nào?"
                className={inputClass}
              />
            </label>
            <p
              className={`text-right text-xs ${comment.length > 2000 ? 'text-danger' : 'text-ink-2'}`}
            >
              {comment.length} / 2000
            </p>
            <DialogProblem>{problems.comment}</DialogProblem>
          </div>
          <fieldset>
            <legend className="text-sm font-semibold">Thẻ (tối đa 5)</legend>
            <div className="mt-1 flex flex-wrap gap-2">
              {(Object.keys(TAGS) as ReviewTag[]).map((tag) => (
                <label key={tag} className={CHIP}>
                  <input
                    type="checkbox"
                    className="sr-only"
                    checked={fields.tags.includes(tag)}
                    disabled={!fields.tags.includes(tag) && fields.tags.length >= MAX_TAGS}
                    onChange={(event) => toggleTag(tag, event.target.checked)}
                  />
                  {TAGS[tag]}
                </label>
              ))}
            </div>
            <DialogProblem>{problems.tags}</DialogProblem>
          </fieldset>
          <div>
            <p className="text-sm font-semibold">Bạn đi khi nào (không bắt buộc)</p>
            <div className="grid grid-cols-2 gap-2">
              <select
                aria-label="Tháng đi"
                value={fields.month}
                onChange={(event) => set({ month: event.target.value })}
                className={inputClass}
              >
                <option value="">Tháng</option>
                {Array.from({ length: 12 }, (_, i) => (
                  <option key={i} value={i + 1}>
                    Tháng {i + 1}
                  </option>
                ))}
              </select>
              <select
                aria-label="Năm đi"
                value={fields.year}
                onChange={(event) => set({ year: event.target.value })}
                className={inputClass}
              >
                <option value="">Năm</option>
                {Array.from({ length: 11 }, (_, i) => (
                  <option key={i} value={thisYear - i}>
                    {thisYear - i}
                  </option>
                ))}
              </select>
            </div>
            <DialogProblem>{problems.visitedMonth}</DialogProblem>
          </div>
          <div>
            <label className="inline-flex cursor-pointer rounded-full border border-line px-4 py-2 text-sm font-semibold text-primary hover:bg-pc has-focus-visible:shadow-focus">
              Thêm ảnh
              <input
                type="file"
                multiple
                accept={PICTURE_TYPES.join()}
                className="sr-only"
                onChange={(event) => {
                  addPhotos([...(event.target.files ?? [])])
                  event.target.value = ''
                }}
              />
            </label>
            <span className="ml-2 text-xs text-ink-2">
              Tối đa 5 ảnh JPG, PNG, WebP, mỗi ảnh 10 MB
            </span>
            {fields.photos.length > 0 && (
              <ul className="mt-2 grid grid-cols-[repeat(auto-fill,minmax(6rem,1fr))] gap-2">
                {fields.photos.map((photo, i) => (
                  <li
                    key={photo.key}
                    className="relative aspect-square overflow-hidden rounded-2xl bg-canvas"
                  >
                    {photo.url ? (
                      <img
                        src={photo.url}
                        alt={`Ảnh ${i + 1}`}
                        className="size-full object-cover"
                      />
                    ) : (
                      <span className="grid size-full place-items-center text-xs text-ink-2">
                        Ảnh {i + 1}
                      </span>
                    )}
                    {progress[photo.key] !== undefined && (
                      <span className="absolute inset-x-1 bottom-1 rounded-full bg-white/90 text-center text-xs font-semibold">
                        {progress[photo.key]}%
                      </span>
                    )}
                    <span className="absolute inset-x-1 top-1 flex justify-between">
                      {i > 0 ? (
                        <button
                          type="button"
                          aria-label={`Đưa ảnh ${i + 1} lên trước`}
                          disabled={busy}
                          onClick={() => {
                            const photos = [...fields.photos]
                            photos.splice(i - 1, 2, photos[i], photos[i - 1])
                            set({ photos })
                          }}
                          className={SMALL}
                        >
                          ←
                        </button>
                      ) : (
                        <span />
                      )}
                      <button
                        type="button"
                        aria-label={`Bỏ ảnh ${i + 1}`}
                        disabled={busy}
                        onClick={() => set({ photos: fields.photos.filter((it) => it !== photo) })}
                        className={SMALL}
                      >
                        ×
                      </button>
                    </span>
                  </li>
                ))}
              </ul>
            )}
            {refused.map((line) => (
              <p key={line} className="mt-1 text-sm wrap-anywhere text-danger">
                {line}
              </p>
            ))}
            <DialogProblem>{problems.photoIds}</DialogProblem>
          </div>
          {newer && (
            <div className="rounded-2xl border border-line bg-canvas px-3">
              <p className="pt-3 text-sm font-bold">Bản đã lưu</p>
              <ReviewCard review={newer} own />
            </div>
          )}
        </div>
        <p className="mb-2 text-xs text-ink-2">
          Đánh giá công khai: ai cũng đọc được, kèm tên và ảnh đại diện của bạn.
        </p>
        <AiSwitch checked={fields.aiAllowed} onChange={(aiAllowed) => set({ aiAllowed })} />
        {notice && (
          <p role="status" className="mt-2 text-sm text-danger">
            {notice}
          </p>
        )}
        <DialogProblem>{problems.form}</DialogProblem>
        <DialogButtons busy={busy} label={base ? 'Lưu' : 'Đăng'} onClose={onClose} />
      </form>
    </Dialog>
  )
}
