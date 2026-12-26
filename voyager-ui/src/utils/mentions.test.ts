import { describe, expect, it } from 'vitest'
import {
  countedText,
  draftOf,
  limitOf,
  mentionAt,
  queryAt,
  toRequest,
  typeInto,
  viewOf,
  type Draft,
} from '@/utils/mentions'

const person = (userId: string, displayName: string) => ({
  userId,
  username: userId,
  displayName,
  avatar: { url512: null, url128: null },
})
const an = person('u-an', 'Trần An')
const bo = person('u-bo', 'Lê Bo')
const one = draftOf('Đi với @[1] nhé', [{ number: 1, person: an }])
const shown = (draft: Draft) => viewOf(draft).text
/** Gõ như ở ô chữ: thay `[from, to)` của chữ đang thấy. */
const type = (draft: Draft, from: number, to: number, words: string) => {
  const old = shown(draft)
  return typeInto(draft, old.slice(0, from) + words + old.slice(to), from + words.length)
}

describe('the text of the field', () => {
  it('shows names for numbers, keeps a person that cannot be shown', () => {
    const draft = draftOf('@[1] và @[2] @[7]', [
      { number: 1, person: an },
      { number: 2, person: null },
    ])
    expect(shown(draft)).toBe('Trần An và Người dùng Voyager @[7]')
    expect(draft.text).toBe('@[1] và @[2] @[7]')
    expect(
      toRequest(draft, [
        { number: 1, person: an },
        { number: 2, person: null },
      ]),
    ).toEqual({ text: '@[1] và @[2] @[7]' })
  })

  it('keeps a mention while typing around it', () => {
    expect(type(one, 0, 0, 'Mai ').text).toBe('Mai Đi với @[1] nhé')
    expect(type(one, 7, 7, 'bạn ').text).toBe('Đi với bạn @[1] nhé')
    expect(type(one, 14, 14, ',').text).toBe('Đi với @[1], nhé')
    expect(type(one, 15, 18, 'đi').text).toBe('Đi với @[1] đi')
  })

  it.each<[string, number, number, string, string]>([
    ['typing inside', 9, 9, 'x', 'Đi với Trxần An nhé'],
    ['deleting its last letter', 13, 14, '', 'Đi với Trần A nhé'],
    ['deleting its first letter', 7, 8, '', 'Đi với rần An nhé'],
    ['deleting across its edge', 5, 9, '', 'Đi vớần An nhé'],
  ])('turns into plain text by %s', (_, from, to, words, result) => {
    const next = type(one, from, to, words)
    expect(next).toEqual({ text: result, mentions: [] })
  })

  it('uses the caret to tell which of two equal names was deleted', () => {
    const both = draftOf('@[1]@[2]', [
      { number: 1, person: an },
      { number: 2, person: person('u-an2', 'Trần An') },
    ])
    expect(typeInto(both, 'Trần An', 0).text).toBe('@[2]')
    expect(typeInto(both, 'Trần An', 7).text).toBe('@[1]')
  })

  it('puts a chosen name where the query was, with the smallest free number', () => {
    const next = mentionAt(draftOf('@[1] chào @bo'), 10, 13, bo)
    // `@[1]` tự gõ đang có trong chữ: số mới không được trùng.
    expect(next.text).toBe('@[1] chào @[2] ')
    expect(toRequest(next)).toEqual({ text: next.text, mentions: [{ number: 2, userId: 'u-bo' }] })
  })

  it('gives the same person one number', () => {
    const next = mentionAt(type(one, 18, 18, ' @an'), 19, 22, an)
    expect(next.text).toBe('Đi với @[1] nhé @[1] ')
    expect(toRequest(next).mentions).toEqual([{ number: 1, userId: 'u-an' }])
  })

  it('renumbers a mention when the same token is typed by hand', () => {
    const next = type(one, 0, 0, '@[1] ')
    expect(next.text).toBe('@[1] Đi với @[2] nhé')
    expect(shown(next)).toBe('@[1] Đi với Trần An nhé')
  })

  it('counts a mention as one character', () => {
    expect([...countedText(one)]).toHaveLength('Đi với x nhé'.length)
  })
})

describe('what is sent', () => {
  const known = [{ number: 1, person: an }]

  it('sends only the people who are new', () => {
    const next = mentionAt(type(one, 18, 18, ' @bo'), 19, 22, bo)
    expect(toRequest(next, known)).toEqual({
      text: 'Đi với @[1] nhé @[2] ',
      mentions: [{ number: 2, userId: 'u-bo' }],
    })
  })

  it('never gives the number of a saved person to somebody else', () => {
    // Xoá hết chữ (và An) rồi nhắc Bo: ô chữ cấp lại số 1, gửi đi phải là số khác.
    const next = mentionAt(typeInto(one, '@b', 2), 0, 2, bo)
    expect(toRequest(next, known)).toEqual({
      text: '@[2] ',
      mentions: [{ number: 2, userId: 'u-bo' }],
    })
  })

  it('gives a saved person the saved number back', () => {
    const next = mentionAt(typeInto(one, '@a', 2), 0, 2, an)
    expect(toRequest(next, [{ number: 4, person: an }])).toEqual({ text: '@[4] ' })
  })
})

describe('limits', () => {
  const many = (count: number) => {
    let draft = draftOf('')
    for (let i = 0; i < count; i++) {
      const end = viewOf(draft).text.length
      draft = mentionAt(draft, end, end, person(`u${i}`, `N${i}`))
    }
    return draft
  }

  it('allows 20 people, not 21', () => {
    expect(limitOf(many(20), true)).toBeUndefined()
    expect(limitOf(many(21), true)).toBe('Nhắc tối đa 20 người.')
    expect(limitOf(many(21), false)).toBe('Nhắc tối đa 20 người.')
  })

  it('allows 30 different hashtags in a post, not 31; comments have none', () => {
    const tags = (n: number) => draftOf(Array.from({ length: n }, (_, i) => `#th${i}`).join(' '))
    expect(limitOf(tags(30), true)).toBeUndefined()
    expect(limitOf(tags(31), true)).toBe('Dùng tối đa 30 hashtag.')
    expect(limitOf(draftOf(`${tags(30).text} #TH0 #th1`), true)).toBeUndefined()
    expect(limitOf(tags(31), false)).toBeUndefined()
  })
})

describe('the query under the caret', () => {
  const ask = (text: string) => queryAt(draftOf(text), text.length)?.query

  it('starts at @ at the start or after a space or bracket', () => {
    expect(ask('@')).toBe('')
    expect(ask('chào @Trần A')).toBe('Trần A')
    expect(ask('(@an')).toBe('an')
  })

  it.each(['chào', 'thư@an', '@ an', '@an\n', `@${'a'.repeat(41)}`])('is none in %j', (text) => {
    expect(ask(text)).toBeUndefined()
  })

  it('is none inside a mention', () => {
    expect(
      queryAt(draftOf('@[1]', [{ number: 1, person: person('x', 'A @B') }]), 4),
    ).toBeUndefined()
  })
})
