import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  checkText,
  firstName,
  systemSentence,
  listTime,
  mergeMessages,
  mergePointers,
  receiptMarks,
  type Pointers,
} from '@/utils/chat'
import type { SystemInfo } from '@/types/api'

const message = (seq: number) => ({
  seq,
  senderId: 'a',
  kind: 'TEXT' as const,
  text: `tin ${seq}`,
  system: null,
  sentAt: '2026-12-24T00:00:00Z',
  replyTo: null,
  recalled: false,
  attachments: [],
})

describe('text rules', () => {
  it('counts code points, not UTF-16 units', () => {
    expect(checkText('😀'.repeat(2000))).toMatchObject({ length: 2000, valid: true })
    expect(checkText('😀'.repeat(2001))).toMatchObject({ length: 2001, valid: false })
    expect(checkText('a'.repeat(2000)).valid).toBe(true)
    expect(checkText('a').valid).toBe(true)
  })

  it.each(['', '   ', '\n\t', '\u200b\u200d\ufeff', '\u3164 \u00a0', '\ufe0f'])(
    'sees nothing in %j',
    (text) => {
      expect(checkText(text)).toMatchObject({ visible: false, valid: false })
    },
  )

  it.each(['\u0301', '\u2800', '\u{e0100}', '\u2065', '\ue000', '\u0007', '\ud800'])(
    'does not count %j as visible',
    (text) => {
      expect(checkText(text)).toMatchObject({ visible: false, valid: false })
    },
  )

  // U+1FAEA là emoji của Unicode 17; U+3FFFD chưa gán: trình duyệt cũ không được chặn.
  it.each(['\u{1faea}', '\u{3fffd}', 'e\u0301'])('counts %j as visible', (text) => {
    expect(checkText(text)).toMatchObject({ visible: true, valid: true })
  })

  it.each(['a\u0000b', 'a\ud800', '\udc00a'])('refuses %j', (text) => {
    expect(checkText(text).valid).toBe(false)
  })
})

describe('message list', () => {
  it('merges by seq without duplicates, ascending', () => {
    const merged = mergeMessages([message(3), message(4)], [message(1), message(4), message(2)])
    expect(merged.map((it) => it.seq)).toEqual([1, 2, 3, 4])
  })
})

describe('time in the list', () => {
  beforeEach(() => vi.useFakeTimers({ now: new Date(2026, 11, 25, 9, 0) }))
  afterEach(() => vi.useRealTimers())

  it.each([
    [new Date(2026, 11, 25, 0, 5), '00:05'],
    [new Date(2026, 11, 24, 23, 59), '24/12'],
    [new Date(2026, 0, 3, 8, 0), '03/01'],
    [new Date(2025, 11, 31, 23, 59), '31/12/2025'],
  ])('%s reads %s', (at, text) => {
    expect(listTime(at.toISOString())).toBe(text)
  })
})

describe('receipt pointers', () => {
  const entry = (userId: string, readSeq: number, deliveredSeq = readSeq) => ({
    userId,
    readSeq,
    deliveredSeq,
  })

  it('merges each pointer by maximum and keeps the object when nothing grows', () => {
    const first = mergePointers({}, [entry('b', 3, 5), entry('c', 1)])
    const next = mergePointers(first, [entry('b', 4, 2)])

    expect(next).toEqual({ b: entry('b', 4, 5), c: entry('c', 1) })
    expect(mergePointers(next, [entry('b', 2, 6)]).b).toEqual(entry('b', 4, 6))
    expect(mergePointers(next, [entry('b', 1, 1), entry('c', 1)])).toBe(next)
  })
})

