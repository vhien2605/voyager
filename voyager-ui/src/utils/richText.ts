import type { Mention } from '@/types/post'
import { fold } from '@/utils/chat'

/** `raw` là đúng đoạn chữ thô của phần đó. */
export type Part = { raw: string } & (
  { kind: 'text' } | { kind: 'tag'; tag: string } | { kind: 'mention'; person: Mention['person'] }
)

/** Chữ, số, gạch dưới; dấu tổ hợp đi cùng chữ để dạng tách dấu không đứt đôi. */
const WORD = '[\\p{L}\\p{M}\\p{Nd}_]'
const TOKEN = new RegExp(`@\\[(\\d{1,9})\\]|(?<!${WORD})#(${WORD}+)`, 'gu')

/** Luật FR-021, giống máy chủ: 2 đến 50 ký tự, có ít nhất một chữ. */
export function isTag(tag: string) {
  const composed = tag.normalize('NFC')
  const length = [...composed].length
  return (
    length >= 2 && length <= 50 && /\p{L}/u.test(composed) && /^[\p{L}\p{M}\p{Nd}_]+$/u.test(tag)
  )
}

/** Tách chữ thô. `tags` tắt (bình luận) thì `#` là chữ thường. */
export function splitText(text: string, mentions: Mention[], tags = true): Part[] {
  const parts: Part[] = []
  let done = 0
  for (const found of text.matchAll(TOKEN)) {
    const [raw, number, tag] = found
    const mention = number ? mentions.find((it) => it.number === Number(number)) : undefined
    if (number ? !mention : !tags || !isTag(tag)) continue
    if (found.index > done) parts.push({ kind: 'text', raw: text.slice(done, found.index) })
    parts.push(
      mention ? { kind: 'mention', raw, person: mention.person } : { kind: 'tag', raw, tag },
    )
    done = found.index + raw.length
  }
  if (done < text.length) parts.push({ kind: 'text', raw: text.slice(done) })
  return parts
}

/** Các thẻ khác nhau: không tính hoa thường và dấu. */
export const tagsOf = (text: string) =>
  new Set(splitText(text, []).flatMap((it) => (it.kind === 'tag' ? [fold(it.tag)] : [])))

/** Phần đầu dài `length` ký tự chữ thô; thẻ hay tên bị cắt ngang thì giữ nguyên cả. */
export function headOf(parts: Part[], length: number): Part[] {
  const kept: Part[] = []
  let at = 0
  for (const part of parts) {
    if (at >= length) break
    kept.push(part.kind === 'text' ? { ...part, raw: part.raw.slice(0, length - at) } : part)
    at += part.raw.length
  }
  return kept
}
