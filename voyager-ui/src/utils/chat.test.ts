import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { checkText, listTime, mergeMessages } from '@/utils/chat'

const message = (seq: number) => ({
  seq,
  senderId: 'a',
  kind: 'TEXT' as const,
  text: `tin ${seq}`,
  sentAt: '2026-12-24T00:00:00Z',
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