describe('who is drawn where', () => {
  const rows = (...senders: string[]) => senders.map((senderId, i) => ({ seq: 11 + i, senderId }))
  const marks = (
    messages: { seq: number; senderId: string }[],
    pointers: [string, number, number?][],
    { lastSeq = messages.at(-1)?.seq ?? 0, sent = [] as number[] } = {},
  ) => {
    const found = receiptMarks({
      myId: 'me',
      memberIds: ['me', 'b', 'c'],
      pointers: Object.fromEntries(
        pointers.map(([userId, readSeq, deliveredSeq = readSeq]) => [
          userId,
          { userId, readSeq, deliveredSeq },
        ]),
      ) satisfies Pointers,
      messages,
      sent,
      lastSeq,
    })
    return { seen: Object.fromEntries(found.seen), status: found.status }
  }

  it('puts the word under the newest own message only', () => {
    expect(marks(rows('me', 'me'), [])).toEqual({
      seen: {},
      status: { seq: 12, text: 'Đã gửi' },
    })
    expect(marks(rows('me', 'me'), [['b', 0, 11]]).status).toEqual({ seq: 12, text: 'Đã gửi' })
    expect(marks(rows('me', 'me'), [['c', 0, 12]]).status).toEqual({ seq: 12, text: 'Đã nhận' })
  })

  it('drops the word as soon as one other member has seen it', () => {
    expect(marks(rows('me', 'me'), [['c', 12]])).toEqual({
      seen: { 12: ['c'] },
      status: undefined,
    })
  })

  it('counts a message of a member as seen up to it, without drawing on it', () => {
    expect(marks(rows('me', 'b'), [['b', 0]])).toEqual({ seen: {}, status: undefined })
    // Đã đọc xa hơn tin mình viết thì ảnh ở chỗ đã đọc.
    expect(marks(rows('b', 'me'), [['b', 12]]).seen).toEqual({ 12: ['b'] })
  })

  it('draws a pointer beyond the window only when the window reaches the end', () => {
    expect(marks(rows('me', 'me'), [['b', 20]]).seen).toEqual({ 12: ['b'] })
    expect(marks(rows('me', 'me'), [['b', 20]], { lastSeq: 25 })).toEqual({
      seen: {},
      status: undefined,
    })
  })

  it('draws nothing for a pointer before the window and never one’s own', () => {
    expect(marks(rows('me'), [['b', 4]]).seen).toEqual({})
    expect(marks(rows('me'), [['me', 11]]).seen).toEqual({})
  })

  it('takes a stored message the window has not reached as the newest own one', () => {
    expect(marks(rows('me'), [], { lastSeq: 13, sent: [13] })).toEqual({
      seen: {},
      status: { seq: 13, text: 'Đã gửi' },
    })
    expect(marks(rows('me'), [['b', 13]], { lastSeq: 13, sent: [13] })).toEqual({
      seen: { 13: ['b'] },
      status: undefined,
    })
    // Sau tin đó còn tin chưa biết của ai: không ghi gì.
    expect(marks(rows('me'), [], { lastSeq: 15, sent: [13] }).status).toBeUndefined()
  })

  it('keeps the order of the members', () => {
    expect(
      marks(rows('me'), [
        ['c', 11],
        ['b', 11],
      ]).seen,
    ).toEqual({ 11: ['b', 'c'] })
  })
})

describe('câu của dòng hệ thống', () => {
  const people: Record<string, string> = {
    an: 'An',
    binh: 'Bình',
    chi: 'Chi',
    dung: 'Dũng',
  }
  const who = (id: string) =>
    people[id] === undefined
      ? undefined
      : {
          userId: id,
          username: id,
          displayName: people[id],
          avatar: { url512: null, url128: null },
        }
  const plain = (text: string) => text.replace(/[\u2068\u2069]/g, '')
  const info = (action: SystemInfo['action'], more: Partial<SystemInfo> = {}): SystemInfo => ({
    action,
    userIds: [],
    count: more.userIds?.length ?? 0,
    name: null,
    newAdminId: null,
    ...more,
  })

  it.each([
    [info('CREATED', { name: 'Đà Nẵng', userIds: ['binh'] }), 'An đã tạo nhóm “Đà Nẵng”'],
    [info('ADDED', { userIds: ['binh', 'chi'] }), 'An đã thêm Bình, Chi'],
    [
      info('ADDED', { userIds: ['binh', 'chi', 'dung'], count: 49 }),
      'An đã thêm Bình, Chi, Dũng và 46 người khác',
    ],
    [info('REMOVED', { userIds: ['binh'] }), 'An đã xoá Bình khỏi nhóm'],
    [info('LEFT'), 'An đã rời nhóm'],
    [info('LEFT', { newAdminId: 'binh' }), 'An đã rời nhóm, Bình là quản trị viên mới'],
    [info('RENAMED', { name: 'Huế' }), 'An đã đổi tên nhóm thành “Huế”'],
  ])('writes %j', (system, sentence) => {
    expect(plain(systemSentence('an', system, 'toi', who))).toBe(sentence)
  })

  it('writes "Bạn" as the actor and "bạn" as the person', () => {
    const removed = info('REMOVED', { userIds: ['binh'] })
    expect(plain(systemSentence('an', removed, 'an', who))).toBe('Bạn đã xoá Bình khỏi nhóm')
    expect(plain(systemSentence('an', removed, 'binh', who))).toBe('An đã xoá bạn khỏi nhóm')
    expect(plain(systemSentence('an', info('LEFT', { newAdminId: 'chi' }), 'chi', who))).toBe(
      'An đã rời nhóm, bạn là quản trị viên mới',
    )
  })

  it('isolates names and falls back for a person without a name', () => {
    const line = systemSentence('an', info('REMOVED', { userIds: ['khoa'] }), 'toi', who)
    expect(line).toContain('\u2068An\u2069')
    expect(line).toContain('\u2068Người dùng Voyager\u2069')
    expect(systemSentence('an', info('RENAMED', { name: 'x\u202ey' }), 'toi', who)).toContain(
      '\u2068x\u202ey\u2069',
    )
  })

  it('takes the first name, but not a piece of the fallback', () => {
    expect(firstName(who('an'))).toBe('An')
    expect(firstName({ ...who('an')!, displayName: 'Bình Trần' })).toBe('Bình')
    expect(firstName(undefined)).toBe('Người dùng Voyager')
  })
})
