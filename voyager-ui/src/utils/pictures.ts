/** Kiểm một file trước khi tải lên. Cùng giới hạn với máy chủ. */
export const PICTURE_TYPES = ['image/jpeg', 'image/png', 'image/webp']
export const MAX_PICTURES = 10
export const MAX_BYTES = 10 * 1024 * 1024
export const MAX_PIXELS = 52_000_000

/** Lý do không nhận, biết được mà chưa cần đọc file. */
export function refuseByFile({ type, size }: File) {
  if (!PICTURE_TYPES.includes(type)) return 'Chỉ nhận ảnh JPG, PNG hoặc WebP'
  if (size > MAX_BYTES) return 'Quá 10 MB'
  if (size < 1) return 'Không đọc được ảnh này'
}

/** Cỡ điểm ảnh, đọc bằng `<img>` trên object URL: chỉ cần phần đầu file. Không dùng
 *  `createImageBitmap` hay canvas: giải mã ảnh 50 megapixel tốn 200 MB. */
export function checkPicture(_file: File, url: string) {
  return new Promise<{ width: number; height: number } | { reason: string }>((done) => {
    const image = new Image()
    image.onerror = () => done({ reason: 'Không đọc được ảnh này' })
    image.onload = () => {
      const { naturalWidth: width, naturalHeight: height } = image
      done(width * height > MAX_PIXELS ? { reason: 'Quá 52 triệu điểm ảnh' } : { width, height })
    }
    image.src = url
  })
}
