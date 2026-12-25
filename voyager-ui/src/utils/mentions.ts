import type { ChatPerson } from '@/types/api'
import type { Mention } from '@/types/post'
import { personName } from '@/utils/chat'
import { tagsOf } from '@/utils/richText'

const MAX_PEOPLE = 20
const MAX_TAGS = 30
const TOKEN = /@\[(\d{1,9})\]/g

export interface DraftMention {
  number: number
  /** null: người không hiện được; chỉ giữ số. */
  userId: string | null
  name: string
}

/** Chữ thô (`@[n]`) và người ứng với từng số còn trong chữ. */
export interface Draft {
  text: string
  mentions: DraftMention[]
}

export interface Span {
  start: number
  end: number
  mention: DraftMention
}

type Segment = string | DraftMention

function segments({ text, mentions }: Draft): Segment[] {
  const parts: Segment[] = []
  let done = 0
  for (const found of text.matchAll(TOKEN)) {
    const mention = mentions.find((it) => it.number === Number(found[1]))
    if (!mention) continue
    parts.push(text.slice(done, found.index), mention)
    done = found.index + found[0].length
  }
  parts.push(text.slice(done))
  return parts
}

/** Số của các `@[n]` nằm trong chữ thường. */
const typed = (parts: Segment[]) =>
  parts.flatMap((it) =>
    typeof it === 'string' ? [...it.matchAll(TOKEN)].map((found) => Number(found[1])) : [],
  )

const highest = (numbers: number[]) => numbers.reduce((max, it) => Math.max(max, it), 0)

/** Ghép lại. Số của một mention trùng với `@[n]` gõ tay thì mention đổi số. */
function build(parts: Segment[]): Draft {
  const literal = typed(parts)
  const people = parts.filter((it) => typeof it !== 'string')
  let free = highest([...literal, ...people.map((it) => it.number)])
  const moved = new Map<number, DraftMention>()
  for (const it of people) {
    if (moved.has(it.number)) continue
    moved.set(it.number, it.userId && literal.includes(it.number) ? { ...it, number: ++free } : it)
  }
  return {
    text: parts
      .map((it) => (typeof it === 'string' ? it : `@[${moved.get(it.number)!.number}]`))
      .join(''),
    mentions: [...moved.values()],
  }
}

/** Bản nháp của chữ đã lưu. */
export function draftOf(text: string, mentions: Mention[] = []): Draft {
  return {
    text,
    mentions: mentions
      .filter((it) => text.includes(`@[${it.number}]`))
      .map(({ number, person }) => ({
        number,
        userId: person?.userId ?? null,
        name: personName(person ?? undefined),
      })),
  }
}

/** Chữ người viết thấy (tên thay cho số) và chỗ của từng mention trong đó. */
export function viewOf(draft: Draft): { text: string; spans: Span[] } {
  let text = ''
  const spans: Span[] = []
  for (const part of segments(draft)) {
    if (typeof part === 'string') text += part
    else {
      spans.push({ start: text.length, end: text.length + part.name.length, mention: part })
      text += part.name
    }
  }
  return { text, spans }
}

/** Thay `[from, to)` của chữ đang thấy; mention bị chạm vào thành chữ thường. */
function replace(draft: Draft, from: number, to: number, piece: Segment[]): Draft {
  const { text, spans } = viewOf(draft)
  const parts: Segment[] = []
  let done = 0
  let placed = false
  const plain = (end: number) => {
    if (!placed && end >= from) {
      parts.push(text.slice(done, from), ...piece)
      done = to
      placed = true
    }
    parts.push(text.slice(done, Math.max(done, end)))
    done = Math.max(done, end)
  }
  for (const span of spans) {
    if (span.start < to && span.end > from) continue
    plain(span.start)
    parts.push(span.mention)
    done = span.end
  }
  plain(text.length)
  // Nối các đoạn chữ liền nhau để `@[n]` gõ rời từng ký tự vẫn được thấy.
  const joined: Segment[] = []
  for (const part of parts) {
    const last = joined.at(-1)
    if (typeof part === 'string' && typeof last === 'string') joined[joined.length - 1] += part
    else joined.push(part)
  }
  return build(joined)
}

