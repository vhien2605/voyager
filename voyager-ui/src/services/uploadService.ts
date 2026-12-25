import axios from 'axios'

export const uploadService = {
  /** PUT thẳng tới kho ảnh bằng link ký sẵn. Không dùng `http`: token không được đi sang máy khác.
   *  `fetch` không báo được tiến độ tải lên nên phải qua axios (XMLHttpRequest). */
  put: async (url: string, file: File, loaded: (bytes: number) => void, signal: AbortSignal) => {
    try {
      await axios.put(url, file, {
        headers: { 'Content-Type': file.type },
        // Link sống 10 phút; quá đó có tải tiếp cũng vô ích.
        timeout: file.type.startsWith('video/') ? 1_800_000 : 600_000,
        signal,
        onUploadProgress: (event) => loaded(event.loaded),
      })
    } catch {
      // Kho ảnh trả 403 hay 404 không được hiểu thành câu trả lời của máy chủ chat.
      throw { status: 0, message: 'Chưa tải được file lên' }
    }
  },
}
