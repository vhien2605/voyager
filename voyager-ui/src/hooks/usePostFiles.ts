import { useEffect, useRef, useState } from 'react'
import { forgetUploads, uploadFiles, type UploadFile } from '@/contexts/chatUploads'
import { useTray } from '@/hooks/useTray'
import { postService } from '@/services/postService'
import { uploadService } from '@/services/uploadService'
import type { PostFile } from '@/types/post'
import { isVideo } from '@/utils/video'

/** File của hộp soạn bài: những mục bài đã có (bỏ được) và những file mới sẽ tải lên. */
export function usePostFiles(stored: PostFile[], single?: boolean) {
  const [removed, setRemoved] = useState<string[]>([])
  const kept = stored.filter((it) => !removed.includes(it.id))
  const { tray, checking, add, remove } = useTray({
    count: kept.length,
    video: kept.some((it) => it.kind === 'VIDEO'),
    single,
  })
  /** File đã tải xong được nhớ ở đây: gửi lại sau lỗi không tải lần nữa. */
  const uploads = useRef(new Map<File, UploadFile>())
  const abort = useRef<AbortController>(undefined)
  const [progress, setProgress] = useState<number[]>()

  useEffect(() => () => abort.current?.abort(), [])

  /** Tải những file còn thiếu; trả mã của mọi file mới theo thứ tự đã chọn. */
  const upload = async () => {
    const files = tray.pictures.map(({ file }) => {
      const found = uploads.current.get(file) ?? { file }
      uploads.current.set(file, found)
      return found
    })
    if (!files.length) return []
    const controller = new AbortController()
    abort.current = controller
    const loaded = new Map<File, number>()
    const report = () =>
      !controller.signal.aborted &&
      setProgress(
        files.map((it) =>
          it.done ? 100 : Math.floor(((loaded.get(it.file) ?? 0) * 100) / it.file.size),
        ),
      )
    try {
      return await uploadFiles(files, {
        request: postService.requestUploads,
        put: (url, file, bytes, signal) =>
          uploadService.put(
            url,
            file,
            (sent) => {
              loaded.set(file, Math.min(sent, file.size))
              report()
              bytes(sent)
            },
            signal,
          ),
        signal: controller.signal,
        progress: report,
      })
    } finally {
      if (abort.current === controller) {
        abort.current = undefined
        setProgress(undefined)
      }
    }
  }

  /** Đã gửi xong: khay và những gì đã tải không còn dùng nữa. */
  const clear = () => {
    for (const { key } of [...tray.pictures, ...tray.refused]) remove(key)
    uploads.current.clear()
  }

  return {
    clear,
    tray,
    checking,
    add,
    remove,
    upload,
    progress,
    /** Mục cũ còn giữ. */
    kept,
    removeStored: (id: string) => setRemoved((all) => [...all, id]),
    total: kept.length + tray.pictures.length,
    changed: removed.length > 0 || tray.pictures.length > 0,
    video: kept.some((it) => it.kind === 'VIDEO') || tray.pictures.some((it) => isVideo(it.file)),
    /** Máy chủ không thấy hay không nhận các file này: lần gửi sau tải lại. */
    forget: (ids?: string[]) => forgetUploads([...uploads.current.values()], ids),
    /** Huỷ lượt tải đang chạy; trả về false khi không có lượt nào. */
    cancel: () => {
      if (!abort.current) return false
      abort.current.abort()
      abort.current = undefined
      setProgress(undefined)
      return true
    },
  }
}
