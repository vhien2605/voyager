/** Các bước tải file của một tin: xin link, PUT, nhớ cái đã xong. Huỷ bằng `signal`. */
import type { AttachmentKind, UploadSlot } from '@/types/api'
import { isVideo } from '@/utils/video'

export interface UploadFile {
  file: File
  /** Đã tải xong: mã để gửi tin, và lúc xin link. */
  done?: { attachmentId: string; askedAt: number }
}

/** Máy chủ chỉ nhận file xin chưa quá 1 giờ; chừa 10 phút cho việc tải và gửi. */
const FRESH = 50 * 60_000
const AT_ONCE = 3

export const forgetUploads = (files: UploadFile[], ids?: string[]) =>
  files.forEach((it) => {
    if (!ids || (it.done && ids.includes(it.done.attachmentId))) it.done = undefined
  })

/** Tải những file còn thiếu; trả mã của mọi file theo đúng thứ tự người gửi chọn. */
export async function uploadFiles(
  files: UploadFile[],
  {
    request,
    put,
    signal,
    progress,
  }: {
    request: (
      wanted: { kind: AttachmentKind; contentType: string; size: number }[],
    ) => Promise<UploadSlot[]>
    put: (
      url: string,
      file: File,
      loaded: (bytes: number) => void,
      signal: AbortSignal,
    ) => Promise<void>
    signal: AbortSignal
    /** Phần trăm của tất cả các byte. */
    progress: (percent: number) => void
  },
) {
  const now = Date.now()
  for (const it of files) {
    if (it.done && now - it.done.askedAt >= FRESH) it.done = undefined
  }
  const loaded = new Map<UploadFile, number>()
  const total = files.reduce((sum, it) => sum + it.file.size, 0)
  const report = () => {
    const sum = files.reduce(
      (all, it) => all + (it.done ? it.file.size : Math.min(loaded.get(it) ?? 0, it.file.size)),
      0,
    )
    progress(Math.floor((sum * 100) / total))
  }
  report()
  const todo = files.filter((it) => !it.done)
  if (todo.length) {
    const askedAt = Date.now()
    const slots = await request(
      todo.map(({ file }) => ({
        kind: isVideo(file) ? 'VIDEO' : 'IMAGE',
        contentType: file.type,
        size: file.size,
      })),
    )
    let next = 0
    let failure: { error: unknown } | undefined
    const worker = async () => {
      // Một file hỏng thì không bắt đầu file mới; file đang dở vẫn chạy nốt để khỏi tải lại.
      while (next < todo.length && !failure && !signal.aborted) {
        const index = next++
        const it = todo[index]
        const slot = slots[index]
        try {
          await put(
            slot.uploadUrl,
            it.file,
            (bytes) => {
              loaded.set(it, bytes)
              report()
            },
            signal,
          )
          it.done = { attachmentId: slot.attachmentId, askedAt }
        } catch (error) {
          failure = { error }
        }
        loaded.delete(it)
        report()
      }
    }
    await Promise.all(Array.from({ length: Math.min(AT_ONCE, todo.length) }, worker))
    signal.throwIfAborted()
    if (failure) throw failure.error
  }
  signal.throwIfAborted()
  return files.map((it) => it.done!.attachmentId)
}
