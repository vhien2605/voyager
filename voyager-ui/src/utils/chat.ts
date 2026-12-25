import type {
  ChatMessage,
  ChatPerson,
  ChatQuote,
  ChatReceipt,
  ConversationSummary,
  SystemInfo,
  AttachmentKind,
} from '@/types/api'

export const MAX_TEXT = 2000

// Cùng quy tắc với máy chủ: không tính trắng, ngăn cách, điều khiển, định dạng, nửa surrogate,
// vùng dùng riêng, dấu ghép đứng một mình, ô Braille trống và ký tự ẩn. Ký tự chưa gán thì tính:
// trình duyệt cũ có thể chưa biết một emoji mới.
const VISIBLE = /[^\s\p{Z}\p{Cc}\p{Cf}\p{Cs}\p{Co}\p{M}\u2800\p{Default_Ignorable_Code_Point}]/u
// NUL và nửa cặp surrogate: máy chủ từ chối.
const BROKEN = /[\0\p{Surrogate}]/u

/** Đếm theo điểm mã như máy chủ. */
export function checkText(text: string, max = MAX_TEXT) {
  const length = [...text].length
  const visible = VISIBLE.test(text)
  return { length, visible, valid: visible && length <= max && !BROKEN.test(text) }
}

export const MAX_NAME = 50

/** Tên nhóm như máy chủ nhận: cắt trắng hai đầu, 1 đến 50 điểm mã, có ký tự nhìn thấy, không ký tự
 *  điều khiển. */
export function checkName(text: string) {
  const name = text.trim()
  const valid =
    [...name].length <= MAX_NAME &&
    VISIBLE.test(name) &&
    !BROKEN.test(name) &&
    !/\p{Cc}/u.test(name)
  return { name, valid }
}

/** Bỏ dấu và hoa thường, để tìm. */
export const fold = (text: string) =>
  text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replaceAll('đ', 'd')

export const RECALLED = 'Tin nhắn đã được thu hồi'
export const RECALLED_MINE = 'Bạn đã thu hồi một tin nhắn'

/** `limit` điểm mã đầu, như máy chủ cắt chữ trích dẫn và chữ ở danh sách. */
export const head = (text: string, limit: number) => [...text].slice(0, limit).join('')

export const SHARED_POST = 'Đã chia sẻ một bài viết'

/** Loại của thứ đi kèm một tin: bài được chia sẻ, hay file đầu. */
export const attachedKind = (it: Pick<ChatMessage, 'sharedPostId' | 'attachments'>) =>
  it.sharedPostId ? ('POST' as const) : (it.attachments[0]?.kind ?? null)

export const quoteOf = (it: ChatMessage): ChatQuote => ({
  seq: it.seq,
  senderId: it.senderId,
  text: head(it.text, 100),
  recalled: it.recalled,
  attachment: attachedKind(it),
})

/** Chữ thay cho tin chỉ có ảnh, ở danh sách, thông báo ngắn và câu đọc to. */
export const sentPictures = (count: number, kind?: AttachmentKind | null) =>
  kind === 'VIDEO' ? 'Đã gửi một video' : `Đã gửi ${count === 1 ? 'một' : count} ảnh`

/** Chữ thay cho file trong trích dẫn và thanh trả lời. */
export const fileWord = (kind?: AttachmentKind | null) => (kind === 'VIDEO' ? 'Video' : 'Ảnh')

/** Chữ của một trích dẫn: tin chỉ có file thì ghi "Ảnh" hay "Video". */
export const quoteWords = ({ recalled, text, attachment }: ChatQuote) =>
  recalled
    ? RECALLED
    : text || (attachment === 'POST' ? SHARED_POST : attachment ? fileWord(attachment) : '')

export function mergeMessages(old: ChatMessage[], incoming: ChatMessage[]) {
  const bySeq = new Map([...old, ...incoming].map((it) => [it.seq, it]))
  return [...bySeq.values()].sort((a, b) => a.seq - b.seq)
}

export const personName = (person?: ChatPerson) => person?.displayName ?? 'Người dùng Voyager'

/** Tra một người theo mã; không biết thì không có. */
export type FindPerson = (userId: string) => ChatPerson | undefined

/** Cách ly hướng chữ của một tên trong chữ thuần, như `<bdi>`. */
export const isolate = (text: string) => `\u2068${text}\u2069`

/** Câu của một dòng hệ thống: nơi duy nhất viết, cho khung chat, danh sách, thông báo ngắn và câu
 *  đọc to. */
export function systemSentence(
  actorId: string,
  { action, userIds, count, name, newAdminId }: SystemInfo,
  myId: string,
  find: FindPerson,
) {
  const who = (id: string, me = 'bạn') => (id === myId ? me : isolate(personName(find(id))))
  const actor = who(actorId, 'Bạn')
  const about = userIds.map((id) => who(id)).join(', ')
  const group = `“${isolate(name ?? '')}”`
  switch (action) {
    case 'CREATED':
      return `${actor} đã tạo nhóm ${group}`
    case 'ADDED': {
      const more = count - userIds.length
      return `${actor} đã thêm ${about}${more > 0 ? ` và ${more} người khác` : ''}`
    }
    case 'REMOVED':
      return `${actor} đã xoá ${about} khỏi nhóm`
    case 'LEFT':
      return `${actor} đã rời nhóm${newAdminId ? `, ${who(newAdminId)} là quản trị viên mới` : ''}`
    case 'RENAMED':
      return `${actor} đã đổi tên nhóm thành ${group}`
  }
}

