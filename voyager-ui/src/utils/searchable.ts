import type { ApiError } from '@/types/api'

/** Tối thiểu 2 ký tự, không tính @ ở đầu; cùng quy tắc với API. */
export const searchable = (text: string) => [...text.trim().replace(/^@/, '').trim()].length >= 2

/** Từ để hỏi máy chủ: dấu # ở đầu chỉ để mở sẵn phần hashtag. */
export const termOf = (text: string) => text.trim().replace(/^#/, '').trim()

const time = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium' })

/** Câu báo cho một lần hỏi hỏng; quá giới hạn lượt thì nói khi nào hỏi lại được. */
export const searchFailure = ({ status, retryAt }: ApiError, other: string) =>
  status === 429 && retryAt
    ? `Bạn tìm quá nhanh. Thử lại được sau ${time.format(new Date(retryAt))}.`
    : other

/** 400: chữ đã gõ không thể là thứ đang tìm (ví dụ hai từ làm hashtag), coi như không có gì. */
export const noneIfRefused = (error: ApiError): never[] => {
  if (error.status === 400) return []
  throw error
}
