import { useEffect, useRef, type ClipboardEvent, type KeyboardEvent, type RefObject } from 'react'
import { checkText, MAX_TEXT } from '@/utils/chat'
import { cn } from '@/utils/cn'
import { PICTURE_TYPES } from '@/utils/pictures'
import { VIDEO_TYPES } from '@/utils/video'

/** Từ mức này thì báo còn gõ được bao nhiêu. */
const NEAR = MAX_TEXT - 200

export function Composer({
  value,
  onChange,
  onSend,
  onEscape,
  inputRef,
  pictures,
  checking,
  onFiles,
}: {
  value: string
  onChange: (value: string) => void
  onSend: (text: string) => void
  onEscape?: () => void
  inputRef: RefObject<HTMLTextAreaElement | null>
  /** Số ảnh đang chờ ở khay. */
  pictures: number
  /** Còn ảnh chưa kiểm xong. */
  checking: boolean
  onFiles: (files: File[]) => void
}) {
  const text = checkText(value)
  const { length, visible } = text
  // Có ảnh thì chữ được để trống; có chữ thì vẫn theo quy tắc của tin chữ.
  const valid = pictures ? !checking && (!visible || text.valid) : text.valid
  const picker = useRef<HTMLInputElement>(null)
  const note =
    (length > MAX_TEXT && `Vượt quá ${length - MAX_TEXT} ký tự`) ||
    (length > 0 && !visible && !pictures && 'Tin nhắn cần có ít nhất một ký tự nhìn thấy được.') ||
    (length >= NEAR && `Còn ${MAX_TEXT - length} ký tự`)

  // Mở cuộc từ nút Nhắn tin thì nút đó đã mất, tiêu điểm vào thẳng ô soạn.
  useEffect(() => {
    if (document.activeElement === document.body) inputRef.current?.focus()
  }, [inputRef])

  const submit = () => {
    inputRef.current?.focus()
    if (!valid) return
    onSend(visible ? value : '')
    onChange('')
  }

  // Dán chữ để nguyên, kể cả khi bảng nhớ tạm kèm một ảnh chụp của chính chữ đó.
  const paste = (event: ClipboardEvent) => {
    const files = [...event.clipboardData.files]
    if (!files.length || event.clipboardData.getData('text/plain')) return
    event.preventDefault()
    onFiles(files)
  }

  const key = (event: KeyboardEvent) => {
    if (event.key === 'Escape' && !event.nativeEvent.isComposing) return onEscape?.()
    // Enter chốt chữ của bộ gõ (Telex) không được gửi tin; Safari chỉ báo bằng keyCode 229.
    if (event.key !== 'Enter' || event.shiftKey) return
    if (event.nativeEvent.isComposing || event.keyCode === 229) return
    event.preventDefault()
    submit()
  }

  return (
    <div className="border-t border-line p-3">
      <form
        className="flex items-end gap-2"
        onSubmit={(event) => {
          event.preventDefault()
          submit()
        }}
      >
        <button
          type="button"
          aria-label="Thêm ảnh hoặc video"
          title="Thêm ảnh hoặc video"
          onClick={() => picker.current?.click()}
          className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
        >
          <span aria-hidden className="material-symbols-outlined">
            add_photo_alternate
          </span>
        </button>
        <input
          ref={picker}
          type="file"
          hidden
          multiple
          accept={[...PICTURE_TYPES, ...VIDEO_TYPES].join(',')}
          onChange={(event) => {
            onFiles([...(event.target.files ?? [])])
            // Cho phép chọn lại đúng file đó.
            event.target.value = ''
          }}
        />
        {/* Ô tự cao theo chữ bằng CSS: bản sao ẩn nằm cùng ô lưới quyết định chiều cao. Đo
            scrollHeight bằng JS buộc trình duyệt dàn lại cả danh sách tin ở mỗi phím. */}
        <div
          data-value={value}
          className="grid min-w-0 flex-1 after:invisible after:max-h-[min(7lh,25dvh)] after:overflow-hidden after:rounded-2xl after:border after:px-4 after:py-2 after:wrap-anywhere after:whitespace-pre-wrap after:content-[attr(data-value)_'_'] after:[grid-area:1/1]"
        >
          <textarea
            ref={inputRef}
            rows={1}
            dir="auto"
            aria-label="Tin nhắn"
            aria-invalid={length > MAX_TEXT}
            placeholder="Nhập tin nhắn…"
            value={value}
            onChange={(event) => onChange(event.target.value)}
            onKeyDown={key}
            onPaste={paste}
            className="size-full max-h-[min(7lh,25dvh)] min-w-0 resize-none rounded-2xl border border-line bg-white px-4 py-2 wrap-anywhere focus-visible:shadow-focus focus-visible:outline-none [grid-area:1/1]"
          />
        </div>
        <button
          type="submit"
          aria-label="Gửi"
          aria-disabled={!valid}
          className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full bg-primary text-white shadow-raised hover:bg-primary-dark focus-visible:shadow-focus focus-visible:outline-none aria-disabled:opacity-40"
        >
          <span aria-hidden className="material-symbols-outlined">
            send
          </span>
        </button>
      </form>
      {note && (
        <p className={cn('mt-1 px-2 text-xs', valid ? 'text-ink-2' : 'text-danger')}>{note}</p>
      )}
    </div>
  )
}