/** Ô chữ vừa đổi thành `next`, con trỏ ở `caret`: phần sau con trỏ là phần không đổi. */
export function typeInto(draft: Draft, next: string, caret: number): Draft {
  const old = viewOf(draft).text
  const most = Math.min(next.length - caret, old.length)
  let tail = 0
  while (tail < most && old[old.length - 1 - tail] === next[next.length - 1 - tail]) tail++
  const room = Math.min(old.length, next.length) - tail
  let head = 0
  while (head < room && old[head] === next[head]) head++
  return replace(draft, head, old.length - tail, [next.slice(head, next.length - tail)])
}

/** Đặt tên người đã chọn vào `[from, to)`, kèm một dấu cách. */
export function mentionAt(draft: Draft, from: number, to: number, person: ChatPerson): Draft {
  const same = draft.mentions.find((it) => it.userId === person.userId)
  const number =
    same?.number ??
    highest([...typed(segments(draft)), ...draft.mentions.map((it) => it.number)]) + 1
  const mention = same ?? { number, userId: person.userId, name: personName(person) }
  return replace(draft, from, to, [mention, ' '])
}

/**
 * Chữ và mentions để gửi, khi `known` là những người máy chủ đã lưu cho bài hay bình luận này:
 * số đã lưu luôn giữ người cũ, nên người đã lưu dùng lại số của mình, người mới lấy số chưa dùng
 * và chỉ người mới nằm trong `mentions`.
 */
export function toRequest(
  draft: Draft,
  known: Mention[] = [],
): { text: string; mentions?: { number: number; userId: string }[] } {
  const parts = segments(draft)
  let free = highest([
    ...typed(parts),
    ...draft.mentions.map((it) => it.number),
    ...known.map((it) => it.number),
  ])
  const numbers = new Map<number, number>()
  const added: { number: number; userId: string }[] = []
  for (const { number, userId } of draft.mentions) {
    const saved = userId ? known.find((it) => it.person?.userId === userId) : undefined
    const taken = known.some((it) => it.number === number)
    const sent = saved?.number ?? (userId && taken ? ++free : number)
    numbers.set(number, sent)
    if (userId && !saved) added.push({ number: sent, userId })
  }
  return {
    text: parts
      .map((it) => (typeof it === 'string' ? it : `@[${numbers.get(it.number)}]`))
      .join(''),
    mentions: added.length ? added : undefined,
  }
}

/** Chữ để đếm: mỗi mention là một ký tự. */
export const countedText = (draft: Draft) =>
  segments(draft)
    .map((it) => (typeof it === 'string' ? it : '@'))
    .join('')

/** Câu báo khi quá số người hay số thẻ; `tags` chỉ có ở bài. */
export function limitOf(draft: Draft, tags: boolean) {
  if (new Set(draft.mentions.map((it) => it.userId ?? it.number)).size > MAX_PEOPLE) {
    return `Nhắc tối đa ${MAX_PEOPLE} người.`
  }
  if (tags && tagsOf(draft.text).size > MAX_TAGS) return `Dùng tối đa ${MAX_TAGS} hashtag.`
}

/** `@` và chữ đang gõ ngay trước con trỏ (vị trí tính theo chữ đang thấy). */
export function queryAt(draft: Draft, caret: number) {
  const { text, spans } = viewOf(draft)
  const at = text.lastIndexOf('@', caret - 1)
  if (at < 0 || caret <= at) return
  const query = text.slice(at + 1, caret)
  if (query.length > 40 || /^\s|\n/.test(query)) return
  if (at > 0 && /[\p{L}\p{M}\p{N}_@]/u.test(text[at - 1])) return
  if (spans.some((it) => at >= it.start && at < it.end)) return
  return { at, query }
}
