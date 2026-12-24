import type { ChatMessage, ChatPerson } from '@/types/api'

export const MAX_TEXT = 2000

// Cùng quy tắc với máy chủ: không tính trắng, ngăn cách, điều khiển, định dạng, nửa surrogate,
// vùng dùng riêng, dấu ghép đứng một mình, ô Braille trống và ký tự ẩn. Ký tự chưa gán thì tính:
// trình duyệt cũ có thể chưa biết một emoji mới.
const VISIBLE = /[^\s\p{Z}\p{Cc}\p{Cf}\p{Cs}\p{Co}\p{M}\u2800\p{Default_Ignorable_Code_Point}]/u
// NUL và nửa cặp surrogate: máy chủ từ chối.
const BROKEN = /[\0\p{Surrogate}]/u

/** Đếm theo điểm mã như máy chủ. */
export function checkText(text: string) {
  const length = [...text].length
  const visible = VISIBLE.test(text)
  return { length, visible, valid: visible && length <= MAX_TEXT && !BROKEN.test(text) }
}

export function mergeMessages(old: ChatMessage[], incoming: ChatMessage[]) {
  const bySeq = new Map([...old, ...incoming].map((it) => [it.seq, it]))
  return [...bySeq.values()].sort((a, b) => a.seq - b.seq)
}

/** `seq` mà từ sau nó còn thiếu tin (chỗ hở hoặc ở cuối). */
export function gapAfter(items: ChatMessage[], lastSeq: number) {
  const hole = items.findIndex((it, i) => i > 0 && it.seq !== items[i - 1].seq + 1)
  if (hole > 0) return items[hole - 1].seq
  const end = items.at(-1)?.seq
  return end !== undefined && end < lastSeq ? end : undefined
}

export const personName = (person?: ChatPerson) => person?.displayName ?? 'Người dùng Voyager'

const clock = new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit' })
const day = new Intl.DateTimeFormat('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' })

/** Trong hôm nay chỉ cần giờ. */
export function messageTime(iso: string) {
  const at = new Date(iso)
  return day.format(at) === day.format(new Date())
    ? clock.format(at)
    : `${clock.format(at)} ${day.format(at)}`
}

/** Cách nhau quá 15 phút hoặc sang ngày khác thì hiện mốc giờ. */
export const needsSeparator = (previous: string | undefined, current: string) =>
  previous === undefined ||
  Date.parse(current) - Date.parse(previous) > 15 * 60_000 ||
  day.format(new Date(previous)) !== day.format(new Date(current))