/** Dòng tin cuối, cho danh sách và thông báo ngắn: phần đầu ("Bạn: ", "Bình: ") và phần chữ. */
export function preview(
  last: ConversationSummary['lastMessage'],
  group: boolean,
  myId: string,
  find: FindPerson,
) {
  const mine = last.senderId === myId
  if (last.system)
    return { prefix: '', text: systemSentence(last.senderId, last.system, myId, find) }
  if (last.recalled) return { prefix: '', text: mine ? RECALLED_MINE : RECALLED }
  const prefix = mine ? 'Bạn: ' : group ? `${isolate(personName(find(last.senderId)))}: ` : ''
  const { attachment, attachments } = last
  const instead =
    attachment === 'POST' ? SHARED_POST : attachments ? sentPictures(attachments, attachment) : ''
  return { prefix, text: last.text || instead }
}

const clock = new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit' })
const day = new Intl.DateTimeFormat('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' })

export const today = () => day.format(new Date())

/** Trong hôm nay chỉ cần giờ. */
export function messageTime(iso: string, now = today()) {
  const at = new Date(iso)
  const date = day.format(at)
  return date === now ? clock.format(at) : `${clock.format(at)} ${date}`
}

/** Ở danh sách thì ngắn hơn: hôm nay là giờ, năm nay là ngày và tháng. */
export function listTime(iso: string) {
  const at = new Date(iso)
  const now = new Date()
  if (day.format(at) === day.format(now)) return clock.format(at)
  // Tự cắt năm: mẫu ngày và tháng của vi-VN là "24-12", khác kiểu với ngày đủ.
  return at.getFullYear() === now.getFullYear() ? day.format(at).slice(0, 5) : day.format(at)
}

/** Cách nhau quá 15 phút hoặc sang ngày khác thì hiện mốc giờ. */
export const needsSeparator = (previous: string | undefined, current: string) =>
  previous === undefined ||
  Date.parse(current) - Date.parse(previous) > 15 * 60_000 ||
  day.format(new Date(previous)) !== day.format(new Date(current))

/** Con trỏ lớn nhất đã biết của từng người. */
export type Pointers = Record<string, ChatReceipt>

/** Tín hiệu lặp, tới sai thứ tự, câu trả lời cũ về muộn: con trỏ chỉ tăng. Không có gì mới thì trả
 *  đúng `old` để khỏi vẽ lại. */
export function mergePointers(old: Pointers, incoming: ChatReceipt[]): Pointers {
  let next = old
  for (const { userId, deliveredSeq, readSeq } of incoming) {
    const had = next[userId]
    if (had && had.deliveredSeq >= deliveredSeq && had.readSeq >= readSeq) continue
    next = {
      ...next,
      [userId]: {
        userId,
        deliveredSeq: Math.max(had?.deliveredSeq ?? 0, deliveredSeq),
        readSeq: Math.max(had?.readSeq ?? 0, readSeq),
      },
    }
  }
  return next
}

export interface ReceiptMarks {
  /** Chữ dưới tin mới nhất của mình khi chưa ai xem. */
  status?: { seq: number; text: 'Đã gửi' | 'Đã nhận' }
  /** `seq` của tin: những người có ảnh ở dưới nó. */
  seen: Map<number, string[]>
}

/** Ai được vẽ ở đâu và chữ nào hiện. `messages` là cửa sổ tin liền nhau, `sent` là các tin của
 *  mình đã được lưu mà cửa sổ chưa nối tới. */
export function receiptMarks({
  myId,
  memberIds,
  pointers,
  messages,
  sent,
  lastSeq,
}: {
  myId: string
  memberIds: string[]
  pointers: Pointers
  messages: (Pick<ChatMessage, 'seq' | 'senderId'> & { kind?: ChatMessage['kind'] })[]
  sent: number[]
  lastSeq: number
}): ReceiptMarks {
  const loaded = messages.at(-1)?.seq ?? 0
  const atEnd = loaded >= lastSeq
  const stored = [...messages, ...sent.map((seq) => ({ seq, senderId: myId }))]
  const rows = new Map(stored.map((it) => [it.seq, it]))
  const seen = new Map<number, string[]>()
  let read = 0
  let delivered = 0
  for (const userId of memberIds) {
    if (userId === myId) continue
    // Gửi tin đẩy con trỏ của người gửi mà không có tín hiệu: họ đã xem tới tin của chính họ.
    const own = messages.findLast((it) => it.senderId === userId)?.seq ?? 0
    const place = Math.max(pointers[userId]?.readSeq ?? 0, own)
    read = Math.max(read, place)
    delivered = Math.max(delivered, place, pointers[userId]?.deliveredSeq ?? 0)
    const row = rows.get(place) ?? (atEnd && place > loaded ? messages.at(-1) : undefined)
    if (!row || row.senderId === userId) continue
    const there = seen.get(row.seq)
    if (there) there.push(userId)
    else seen.set(row.seq, [userId])
  }
  // Dòng hệ thống không phải tin mình viết: chữ trạng thái không nằm dưới nó.
  const mine = stored.findLast(
    (it) => it.senderId === myId && !('kind' in it && it.kind === 'SYSTEM'),
  )
  // Còn tin sau cửa sổ thì chưa chắc đây là tin mới nhất của mình: không ghi dưới tin cũ hơn.
  if (!mine || (!atEnd && mine.seq < lastSeq) || read >= mine.seq) return { seen }
  return { seen, status: { seq: mine.seq, text: delivered >= mine.seq ? 'Đã nhận' : 'Đã gửi' } }
}
