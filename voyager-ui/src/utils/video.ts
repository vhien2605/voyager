/** Kiểm và gọi tên video. Cùng giới hạn với máy chủ. */
export const VIDEO_TYPES = ['video/mp4', 'video/quicktime', 'video/webm']
export const MAX_VIDEO_BYTES = 100 * 1024 * 1024
export const MAX_VIDEO_SECONDS = 180
/** Trình duyệt không trả lời trong chừng này thì để máy chủ quyết. */
const PATIENCE = 5000

export const isVideo = ({ type }: File) => type.startsWith('video/')

/** Lý do không nhận, biết được mà chưa cần đọc file. */
export function refuseVideo({ type, size }: File) {
  if (!VIDEO_TYPES.includes(type)) return 'Chỉ nhận video MP4, MOV hoặc WebM'
  if (size > MAX_VIDEO_BYTES) return 'Quá 100 MB'
  if (size < 1) return 'Không đọc được video này'
}

export interface VideoFacts {
  /** 0 khi trình duyệt không đọc được hình. */
  width: number
  height: number
  durationMs?: number
}

/** Đọc cỡ và thời lượng bằng `<video>`. Không đọc được thì vẫn nhận. */
export function checkVideo(url: string) {
  return new Promise<VideoFacts | { reason: string }>((done) => {
    const video = document.createElement('video')
    const answer = (found: VideoFacts | { reason: string }) => {
      clearTimeout(timer)
      video.onloadedmetadata = video.onerror = null
      video.removeAttribute('src')
      video.load()
      done(found)
    }
    const unknown = { width: 0, height: 0 }
    const timer = setTimeout(() => answer(unknown), PATIENCE)
    video.preload = 'metadata'
    video.onerror = () => answer(unknown)
    video.onloadedmetadata = () => {
      const { videoWidth: width, videoHeight: height, duration } = video
      if (!Number.isFinite(duration)) return answer({ width, height })
      // Làm tròn xuống giây, như máy chủ.
      if (Math.floor(duration) > MAX_VIDEO_SECONDS) return answer({ reason: 'Dài hơn 3 phút' })
      answer({ width, height, durationMs: duration * 1000 })
    }
    video.src = url
  })
}

const parts = (ms: number) => {
  const all = Math.floor(ms / 1000)
  return [Math.floor(all / 60), all % 60]
}

/** "1:05" */
export function durationText(ms: number) {
  const [minutes, seconds] = parts(ms)
  return `${minutes}:${String(seconds).padStart(2, '0')}`
}

/** "1 phút 5 giây" */
export function durationWords(ms: number) {
  const [minutes, seconds] = parts(ms)
  return [minutes && `${minutes} phút`, (seconds || !minutes) && `${seconds} giây`]
    .filter(Boolean)
    .join(' ')
}

/** "4,8 MB" */
export const sizeText = (bytes: number) =>
  `${(bytes / (1024 * 1024)).toLocaleString('vi-VN', { maximumFractionDigits: 1 })} MB`
